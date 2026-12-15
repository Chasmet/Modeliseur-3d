"""Private SQLite snapshot and restore rehearsal for the Sync3D report inbox.

Always create a new destination; never overwrite a database or switch a live
service. Backup contains reports/comments/review notes, not an anonymized copy.
"""
import argparse
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import sqlite3
import stat
import tempfile

TABLES = {
    "reports": {"id","category","surface","comment","app_version","received","status","moderator_note","resolved_at"},
    "rate": {"bucket","received"},
    "review_events": {"event_id","report_id","previous_status","status","note","decided_at"},
}

def private_directory(path):
    directory=Path(path).resolve(strict=True)
    if not directory.is_dir() or stat.S_IMODE(directory.stat().st_mode)&0o077:
        raise ValueError("A private directory (0700) is required")
    return directory

def private_source(path):
    p=Path(path).absolute()
    if p.is_symlink() or not p.is_file():
        raise ValueError("A regular nonsymlink source database is required")
    private_directory(p.parent)
    if stat.S_IMODE(p.stat().st_mode)&0o077:
        raise ValueError("Source database must be private")
    return p.resolve(strict=True)

def sha256(path):
    digest=hashlib.sha256()
    with Path(path).open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):
            digest.update(chunk)
    return digest.hexdigest()

def readonly(path):
    db=sqlite3.connect(Path(path).as_uri()+"?mode=ro",uri=True,timeout=10)
    db.execute("PRAGMA query_only=ON")
    db.execute("PRAGMA trusted_schema=OFF")
    return db

def inspect(db):
    result=db.execute("PRAGMA quick_check").fetchall()
    if result!=[("ok",)] or db.execute("PRAGMA foreign_key_check").fetchone() is not None:
        raise ValueError("Database integrity check failed")
    tables={row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")}
    if tables!=set(TABLES):
        raise ValueError("Database is not an expected Sync3D inbox")
    for table,expected in TABLES.items():
        fields={row[1] for row in db.execute("PRAGMA table_info("+table+")")}
        if fields!=expected:
            raise ValueError("Unexpected inbox schema")
    return {table:db.execute("SELECT COUNT(*) FROM "+table).fetchone()[0] for table in sorted(TABLES)}

def fsync_directory(path):
    fd=os.open(path,os.O_RDONLY|os.O_DIRECTORY)
    try:
        os.fsync(fd)
    finally:
        os.close(fd)

def copy_snapshot(source,destination,expected_sha256=None):
    """Atomically publish a verified new SQLite file. Source stays untouched.
    On restore, independently expected hash validates the stored backup.
    SQLite online backup handles a consistent snapshot of a live source.
    """
    src=private_source(source)
    raw=Path(destination).absolute()
    dest=private_directory(raw.parent)/raw.name
    if dest.exists() or dest.is_symlink():
        raise FileExistsError("Refusing to overwrite any existing destination")
    if expected_sha256 is not None:
        if not re.fullmatch(r"[a-f0-9]{64}",expected_sha256):
            raise ValueError("Expected lowercase SHA256 required")
        if not hmac.compare_digest(sha256(src),expected_sha256):
            raise ValueError("Backup SHA256 mismatch")
    fd,temp=tempfile.mkstemp(prefix=".sync3d-snapshot-",dir=dest.parent)
    os.close(fd)
    tmp=Path(temp)
    try:
        source_db=readonly(src)
        target_db=None
        try:
            # Check schema and integrity first; then backup to a private file.
            inspect(source_db)
            target_db=sqlite3.connect(tmp,timeout=10)
            target_db.execute("PRAGMA trusted_schema=OFF")
            source_db.backup(target_db,pages=128,sleep=.05)
            target_db.commit()
        finally:
            if target_db is not None:
                target_db.close()
            source_db.close()
        verified=readonly(tmp)
        try:
            counts=inspect(verified)
        finally:
            verified.close()
        if expected_sha256 is not None and not hmac.compare_digest(sha256(src),expected_sha256):
            raise ValueError("Stored backup changed during restore")
        digest=sha256(tmp)
        with tmp.open("rb") as f:
            os.fsync(f.fileno())
        # Hard-link on the same filesystem is atomic and never overwrites even
        # if a destination appeared concurrently. No destructive rename.
        os.link(tmp,dest,follow_symlinks=False)
        fsync_directory(dest.parent)
        return {"sha256":digest,"bytes":dest.stat().st_size,"table_counts":counts}
    finally:
        tmp.unlink(missing_ok=True)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    sub=parser.add_subparsers(dest="command",required=True)
    backup=sub.add_parser("backup")
    backup.add_argument("--source",required=True);backup.add_argument("--new-file",required=True)
    restore=sub.add_parser("restore")
    restore.add_argument("--source",required=True);restore.add_argument("--new-file",required=True)
    restore.add_argument("--expected-sha256",required=True)
    args=parser.parse_args()
    result=copy_snapshot(args.source,args.new_file,getattr(args,"expected_sha256",None))
    print(json.dumps(result,sort_keys=True))

if __name__=="__main__":
    main()
