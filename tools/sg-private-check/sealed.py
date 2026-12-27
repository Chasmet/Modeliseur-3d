"""Private per-run inputs and encrypted test outputs. Never persist runner keys."""
import io, os, sys, zipfile
from pathlib import Path
from nacl.public import PrivateKey, PublicKey, SealedBox
root = Path(os.environ["SG_QA_ROOT"])
key = root / "session.key"
if sys.argv[1] == "start":
    root.mkdir(exist_ok=True, parents=True)
    ephemeral = PrivateKey.generate()
    key.write_bytes(bytes(ephemeral))
    print(bytes(ephemeral.public_key).hex())
elif sys.argv[1] == "open":
    data = SealedBox(PrivateKey(key.read_bytes())).decrypt((root / "transfer.bin").read_bytes())
    assert data[:4] == b"RIFF" and data[8:12] == b"WEBP"
    (root / "input.webp").write_bytes(data)
    key.unlink()
elif sys.argv[1] == "save":
    with io.BytesIO() as buf:
        with zipfile.ZipFile(buf,"w",compression=zipfile.ZIP_DEFLATED) as z:
            for name in ("diagnostics.txt","result.glb","prepared.png"):
                if (root / name).is_file():
                    z.write(root / name,name)
        public = PublicKey(bytes.fromhex(os.environ["RETURN_PUBLIC"]))
        (root / "result.enc").write_bytes(SealedBox(public).encrypt(buf.getvalue()))
