import onnx
for name in ['encoder','decoder']:
 m=onnx.load(name+'.onnx',load_external_data=False)
 for n in m.graph.node:
  for a in n.attribute:
   if a.name=='perm':a.ints[:]=[v%len(a.ints) for v in a.ints]
 onnx.save(m,name+'.onnx')
