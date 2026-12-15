import json
import os
import sqlite3
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
import uuid
from pathlib import Path
from http.server import ThreadingHTTPServer
from receiver import Inbox, handler, parse_report, InvalidReport


def payload(**changes):
    return dict(report_id=str(uuid.uuid4()),category='other',surface='photo',comment='Synthetic test only',app_version='6.19.0') | changes

class IntakeTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.path=Path(self.tmp.name)/'inbox.sqlite'
        self.inbox=Inbox(self.path)
        self.server=ThreadingHTTPServer(('127.0.0.1',0),handler(self.inbox,b'test-secret-not-production'))
        self.worker=threading.Thread(target=self.server.serve_forever,daemon=True); self.worker.start()
        self.url=f'http://127.0.0.1:{self.server.server_port}/v1/sync3d/reports'
    def tearDown(self):
        self.server.shutdown(); self.server.server_close(); self.worker.join(); self.tmp.cleanup()
    def send(self,p,headers=None):
        req=urllib.request.Request(self.url,data=json.dumps(p).encode(),headers={'Content-Type':'application/json'} | (headers or {}))
        try: response=urllib.request.urlopen(req,timeout=3)
        except urllib.error.HTTPError as err: response=err
        with response: return response.status,json.load(response)
    def test_receipt_persistence_review_and_retry(self):
        p=payload(); status,receipt=self.send(p)
        self.assertEqual(status,201); self.assertEqual(receipt,{'report_id':p['report_id'],'status':'received'})
        self.assertEqual(Inbox(self.path).list_pending()[0]['id'],p['report_id'])
        self.assertEqual(self.send(p)[0],200)
        self.assertEqual(self.send(p | {'comment':'changed'})[0],409)
        self.assertTrue(self.inbox.resolve(p['report_id'],'action_required','Review test only'))
        self.assertEqual(self.inbox.list_pending()[0]['status'],'action_required')
        self.assertTrue(self.inbox.resolve(p['report_id'],'reviewed','Action assessed'))
        self.assertEqual(self.inbox.list_pending(),[])
        self.assertFalse(self.inbox.resolve(p['report_id'],'dismissed','Cannot overwrite closure'))
        self.assertEqual([(e['previous_status'],e['status']) for e in self.inbox.history(p['report_id'])],
                         [('pending','action_required'),('action_required','reviewed')])
    def test_rejects_files_and_bad_payload(self):
        for p in (payload(image='base64'),payload(category='bad'),payload(comment='x'*501),payload(report_id='invalid')):
            self.assertEqual(self.send(p)[0],400)
        self.assertEqual(self.inbox.list_pending(),[])
    def test_rate_limit(self):
        for _ in range(10): self.assertEqual(self.send(payload())[0],201)
        self.assertEqual(self.send(payload())[0],429)
        self.assertEqual(len(self.inbox.list_pending()),10)
    def test_direct_ignores_forged_forwarded_ip(self):
        for i in range(10):
            self.assertEqual(self.send(payload(),{'X-Forwarded-For':f'198.51.100.{i+1}','X-Sync3D-Client-IP':f'198.51.100.{i+1}'})[0],201)
        self.assertEqual(self.send(payload(),{'X-Forwarded-For':'198.51.100.99','X-Sync3D-Client-IP':'198.51.100.99'})[0],429)
    def test_no_public_read(self):
        with self.assertRaises(urllib.error.HTTPError) as caught: urllib.request.urlopen(self.url,timeout=3)
        self.assertEqual(caught.exception.code,404)
    def test_reviewed_purge_does_not_remove_pending(self):
        a,b,c,d=payload(),payload(),payload(),payload()
        for i,p in enumerate((a,b,c,d),1): self.inbox.accept(p,'test',i)
        self.inbox.resolve(a['report_id'],'reviewed','Synthetic note',now=5)
        self.inbox.resolve(c['report_id'],'action_required','Escalated',now=6)
        self.inbox.resolve(d['report_id'],'dismissed','Recently closed',now=15)
        self.assertEqual(self.inbox.purge(10),1)
        self.assertEqual([r['id'] for r in self.inbox.list_pending()],[c['report_id'],b['report_id']])
        self.assertEqual(self.inbox.history(a['report_id']),[])
        self.assertEqual(len(self.inbox.history(c['report_id'])),1)
        self.assertEqual(len(self.inbox.history(d['report_id'])),1)
    def test_independent_rate_purge_never_erases_reports(self):
        p=payload(); self.inbox.accept(p,'test',1)
        self.assertEqual(self.inbox.purge_rate(3601),1)
        self.assertEqual(self.inbox.list_pending()[0]['id'],p['report_id'])
        self.assertEqual(self.inbox.purge_rate(3601),0)
    def test_decisions_require_nonempty_note(self):
        p=payload(); self.inbox.accept(p,'test',1)
        for note in ('','   ','x'*1001):
            with self.assertRaises(ValueError): self.inbox.resolve(p['report_id'],'reviewed',note)
        self.assertEqual(self.inbox.history(p['report_id']),[])
        self.assertEqual(self.inbox.list_pending()[0]['status'],'pending')

    def test_existing_database_migration_is_non_destructive(self):
        path=Path(self.tmp.name)/'legacy.sqlite'
        fd=os.open(path,os.O_CREAT|os.O_RDWR,0o600); os.close(fd)
        old_id=str(uuid.uuid4())
        with sqlite3.connect(path) as db:
            db.execute("""CREATE TABLE reports (id TEXT PRIMARY KEY, category TEXT NOT NULL,
                surface TEXT NOT NULL, comment TEXT NOT NULL, app_version TEXT NOT NULL,
                received INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'pending',
                moderator_note TEXT NOT NULL DEFAULT '')""")
            db.execute("INSERT INTO reports VALUES(?,?,?,?,?,?,?,?)",
                       (old_id,'other','photo','Legacy test','6.19.0',1,'reviewed','Legacy note'))
        migrated=Inbox(path)
        # No fabricated date: an old closed record remains until explicitly reviewed for retention.
        self.assertEqual(migrated.purge(9999999999),0)
        with sqlite3.connect(path) as db:
            self.assertEqual(db.execute('SELECT status,resolved_at FROM reports').fetchone(),('reviewed',None))

