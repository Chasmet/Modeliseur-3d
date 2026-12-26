"""Pure NumPy/ONNX reference test, no ONNX Runtime, no telemetry or photos.
Use the pinned model to compare tiled convolutions to the original GEMMs in FP32.
Usage: python tools/sf3d/check_shape_tiles.py /path/to/shape_out_fp16.onnx
"""
import sys, base64, hashlib, pathlib, tempfile, shutil
import numpy as np
import onnx
from onnx.reference import ReferenceEvaluator
from onnx import numpy_helper as nh

source=pathlib.Path(sys.argv[1])
assert hashlib.sha256(source.read_bytes()).hexdigest()=='1af5752bc9bf2d08bd81ee2c11134af1ce5b35a664b9fa268d015006c1862970'
desc=pathlib.Path(__file__).resolve().parents[2]/'app/src/main/assets/sf3d/tiles'
graphs=[]
with tempfile.TemporaryDirectory() as tmp:
    folder=pathlib.Path(tmp)
    shutil.copyfile(source,folder/'shape_out_fp16.onnx')
    for index in range(5):
        path=folder/('tile%d.onnx'%index)
        path.write_bytes(base64.b64decode((desc/('tile%d.b64'%index)).read_bytes()))
        model=onnx.load(path)
        onnx.checker.check_model(model,full_check=True)
        graphs.append(ReferenceEvaluator(model))
g=onnx.load(source).graph
data={v.name:nh.to_array(v).astype(np.float32) for v in g.initializer}
rng=np.random.default_rng(42)
steps=0
for plane,start in enumerate([280,145,10]):
    x=rng.standard_normal([9216,1024],dtype=np.float32)*.05
    out=graphs[0].run(None,{'x':x,'plane':np.array(plane,dtype=np.int64)})[0]
    expected=x@data[g.node[2].input[1]]+data[g.node[2].input[2]]+data[g.node[5].input[1]].reshape(1024,3,9216)[:,plane].T
    np.testing.assert_allclose(out,expected,rtol=1e-4,atol=1e-5)
    steps+=1
    current=out.reshape(96,96,1024)
    for layer in range(4):
        # Independent reference, direct shifted GEMMs on the entire uncropped plane.
        nodes=[node for node in g.node[start+layer*33:start+(layer+1)*33] if node.op_type=='Gemm']
        assert len(nodes)==9
        padded=np.pad(current,((1,1),(1,1),(0,0)))
        expected=data[nodes[0].input[2]]
        for k,node in enumerate(nodes):
            r,c=divmod(k,3)
            expected=expected+data[node.input[0]]@padded[r:r+96,c:c+96].reshape(9216,1024).T
        if layer==3:
            expected=expected.reshape(40,4,4,96,96).transpose(0,3,1,4,2).reshape(40,384,384)
        else:
            expected=np.maximum(0,expected.T.reshape(96,96,1024))
        padded=np.pad(current,((1,1),(0,0),(0,0)))
        pieces=[]
        for band in range(6):
            tile=padded[band*16:band*16+18][None]
            pieces.append(graphs[layer+1].run(None,{'x':tile})[0][0])
            steps+=1
        current=np.concatenate(pieces,axis=1 if layer==3 else 0)
        diff=np.abs(expected-current)
        print('Plane',plane+1,'layer',layer+1,'max diff',diff.max(),'relative L2',np.linalg.norm(diff)/np.linalg.norm(expected),'steps',steps,flush=True)
        assert np.isfinite(current).all()
        assert np.linalg.norm(diff)<1.e-4*np.linalg.norm(expected)
assert steps==75
print('PASS: all planes, 75 units, including every halo and output band.')
