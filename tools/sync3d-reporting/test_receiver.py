import json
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
    def send(self,p):
        req=urllib.request.Request(self.url,data=json.dumps(p).encode(),headers={'Content-Type':'application/json'})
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
        self.assertEqual(self.inbox.list_pending(),[])
    def test_rejects_files_and_bad_payload(self):
        for p in (payload(image='base64'),payload(category='bad'),payload(comment='x'*501),payload(report_id='invalid')):
            self.assertEqual(self.send(p)[0],400)
        self.assertEqual(self.inbox.list_pending(),[])
    def test_rate_limit(self):
        for _ in range(10): self.assertEqual(self.send(payload())[0],201)
        self.assertEqual(self.send(payload())[0],429)
        self.assertEqual(len(self.inbox.list_pending()),10)
    def test_no_public_read(self):
        with self.assertRaises(urllib.error.HTTPError) as caught: urllib.request.urlopen(self.url,timeout=3)
        self.assertEqual(caught.exception.code,404)
    def test_reviewed_purge_does_not_remove_pending(self):
        a,b=payload(),payload(); self.inbox.accept(a,'test',1); self.inbox.accept(b,'test',2)
        self.inbox.resolve(a['report_id'],'reviewed','Synthetic note')
        self.assertEqual(self.inbox.purge(10),1)
        self.assertEqual([r['id'] for r in self.inbox.list_pending()],[b['report_id']])

if __name__=='__main__': unittest.main()