class ProxyTests(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.path=Path(self.tmp.name)/'inbox.sqlite'
        self.inbox=Inbox(self.path)
        self.secret=b'fixture-only-proxy-auth-not-production'
        self.server=ThreadingHTTPServer(('127.0.0.1',0),handler(self.inbox,b'fixture-only-rate-secret',self.secret))
        self.worker=threading.Thread(target=self.server.serve_forever,daemon=True); self.worker.start()
        self.url=f'http://127.0.0.1:{self.server.server_port}/v1/sync3d/reports'
    tearDown=IntakeTests.tearDown
    send=IntakeTests.send
    def headers(self,ip):
        return {'X-Sync3D-Proxy-Auth':self.secret.decode(),'X-Sync3D-Client-IP':ip}
    def test_proxy_requires_authentication_and_single_valid_ip(self):
        for headers in ({}, self.headers('198.51.100.1') | {'X-Sync3D-Proxy-Auth':'incorrect'},
                        self.headers('198.51.100.1, 198.51.100.2'), self.headers('fe80::1%eth0'),
                        self.headers('not-an-ip')):
            self.assertEqual(self.send(payload(),headers)[0],403)
        from http.client import HTTPConnection
        conn=HTTPConnection('127.0.0.1',self.server.server_port,timeout=3)
        body=json.dumps(payload()).encode()
        try:
            conn.putrequest('POST','/v1/sync3d/reports')
            conn.putheader('Content-Type','application/json')
            conn.putheader('Content-Length',str(len(body)))
            conn.putheader('X-Sync3D-Proxy-Auth',self.secret.decode())
            conn.putheader('X-Sync3D-Client-IP','198.51.100.1')
            conn.putheader('X-Sync3D-Client-IP','198.51.100.2')
            conn.endheaders(body)
            response=conn.getresponse()
            self.assertEqual(response.status,403); response.read()
        finally: conn.close()
        self.assertEqual(self.inbox.list_pending(),[])
    def test_proxy_independent_buckets_ipv4_mapped_and_no_raw_ip(self):
        for _ in range(10): self.assertEqual(self.send(payload(),self.headers('198.51.100.1'))[0],201)
        self.assertEqual(self.send(payload(),self.headers('::ffff:198.51.100.1'))[0],429)
        self.assertEqual(self.send(payload(),self.headers('198.51.100.2'))[0],201)
        self.assertEqual(len(self.inbox.list_pending()),11)
        with sqlite3.connect(self.path) as db:
            fields=db.execute('SELECT * FROM rate').fetchall()
            self.assertEqual(len(fields),11)
            self.assertNotIn('198.51.100.',str(fields))
    def test_proxy_secret_required_independent(self):
        for secret in (b'short',b'x'*32):
            with self.assertRaises(ValueError): handler(self.inbox,b'x'*32,secret)

if __name__=='__main__': unittest.main()
