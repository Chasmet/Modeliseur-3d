"""Check actual packaged bytes and the old updater's maximum before publication."""
import hashlib,sys,zipfile
from pathlib import Path
from fetch_triposr import FINAL
from fetch_face import FINAL as FACE
apk=Path(sys.argv[1])
if apk.stat().st_size>512*1024*1024:
    if '--manual-beta' not in sys.argv[2:]:raise SystemExit('APK incompatible avec la limite de mise à jour des versions 6.0.x.')
    print('BÊTA : APK à installer manuellement, au-dessus de la limite de mise à jour.')
with zipfile.ZipFile(apk) as archive:
    if hashlib.sha256(archive.read('assets/models/face_mesh_468.tri')).hexdigest()!='834bbc372d2474a1ebd101f2d8fa901a2d287e2c0a3a17e3eeb3569333f05953':
        raise SystemExit('Topologie du visage incorrecte.')
    runtime=archive.read('lib/arm64-v8a/libonnxruntime.so')
    if b'MatMulNBits' not in runtime:raise SystemExit('Opérateur TripoSR 4 bits absent du runtime Android ARM64.')
    for name,(sha,size) in {**FINAL, **FACE}.items():
        info=archive.getinfo('assets/models/'+name)
        if info.file_size!=size:raise SystemExit('Poids absents ou tronqués : '+name)
        digest=hashlib.sha256()
        with archive.open(info) as stream:
            for chunk in iter(lambda:stream.read(1024*1024),b''):digest.update(chunk)
        if digest.hexdigest()!=sha:raise SystemExit('Empreinte embarquée incorrecte : '+name)
        print('Poids IA dans APK vérifiés :',name,size)
print('APK vérifié :',apk.stat().st_size,'octets ; mise à jour ancienne compatible :',apk.stat().st_size<=512*1024*1024)
