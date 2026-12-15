"""Sync3D report intake; local implementation, not a deployed service.

Only text metadata is accepted. No image, GLB, purchase token or device ID.
Expose behind a dedicated TLS reverse proxy, never expose the SQLite file.
"""
import argparse
import hashlib
import hmac
import ipaddress
import json
import os
import sqlite3
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from contextlib import contextmanager

CATEGORIES = frozenset({'child_safety','sexual_content','violence','deception','hate','other'})
SURFACES = frozenset({'photo','fusion','relief','profiles','retouch','other'})
MAX_BODY = 4096
MAX_COMMENT = 500

class InvalidReport(ValueError):
    pass


def parse_report(data):
    try:
        obj = json.loads(data)
    except (ValueError, UnicodeError) as exc:
        raise InvalidReport('invalid_json') from exc
    fields = {'report_id','category','surface','comment','app_version'}
    if not isinstance(obj, dict) or set(obj) != fields or not all(isinstance(v,str) for v in obj.values()):
        raise InvalidReport('invalid_fields')
    try:
        report_id = str(uuid.UUID(obj['report_id']))
        if report_id != obj['report_id'] or uuid.UUID(report_id).version != 4:
            raise ValueError()
    except ValueError as exc:
        raise InvalidReport('invalid_id') from exc
    if obj['category'] not in CATEGORIES or obj['surface'] not in SURFACES:
        raise InvalidReport('invalid_category_or_surface')
    if len(obj['comment']) > MAX_COMMENT or any(ord(c)<32 and c not in '\n\t' for c in obj['comment']):
        raise InvalidReport('invalid_comment')
    if not 1 <= len(obj['app_version']) <= 24 or not all(c in '0123456789.' for c in obj['app_version']):
        raise InvalidReport('invalid_version')
    return obj


