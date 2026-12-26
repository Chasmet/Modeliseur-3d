"""Export the real VAST-AI/TripoSG into independent Android ONNX graphs.
Only official MIT/Apache components; no RMBG-1.4 or FlashVDM.
First qualify every converted graph against PyTorch. Then run the complete
quantized CPU path on a synthetic test object before writing an installable manifest.
"""
import argparse, gc, hashlib, json, os, shutil, sys, time
from pathlib import Path
import numpy as np
import torch
from torch import nn
import onnx
import onnxruntime as ort
from onnxruntime.quantization import quantize_dynamic, QuantType
from huggingface_hub import snapshot_download
from transformers import Dinov2Model
from triposg.schedulers.scheduling_rectified_flow import RectifiedFlowScheduler
from triposg.models.transformers.triposg_transformer import TripoSGDiTModel
from triposg.models.autoencoders.autoencoder_kl_triposg import TripoSGVAEModel
from PIL import Image, ImageDraw
from skimage.measure import marching_cubes

MODEL_REV = "2c1c516d22d58db486a058d98d31bb6177344e06"
CODE_REV = "a2fce33522cebc080247ad35ab811aeeedc19581"
SOURCE = Path("build/sg-source")
OUT = Path("build/sg-mobile")
TMP = Path("build/sg-onnx-temp")
torch.set_num_threads(2)
torch.manual_seed(42)


def get_component(name):
    snapshot_download("VAST-AI/TripoSG", revision=MODEL_REV,
                      allow_patterns=[name + "/*"], local_dir=SOURCE)
    return SOURCE / name


def sess(name):
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    opts.enable_cpu_mem_arena = False
    opts.enable_mem_pattern = False
    opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
    return ort.InferenceSession(str(OUT / name), opts, providers=["CPUExecutionProvider"])


def export(name, module, args, names, axes, quant=True):
    """Preserve FP32 exactly where quantization fails the numerical quality gate."""
    module.eval()
    out = OUT / name
    raw = TMP / name
    with torch.inference_mode():
        direct = module(*args).detach().cpu().numpy()
        torch.onnx.export(module, args, str(raw), input_names=names, output_names=["result"],
                          dynamic_axes=axes or None, opset_version=17, do_constant_folding=True)
    feeds = {n: a.detach().cpu().numpy() for n,a in zip(names,args)}

    def compare():
        rt=sess(name)
        actual=rt.run(None,feeds)[0]
        if actual.shape!=direct.shape or not np.isfinite(actual).all() or not np.isfinite(direct).all():
            raise RuntimeError(f"Incompatible graph {name}")
        norm=np.linalg.norm(direct.ravel())*np.linalg.norm(actual.ravel())
        cosine=float(np.sum(direct*actual)/max(float(norm),1e-10))
        err=float(np.linalg.norm(direct-actual)/max(float(np.linalg.norm(direct)),1e-6))
        del rt,actual
        gc.collect()
        return cosine,err

    def full_precision():
        # The FP32 image encoder is ~1.2GB, still below the per-file release limit.
        # Keep it exact: both INT4 and INT8 lost too much DINO feature information.
        for p in OUT.glob(name+"*"):p.unlink()
        shutil.copyfile(raw,out)
        for p in TMP.glob(name+".data"):shutil.copyfile(p,OUT/p.name)

    mode="fp32"
    if quant:
        quantize_dynamic(str(raw),str(out),per_channel=True,weight_type=QuantType.QInt8,
                         op_types_to_quantize=["MatMul"],use_external_data_format=True)
        graph=onnx.load(str(out),load_external_data=False)
        has_int8=any(n.op_type in ("MatMulInteger","DynamicQuantizeLinear") for n in graph.graph.node)
        del graph
        cosine,err=compare()
        if has_int8 and cosine>=.99 and err<=.12:
            mode="int8"
        else:
            print(f"INT8 rejected {name}: cosine={cosine:.5f} error={err:.5f}; retaining FP32",flush=True)
            full_precision()
            cosine,err=compare()
    else:
        full_precision()
        cosine,err=compare()
    # Do not lower the numerical gate for the unquantized reference.
    if mode=="fp32" and (cosine<.999 or err>.02):
        raise RuntimeError(f"FP32 export parity gate {name}: cosine={cosine:.5f}, error={err:.5f}")
    print(f"PASS {name} mode={mode} cosine={cosine:.5f} relative_error={err:.5f}",flush=True)
    for p in TMP.glob(name+"*"):p.unlink()
    del direct
    gc.collect()

