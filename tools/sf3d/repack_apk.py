"""Lossless recompression before zip alignment and re-signing with existing CI key."""
import sys, zipfile, shutil
with zipfile.ZipFile(sys.argv[1]) as source,zipfile.ZipFile(sys.argv[2],"w") as target:
    for old in source.infolist():
        name=old.filename.upper()
        if name.startswith("META-INF/") and (name.endswith((".SF",".RSA",".DSA",".EC")) or name=="META-INF/MANIFEST.MF"):
            continue
        entry=zipfile.ZipInfo(old.filename,old.date_time)
        entry.compress_type=old.compress_type
        entry.external_attr=old.external_attr
        entry.internal_attr=old.internal_attr
        entry.create_system=old.create_system
        entry._compresslevel=9
        with source.open(old) as src,target.open(entry,"w") as dst:
            shutil.copyfileobj(src,dst,1024*1024)
