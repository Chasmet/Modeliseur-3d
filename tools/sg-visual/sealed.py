"""The runner sends its public key only and deletes its local key after opening."""
import os
import sys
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
    if not (data[:4] == b"RIFF" and data[8:12] == b"WEBP" and len(data) < 2**20):
        raise ValueError("Invalid input format")
    (root / "input.webp").write_bytes(data)
    key.unlink()
elif sys.argv[1] == "save":
    if (root/"fields.bin").is_file():
        import io,zipfile
        data=io.BytesIO()
        with zipfile.ZipFile(data,"w",compression=zipfile.ZIP_DEFLATED) as z:
            for name in ["cut.bin","fields.bin","result.glb"]:
                if (root/name).is_file(): z.write(root/name,name)
        sealed = SealedBox(PublicKey(bytes.fromhex(os.environ["RETURN_PUBLIC"])))
        (root/"result.enc").write_bytes(sealed.encrypt(data.getvalue()))
