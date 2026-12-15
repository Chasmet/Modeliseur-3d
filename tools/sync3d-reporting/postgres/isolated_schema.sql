-- Sync3D isolated reporting storage candidate. DO NOT apply to production
-- before dedicated-role, host, backup, retention and integration approval.
-- DBA must provision these NOLOGIN group roles independently:
-- sync3d_report_owner, sync3d_report_intake, sync3d_report_operator.
BEGIN;
CREATE SCHEMA sync3d_reporting AUTHORIZATION sync3d_report_owner;
REVOKE ALL ON SCHEMA sync3d_reporting FROM PUBLIC;
SET LOCAL ROLE sync3d_report_owner;

CREATE TABLE sync3d_reporting.reports (
    id uuid PRIMARY KEY,
    category text NOT NULL CHECK (category IN ('child_safety','sexual_content','violence','deception','hate','other')),
    surface text NOT NULL CHECK (surface IN ('photo','fusion','relief','profiles','retouch','other')),
    comment text NOT NULL CHECK (char_length(comment) <= 500),
    app_version text NOT NULL CHECK (app_version ~ '^[0-9.]{1,24}$'),
    received_at timestamptz NOT NULL,
    status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','action_required','reviewed','dismissed')),
    resolved_at timestamptz,
    CHECK ((status IN ('reviewed','dismissed')) = (resolved_at IS NOT NULL))
);
CREATE TABLE sync3d_reporting.rate (
    bucket text NOT NULL CHECK (bucket ~ '^[a-f0-9]{64}$'),
    received_at timestamptz NOT NULL
);
CREATE INDEX ON sync3d_reporting.rate(received_at);
CREATE INDEX ON sync3d_reporting.rate(bucket,received_at);
CREATE TABLE sync3d_reporting.review_events (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id uuid NOT NULL REFERENCES sync3d_reporting.reports(id) ON DELETE CASCADE,
    previous_status text NOT NULL,
    status text NOT NULL,
    note text NOT NULL CHECK (char_length(note) BETWEEN 1 AND 1000),
    decided_at timestamptz NOT NULL
);
CREATE INDEX ON sync3d_reporting.review_events(report_id,event_id);

-- Intake has only EXECUTE on this function. The caller must pass a server-generated,
-- daily HMAC for a verified peer address, never an address or client-supplied bucket.
-- Return codes mirror the existing HTTP receiver. The HTTP adapter must acknowledge
-- 200/201 only after the encompassing transaction commits.
CREATE FUNCTION sync3d_reporting.accept_report(
    p_id uuid, p_category text, p_surface text, p_comment text,
    p_version text, p_bucket text
) RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, sync3d_reporting, pg_temp
AS $$
DECLARE
    prior sync3d_reporting.reports%ROWTYPE;
    ts timestamptz;
BEGIN
    IF p_id IS NULL OR p_category IS NULL OR p_surface IS NULL OR
       p_comment IS NULL OR p_version IS NULL OR p_bucket IS NULL OR
       p_id::text !~ '^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$' OR
       p_category NOT IN ('child_safety','sexual_content','violence','deception','hate','other') OR
       p_surface NOT IN ('photo','fusion','relief','profiles','retouch','other') OR
       char_length(p_comment) > 500 OR
       translate(p_comment,chr(9)||chr(10),'') ~ '[[:cntrl:]]' OR
       p_version !~ '^[0-9.]{1,24}$' OR p_bucket !~ '^[a-f0-9]{64}$'
    THEN RETURN 400; END IF;

    -- Serialize quota checks and new inserts, including concurrent retries.
    -- Distinct constant pair reserved for this isolated Sync3D schema.
    PERFORM pg_advisory_xact_lock(1937331044, 3341);
    ts := clock_timestamp();
    SELECT * INTO prior FROM sync3d_reporting.reports WHERE id=p_id;
    IF FOUND THEN
        IF (prior.category,prior.surface,prior.comment,prior.app_version)
           = (p_category,p_surface,p_comment,p_version)
        THEN RETURN 200; ELSE RETURN 409; END IF;
    END IF;
    DELETE FROM sync3d_reporting.rate WHERE received_at < ts - interval '1 hour';
    IF (SELECT count(*) FROM sync3d_reporting.rate WHERE bucket=p_bucket) >= 10 OR
       (SELECT count(*) FROM sync3d_reporting.rate) >= 300
    THEN RETURN 429; END IF;
    INSERT INTO sync3d_reporting.reports(id,category,surface,comment,app_version,received_at)
      VALUES (p_id,p_category,p_surface,p_comment,p_version,ts);
    INSERT INTO sync3d_reporting.rate(bucket,received_at) VALUES(p_bucket,ts);
    RETURN 201;