class Inbox:
    def __init__(self, path):
        self.path = path
        fd = os.open(path, os.O_CREAT | os.O_RDWR, 0o600)
        os.close(fd)
        if os.name == 'posix' and os.stat(path).st_mode & 0o077:
            raise RuntimeError('Inbox must be private (mode 0600)')
        with self.connect() as db:
            db.executescript('''CREATE TABLE IF NOT EXISTS reports (
                id TEXT PRIMARY KEY, category TEXT NOT NULL, surface TEXT NOT NULL,
                comment TEXT NOT NULL, app_version TEXT NOT NULL, received INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending', moderator_note TEXT NOT NULL DEFAULT '',
                resolved_at INTEGER);
                CREATE TABLE IF NOT EXISTS rate (bucket TEXT NOT NULL, received INTEGER NOT NULL);
                CREATE INDEX IF NOT EXISTS rate_received ON rate(received);
                CREATE TABLE IF NOT EXISTS review_events (
                    event_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    report_id TEXT NOT NULL REFERENCES reports(id) ON DELETE CASCADE,
                    previous_status TEXT NOT NULL, status TEXT NOT NULL,
                    note TEXT NOT NULL, decided_at INTEGER NOT NULL);
                CREATE INDEX IF NOT EXISTS review_report ON review_events(report_id,event_id);''')
            # Preserve any existing database. Previous terminal rows lack a known
            # resolution date and are not eligible for timed purge automatically.
            db.execute('BEGIN IMMEDIATE')
            if 'resolved_at' not in {row[1] for row in db.execute('PRAGMA table_info(reports)')}:
                db.execute('ALTER TABLE reports ADD COLUMN resolved_at INTEGER')
    @contextmanager
    def connect(self):
        db = sqlite3.connect(self.path, timeout=5)
        db.execute('PRAGMA foreign_keys=ON')
        try:
            with db:
                yield db
        finally:
            db.close()
    def accept(self, report, bucket, now):
        with self.connect() as db:
            db.execute('BEGIN IMMEDIATE')
            previous = db.execute('SELECT category,surface,comment,app_version FROM reports WHERE id=?',(report['report_id'],)).fetchone()
            payload = tuple(report[k] for k in ('category','surface','comment','app_version'))
            if previous is not None:
                return 200 if previous == payload else 409
            db.execute('DELETE FROM rate WHERE received<?',(now-3600,))
            if db.execute('SELECT COUNT(*) FROM rate WHERE bucket=?',(bucket,)).fetchone()[0] >= 10 or db.execute('SELECT COUNT(*) FROM rate').fetchone()[0] >= 300:
                return 429
            db.execute('INSERT INTO reports(id,category,surface,comment,app_version,received) VALUES(?,?,?,?,?,?)',(report['report_id'],*payload,now))
            db.execute('INSERT INTO rate VALUES(?,?)',(bucket,now))
            return 201
    def list_pending(self):
        with self.connect() as db:
            db.row_factory=sqlite3.Row
            return [dict(row) for row in db.execute("""
                SELECT id,category,surface,comment,app_version,received,status
                FROM reports WHERE status IN ('pending','action_required')
                ORDER BY CASE status WHEN 'action_required' THEN 0 ELSE 1 END,received LIMIT 100
            """)]
    def history(self, report_id):
        with self.connect() as db:
            db.row_factory=sqlite3.Row
            return [dict(row) for row in db.execute(
                'SELECT previous_status,status,note,decided_at FROM review_events WHERE report_id=? ORDER BY event_id',
                (report_id,))]
    def resolve(self, report_id, status, note, now=None):
        if status not in {'reviewed','action_required','dismissed'} or not 1 <= len(note.strip()) <= 1000 or len(note)>1000:
            raise ValueError('invalid review decision')
        decided_at=int(time.time()) if now is None else int(now)
        with self.connect() as db:
            db.execute('BEGIN IMMEDIATE')
            row=db.execute('SELECT status FROM reports WHERE id=?',(report_id,)).fetchone()
            # An escalation is still open; a closed report cannot be silently rewritten.
            if row is None or row[0] not in {'pending','action_required'}:
                return False
            closed_at=decided_at if status in {'reviewed','dismissed'} else None
            db.execute('UPDATE reports SET status=?,moderator_note=?,resolved_at=? WHERE id=?',
                       (status,note,closed_at,report_id))
            db.execute('INSERT INTO review_events(report_id,previous_status,status,note,decided_at) VALUES(?,?,?,?,?)',
                       (report_id,row[0],status,note,decided_at))
            return True
    def purge(self, before):
        with self.connect() as db:
            # Never purge pending or escalated cases, nor records with an unknown closure date.
            # Transactional foreign-key cascade removes the associated decision history.
            return db.execute("DELETE FROM reports WHERE resolved_at<? AND status IN ('reviewed','dismissed')",(before,)).rowcount
    def purge_rate(self, before):
        with self.connect() as db:
            return db.execute('DELETE FROM rate WHERE received<?',(before,)).rowcount


