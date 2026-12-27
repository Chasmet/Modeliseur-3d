"""Exercise the published ONNX pack with the Android seed and full profile.
This uses a deliberately original, procedural full-body test fixture. It does
not upload a user's photo, mutate the installed pack, or claim Android parity.
"""
import argparse, importlib.util, json, math, sys, time
from pathlib import Path
import numpy as np
import torch
from PIL import Image
from skimage.measure import marching_cubes
import trimesh

root=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location("sg_export",root/"tools/triposg-mobile/export.py")
sg=importlib.util.module_from_spec(spec)
spec.loader.exec_module(sg)

class JavaRandom:
    """java.util.Random LCG and cached Box-Muller (same seeds as Android)."""
    mask=(1<<48)-1
    def __init__(self,seed):
        self.state=(seed^0x5DEECE66D)&self.mask
        self.cached=None
    def bits(self,n):
        self.state=(self.state*0x5DEECE66D+11)&self.mask
        return self.state>>(48-n)
    def double(self):
        return ((self.bits(26)<<27)+self.bits(27))/(1<<53)
    def gaussian(self):
        if self.cached is not None:
            v,self.cached=self.cached,None
            return v
        while True:
            x,y=2*self.double()-1,2*self.double()-1
            r=x*x+y*y
            if 0<r<1:
                f=math.sqrt(-2*math.log(r)/r)
                self.cached=y*f
                return x*f

