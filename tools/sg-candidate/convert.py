"""Precision candidate only. Store large DiT weights as FP16, compute in FP32.
The original encoder and query stay unchanged. No photo is transmitted by the app.
"""
from validate import sg, np, torch, Path, root
import sys, gc, shutil, json, os, hashlib
from onnx import numpy_helper, helper, TensorProto

def compact(name, sample):
    path=sg.OUT/name
    graph=sg.onnx.load(str(path))
    g=graph.graph
    casts=[]
    for init in g.initializer:
        if init.data_type!=TensorProto.FLOAT or len(init.dims)!=2 or np.prod(init.dims)<65536:continue
        real=init.name
        a=numpy_helper.to_array(init)
        short=a.astype(np.float16)
        if not np.isfinite(short).all():raise ValueError("Nonfinite compact weights")
        init.CopyFrom(numpy_helper.from_array(short,real+'_fp16'))
        casts.append(helper.make_node("Cast",[init.name],[real],to=TensorProto.FLOAT,name=real+'_expand'))
    if not casts:raise RuntimeError('No matrices compacted')
    nodes=list(g.node);del g.node[:];g.node.extend(casts+nodes)
    sg.onnx.save(graph,str(path));del g,graph,nodes;gc.collect()
    got=sg.infer(name,**sample[0])
    err=np.linalg.norm(got-sample[1])/max(1e-8,np.linalg.norm(sample[1]))
    print('COMPACT',name,len(casts),path.stat().st_size,float(err),flush=True)
    if not np.isfinite(err) or err>.005:raise RuntimeError('FP16 storage error')

def main():
    sg.TMP.mkdir(parents=True,exist_ok=True)
    old=sg.OUT
    dest=Path('build/sg-release-check')
    dest.mkdir(parents=True,exist_ok=True)
    sg.OUT=dest
    for name in ['encoder.onnx','dit_in.onnx','dit_out.onnx','vae_query.onnx']:
        for p in old.glob(name+'*'):shutil.copyfile(p,dest/p.name)
    shutil.rmtree(old)
    s=sg.get_component("transformer")
    dit=sg.TripoSGDiTModel.from_pretrained(str(s),local_files_only=True,low_cpu_mem_usage=True).eval()
    h=torch.randn(1,65,2048);c=torch.randn(1,257,1024)
    for i,block in enumerate(dit.blocks):
        names=['hidden','condition']+(['skip'] if i>10 else [])
        args=(h,c,torch.randn_like(h)) if i>10 else (h,c)
        axes={'hidden':{1:'hidden_tokens'},'result':{1:'hidden_tokens'}}
        if i>10:axes['skip']={1:'hidden_tokens'}
        m=sg.Block(block).eval()
        name=f'dit_{i:02}.onnx'
        with torch.inference_mode():ref=m(*args).numpy()
        sg.export(name,m,args,names,axes,False)
        compact(name,({key:value.numpy() for key,value in zip(names,args)},ref))
    del m,block,dit;gc.collect();shutil.rmtree(s)
    vae=sg.TripoSGVAEModel.from_pretrained(str(s:=sg.get_component("vae")),local_files_only=True,low_cpu_mem_usage=True).eval()
    sg.export("vae_prepare.onnx",sg.VaePrep(vae),(torch.randn(1,64,64),),["latent"],{"latent":{1:"tokens"},"result":{1:"tokens"}},False)
    del vae;gc.collect();shutil.rmtree(s)
    upstream=Path('/tmp/triposg')
    (dest/"LICENSE.txt").write_text((upstream/"LICENSE").read_text()+"\n\n"+(upstream/"NOTICE").read_text()+"\n\n"+(upstream/"APACHE-2.0.txt").read_text())
    files=[dict(name=p.name,bytes=p.stat().st_size,sha256=sg.digest(p)) for p in sorted(dest.iterdir()) if p.is_file()]
    assert len(list(dest.glob("*.onnx")))==26
    print("CANDIDATE BYTES",sum(f["bytes"] for f in files))
    (dest/"candidate.json").write_text(json.dumps(dict(format="sync-triposg-mobile-v3",model_revision=sg.MODEL_REV,code_revision=sg.CODE_REV,validation="unqualified",files=files),indent=2))
    # Export bounded test bundles for offline, private regression on the original input.
    import subprocess
    test=Path('build/sg-local-check')
    test.mkdir(exist_ok=True)
    subprocess.run(['bash','-eo','pipefail','-c','tar -cf - -C build/sg-release-check . | split -b 400M -d -a2 - build/sg-local-check/part-'],check=True)
    assert 0<len(list(test.glob('part-*')))<=12
    print('Candidate ready for offline tests',flush=True)

if __name__=='__main__':main()