def handler(inbox, rate_secret, proxy_secret=None):
    if proxy_secret is not None and (len(proxy_secret)<32 or proxy_secret==rate_secret):
        raise ValueError('Configure an independent proxy secret of at least 32 bytes')
    def normalized_ip(raw):
        if not raw or '%' in raw:
            raise ValueError('invalid IP')
        addr=ipaddress.ip_address(raw)
        return str(addr.ipv4_mapped or addr) if isinstance(addr,ipaddress.IPv6Address) else str(addr)
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass  # do not log source IP/report content to stdout
        def reply(self, status, payload):
            encoded=json.dumps(payload,separators=(',',':')).encode('utf-8')
            self.send_response(status)
            self.send_header('Content-Type','application/json; charset=utf-8')
            self.send_header('Cache-Control','no-store')
            self.send_header('Content-Length',str(len(encoded)))
            self.send_header('Connection','close')
            self.end_headers()
            self.wfile.write(encoded)
        def do_GET(self):
            self.reply(404,{'error':'not_found'})
        def client_ip(self):
            peer=normalized_ip(self.client_address[0])
            if proxy_secret is None:
                return peer  # Never trust a client-supplied forwarding header in direct mode.
            auth=self.headers.get_all('X-Sync3D-Proxy-Auth',[])
            ips=self.headers.get_all('X-Sync3D-Client-IP',[])
            if (not ipaddress.ip_address(peer).is_loopback or len(auth)!=1 or len(ips)!=1
                    or not hmac.compare_digest(auth[0].encode('latin-1'),proxy_secret)):
                raise ValueError('untrusted proxy')
            return normalized_ip(ips[0])
        def do_POST(self):
            if self.path != '/v1/sync3d/reports':
                return self.reply(404,{'error':'not_found'})
            try:
                client_ip=self.client_ip()
            except ValueError:
                return self.reply(403,{'error':'untrusted_proxy'})
            if self.headers.get_content_type() != 'application/json' or self.headers.get('Transfer-Encoding'):
                return self.reply(415,{'error':'unsupported_content_type'})
            try:
                length=int(self.headers.get('Content-Length',''))
            except ValueError:
                return self.reply(411,{'error':'length_required'})
            if not 0 < length <= MAX_BODY:
                return self.reply(413,{'error':'invalid_size'})
            self.connection.settimeout(8)
            try:
                data=self.rfile.read(length)
                if len(data)!=length:
                    return self.reply(400,{'error':'incomplete_body'})
                report=parse_report(data)
            except (InvalidReport, TimeoutError) as exc:
                return self.reply(400,{'error':str(exc) if isinstance(exc,InvalidReport) else 'timeout'})
            now=int(time.time())
            # The raw address is not stored; rotate the pseudonymous bucket every UTC day.
            bucket=hmac.new(rate_secret, (str(now//86400)+':'+client_ip).encode(),hashlib.sha256).hexdigest()
            try:
                status=inbox.accept(report,bucket,now)
            except sqlite3.Error:
                return self.reply(503,{'error':'temporarily_unavailable'})
            if status in (200,201):
                return self.reply(status,{'report_id':report['report_id'],'status':'received'})
            return self.reply(status,{'error':'rate_limited' if status==429 else 'id_conflict'})
    return Handler


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--db',required=True)
    sub=parser.add_subparsers(dest='command',required=True)
    serve=sub.add_parser('serve'); serve.add_argument('--port',type=int,default=8091)
    serve.add_argument('--behind-proxy',action='store_true',help='Require authenticated loopback proxy headers')
    sub.add_parser('pending')
    resolve=sub.add_parser('resolve'); resolve.add_argument('report_id'); resolve.add_argument('status')
    resolve.add_argument('--note-file',help='Private text file; otherwise read the decision from stdin')
    history=sub.add_parser('history'); history.add_argument('report_id')
    sub.add_parser('purge-rate')
    purge=sub.add_parser('purge-reviewed'); purge.add_argument('--days',type=int,required=True)
    args=parser.parse_args(); inbox=Inbox(args.db)
    if args.command=='serve':
        secret=os.environ.get('SYNC3D_REPORT_RATE_SECRET','').encode()
        if len(secret)<32: raise SystemExit('Configure a private rate secret of at least 32 bytes')
        proxy_secret=os.environ.get('SYNC3D_REPORT_PROXY_SECRET','').encode() if args.behind_proxy else None
        try:
            server_handler=handler(inbox,secret,proxy_secret)
        except ValueError as exc:
            raise SystemExit(str(exc))
        ThreadingHTTPServer(('127.0.0.1',args.port),server_handler).serve_forever()
    elif args.command=='pending':
        print(json.dumps(inbox.list_pending(),ensure_ascii=False,indent=2))
    elif args.command=='resolve':
        if args.note_file:
            with open(args.note_file,encoding='utf-8') as file: note=file.read(1001)
        else:
            import sys
            note=sys.stdin.read(1001)
        if not inbox.resolve(args.report_id,args.status,note.strip()): raise SystemExit('Report not found or already closed')
    elif args.command=='history':
        print(json.dumps(inbox.history(args.report_id),ensure_ascii=False,indent=2))
    elif args.command=='purge-rate':
        print(inbox.purge_rate(int(time.time())-3600))
    else:
        if args.days<1: raise SystemExit('days must be positive')
        print(inbox.purge(int(time.time())-args.days*86400))

if __name__=='__main__':
    main()