class Encoder(nn.Module):
    def __init__(self, m): super().__init__(); self.m = m
    def forward(self, pixels): return self.m(pixels, return_dict=False)[0]


class Start(nn.Module):
    def __init__(self, m):
        super().__init__(); self.time_embed = m.time_embed; self.time_proj = m.time_proj; self.proj = m.proj_in
    def forward(self, latent, timestep):
        time = self.time_proj(self.time_embed(timestep).to(latent.dtype)).unsqueeze(1)
        return torch.cat((time, self.proj(latent)), dim=1)


class Block(nn.Module):
    def __init__(self, m): super().__init__(); self.m = m
    def forward(self, hidden, condition, skip=None):
        return self.m(hidden, encoder_hidden_states=condition, skip=skip)


class End(nn.Module):
    def __init__(self, m): super().__init__(); self.norm = m.norm_out; self.proj = m.proj_out
    def forward(self, hidden): return self.proj(self.norm(hidden)[:, 1:])


class VaePrep(nn.Module):
    def __init__(self, m):
        super().__init__(); self.post = m.post_quant; self.blocks = nn.ModuleList(list(m.decoder.blocks[:-1]))
    def forward(self, latent):
        x = self.post(latent)
        for block in self.blocks: x = block(x)
        return x


class VaeQuery(nn.Module):
    def __init__(self, m):
        super().__init__(); self.embed = m.embedder; self.proj = m.decoder.proj_query
        self.block = m.decoder.blocks[-1]; self.norm = m.decoder.norm_out; self.out = m.decoder.proj_out
    def forward(self, features, points):
        q = self.proj(self.embed(points))
        return -self.out(self.norm(self.block(q, encoder_hidden_states=features)))


def convert(upstream):
    OUT.mkdir(parents=True, exist_ok=True); TMP.mkdir(parents=True, exist_ok=True)
    # DINOv2 large, exactly the encoder distributed with the SG checkpoint.
    p = get_component("image_encoder_dinov2")
    encoder = Dinov2Model.from_pretrained(str(p), local_files_only=True, attn_implementation="eager").eval()
    export("encoder.onnx", Encoder(encoder), (torch.from_numpy(reference_pixels(upstream).copy()),), ["pixels"], {}, False)
    del encoder; gc.collect(); shutil.rmtree(p)

    p = get_component("transformer")
    dit = TripoSGDiTModel.from_pretrained(str(p), local_files_only=True, low_cpu_mem_usage=True).eval()
    if dit.config.num_layers != 21 or dit.config.in_channels != 64 or dit.config.width != 2048:
        raise RuntimeError("Unexpected TripoSG architecture")
    latent = torch.randn(1,64,64); hidden = torch.randn(1,65,2048); condition = torch.randn(1,257,1024)
    export("dit_in.onnx", Start(dit), (latent, torch.tensor([500.])), ["latent","timestep"],
           {"latent":{1:"tokens"}, "result":{1:"hidden_tokens"}}, False)
    for i, block in enumerate(dit.blocks):
        names = ["hidden","condition"] + (["skip"] if i>10 else [])
        args = (hidden,condition,hidden.clone()) if i>10 else (hidden,condition)
        axes = {"hidden":{1:"hidden_tokens"},"result":{1:"hidden_tokens"}}
        if i>10: axes["skip"]={1:"hidden_tokens"}
        export(f"dit_{i:02}.onnx", Block(block), args, names, axes)
    export("dit_out.onnx", End(dit), (hidden,), ["hidden"],
           {"hidden":{1:"hidden_tokens"},"result":{1:"tokens"}}, False)
    del dit; gc.collect(); shutil.rmtree(p)

    p = get_component("vae")
    vae = TripoSGVAEModel.from_pretrained(str(p), local_files_only=True, low_cpu_mem_usage=True).eval()
    export("vae_prepare.onnx", VaePrep(vae), (latent,), ["latent"],
           {"latent":{1:"tokens"},"result":{1:"tokens"}})
    export("vae_query.onnx", VaeQuery(vae), (torch.randn(1,64,1024),torch.randn(1,32,3)),
           ["features","points"], {"features":{1:"tokens"},"points":{1:"queries"},"result":{1:"queries"}}, False)
    del vae; gc.collect(); shutil.rmtree(p)


