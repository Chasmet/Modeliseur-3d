"""Generate a small, FP32 CPU decoder from the pinned SF3D head graph. Java performs equivalent bilinear grid sampling."""
import hashlib,sys,onnx,base64,numpy as np
from pathlib import Path
from onnx import helper as h, numpy_helper as nh,TensorProto as T
p=Path(sys.argv[1]);data=p.read_bytes()
assert hashlib.sha256(data).hexdigest()=="7360f0f526517da6ca1c3cd4dc0aab4f39ba7c07155232194586a8f7b28413e8"
src=onnx.load_from_string(data)
nodes=list(src.graph.node[34:])
need={"density","color","offset"}
used=[]
for node in reversed(nodes):
 if any(x in need for x in node.output):
  used.append(node)
  need.update(node.input)
used.reverse()
weights=[]
for t in src.graph.initializer:
 if t.name not in need:continue
 # Float32 is the standard CPU kernel precision. Original weights are unchanged values.
 weights.append(nh.from_array(nh.to_array(t).astype(np.float32),t.name) if t.data_type==T.FLOAT16 else t)
for n in used:
 for i,name in enumerate(n.input):
  if name=="/Gather_9_output_0":n.input[i]="samples"
model=h.make_model(h.make_graph(used,"sf3d_sampled_heads",[h.make_tensor_value_info("samples",T.FLOAT,["n",120])],[q for q in src.graph.output if q.name in ("density","offset","color")],weights),ir_version=8,opset_imports=[h.make_opsetid("",17)])
onnx.checker.check_model(model,full_check=True)
# Only references to the original 127912-byte file, never bundle copyrighted weights.
for t in model.graph.initializer:
 original=next(x for x in src.graph.initializer if x.name==t.name)
 if original.data_type!=T.FLOAT16:continue
 t.data_type=T.FLOAT16
 start=data.index(original.raw_data)
 assert data.find(original.raw_data,start+1)==-1 or len(original.raw_data)<=4
 t.ClearField("raw_data");t.data_location=T.EXTERNAL
 source_name=t.name
 t.name=source_name+"_half"
 for k,v in (("location","decoder_fp16.onnx"),("offset",str(start)),("length",str(len(original.raw_data)))):
  t.external_data.add(key=k,value=v)
 used.insert(0,h.make_node("Cast",[t.name],[source_name],to=T.FLOAT))
# Rebuild with external data references. Android reads original immutable checked weights.
model.graph.ClearField("node");model.graph.node.extend(used)
print("descriptor",len(model.SerializeToString()))
Path(sys.argv[2]).write_text(base64.b64encode(model.SerializeToString()).decode()+"\n")
