\set ON_ERROR_STOP on
BEGIN;
SET LOCAL ROLE sync3d_report_intake;
DO $$
DECLARE
  id constant uuid := '12345678-1234-4234-8234-123456789abc';
  b constant text := repeat('a',64);
  result integer;
  i integer;
BEGIN
  IF has_table_privilege('sync3d_reporting.reports','SELECT') OR
     has_table_privilege('sync3d_reporting.reports','INSERT') OR
     has_table_privilege('sync3d_reporting.reports','DELETE') OR
     has_table_privilege('sync3d_reporting.rate','SELECT') OR
     has_function_privilege('sync3d_reporting.pending_reports()','EXECUTE')
  THEN RAISE EXCEPTION 'intake role can read/alter private data'; END IF;
  BEGIN
    PERFORM 1 FROM sync3d_reporting.reports;
    RAISE EXCEPTION 'intake can select private rows';
  EXCEPTION WHEN insufficient_privilege THEN NULL; END;
  IF sync3d_reporting.accept_report(id,'other','photo','fixture','6.19.0',b) <> 201 OR
     sync3d_reporting.accept_report(id,'other','photo','fixture','6.19.0',b) <> 200 OR
     sync3d_reporting.accept_report(id,'other','photo','changed','6.19.0',b) <> 409
  THEN RAISE EXCEPTION 'idempotency contract failed'; END IF;
  IF sync3d_reporting.accept_report(gen_random_uuid(),'unknown','photo','','6.19.0',b) <> 400 OR
     sync3d_reporting.accept_report(gen_random_uuid(),'other','photo',repeat('x',501),'6.19.0',b) <> 400 OR
     sync3d_reporting.accept_report(gen_random_uuid(),'other','photo',chr(13),'6.19.0',b) <> 400 OR
     sync3d_reporting.accept_report(gen_random_uuid(),'other','photo','','bad-version',b) <> 400 OR
     sync3d_reporting.accept_report(gen_random_uuid(),'other','photo','','6.19.0','127.0.0.1') <> 400 OR
     sync3d_reporting.accept_report('12345678-1234-1234-8234-123456789abc','other','photo','','6.19.0',b) <> 400
  THEN RAISE EXCEPTION 'invalid report accepted'; END IF;
  FOR i IN 1..9 LOOP
    IF sync3d_reporting.accept_report(gen_random_uuid(),'other','photo','','6.19.0',b) <> 201
    THEN RAISE EXCEPTION 'per-client quota triggered too early'; END IF;
  END LOOP;
  IF sync3d_reporting.accept_report(gen_random_uuid(),'other','photo','','6.19.0',b) <> 429 OR
     sync3d_reporting.accept_report(id,'other','photo','fixture','6.19.0',b) <> 200
  THEN RAISE EXCEPTION 'quota/idempotent retry policy failed'; END IF;
  FOR i IN 1..290 LOOP
    result := sync3d_reporting.accept_report(gen_random_uuid(),'other','photo','','6.19.0',
      lpad(to_hex(i),64,'0'));
    IF result <> 201 THEN RAISE EXCEPTION 'global quota too early %',i; END IF;
  END LOOP;
  IF sync3d_reporting.accept_report(gen_random_uuid(),'other','photo','','6.19.0',repeat('b',64)) <> 429
  THEN RAISE EXCEPTION 'global quota failed'; END IF;
END;
$$;

RESET ROLE;
SET LOCAL ROLE sync3d_report_operator;
DO $$
DECLARE fixture_id constant uuid := '12345678-1234-4234-8234-123456789abc';
BEGIN
  IF has_table_privilege('sync3d_reporting.reports','SELECT') OR
     has_table_privilege('sync3d_reporting.reports','UPDATE') OR
     has_table_privilege('sync3d_reporting.reports','DELETE') OR
     has_function_privilege('sync3d_reporting.accept_report(uuid,text,text,text,text,text)','EXECUTE')
  THEN RAISE EXCEPTION 'operator has excessive privileges'; END IF;
  IF NOT sync3d_reporting.review_report(fixture_id,'action_required','fixture escalation') OR
     (SELECT p.id FROM sync3d_reporting.pending_reports() p LIMIT 1) <> fixture_id OR
     NOT sync3d_reporting.review_report(fixture_id,'reviewed','fixture closed') OR
     sync3d_reporting.review_report(fixture_id,'dismissed','must not overwrite') OR
     (SELECT count(*) FROM sync3d_reporting.review_history(fixture_id)) <> 2 OR
     EXISTS (SELECT 1 FROM sync3d_reporting.pending_reports() p WHERE p.id=fixture_id)
  THEN RAISE EXCEPTION 'operator escalation/history policy failed'; END IF;
END;
$$;
RESET ROLE;
DO $$
BEGIN
  IF (SELECT count(*) FROM sync3d_reporting.reports) <> 300 OR
     (SELECT count(*) FROM sync3d_reporting.rate) <> 300 OR
     (SELECT count(*) FROM sync3d_reporting.review_events) <> 2
  THEN RAISE EXCEPTION 'durable rows or quota mismatch'; END IF;
END;
$$;
ROLLBACK;

-- After rollback, actual parallel clients can test serialized quotas without
-- contaminating the deterministic review test above.