def infer(name, **feeds):
    rt = sess(name); out = rt.run(None,feeds)[0]; del rt
    if not np.isfinite(out).all(): raise RuntimeError(f"Nonfinite {name}")
    return out


def reference_pixels(upstream):
    path=upstream/"assets/example_data/hjswed.png"
    if not path.is_file():
        raise RuntimeError("The official example image is missing")
    img=Image.open(path).convert("RGBA")
    if img.getchannel("A").getextrema()[0] < 255:
        bbox=img.getchannel("A").getbbox()
    else:
        # The official example has a plain background. Crop only non-white pixels.
        a=np.asarray(img.convert("RGB"))
        mask=(a.min(axis=2)<245).astype(np.uint8)*255
        bbox=Image.fromarray(mask).getbbox()
    if not bbox:raise RuntimeError("Empty example image")
    cut=img.crop(bbox);w,h=cut.size
    side=max(w,h)+2*int(max(w,h)*.1)
    canvas=Image.new("RGB",(side,side),"white")
    canvas.paste(cut,((side-w)//2,(side-h)//2),cut)
    canvas=canvas.resize((256,256),Image.Resampling.BICUBIC).crop((16,16,240,240))
    p=np.asarray(canvas,dtype=np.float32)/255
    return ((p-np.array([.485,.456,.406],dtype=np.float32))/np.array([.229,.224,.225],dtype=np.float32)).transpose(2,0,1)[None]


def qualify_profile(cond,tokens,count,side):
    zero=np.zeros_like(cond)
    x=torch.randn((1,tokens,64),generator=torch.Generator(device="cpu").manual_seed(42),dtype=torch.float32).numpy()
    scheduler=RectifiedFlowScheduler(num_train_timesteps=1000, shift=1, use_dynamic_shifting=False)
    scheduler.set_timesteps(count, device="cpu")
    # Compare against the exact Java schedule, including the final zero.
    expected=torch.tensor([1.-i/count for i in range(count+1)],dtype=torch.float32)
    torch.testing.assert_close(scheduler.sigmas,expected,rtol=0,atol=1e-7)
    print("Using official RectifiedFlowScheduler (positive reverse update)",flush=True)
    started=time.monotonic()
    for step in range(count):
        h0=infer("dit_in.onnx",latent=x,timestep=scheduler.timesteps[step:step+1].numpy());h1=h0
        s0=[];s1=[]
        for i in range(21):
            rt=sess(f"dit_{i:02}.onnx")
            a=dict(hidden=h0,condition=zero);b=dict(hidden=h1,condition=cond)
            if i>10:a["skip"]=s0.pop();b["skip"]=s1.pop()
            h0=rt.run(None,a)[0];h1=rt.run(None,b)[0];del rt,a,b
            if i<10:s0.append(h0);s1.append(h1)
        rt=sess("dit_out.onnx");u=rt.run(None,{"hidden":h0})[0];v=rt.run(None,{"hidden":h1})[0];del rt
        guided=u+7*(v-u)
        previous=x
        x=scheduler.step(torch.from_numpy(guided),scheduler.timesteps[step],torch.from_numpy(previous),return_dict=False)[0].numpy()
        # Android independently implements the official positive-direction update.
        expected_x=previous+(expected[step].item()-expected[step+1].item())*guided
        np.testing.assert_allclose(x,expected_x,rtol=1e-6,atol=2e-6)
        if not np.isfinite(x).all():raise RuntimeError("Invalid diffusion latent")
        print(f"SG qualification {tokens} tokens step {step+1}/{count} latent range {x.min():.4f} to {x.max():.4f}",flush=True)
    kv=infer("vae_prepare.onnx",latent=x)
    axes=np.linspace(-1.005,1.005,side,dtype=np.float32)
    points=np.stack(np.meshgrid(axes,axes,axes,indexing="ij"),axis=-1).reshape(-1,3)
    rt=sess("vae_query.onnx")
    field=np.concatenate([rt.run(None,{"features":kv,"points":points[i:i+256][None]})[0].reshape(-1) for i in range(0,len(points),256)]).reshape(side,side,side);del rt
    print(f"SG {tokens} tokens: SDF range {field.min():.6f} to {field.max():.6f}, elapsed {time.monotonic()-started:.1f}s",flush=True)
    if not np.isfinite(field).all() or not field.min()<0<field.max():
        return None
    vertices,faces,*_=marching_cubes(field,level=0)
    if len(vertices)<100 or len(faces)<100:return None
    print(f"PASS end-to-end CPU: {len(vertices)} vertices, {len(faces)} faces",flush=True)
    return {"tokens":tokens,"steps":count,"grid":side,"vertices":len(vertices),"faces":len(faces),"seconds":round(time.monotonic()-started,1)}


def qualify(upstream):
    """Use the official RGBA sample, not the failed synthetic 2D circle.
    First verify the actual mobile preview; if necessary test the balanced and
    original full model settings. Never publish a pack without a real mesh."""
    cond=infer("encoder.onnx",pixels=reference_pixels(upstream))
    if cond.shape!=(1,257,1024): raise RuntimeError("Unexpected DINO shape")
    for tokens,count,side in [(512,12,32),(1024,24,32),(2048,50,48)]:
        result=qualify_profile(cond,tokens,count,side)
        if result is not None:
            return dict(result,quantization="mixed-int8-fp32-parity-gated",source="official_example_hjswed",reference_image="hjswed.png")
        print(f"No valid surface for {tokens} tokens, testing higher fidelity",flush=True)
    raise RuntimeError("No valid learned SDF surface at any supported profile")

def digest(path):
    h=hashlib.sha256()
    with path.open("rb") as stream:
        while chunk:=stream.read(1024*1024):h.update(chunk)
    return h.hexdigest()


def manifest(result, upstream):
    license=OUT/"LICENSE.txt"
    license.write_text((upstream/"LICENSE").read_text()+"\n\n"+(upstream/"NOTICE").read_text()+"\n\n"+(upstream/"APACHE-2.0.txt").read_text(),encoding="utf-8")
    files=[]
    for p in sorted(OUT.iterdir()):
        if p.is_file() and p.name!="manifest.json":
            if p.stat().st_size>1950*1024*1024:raise RuntimeError(f"Asset exceeds release limit: {p.name}")
            files.append(dict(name=p.name,bytes=p.stat().st_size,sha256=digest(p)))
    (OUT/"manifest.json").write_text(json.dumps(dict(format="sync-triposg-mobile-v2",model_revision=MODEL_REV,
          code_revision=CODE_REV,validation="end_to_end_cpu",qualification=result,files=files),indent=2))


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--upstream",type=Path,required=True)
    group=parser.add_mutually_exclusive_group()
    group.add_argument("--qualify-only",action="store_true")
    group.add_argument("--convert-only",action="store_true")
    args=parser.parse_args()
    if not args.qualify_only:convert(args.upstream)
    if not args.convert_only:manifest(qualify(args.upstream),args.upstream)
