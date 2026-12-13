"""Check actual packaged bytes and the old updater's maximum before publication."""
import hashlib,sys,zipfile
from pathlib import Path
from fetch_triposr import FINAL
from fetch_face import FINAL as FACE
apk=Path(sys.argv[1])
if apk.stat().st_size>512*1024*1024:raise SystemExit('APK incompatible avec la limite de mise à jour des versions 6.0.x.')
with zipfile.ZipFile(apk) as archive:
    if hashlib.sha256(archive.read('assets/models/face_mesh_468.tri')).hexdigest()!='834bbc372d2474a1ebd101f2d8fa901a2d287e2c0a3a17e3eeb3569333f05953':
        raise SystemExit('Topologie du visage incorrecte.')
    runtime=archive.read('lib/arm64-v8a/libonnxruntime.so')
    if b'MatMulNBits' not in runtime:raise SystemExit('Opérateur TripoSR 4 bits absent du runtime Android ARM64.')
    extra = {"isnet_anime_fp32.onnx": ("f15622d853e8260172812b657053460e20806f04b9e05147d49af7bed31a6e99", 176069933),
             "depth_anything_v2_small_fp32.onnx": ("afb6a5c28f3b6bf1618c6e43f02073ef9dfdc70e937502d51603e57b0a1df10c", 99060839)}
    for name,(sha,size) in {**FINAL, **FACE, **extra}.items():
        info=archive.getinfo('assets/models/'+name)
        if info.file_size!=size:raise SystemExit('Poids absents ou tronqués : '+name)
        digest=hashlib.sha256()
        with archive.open(info) as stream:
            for chunk in iter(lambda:stream.read(1024*1024),b''):digest.update(chunk)
        if digest.hexdigest()!=sha:raise SystemExit('Empreinte embarquée incorrecte : '+name)
        print('Poids IA dans APK vérifiés :',name,size)
print('APK compatible avec ancienne mise à jour :',apk.stat().st_size,'octets <= 512 Mio')
