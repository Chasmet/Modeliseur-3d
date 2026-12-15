"""Actual local SQLite snapshots, recovery, integrity and non-overwrite tests."""
import hashlib
import os
from pathlib import Path
import sqlite3
import stat
import tempfile
import unittest
import uuid
from receiver import Inbox
from private_backup import copy_snapshot, sha256

class BackupTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(prefix="sync3d-backup-test-")
        self.addCleanup(self.temp.cleanup)
        self.root=Path(self.temp.name)
        self.live=self.root/"candidate-inbox.sqlite"
        self.inbox=Inbox(self.live)
        self.report={"report_id":str(uuid.uuid4()),"category":"other","surface":"photo",
                     "comment":"Synthetic backup fixture","app_version":"6.19.0"}
        self.assertEqual(self.inbox.accept(self.report,"fixture-bucket",1000),201)
        self.assertTrue(self.inbox.resolve(self.report["report_id"],"action_required",
                                           "Synthetic operator follow-up",now=1100))

    def test_snapshot_restore_real_rows_and_history(self):
        snapshot=self.root/"snapshot.sqlite"
        before=sha256(self.live)
        metadata=copy_snapshot(self.live,snapshot)
        self.assertEqual(sha256(self.live),before)
        self.assertEqual(stat.S_IMODE(snapshot.stat().st_mode),0o600)
        self.assertEqual(metadata["sha256"],sha256(snapshot))
        self.assertEqual(metadata["table_counts"],{"rate":1,"reports":1,"review_events":1})
        # Actual source evolves after snapshot; restore must preserve snapshot,
        # and must not replace the active source or silently drop its new data.
        self.assertTrue(self.inbox.resolve(self.report["report_id"],"reviewed",
                                           "Synthetic follow-up complete",now=1200))
        new=self.root/"restored.sqlite"
        result=copy_snapshot(snapshot,new,metadata["sha256"])
        self.assertEqual(result["table_counts"],metadata["table_counts"])
        restored=Inbox(new)
        self.assertEqual(restored.list_pending()[0]["status"],"action_required")
        self.assertEqual(restored.history(self.report["report_id"])[0]["note"],"Synthetic operator follow-up")
        self.assertEqual(self.inbox.list_pending(),[])
        self.assertEqual(len(self.inbox.history(self.report["report_id"])),2)

    def test_refuse_overwrite_live_or_existing_file(self):
        before=sha256(self.live)
        with self.assertRaises(FileExistsError):
            copy_snapshot(self.live,self.live)
        self.assertEqual(sha256(self.live),before)
        dest=self.root/"existing"
        dest.write_text("untouched",encoding="utf-8")
        with self.assertRaises(FileExistsError):
            copy_snapshot(self.live,dest)
        self.assertEqual(dest.read_text(encoding="utf-8"),"untouched")

    def test_wrong_hash_and_wrong_schema_cannot_restore(self):
        snapshot=self.root/"snapshot.sqlite"
        meta=copy_snapshot(self.live,snapshot)
        dest=self.root/"restore.sqlite"
        with self.assertRaises(ValueError):
            copy_snapshot(snapshot,dest,"0"*64)
        self.assertFalse(dest.exists())
        wrong=self.root/"other.sqlite"
        wrong.touch(mode=0o600)
        with sqlite3.connect(wrong) as db:
            db.execute("CREATE TABLE unrelated(a TEXT)")
        with self.assertRaises(ValueError):
            copy_snapshot(wrong,dest,sha256(wrong))
        self.assertFalse(dest.exists())
        # A corrupt file still cannot be restored even with its matching hash.
        broken=self.root/"broken.sqlite"
        broken.write_bytes(b"not-a-sqlite-db")
        broken.chmod(0o600)
        with self.assertRaises((ValueError,sqlite3.DatabaseError)):
            copy_snapshot(broken,dest,sha256(broken))
        self.assertFalse(dest.exists())
        self.assertEqual(list(self.root.glob(".sync3d-snapshot-*")),[])

    def test_public_permissions_or_symlink_refused(self):
        dest=self.root/"restore.sqlite"
        self.live.chmod(0o644)
        with self.assertRaises(ValueError):
            copy_snapshot(self.live,dest)
        self.live.chmod(0o600)
        link=self.root/"link"
        link.symlink_to(self.live)
        with self.assertRaises(ValueError):
            copy_snapshot(link,dest)
        public=self.root/"public"
        public.mkdir(mode=0o755)
        with self.assertRaises(ValueError):
            copy_snapshot(self.live,public/"restore.sqlite")
        self.assertFalse(dest.exists())

if __name__=="__main__":
    unittest.main()