END;
$$;

-- Private moderation reads only through a limited, ordered query. No public API exposes it.
CREATE FUNCTION sync3d_reporting.pending_reports()
RETURNS TABLE(id uuid, category text, surface text, comment text, app_version text, received_at timestamptz, status text)
LANGUAGE sql SECURITY DEFINER
SET search_path = pg_catalog, sync3d_reporting, pg_temp
AS $$
  SELECT r.id,r.category,r.surface,r.comment,r.app_version,r.received_at,r.status
  FROM sync3d_reporting.reports r
  WHERE r.status IN ('pending','action_required')
  ORDER BY CASE r.status WHEN 'action_required' THEN 0 ELSE 1 END,r.received_at,r.id
  LIMIT 100
$$;

CREATE FUNCTION sync3d_reporting.review_report(p_id uuid,p_status text,p_note text)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, sync3d_reporting, pg_temp
AS $$
DECLARE
    old_status text;
    ts timestamptz;
BEGIN
    IF p_id IS NULL OR p_status IS NULL OR p_note IS NULL OR
       p_status NOT IN ('reviewed','action_required','dismissed') OR
       char_length(btrim(p_note)) = 0 OR char_length(p_note)>1000
    THEN RETURN false; END IF;
    SELECT r.status INTO old_status FROM sync3d_reporting.reports r WHERE r.id=p_id FOR UPDATE;
    IF NOT FOUND OR old_status NOT IN ('pending','action_required') THEN RETURN false; END IF;
    ts := clock_timestamp();
    UPDATE sync3d_reporting.reports
      SET status=p_status,resolved_at=CASE WHEN p_status IN ('reviewed','dismissed') THEN ts ELSE NULL END
      WHERE id=p_id;
    INSERT INTO sync3d_reporting.review_events(report_id,previous_status,status,note,decided_at)
      VALUES (p_id,old_status,p_status,p_note,ts);
    RETURN true;
END;
$$;

CREATE FUNCTION sync3d_reporting.review_history(p_id uuid)
RETURNS TABLE(previous_status text,status text,note text,decided_at timestamptz)
LANGUAGE sql SECURITY DEFINER
SET search_path = pg_catalog, sync3d_reporting, pg_temp
AS $$
  SELECT e.previous_status,e.status,e.note,e.decided_at
  FROM sync3d_reporting.review_events e WHERE e.report_id=p_id ORDER BY e.event_id
$$;

REVOKE ALL ON ALL TABLES IN SCHEMA sync3d_reporting FROM PUBLIC,sync3d_report_intake,sync3d_report_operator;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA sync3d_reporting FROM PUBLIC,sync3d_report_intake,sync3d_report_operator;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA sync3d_reporting FROM PUBLIC,sync3d_report_intake,sync3d_report_operator;
GRANT USAGE ON SCHEMA sync3d_reporting TO sync3d_report_intake,sync3d_report_operator;
GRANT EXECUTE ON FUNCTION sync3d_reporting.accept_report(uuid,text,text,text,text,text) TO sync3d_report_intake;
GRANT EXECUTE ON FUNCTION sync3d_reporting.pending_reports() TO sync3d_report_operator;
GRANT EXECUTE ON FUNCTION sync3d_reporting.review_report(uuid,text,text) TO sync3d_report_operator;
GRANT EXECUTE ON FUNCTION sync3d_reporting.review_history(uuid) TO sync3d_report_operator;
-- No moderator or intake deletion grants. Reviewed-report retention preview/apply
-- and protected backup/restore remain separate gates before production activation.
COMMIT;
