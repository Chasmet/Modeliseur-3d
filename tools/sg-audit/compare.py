"""Diagnostic only. Compare the same synthetic full-body fixture, RNG and schedule.
No user images or generated app releases. Save actual field grids for mesh checks."""
from validate import sg, JavaRandom, pixels, root, np, torch, time, trimesh, marching_cubes, Path
import sys, gc, os, json
from functools import lru_cache

mode=sys.argv[1]
out=Path('build/sg-audit')
out.mkdir(parents=True,exist_ok=True)
sg.TMP.mkdir(parents=True,exist_ok=True)
torch.set_num_threads(3)
n=2048
seed=42
cfg=7.0

@lru_cache(maxsize=24)
def session(name):
    opt=sg.ort.SessionOptions()
    opt.intra_op_num_threads=3
    opt.inter_op_num_threads=1
    opt.add_session_config_entry('session.intra_op.allow_spinning','0')
    opt.enable_cpu_mem_arena=False
    opt.enable_mem_pattern=False
    opt.graph_optimization_level=sg.ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
    return sg.ort.InferenceSession(str(sg.OUT/name),opt,providers=['CPUExecutionProvider'])

def infer(name, **args):
    return session(name).run(None,args)[0]

def to_weight_only(name):
    # Reconstruct a regular float MatMul from each constant per-channel INT8 weight.
    # This leaves the checkpoint's weight rounding but avoids variable activation clipping.
    from onnx import numpy_helper, helper
    model=sg.onnx.load(str(sg.OUT/name))
    g=model.graph
    init={p.name:numpy_helper.to_array(p) for p in g.initializer}
    producers={y:op for op in g.node for y in op.output}
    replacements={}
    for mm in g.node:
        if mm.op_type!='MatMulInteger':continue
        dq=producers[mm.input[0]]
        assert dq.op_type=='DynamicQuantizeLinear'
        w=init[mm.input[1]].astype(np.float32)
        z=init[mm.input[3]].astype(np.float32)
        cast=next(a for a in g.node if mm.output[0] in a.input and a.op_type=='Cast')
        mul=next(a for a in g.node if cast.output[0] in a.input and a.op_type=='Mul')
        scale=producers[next(y for y in mul.input if y!=cast.output[0])]
        assert scale.op_type=='Mul' and dq.output[1] in scale.input
        factor=init[next(y for y in scale.input if y!=dq.output[1])]
        weight=(w-z)*factor
        key=mm.input[1]+'_float'
        if key not in init:
            g.initializer.append(numpy_helper.from_array(weight,name=key));init[key]=weight
        replacements[mul.output[0]]=helper.make_node('MatMul',[dq.input[0],key],[mul.output[0]],name=mm.name+'_float')
    needed={s.name for s in g.output}; nodes=[]
    for op in reversed(g.node):
        if any(y in needed for y in op.output):
            op=replacements.get(op.output[0],op);nodes.append(op);needed.update(op.input)
    used=[a for a in g.initializer if a.name in needed]
    del g.node[:];g.node.extend(reversed(nodes))
    del g.initializer[:];g.initializer.extend(used)
    assert replacements and not any(op.op_type=='MatMulInteger' for op in g.node)
    sg.onnx.save(model,str(sg.OUT/name))
    print(name,len(replacements),'weight-only conversions',flush=True)

def branch(x,c,t):
    h=infer('dit_in.onnx',latent=x,timestep=np.array([t],dtype=np.float32))
    stack=[]
    for i in range(21):
        a=dict(hidden=h,condition=c)
        if i>10:a['skip']=stack.pop()
        h=infer(f'dit_{i:02}.onnx',**a)
        if i<10:stack.append(h)
    return infer('dit_out.onnx',hidden=h)

def field(kv,label):
    grid=64
    axes=np.linspace(-1.005,1.005,grid,dtype=np.float32)
    pts=np.stack(np.meshgrid(axes,axes,axes,indexing='ij'),axis=-1).reshape(-1,3)
    samples=[infer('vae_query.onnx',features=kv,points=pts[i:i+256][None]).ravel() for i in range(0,len(pts),256)]
    d=np.concatenate(samples).reshape(grid,grid,grid)
    np.save(out/(label+'-field.npy'),d)
    if not d.min()<0<d.max():
        print('NO SURFACE',label,float(d.min()),float(d.max()));return
    verts,faces,*_=marching_cubes(d,level=0)
    mesh=trimesh.Trimesh(verts/(grid-1)*1.74-.87,faces,process=False)
    parts=mesh.split(only_watertight=False)
    main=max(parts,key=lambda p:p.area)
    stats=dict(label=label,triangles=len(faces),components=len(parts),area_share=float(main.area/mesh.area),extent=main.extents.tolist(),aspect=float(main.extents[1]/main.extents[0]))
    print('MEASURE',json.dumps(stats),flush=True)
    (out/(label+'.json')).write_text(json.dumps(stats))
    mesh.export(out/(label+'.glb'))

def run():
    image=root/'tools/triposg-validation/mannequin.png'
    p,aspect=pixels(image)
    cond=sg.infer('encoder.onnx',pixels=p)
    zero=np.zeros_like(cond)
    rng=JavaRandom(seed)
    x=np.fromiter((rng.gaussian() for _ in range(n*64)),dtype=np.float32,count=n*64).reshape(1,n,64)
    sched=sg.RectifiedFlowScheduler(num_train_timesteps=1000,shift=1,use_dynamic_shifting=False)
    sched.set_timesteps(50,device='cpu')
    if mode=='weights':
        for i in range(21):to_weight_only(f'dit_{i:02}.onnx')
        gc.collect()
    if mode=='reference':
        model=sg.TripoSGDiTModel.from_pretrained(str(sg.get_component('transformer')),local_files_only=True,low_cpu_mem_usage=True).eval()
        conditions=torch.from_numpy(np.concatenate([zero,cond]))
    start=time.monotonic()
    for i,t in enumerate(sched.timesteps):
        if mode=='reference':
            with torch.inference_mode():
                pred=model(torch.from_numpy(np.concatenate([x,x])),t.expand(2),encoder_hidden_states=conditions,return_dict=False)[0]
                u,v=pred.chunk(2)
                u,v=u.numpy(),v.numpy()
        else:
            u=branch(x,zero,t.item());v=branch(x,cond,t.item())
        if i in (0,24,49):np.savez(out/f'step-{i}.npz',x=x,u=u,v=v)
        x=sched.step(torch.from_numpy(u+cfg*(v-u)),t,torch.from_numpy(x),return_dict=False)[0].numpy()
        if not np.isfinite(x).all():raise ValueError('Nonfinite latent')
        print(mode,i+1,'/ 50',round(time.monotonic()-start,1),flush=True)
    np.save(out/'latent.npy',x)
    if mode=='reference':del model
    session.cache_clear();gc.collect()
    if mode=='mobile':field(sg.infer('vae_prepare.onnx',latent=x),mode+'-int8')
    vae=sg.TripoSGVAEModel.from_pretrained(str(sg.get_component('vae')),local_files_only=True,low_cpu_mem_usage=True).eval()
    sg.export('vae_prepare_fp32.onnx',sg.VaePrep(vae),(torch.from_numpy(x),),['latent'],{'latent':{1:'tokens'},'result':{1:'tokens'}},False)
    kv=sg.infer('vae_prepare_fp32.onnx',latent=x)
    del vae;gc.collect()
    field(kv,mode+'-fp32')

if __name__=='__main__':run()
