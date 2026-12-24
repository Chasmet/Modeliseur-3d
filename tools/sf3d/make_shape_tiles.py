"""Reproduce the 5 tiny SF3D descriptors with onnx==1.17.0, numpy.
Input: the SHA-pinned FP16 shape_out graph. Outputs contain NO weights.
Each descriptor is installed alongside the original private, SHA-checked pack.
"""
import base64, hashlib, sys, pathlib
import numpy as np
import onnx
from onnx import TensorProto as T, helper as h, numpy_helper as nh

SHA = "1af5752bc9bf2d08bd81ee2c11134af1ce5b35a664b9fa268d015006c1862970"
raw = pathlib.Path(sys.argv[1]).read_bytes()
assert hashlib.sha256(raw).hexdigest() == SHA
g = onnx.load_from_string(raw).graph
initializers = {t.name:t for t in g.initializer}
dest = pathlib.Path(sys.argv[2])
dest.mkdir(exist_ok=True,parents=True)
F = T.FLOAT
def vi(name,dims,dtype=F): return h.make_tensor_value_info(name,dtype,dims)
def weight(src,name,dims=None):
    v=initializers[src]
    assert v.data_type==T.FLOAT16 and len(v.raw_data)>0
    size=len(v.raw_data)
    start=raw.index(v.raw_data)
    assert raw.find(v.raw_data,start+1)==-1 and size==2*np.prod(dims or v.dims)
    dst=T(name=name,data_type=T.FLOAT16,dims=dims or v.dims,data_location=T.EXTERNAL)
    for k,val in [('location','shape_out_fp16.onnx'),('offset',start),('length',size)]:
        dst.external_data.add(key=k,value=str(val))
    return dst
def literal(name,dims):return nh.from_array(np.array(dims,dtype=np.int64),name)
def write(index,nodes,inputs,outputs,weights):
    graph=h.make_graph(nodes,'sync34_tile_'+str(index),inputs,outputs,weights)
    model=h.make_model(graph,ir_version=8,opset_imports=[h.make_opsetid('',17)],producer_name='Sync 3D Max')
    data=model.SerializeToString()
    # Full static validation without any inference provider. Resolve the real ranges.
    for t in model.graph.initializer:
        if t.data_location!=T.EXTERNAL: continue
        fields={v.key:v.value for v in t.external_data}
        a=int(fields['offset']);b=a+int(fields['length'])
        t.raw_data=raw[a:b]
        t.ClearField('external_data');t.data_location=T.DEFAULT
    onnx.checker.check_model(model,full_check=True)
    (dest/('tile'+str(index)+'.b64')).write_text(base64.b64encode(data).decode()+'\n')
    print(index,len(data),hashlib.sha256(data).hexdigest())
def cast(a,b):return h.make_node('Cast',[a],[b],to=F)
# [1,3*9216,1024] is contiguous in plane order. Project a single plane, then
# add exactly its own positional residual to the [9216,1024] activations.
write(0,[cast('w','W'),cast('b','B'),h.make_node('Gemm',['x','W','B'],['linear']),
         h.make_node('Gather',['residual','plane'],['selected'],axis=1),
         cast('selected','pos'),h.make_node('Transpose',['pos'],['bias'],perm=[1,0]),
         h.make_node('Add',['linear','bias'],['y'])],
      [vi('x',[9216,1024]),vi('plane',[],T.INT64)],[vi('y',[9216,1024])],
      [weight('onnx::MatMul_3125','w'),weight('bb.proj_out.bias','b'),
       weight('/tok/Reshape_output_0','residual',[1024,3,9216])])
# Each branch uses 4 layers. Nine shifted products in row-major order are
# exactly the nine spatial coefficients of a single cross-correlation.
gemm = [[n for n in g.node[start:start+132] if n.op_type=='Gemm'] for start in [10,145,280]]
assert all(len(branch)==36 for branch in gemm)
for group in zip(*gemm):
    assert len({n.input[0] for n in group})==1
for layer in range(4):
    oc=1024 if layer<3 else 640
    acc=gemm[0][9*layer:9*layer+9]
    assert all(n.input[2]==prev.output[0] for n,prev in zip(acc[1:],acc))
    names=['k'+str(j) for j in range(9)]
    weights=[weight(n.input[0],name,[oc,1024,1]) for name,n in zip(names,acc)]
    weights.extend([weight(acc[0].input[2],'b',[oc]),literal('shape',[oc,1024,3,3])])
    nodes=[h.make_node('Concat',names,['kernels'],axis=2),
           h.make_node('Reshape',['kernels','shape'],['w']),cast('w','W'),cast('b','B'),
           h.make_node('Transpose',['x'],['input'],perm=[0,3,1,2]),
           h.make_node('Conv',['input','W','B'],['out'],kernel_shape=[3,3],pads=[0,1,0,1])]
    if layer<3:
        nodes.extend([h.make_node('Relu',['out'],['act']),h.make_node('Transpose',['act'],['y'],perm=[0,2,3,1])])
        shape=[1,16,96,1024]
    else:
        nodes.append(h.make_node('DepthToSpace',['out'],['y'],blocksize=4,mode='CRD'))
        shape=[1,40,64,384]
    write(layer+1,nodes,[vi('x',[1,18,96,1024])],[vi('y',shape)],weights)
