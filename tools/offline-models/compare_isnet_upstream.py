"""Compare the licensed upstream ONNX model with the currently embedded conversion.
Only synthetic data is used. This does not change the production model or its hash.
"""
from pathlib import Path
import hashlib, tempfile, urllib.request, numpy as np, onnxruntime as ort

MODELS = [
    ("current", "https://huggingface.co/onnx-community/anime-seg-ONNX/resolve/25f233dc9f60e116dc79a5ba7e9575585388a36f/onnx/model.onnx", "6a92a19a47e8197fb6dbcf85be14600806019831fedfe7f86eeeeffd4c40dbba"),
    ("upstream", "https://huggingface.co/skytnt/anime-seg/resolve/a0a563c41338cbe0d23dfb4bfc3e243c518e5768/isnetis.onnx", "f15622d853e8260172812b657053460e20806f04b9e05147d49af7bed31a6e99"),
]

def fetch(path, url, expected):
    sha = hashlib.sha256()
    size = 0
    with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"Sync3D-ModelAudit"}),timeout=120) as source, path.open("wb") as target:
        while chunk := source.read(1024*1024):
            size += len(chunk)
            if size > 200_000_000: raise RuntimeError("Unexpected model size")
            sha.update(chunk)
            target.write(chunk)
    if sha.hexdigest() != expected: raise RuntimeError("Model hash mismatch")
    print(path.stem, size, sha.hexdigest(), flush=True)

def outputs(path, samples):
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    session = ort.InferenceSession(str(path),sess_options=opts,providers=["CPUExecutionProvider"])
    entry = session.get_inputs()[0]
    print(path.stem, "input:", entry.name, entry.shape, entry.type,
          "outputs:", [(o.name,o.shape,o.type) for o in session.get_outputs()], flush=True)
    if len(entry.shape)!=4 or entry.type!="tensor(float)": raise RuntimeError("Unexpected model input")
    results = []
    for sample in samples:
        output = np.asarray(session.run([session.get_outputs()[0].name],{entry.name:sample})[0])
        if output.size<1024*1024 or not np.isfinite(output).all():raise RuntimeError("Invalid output")
        results.append(output.reshape(-1)[:1024*1024].copy())
    return results

def main():
    yy,xx=np.mgrid[:1024,:1024]
    image=np.zeros((1,3,1024,1024),dtype=np.float32)
    image[0,0]=((xx-512)**2+(yy-512)**2<270**2).astype(np.float32)
    image[0,1]=((xx>240)&(xx<780)&(yy>350)&(yy<700)).astype(np.float32)
    image[0,2]=(yy/1023).astype(np.float32)
    samples=[image,np.flip(image,axis=3).copy()]
    with tempfile.TemporaryDirectory() as directory:
        results=[]
        for name,url,sha in MODELS:
            path=Path(directory)/(name+".onnx")
            fetch(path,url,sha)
            results.append(outputs(path,samples))
        for i,(current,upstream) in enumerate(zip(*results)):
            print("Fixture",i,"MAE",float(np.mean(np.abs(current-upstream))),
                  "MAX",float(np.max(np.abs(current-upstream))),flush=True)
            np.testing.assert_allclose(current,upstream,rtol=1e-4,atol=1e-4)
    print("Synthetic equivalence passed; real Android image and quality tests still required.")
if __name__=="__main__":main()
