"""Ephemeral CPU test of the pinned SF3D block. No image, graph or weight is uploaded."""
from pathlib import Path
import collections, gc, hashlib, os, re, subprocess, time, sys, resource, json
import numpy as np, onnxruntime as ort, onnx
path='shape_block0_fp16.onnx'
def ms():return time.monotonic_ns()/1e6
if len(sys.argv)==1:
    src=Path("app/src/main/java/com/chasmet/modeliseur3d/sf3d/Sf3dPack.java").read_text()
    url=re.search('MODELS="([^"]+)"',src)[1]+path
    sha=re.search(r'model\("shape_block0_fp16.onnx",\d+,"([0-9a-f]{64})"',src)[1]
    subprocess.run(['curl','-fsSL','--retry','4',url,'-o',path],check=True)
    with open(path,'rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==sha
    g=onnx.load(path).graph
    print('GRAPH',ort.__version__,os.cpu_count(),collections.Counter(n.op_type for n in g.node))
    print('INPUTS',[(n.name, str(n.type.tensor_type.shape)) for n in g.input])
    del g;gc.collect()
    for variant in ['current','arena','all','current2']:
        subprocess.run([sys.executable,__file__,variant],check=True)
    sys.exit(0)
variant=sys.argv[1]
options=ort.SessionOptions()
options.enable_profiling=variant=='current2'
options.intra_op_num_threads=min(4,os.cpu_count())
options.inter_op_num_threads=1
options.execution_mode=ort.ExecutionMode.ORT_SEQUENTIAL
options.enable_cpu_mem_arena=variant=='arena'
options.enable_mem_pattern=False
options.graph_optimization_level=ort.GraphOptimizationLevel.ORT_ENABLE_ALL if variant=='all' else ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
start=ms()
m=ort.InferenceSession(path,sess_options=options,providers=['CPUExecutionProvider'])
load=ms()-start
generator=np.random.default_rng(116388)
feed={}
for arg in m.get_inputs():
    shape=[d if isinstance(d,int) and d>0 else 1 for d in arg.shape]
    feed[arg.name]=generator.standard_normal(shape,dtype=np.float32).astype(np.float16 if arg.type=='tensor(float16)' else np.float32)
start=ms();out=m.run(None,feed);dur=ms()-start
assert all(np.isfinite(y).all() for y in out)
print('CPU',variant,round(load),'ms load',round(dur),'ms inference',resource.getrusage(resource.RUSAGE_SELF).ru_maxrss//1024,'MiB RSS',[hashlib.sha256(y).hexdigest()[:16] for y in out])
if options.enable_profiling:
    ops=collections.Counter()
    for item in json.load(open(m.end_profiling())):
        if item.get('cat')=='Node':ops[item['args'].get('op_name','other')]+=item['dur']/1000
    print('OPS',[(k,round(v)) for k,v in ops.most_common(12)])
