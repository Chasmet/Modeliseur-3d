import torch,sys,onnx,os,struct,json,zipfile
from torch import nn
import torch.nn.functional as F
S=12
def save(model,args,name,offsets,filename,inputs):
    model.eval()
    with torch.no_grad():
        torch.onnx.export(model,args,name+'.onnx',opset_version=17,export_params=False,do_constant_folding=False,input_names=inputs,output_names=['result'],dynamo=False)
    m=onnx.load(name+'.onnx')
    for inp in list(m.graph.input)[len(inputs):]:
        offset,nbytes=offsets[inp.name]
        t=m.graph.initializer.add()
        t.name=inp.name
        t.dims.extend(d.dim_value for d in inp.type.tensor_type.shape.dim)
        t.data_type=onnx.TensorProto.FLOAT
        t.data_location=onnx.TensorProto.EXTERNAL
        for key,value in [('location',filename),('offset',offset),('length',nbytes)]:
            v=t.external_data.add();v.key=key;v.value=str(value)
        m.graph.input.remove(inp)
    onnx.save(m,name+'.onnx')
    print(name,len(m.graph.initializer),os.path.getsize(name+'.onnx'))
if sys.argv[1]=='vae':
    from diffusers import AutoencoderKLLTXVideo
    model=AutoencoderKLLTXVideo.from_pretrained('vae').eval()
    filename='vae/diffusion_pytorch_model.safetensors'
    with open(filename,'rb') as f:
        n=int.from_bytes(f.read(8),'little');h=json.loads(f.read(n))
    if not os.path.exists('ltx.bin'):os.symlink(filename,'ltx.bin')
    for key,args in [('encoder',(torch.zeros(1,3,1,S*32,S*32),)),('decoder',(torch.zeros(1,128,3,S,S),))]:
        offsets={}
        for k,v in h.items():
            if k.startswith(key+'.'):
                a,b=v['data_offsets'];assert v['dtype']=='F32'
                offsets[k[len(key)+1:]]=(a+8+n,b-a)
        save(getattr(model,key),args,key,offsets,'ltx.bin',['image' if key=='encoder' else 'latent'])
    quit()
from load import s
import zlib,math
from deployment.coreml.attention import RotaryEmbedding3D
if not os.path.exists('motion.bin'):os.symlink('weights.pth','motion.bin')
z=zipfile.ZipFile('weights.pth')
offsets={}
records={(i.CRC,i.file_size):i for i in z.infolist()}
class Motion(nn.Module):
 def __init__(self):
    super().__init__()
    self.rope=RotaryEmbedding3D(72,(3,S,S),(1,1.4375,2.5))
    with open('weights.pth','rb') as f:
     for k,v in s.items():
        if k.startswith(('pos_embed','attention_y','y_embedder')):continue
        name=k.replace('.','_')
        self.register_parameter(name,nn.Parameter(v,requires_grad=False))
        i=records[(zlib.crc32(v.numpy()),v.nbytes)]
        f.seek(i.header_offset+26)
        a,b=struct.unpack('<HH',f.read(4));assert not i.compress_type
        offsets[name]=(i.header_offset+30+a+b,i.file_size)
 def forward(self,latent,time,flow):
    def w(name):return getattr(self,name.replace('.','_'),None)
    def linear(x,k):return F.linear(x,w(k+'.weight'),w(k+'.bias'))
    def embed(x,k):
        a=x.reshape(-1,1)*torch.exp(-math.log(10000)*torch.arange(128)/128)
        t=linear(F.silu(linear(torch.cat((a.cos(),a.sin()),1),k+'_embedder.mlp.0')),k+'_embedder.mlp.2')
        return t,linear(F.silu(t),k+'_block.1')
    def mod(x,a,b):return F.layer_norm(x,(1152,),eps=1e-6)*(1+b)+a
    t,tm=embed(torch.cat([time*0,time,time]),'t')
    m=(tm+embed(flow,'flow')[1]).reshape(3,1,6,1152)
    x=F.conv2d(latent[0].transpose(0,1),w('x_embedder.proj.weight'),w('x_embedder.proj.bias')).flatten(2).transpose(1,2)
    for i in range(16):
        k='blocks.%d.'%i
        a,b,c,d,e,g=(m+w(k+'scale_shift_table')).unbind(2)
        q,r,v=linear(mod(x,a,b),k+'attn.qkv').chunk(3,-1)
        def heads(u):return u.reshape(1,3*S*S,16,72).transpose(1,2)
        def norm(u,n):return u*torch.rsqrt((u*u).mean(-1,keepdim=True)+1e-5)*w(k+'attn.'+n+'_norm.weight')
        v=heads(v)
        if i%8!=7:
            q,r=[F.relu(self.rope(heads(norm(u,n)))) for u,n in [(q,'q'),(r,'k')]]
            h=(q@(r.transpose(-1,-2)@v))/((q@r.sum(-2,keepdim=True).transpose(-1,-2))+1e-8)
        else:
            q,r=self.rope(heads(q)),self.rope(heads(r))
            h=((q@r.transpose(-1,-2))/math.sqrt(72)).softmax(-1)@v
        x=x+c*linear(h.transpose(1,2).reshape(3,S*S,1152),k+'attn.proj')
        def conv(u,n,groups=1,pad=0):
            p=k+'mlp.'+n+'_conv.conv'
            return F.conv2d(u,w(p+'.weight'),w(p+'.bias'),padding=pad,groups=groups)
        u=mod(x,d,e).transpose(1,2).reshape(3,1152,S,S)
        u,v=conv(F.silu(conv(u,'inverted')),'depth',5760,1).chunk(2,1)
        x=x+g*conv(u*F.silu(v),'point').flatten(2).transpose(1,2)
    a,b=(w('final_layer.scale_shift_table')+t[:,None,:]).chunk(2,1)
    return linear(mod(x,a,b),'final_layer.linear').transpose(1,2).reshape(3,128,S,S).transpose(0,1)[None]
save(Motion(),(torch.zeros(1,128,3,S,S),torch.ones(1),torch.ones(1)),'motion',offsets,'motion.bin',['latent','time','flow'])