def pixels(path):
    im=Image.open(path).convert("RGBA")
    a=np.asarray(im)
    alpha=a[:,:,3]
    transparent=(alpha<24).sum()>=max(1,alpha.size//100) and (alpha>=224).sum()>=max(1,alpha.size//100)
    white=(a[:,:,:3]>=245).all(axis=2)
    edge=np.r_[white[0],white[-1],white[1:-1,0],white[1:-1,-1]]
    if transparent or edge.mean()>=.85:
        mask=alpha>=32 if transparent else ~white
        ys=np.where(mask.sum(axis=1)>=max(1,im.width//500))[0]
        xs=np.where(mask.sum(axis=0)>=max(1,im.height//500))[0]
        if len(xs)==0 or len(ys)==0:raise ValueError("Empty fixture")
        l,r,t,b=int(xs[0]),int(xs[-1]),int(ys[0]),int(ys[-1])
        pad=max(1,int(max(r-l+1,b-t+1)*.008+.5))
        im=im.crop((max(0,l-pad),max(0,t-pad),min(im.width,r+1+pad),min(im.height,b+1+pad)))
    w,h=im.size
    aspect=h/w
    s=round(max(w,h)*1.2)
    square=Image.new("RGB",(s,s),"white")
    square.paste(im,((s-w)//2,(s-h)//2),im)
    im=square.resize((256,256),Image.Resampling.BILINEAR).crop((16,16,240,240))
    p=np.asarray(im,dtype=np.float32)/255
    return ((p-np.array([.485,.456,.406],dtype=np.float32))/np.array([.229,.224,.225],dtype=np.float32)).transpose(2,0,1)[None],aspect

def branch(x,cond,t):
    h=sg.infer("dit_in.onnx",latent=x,timestep=np.array([t],dtype=np.float32))
    skips=[]
    for i in range(21):
        args=dict(hidden=h,condition=cond)
        if i>10:args["skip"]=skips.pop()
        h=sg.infer(f"dit_{i:02}.onnx",**args)
        if i<10:skips.append(h)
    return sg.infer("dit_out.onnx",hidden=h)

def run(image,tokens,steps,grid,seed,out):
    started=time.monotonic()
    p,aspect=pixels(image)
    cond=sg.infer("encoder.onnx",pixels=p)
    zero=np.zeros_like(cond)
    rng=JavaRandom(seed)
    x=np.fromiter((rng.gaussian() for _ in range(tokens*64)),dtype=np.float32,count=tokens*64).reshape(1,tokens,64)
    scheduler=sg.RectifiedFlowScheduler(num_train_timesteps=1000,shift=1,use_dynamic_shifting=False)
    scheduler.set_timesteps(steps,device="cpu")
    for step,t in enumerate(scheduler.timesteps):
        # Android sequential CFG retains the same float32 activations.
        u,v=branch(x,zero,t.item()),branch(x,cond,t.item())
        x=scheduler.step(torch.from_numpy(u+7*(v-u)),t,torch.from_numpy(x),return_dict=False)[0].numpy()
        if not np.isfinite(x).all():raise RuntimeError("Nonfinite latent")
        print(f"Android profile {tokens} tokens seed {seed}: {step+1}/{steps}, elapsed {time.monotonic()-started:.1f}s",flush=True)
    kv=sg.infer("vae_prepare.onnx",latent=x)
    axes=np.linspace(-1.005,1.005,grid,dtype=np.float32)
    points=np.stack(np.meshgrid(axes,axes,axes,indexing="ij"),axis=-1).reshape(-1,3)
    rt=sg.sess("vae_query.onnx")
    field=np.concatenate([rt.run(None,{"features":kv,"points":points[i:i+256][None]})[0].reshape(-1) for i in range(0,len(points),256)]).reshape(grid,grid,grid)
    del rt
    print(f"SDF {field.min():.6f}..{field.max():.6f}",flush=True)
    if not np.isfinite(field).all() or not field.min()<0<field.max():raise ValueError("No learned surface")
    verts,faces,*_=marching_cubes(field,level=0)
    # Match the mobile mesher's normalized scale. Coordinates are SG x,y,z.
    verts=verts/(grid-1)*1.74-.87
    mesh=trimesh.Trimesh(verts,faces,process=False)
    parts=mesh.split(only_watertight=False)
    if not parts:raise ValueError("No connected components")
    main=max(parts,key=lambda p:p.area)
    span=float(max(main.extents));ratio=float(main.area/max(mesh.area,1e-8));front=float(main.extents[1]/max(main.extents[0],1e-4))
    metrics=dict(tokens=tokens,steps=steps,grid=grid,seed=seed,vertices=len(verts),triangles=len(faces),components=len(parts),main_triangles=len(main.faces),main_area_fraction=ratio,main_span=span,front_aspect=front,input_aspect=aspect,seconds=round(time.monotonic()-started,1))
    print(json.dumps(metrics),flush=True)
    mesh.export(out/f"mannequin-seed-{seed}.glb")
    (out/f"metrics-seed-{seed}.json").write_text(json.dumps(metrics,indent=2))
    import subprocess,struct
    np.save(out/f"field-{seed}.npy",field)
    check=out/f"shape-{seed}.bin"
    with check.open('wb') as stream:
        stream.write(struct.pack('<II',len(verts),len(faces)))
        stream.write(verts.astype('<f4').tobytes())
        stream.write(faces.astype('<i4').tobytes())
    if subprocess.run(['java','-cp','build/sg-gate','com.chasmet.modeliseur3d.sf3d.FullBodyGate',str(image),str(check)]).returncode:
        raise ValueError("Rejected by Android geometry and silhouette controls")
    print("PASS complete-profile desktop CPU geometry",flush=True)

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("--tokens",type=int,default=2048)
    p.add_argument("--steps",type=int,default=50)
    p.add_argument("--grid",type=int,default=64)
    p.add_argument("--out",type=Path,default=Path("build/sg-validation"))
    args=p.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    image=root/"tools/triposg-validation/mannequin.png"
    last=None
    for seed in (42,43):
        try:
            run(image,args.tokens,args.steps,args.grid,seed,args.out);break
        except ValueError as ex:
            last=ex;print(f"Rejected seed {seed}: {ex}",flush=True)
    else:
        raise SystemExit(f"No valid mesh after two seeds: {last}")
