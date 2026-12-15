"""Actual CLI privacy-safe retention preview and deliberate apply. No real data."""
import json
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import time
import unittest
import uuid
from receiver import Inbox

class RetentionCliTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.db=Path(self.temp.name)/"test-inbox.sqlite"
        self.inbox=Inbox(self.db)
        self.old=int(time.time())-10*86400
        self.closed=self.add("closed")
        self.escalated=self.add("escalated")
        self.pending=self.add("pending")
        self.inbox.resolve(self.closed,"reviewed","Synthetic closed",now=self.old+5)
        self.inbox.resolve(self.escalated,"action_required","Synthetic escalate",now=self.old+5)
        self.receiver=Path(__file__).with_name("receiver.py")

    def add(self,text):
        rid=str(uuid.uuid4())
        report={"report_id":rid,"category":"other","surface":"photo","comment":text,"app_version":"6.19.0"}
        self.assertEqual(self.inbox.accept(report,"test-bucket",self.old),201)
        return rid

    def cli(self,*args,ok=True):
        result=subprocess.run([sys.executable,str(self.receiver),"--db",str(self.db),*args],
                              capture_output=True,text=True,timeout=10)
        if ok:
            self.assertEqual(result.returncode,0,result.stderr)
            return json.loads(result.stdout)
        self.assertNotEqual(result.returncode,0)
        return result

    def count(self):
        with sqlite3.connect(self.db) as db:
            return db.execute("SELECT COUNT(*) FROM reports").fetchone()[0]

    def test_preview_default_and_confirm_exact_plan(self):
        plan=self.cli("purge-reviewed","--days","2")
        self.assertEqual(plan["eligible"],1)
        self.assertFalse(plan["applied"])
        self.assertEqual(self.count(),3)
        self.cli("purge-reviewed","--days","2","--apply",ok=False)
        self.cli("purge-reviewed","--days","2","--apply","--cutoff-epoch",str(plan["cutoff_epoch"]),
                 "--expected-plan-sha256","0"*64,ok=False)
        self.assertEqual(self.count(),3)
        result=self.cli("purge-reviewed","--days","2","--apply","--cutoff-epoch",str(plan["cutoff_epoch"]),
                        "--expected-plan-sha256",plan["plan_sha256"])
        self.assertTrue(result["applied"])
        self.assertEqual(result["deleted"],1)
        self.assertEqual(self.count(),2)
        self.assertEqual(set(x["id"] for x in self.inbox.list_pending()),{self.pending,self.escalated})
        self.assertEqual(self.inbox.history(self.closed),[])

    def test_changed_set_rejected_before_deletion(self):
        plan=self.cli("purge-reviewed","--days","2")
        another=self.add("another closed")
        self.inbox.resolve(another,"dismissed","Synthetic dismissed",now=self.old+10)
        self.cli("purge-reviewed","--days","2","--apply","--cutoff-epoch",str(plan["cutoff_epoch"]),
                 "--expected-plan-sha256",plan["plan_sha256"],ok=False)
        self.assertEqual(self.count(),4)
        self.assertTrue(self.inbox.history(self.closed))

    def test_rate_preview_and_apply_keeps_reports(self):
        plan=self.cli("purge-rate")
        self.assertEqual(plan["eligible"],3)
        self.assertFalse(plan["applied"])
        self.cli("purge-rate","--apply","--cutoff-epoch",str(int(time.time())+600),
                 "--expected-plan-sha256",plan["plan_sha256"],ok=False)
        result=self.cli("purge-rate","--apply","--cutoff-epoch",str(plan["cutoff_epoch"]),
                        "--expected-plan-sha256",plan["plan_sha256"])
        self.assertEqual(result["deleted"],3)
        self.assertEqual(self.count(),3)
        self.assertEqual(self.cli("purge-rate")["eligible"],0)

if __name__=="__main__":
    unittest.main()
