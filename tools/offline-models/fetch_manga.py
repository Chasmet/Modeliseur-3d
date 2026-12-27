"""Pack THA3 losslessly. Byte shuffling keeps the APK below the old updater limit."""
import hashlib
from pathlib import Path
import sys
import time
import urllib.request
import zlib

URL = ('https://huggingface.co/queuerra/tha3-onnx/resolve/'
       'c8567ef8e4e24ae81c3dfdc70813e7023038ab27/tha3-tensorrt-fp16.onnx')
DIGEST = 'a739183e044cb6b5f103143603ed6c93d6d0dd02c4df982c380476e3892a787e'
LENGTH = 30963257


def verify(packed):
    data = zlib.decompress(packed)
    if len(data) != LENGTH:
        return False
    model = bytearray(LENGTH)
    split = (LENGTH + 1) // 2
    model[::2], model[1::2] = data[:split], data[split:]
    return hashlib.sha256(model).hexdigest() == DIGEST


def prepare(target):
    target.parent.mkdir(exist_ok=True, parents=True)
    if target.exists():
        try:
            if verify(target.read_bytes()):
                return
        except zlib.error:
            pass
    for attempt in range(3):
        try:
            with urllib.request.urlopen(URL, timeout=90) as response:
                raw = response.read(LENGTH + 1)
            if len(raw) != LENGTH or hashlib.sha256(raw).hexdigest() != DIGEST:
                raise ValueError('THA3 checksum mismatch')
            break
        except (OSError, ValueError):
            if attempt == 2:
                raise
            time.sleep(3 * (attempt + 1))
    packed = zlib.compress(raw[::2] + raw[1::2], 9)
    if not verify(packed) or len(packed) > 26_000_000:
        raise ValueError('Unexpected THA3 asset')
    part = target.with_suffix('.part')
    part.write_bytes(packed)
    part.replace(target)
    print('THA3 verified and packed losslessly:', len(packed), 'bytes')


if __name__ == '__main__':
    prepare(Path(sys.argv[1]))
