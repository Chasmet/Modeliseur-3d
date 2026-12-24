import { Quaternion, Vector3 } from 'three';
import { inspect, LIMIT } from './codec.js';

const pad=n=>Math.ceil(n/4)*4;

// A signed permutation, rather than approximate sin/cos. Four turns can
// round-trip the original float coordinates without accumulating any error.
function axes(rx,ry,rz){
  if(![rx,ry,rz].every(Number.isSafeInteger))throw new Error('Choisis des quarts de tour entiers.');
  let x=1,y=2,z=3;
  const count=n=>(n%4+4)%4;
  for(let i=count(rx);i>0;i--)[y,z]=[-z,y];
  for(let i=count(rz);i>0;i--)[x,y]=[-y,x];
  for(let i=count(ry);i>0;i--)[x,z]=[z,-x];
  return [x,y,z];
}

// Work on a private copy *before* estimating joints. Rotate around the mesh
// origin, preserving scene translation. Bake a node's own rotation and scale
// so automatic fitting and the eventual renderer use the same local axes.
export function orient(m,rx=0,ry=0,rz=0){
  if(m.bones.length || m.animations.length)throw new Error('Seul un modèle sans squelette peut être réorienté.');
  const order=axes(rx,ry,rz);
  const d=JSON.parse(m.json), node=d.nodes[m.mesh];
  const rotation=new Quaternion().fromArray(node.rotation??[0,0,0,1]).normalize();
  const scale=new Vector3().fromArray(node.scale??[1,1,1]);
  const bake=rotation.x!==0||rotation.y!==0||rotation.z!==0||scale.x!==1||scale.y!==1||scale.z!==1;
  if(!bake&&order.every((x,k)=>x===k+1))return m;
  delete node.rotation;
  delete node.scale;

  // Separate changed attributes from interleaved UVs, colors and other
  // shared views. The source buffer is never used as a destination.
  const chunks=[],views=[],oldViews=d.bufferViews,kept=new Map();
  let length=0;
  function append(view,bytes){
    const id=views.push({...view,byteOffset:length,byteLength:bytes.length})-1;
    chunks.push(bytes);
    length+=pad(bytes.length);
    return id;
  }
  function keep(id){
    if(!kept.has(id)){
      const v=oldViews[id],offset=v.byteOffset??0;
      kept.set(id,append(v,m.bin.subarray(offset,offset+v.byteLength)));
    }
    return kept.get(id);
  }
  const changed=new Map(),roles=new Map();
  for(const {attributes} of d.meshes[0].primitives){
    for(const [key,id] of Object.entries(attributes)){
      const role=['POSITION','NORMAL','TANGENT'].includes(key)?key:'kept';
      if(roles.has(id)&&roles.get(id)!==role)throw new Error('Attributs de maillage partagés incompatibles.');
      roles.set(id,role);
      if(role!=='kept')changed.set(id,key);
    }
  }
  const v=new Vector3(),xyz=[0,0,0];
  const offset=order.map(i=>Math.abs(i)-1),sign=order.map(Math.sign);
  for(const [id,a] of d.accessors.entries()){
    if(!changed.has(id)){
      a.bufferView=keep(a.bufferView);
      continue;
    }
    const position=changed.get(id)==='POSITION', tangent=changed.get(id)==='TANGENT';
    const size=tangent?4:3, view=oldViews[a.bufferView], stride=(view.byteStride??size*4)/4;
    const start=m.bin.byteOffset+(view.byteOffset??0)+(a.byteOffset??0);
    const from=new Float32Array(m.bin.buffer,start,(a.count-1)*stride+size);
    const result=new Float32Array(a.count*size);
    const min=new Array(size).fill(Infinity),max=new Array(size).fill(-Infinity);
    for(let i=0,k=0,j=0;i<a.count;i++,k+=stride,j+=size){
      if(bake){
        v.fromArray(from,k);
        // Positive scales only (enforced by inspect). A normal transforms
        // by the inverse transpose. The tangent's handedness is unchanged.
        if(position||tangent)v.multiply(scale);else v.divide(scale);
        v.applyQuaternion(rotation);
        if(!position)v.normalize();
        v.toArray(xyz);
      }else{
        xyz[0]=from[k];xyz[1]=from[k+1];xyz[2]=from[k+2];
      }
      for(let c=0;c<size;c++){
        result[j+c]=c===3?from[k+3]:sign[c]*xyz[offset[c]];
        min[c]=Math.min(min[c],result[j+c]);
        max[c]=Math.max(max[c],result[j+c]);
      }
    }
    if(position||a.min)a.min=min;
    if(position||a.max)a.max=max;
    a.bufferView=append({buffer:0,target:34962},new Uint8Array(result.buffer));
    delete a.byteOffset;
  }
  for(const image of d.images??[])image.bufferView=keep(image.bufferView);
  d.bufferViews=views;
  d.buffers[0].byteLength=length;
  const json=new TextEncoder().encode(JSON.stringify(d)),meta=pad(json.length);
  const start=28+meta,size=start+length;
  if(size>LIMIT)throw new Error('La copie réorientée dépasse 96 Mio.');
  const out=new Uint8Array(size),header=new DataView(out.buffer);
  [0x46546c67,2,size,meta,0x4e4f534a].forEach((value,i)=>header.setUint32(i*4,value,true));
  out.set(json,20);out.fill(32,20+json.length,20+meta);
  header.setUint32(start-8,length,true);
  header.setUint32(start-4,0x004e4942,true);
  chunks.forEach((bytes,i)=>out.set(bytes,start+views[i].byteOffset));
  return inspect(out.buffer);
}
