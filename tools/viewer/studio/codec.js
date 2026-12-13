// Local, indexed GLB 2.0 subset. Never hand a file with external dependencies,
// unbounded image dimensions or an unchecked scene graph to the WebGL loader.
import { Matrix4, Quaternion, Vector3 } from 'three';
import { validProfile } from './body-ids.js';

const LIMIT = 64 * 1024 * 1024, META = 2 * 1024 * 1024;
const INVALID = 'Structure GLB invalide ou non prise en charge.';
const RIG = 'Squelette ou influences incompatibles.';
const ANIM = 'Animation vide, incomplète ou incompatible.';
const TEX = 'Texture intégrée invalide ou trop grande.';
const EXT = 'Utilise un GLB autonome, sans fichier externe ni compression 3D.';
const MESH = 'Choisis un personnage avec un seul maillage triangulé et indexé.';
const SIZE = 'Limite de 64 Mio par GLB. Réduis le maillage ou les textures.';
const FLOAT = 5126, USHORT = 5123, UINT = 5125, BYTE = 5121;
const identity = [0,0,0,1], zero = [0,0,0], one = [1,1,1];
const types = new Map([[BYTE,Uint8Array],[USHORT,Uint16Array],[UINT,Uint32Array],[FLOAT,Float32Array]]);
const widths = new Map([['VEC2',2],['VEC3',3],['VEC4',4],['SCALAR',1],['MAT4',16]]);
const validIndex = (i,n) => Number.isInteger(i) && i>=0 && i<n;
const record = x => x && typeof x==='object' && !Array.isArray(x);
const vector = (a,size) => Array.isArray(a) && a.length===size && a.every(x=>Number.isFinite(x) && Math.abs(x)<1e6);
const quaternion = a => vector(a,4) && Math.abs(Math.hypot(...a)-1)<.002;
const list = (a,n=1,max=n) => Array.isArray(a) && a.length>=n && a.length<=max;
const align = n=>Math.ceil(n/4)*4;
const named = n=>typeof n==='string' && n.trim() && n.length<=192 && !/[\x00-\x1f]/.test(n);
class StudioError extends Error {}
function check(ok,msg=INVALID) { if(!ok) throw new StudioError(msg); }

function inspectJSON(doc){
  // Extension allowlist is deliberately small. A custom codec might try to
  // fetch additional resources, or bypass the ordinary buffer range checks.
  for(const key of ['extensionsRequired','extensionsUsed']) if(doc[key]!==undefined)
    check(list(doc[key],0,1) && doc[key].every(x=>x==='KHR_materials_unlit'), EXT);
  let entries=0;
  function walk(x,depth) {
    check(depth<40 && ++entries<180000);
    if(typeof x==='number')check(Number.isFinite(x));
    if(!x || typeof x!=='object')return;
    for(const k of Object.keys(x)){
      check(!['__proto__','constructor','prototype'].includes(k));
      check(k!=='uri', EXT);
      if(k==='extensions')check(record(x[k]) && Object.keys(x[k]).every(e=>e==='KHR_materials_unlit'), EXT);
      if(k==='name')check(typeof x[k]==='string' && x[k].length<512);
      walk(x[k],depth+1);
    }
  }
  walk(doc,0);
}

function imageSize(bytes,mime) {
  check(bytes.length>=24,TEX);
  const v=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
  if(mime==='image/png'){
    check(v.getUint32(0)===0x89504e47 && v.getUint32(4)===0xd0a1a0a &&
      v.getUint32(8)===13 && v.getUint32(12)===0x49484452 && bytes.length>=57 && bytes[24]<=8,TEX);
    // Check chunk boundaries and CRC before decoding. No multi-frame images.
    const crc=new Uint32Array(256);
    for(let i=0;i<256;i++){
      let c=i;
      for(let j=0;j<8;j++) c=(c>>>1)^((c&1)?0xedb88320:0);
      crc[i]=c;
    }
    let data=false;
    for(let p=8,n=0;p+12<=bytes.length && n++<32768;){
      const size=v.getUint32(p), type=v.getUint32(p+4), end=p+8+size;
      check(end+4<=bytes.length && type!==0x6163544c && (p===8||type!==0x49484452), TEX);
      let c=-1;
      for(let k=p+4;k<end;k++) c=crc[(c^bytes[k])&255]^(c>>>8);
      check((~c>>>0)===v.getUint32(end),TEX);
      if(type===0x49444154 && size)data=true;
      if(type===0x49454e44){
        check(data&&size===0&&end+4===bytes.length,TEX);
        return [v.getUint32(16),v.getUint32(20)];
      }
      p=end+4;
    }
  } else if(mime==='image/jpeg' && v.getUint16(0)===0xffd8) {
    for(let p=2,n=0;p+8<bytes.length && n++<8192;){
      check(bytes[p++]===255,TEX);
      while(bytes[p]===255)p++;
      const marker=bytes[p++],size=v.getUint16(p);
      check(size>=2 && p+size<=bytes.length && marker!==0xda,TEX);
      if([0xc0,0xc1,0xc2].includes(marker)){
        check(size>=8 && bytes[p+2]===8,TEX);
        return [v.getUint16(p+5),v.getUint16(p+3)];
      }
      p+=size;
    }
  }
  throw new StudioError(TEX);
}

const central = new Map(Object.entries({
  root:'Root',hips:'Hips',pelvis:'Hips',spine:'Spine',spine01:'Spine',chest:'Chest',
  spine1:'Chest',spine02:'Chest',upperchest:'UpperChest',spine2:'UpperChest',neck:'Neck',head:'Head'
}));
const limb = new Map(Object.entries({
  upperarm:'UpperArm',arm:'UpperArm',forearm:'ForeArm',lowerarm:'ForeArm',hand:'Hand',wrist:'Hand',
  upperleg:'UpperLeg',upleg:'UpperLeg',thigh:'UpperLeg',leg:'LowerLeg',lowerleg:'LowerLeg',
  calf:'LowerLeg',shin:'LowerLeg',foot:'Foot',ankle:'Foot',toe:'Toe',toebase:'Toe',toes:'Toe'
}));
function canonical(name) {
  const clean=name.split(/[:|]/).pop().toLowerCase().replace(/[^a-z0-9]/g,'').replace(/^(mixamorig\d*|bip\d+|def|jbip)/,'');
  if(central.has(clean))return central.get(clean);
  for(const side of ['left','right','l','r']){
    const sideTag='_'+side[0].toUpperCase();
    if(clean.endsWith(side)&&limb.has(clean.slice(0,-side.length)))return limb.get(clean.slice(0,-side.length))+sideTag;
    if(clean.startsWith(side)&&limb.has(clean.slice(side.length)))return limb.get(clean.slice(side.length))+sideTag;
  }
  return name;
}

function alignment(nodes,parents,skin,bones,mesh) {
  const msg='Place le haut du modèle vers +Y et sa tête vers +Z. Applique les rotations avant export.';
  function checkFrame(id){
    for(let i=parents.get(id);i!==-1;i=parents.get(i)){
      const {scale=one,rotation=identity}=nodes[i];
      check(Math.abs(rotation[3])>.9999 && Math.max(...scale)-Math.min(...scale)<1e-5,msg);
    }
  }
  checkFrame(mesh);
  if(!skin)return;
  const roots=bones.filter(b=>b.parent===-1);
  check(roots.length===1,'Le studio attend une seule hiérarchie d’articulations.');
  checkFrame(skin.joints[bones.indexOf(roots[0])]);
  // The synthesis code handles rotations within the joint hierarchy; only
  // check its anatomical frame, not the local orientation of each bone.
  const transforms=new Map(),positions=new Map();
  function world(i){
    if(transforms.has(i))return transforms.get(i);
    const bone=bones[i];
    const mat=new Matrix4().compose(new Vector3().fromArray(bone.translation),
      new Quaternion().fromArray(bone.rotation),new Vector3(1,1,1));
    if(bone.parent!==-1)mat.premultiply(world(bone.parent));
    transforms.set(i,mat);
    return mat;
  }
  bones.forEach(({name},i)=>{
    if(['Hips','Spine','Chest','Head','UpperArm_L','UpperArm_R','UpperLeg_L','UpperLeg_R','Foot_L','Foot_R'].includes(name)){
      check(!positions.has(name),'Plusieurs articulations portent le même nom. Vérifie le squelette.');
      positions.set(name,new Vector3().setFromMatrixPosition(world(i)));
    }
  });
  const axis=(a,b,key)=>{
    if(positions.has(a)&&positions.has(b)){
      const delta=positions.get(a).clone().sub(positions.get(b));
      check(delta[key]>delta.length()*.7,msg);
    }
  };
  // A horizontal spine and a head in front of the hips are normal on a
  // quadruped. Keep frame and hierarchy checks for all skin types.
  if(!positions.has('UpperArm_L')||!positions.has('UpperLeg_L'))return;
  axis('Head','Hips','y');
  for(const s of ['_R','_L'])axis('Hips','Foot'+s,'y');
  for(const limb of ['UpperArm','UpperLeg'])axis(limb+'_L',limb+'_R','x');
}
function influences(j,w,n,bones,denominator=1){
  check(j.length===n*4&&w.length===j.length,RIG);
  for(let i=0;i<w.length;i+=4){
    let sum=0;
    for(let k=i;k<i+4;k++){
      check(j[k]<bones && w[k]>=0 && w[k]<=denominator,RIG);
      sum+=w[k];
    }
    check(Math.abs(sum/denominator-1)<.006,RIG);
  }
}
function checkTrack(times,data,path) {
  const size=path==='rotation'?4:3;
  check(times instanceof Float32Array && data instanceof Float32Array &&
    times.length>0&&times.length<=30000&&data.length===times.length*size,ANIM);
  for(let i=0;i<times.length;i++){
    check(times[i]>=0 && times[i]<=86400 && (!i||times[i]>times[i-1]),ANIM);
    let dot=0;
    for(let k=i*size;k<(i+1)*size;k++){
      check(Math.abs(data[k])<1e6,ANIM);
      dot+=data[k]*data[k];
    }
    if(size===4)check(Math.abs(dot-1)<.005,ANIM);
  }
}

function read(buffer){
  check(buffer instanceof ArrayBuffer && buffer.byteLength<=LIMIT,SIZE);
  const view=new DataView(buffer),size=buffer.byteLength,u32=i=>view.getUint32(i,true);
  check(size>=32 && size%4===0 && u32(0)===0x46546c67 && u32(4)===2 && u32(8)===size);
  const n=u32(12),start=28+n,len=size-start;
  check(n<=META && n%4===0 && len>0 && u32(16)===0x4e4f534a && u32(start-8)===len && u32(start-4)===0x004e4942);
  const json=new TextDecoder('utf-8',{fatal:true}).decode(new Uint8Array(buffer,20,n));
  const d=JSON.parse(json),bin=new Uint8Array(buffer,start);
  check(d?.asset?.version==='2.0' && list(d.buffers));
  inspectJSON(d);
  const bytes=d.buffers[0].byteLength;
  check(Number.isInteger(bytes) && bytes<=len && len-bytes<4 && list(d.bufferViews,1,8192) && list(d.accessors,1,8192));
  check(list(d.scenes) && (d.scene??0)===0 && list(d.nodes,1,512) &&
    list(d.meshes) && list(d.meshes[0].primitives) && list(d.skins??[],0,1) && !d.cameras,MESH);
  const p=d.meshes[0].primitives[0], attr=p.attributes;
  const attributes=['POSITION','NORMAL','TEXCOORD_0','TEXCOORD_1','TANGENT','COLOR_0','JOINTS_0','WEIGHTS_0'];
  check(record(attr) && (p.mode??4)===4 && !p.targets && !d.meshes[0].weights &&
    Object.keys(attr).every(k=>attributes.includes(k)),MESH);

  let viewBudget=0;
  for(const v of d.bufferViews){
    const from=v.byteOffset??0;
    check(v.buffer===0 && Number.isInteger(from)&&from>=0 && Number.isInteger(v.byteLength) && v.byteLength>0 &&
      from+v.byteLength<=bytes && (!('byteStride' in v)|| (validIndex(v.byteStride,253)&&v.byteStride>=4&&v.byteStride%4===0)));
    check((viewBudget+=v.byteLength)<=LIMIT,SIZE);
  }
  let arrayBytes=0;
  const arrays=d.accessors.map(a=>{
    const C=types.get(a.componentType),width=widths.get(a.type),v=d.bufferViews[a.bufferView];
    check(C && width && validIndex(a.bufferView,d.bufferViews.length)&& !a.sparse &&
      Number.isInteger(a.count)&&a.count>0 && a.count<=2500000);
    const unit=C.BYTES_PER_ELEMENT,row=unit*width,stride=v.byteStride??row,off=a.byteOffset??0;
    const at=start+(v.byteOffset??0)+off;
    check(Number.isInteger(off) && off>=0 && off%unit===0 && at%unit===0 && stride>=row &&
      off+stride*(a.count-1)+row<=v.byteLength && (!a.normalized||C===Uint8Array||C===Uint16Array));
    check((arrayBytes+=row*a.count)<=LIMIT,SIZE);
    const data=new C(buffer,at,(stride*(a.count-1)+row)/unit);
    let out=data;
    if(stride!==row){
      out=new C(a.count*width);
      for(let i=0;i<a.count;i++)for(let k=0;k<width;k++)out[i*width+k]=data[i*stride/unit+k];
    }
    if(C===Float32Array)for(let i=0;i<out.length;i++)check(Math.abs(out[i])<1e9);
    for(const bound of [a.min,a.max])if(bound!==undefined)
      check(list(bound,width) && bound.every(Number.isFinite));
    return out;
  });
  const access=(i,shape,ct,count=null)=>{
    check(validIndex(i,arrays.length));
    const a=d.accessors[i];
    check(a.type===shape && ct.includes(a.componentType) && (count===null||a.count===count));
    return arrays[i];
  };
  const pos=access(attr.POSITION,'VEC3',[FLOAT]),index=access(p.indices,'SCALAR',[UINT,USHORT]),vertices=pos.length/3;
  check(vertices>=3 && vertices<=800000 && index.length>=3 && index.length%3===0 && index.length<=2400000 &&
    !d.accessors[p.indices].normalized,MESH);
  for(let i=0;i<index.length;i++)check(index[i]<vertices,MESH);
  const min=[Infinity,Infinity,Infinity],max=[-Infinity,-Infinity,-Infinity];
  for(let i=0;i<pos.length;i++){
    const c=i%3;min[c]=Math.min(min[c],pos[i]);max[c]=Math.max(max[c],pos[i]);
  }
  check(max[1]>min[1] && Math.max(...max.map((v,k)=>v-min[k]))<1e5,MESH);
  for(const [k,val] of [['min',min],['max',max]]){
    const bound=d.accessors[attr.POSITION][k];
    check(bound && bound.every((q,i)=>Math.abs(q-val[i])<=1e-5*Math.max(1,Math.abs(val[i]))),MESH);
  }
  if('NORMAL' in attr)access(attr.NORMAL,'VEC3',[FLOAT],vertices);
  if('TANGENT' in attr)access(attr.TANGENT,'VEC4',[FLOAT],vertices);
  for(const key of ['TEXCOORD_0','TEXCOORD_1'])if(key in attr)access(attr[key],'VEC2',[FLOAT,USHORT,BYTE],vertices);
  if('COLOR_0' in attr){
    const type=d.accessors[attr.COLOR_0].type;check(type==='VEC3'||type==='VEC4');
    access(attr.COLOR_0,type,[FLOAT,USHORT,BYTE],vertices);
  }
  check(list(d.materials??[],0,16)&&list(d.images??[],0,8)&&list(d.textures??[],0,16)&&list(d.samplers??[],0,16),TEX);
  if(p.material!==undefined)check(validIndex(p.material,d.materials.length),TEX);
  let pixels=0;
  for(const image of d.images??[]){
    check(validIndex(image.bufferView,d.bufferViews.length),TEX);
    const v=d.bufferViews[image.bufferView],offset=v.byteOffset??0;
    const [w,h]=imageSize(bin.subarray(offset,offset+v.byteLength),image.mimeType);
    check(w>0 && w<=4096 && h>0 && h<=4096 && (pixels+=w*h)<=16777216,TEX);
  }
  for(const t of d.textures??[])check(validIndex(t.source,d.images.length)&&
    (t.sampler===undefined||validIndex(t.sampler,d.samplers.length)),TEX);
  for(const mat of d.materials??[]){
    for(const t of [mat.normalTexture,mat.occlusionTexture,mat.emissiveTexture,mat.pbrMetallicRoughness?.baseColorTexture,mat.pbrMetallicRoughness?.metallicRoughnessTexture])
      if(t!==undefined)check(validIndex(t.index,d.textures.length)&&validIndex(t.texCoord??0,2),TEX);
  }

  const parents=new Map(),nodes=d.nodes;
  let mesh=-1;
  function visit(id,parent,depth){
    check(validIndex(id,nodes.length) && !parents.has(id) && depth<128,RIG);
    const node=nodes[id];parents.set(id,parent);
    check(!node.matrix && !node.weights && vector(node.translation??zero,3) && quaternion(node.rotation??identity) &&
      vector(node.scale??one,3) && (node.scale??one).every(v=>v>0), 'Applique les transformations du modèle avant import.');
    if('mesh' in node){check(node.mesh===0&&mesh===-1,MESH);mesh=id}
    if('skin' in node)check(node.mesh===0 && node.skin===0 && d.skins?.length===1,RIG);
    check(list(node.children??[],0,nodes.length));
    for(const child of node.children??[])visit(child,id,depth+1);
  }
  check(list(d.scenes[0].nodes,1,nodes.length));
  for(const root of d.scenes[0].nodes)visit(root,-1,0);
  check(mesh>=0 && parents.size===nodes.length,MESH);
  const skin=d.skins?.[0],bones=[];
  let cleanJoints=null, skinData=null;
  if(skin){
    check(nodes[mesh].skin===0&&list(skin.joints,1,256)&&new Set(skin.joints).size===skin.joints.length,RIG);
    const jointCount=skin.joints.length;
    if(skin.skeleton!==undefined)check(validIndex(skin.skeleton,nodes.length),RIG);
    if(skin.inverseBindMatrices!==undefined)access(skin.inverseBindMatrices,'MAT4',[FLOAT],jointCount);
    const j=access(attr.JOINTS_0,'VEC4',[USHORT,BYTE],vertices),w=access(attr.WEIGHTS_0,'VEC4',[FLOAT,BYTE,USHORT],vertices);
    check(!d.accessors[attr.JOINTS_0].normalized && (w instanceof Float32Array||d.accessors[attr.WEIGHTS_0].normalized),RIG);
    influences(j,w,vertices,jointCount,w instanceof Uint8Array?255:w instanceof Uint16Array?65535:1);
    skinData={joints:j,weights:w instanceof Float32Array?w:Float32Array.from(w,x=>x/(w instanceof Uint8Array?255:65535))};
    // Some exporters leave nonzero joint IDs on unused slots. Only repair
    // the write copy; never edit a typed-array view of the selected file.
    for(let i=0;i<j.length;i++)if(j[i]&&!w[i]){
      if(!cleanJoints)cleanJoints=new Uint16Array(j);
      cleanJoints[i]=0;
    }
    for(const id of skin.joints){
      check(parents.has(id)&&id!==mesh,RIG);
      const node=nodes[id],parent=skin.joints.indexOf(parents.get(id)),name=node.name||'Bone_'+id;
      check(named(name) && (node.scale??one).every(x=>Math.abs(x-1)<1e-5),RIG);
      bones.push({name:canonical(name),parent,translation:(node.translation??zero).slice(),rotation:(node.rotation??identity).slice()});
    }
  }else{
    check(!('JOINTS_0' in attr) && !('WEIGHTS_0' in attr) && !nodes[mesh].children?.length,RIG);
    check(!d.animations?.length,'Un GLB déjà animé sans squelette doit être préparé séparément.');
  }
  alignment(nodes,parents,skin,bones,mesh);
  const animations=[];
  check(list(d.animations??[],0,128),ANIM);
  let keys=0;
  for(const a of d.animations??[]){
    const name=a.name||'Clip_'+(animations.length+1),targets=new Set();
    check(named(name)&&!animations.includes(name)&&list(a.channels,1,512)&&list(a.samplers,1,512),ANIM);
    animations.push(name);
    for(const s of a.samplers){
      check(validIndex(s.input,arrays.length)&&validIndex(s.output,arrays.length)&&['LINEAR','STEP'].includes(s.interpolation??'LINEAR'),ANIM);
    }
    for(const ch of a.channels){
      check(validIndex(ch.sampler,a.samplers.length),ANIM);
      const {node,path}=ch.target,s=a.samplers[ch.sampler],key=node+'_'+path;
      check(parents.has(node)&&['translation','rotation','scale'].includes(path)&&!targets.has(key),ANIM);
      targets.add(key);
      const times=access(s.input,'SCALAR',[FLOAT]),values=access(s.output,path==='rotation'?'VEC4':'VEC3',[FLOAT]);
      check((keys+=times.length)<=2000000,ANIM);checkTrack(times,values,path);
    }
  }
  return {pos,index,bones,animations,doc:d,mesh,bin,box:{min,max},json,cleanJoints,skinData};
}

export function inspect(buffer){
  try{return read(buffer)}
  catch(e){if(e instanceof StudioError)throw e;throw new StudioError(INVALID)}
}

// Append new tracks in local joint coordinates; retain existing textures,
// geometry and non-replaced clips exactly. Discard unused animation arrays
// on every save, so importing a copy and replacing its clips is bounded.
function write(m,rig,clips,keep,profile){
  check(list(clips,0,128),ANIM);
  const d=JSON.parse(m.json),p=d.meshes[0].primitives[0],attr=p.attributes;
  const parts=d.bufferViews.map(v=>m.bin.subarray(v.byteOffset??0,(v.byteOffset??0)+v.byteLength));
  if(validProfile(profile)){
    d.asset.extras={...(record(d.asset.extras)?d.asset.extras:{}),sync30Profile:profile};
  }
  function add(data,type,target){
    const componentType=data instanceof Uint16Array?USHORT:FLOAT;
    const bufferView=d.bufferViews.length;
    const v={buffer:0,byteLength:data.byteLength};
    if(target)v.target=target;
    parts.push(new Uint8Array(data.buffer,data.byteOffset,data.byteLength));
    d.bufferViews.push(v);
    const acc={bufferView,componentType,type,count:data.length/widths.get(type)};
    if(type==='SCALAR'){acc.min=[data[0]];acc.max=[data[data.length-1]]}
    return d.accessors.push(acc)-1;
  }
  if(!m.bones.length){
    check(rig && list(rig.bones,1,256),'Le personnage doit être articulé avant l’export.');
    const {bones,joints,weights}=rig,count=bones.length;
    check(joints instanceof Uint16Array && weights instanceof Float32Array,RIG);
    influences(joints,weights,m.pos.length/3,count);
    let used=joints;
    for(let i=0;i<weights.length;i++)if(!weights[i] && joints[i]){
      if(used===joints)used=joints.slice();
      used[i]=0;
    }
    attr.JOINTS_0=add(used,'VEC4',34962);attr.WEIGHTS_0=add(weights,'VEC4',34962);
    const node=d.nodes[m.mesh],names=new Set(),offset=d.nodes.length;
    const ids=bones.map((b,i)=>{
      const q=Array.from(b.rotation??identity),t=Array.from(b.translation);
      check(vector(t,3)&&quaternion(q)&&named(b.name)&&!names.has(b.name)&&
        (b.parent===-1||validIndex(b.parent,count)),RIG);
      names.add(b.name);
      d.nodes.push({name:b.name,translation:t,rotation:q});
      return offset+i;
    });
    const root=[],world=new Array(count),matrices=new Float32Array(count*16);
    function matrix(i,depth=0){
      check(depth<count,RIG);
      if(world[i])return world[i];
      const b=d.nodes[ids[i]],parent=bones[i].parent;
      const local=new Matrix4().compose(new Vector3().fromArray(b.translation),
        new Quaternion().fromArray(b.rotation),new Vector3(1,1,1));
      if(parent!==-1)local.premultiply(matrix(parent,depth+1));
      world[i]=local;
      return local;
    }
    for(let i=0;i<count;i++){
      const parent=bones[i].parent;
      if(parent===-1)root.push(ids[i]);
      else{
        const n=d.nodes[ids[parent]];
        if(!n.children)n.children=[];
        n.children.push(ids[i]);
      }
      matrix(i).clone().invert().toArray(matrices,16*i);
    }
    check(root.length===1 && matrices.every(Number.isFinite),RIG);
    // Keep an existing node transform as a common parent of mesh and rig.
    delete node.mesh;
    const skinNode=d.nodes.push({mesh:0,skin:0,name:'Studio_Mesh'})-1;
    // A neutral wrapper does not need to parent a skinned mesh (glTF
    // NODE_SKINNED_MESH_NON_ROOT). Keep transforms of non-neutral inputs.
    const neutral=d.scenes[0].nodes.includes(m.mesh) && !node.matrix &&
      (!node.translation||node.translation.every(n=>n===0)) &&
      (!node.rotation||Math.abs(node.rotation[3])===1) &&
      (!node.scale||node.scale.every(n=>n===1));
    if(neutral){
      node.children=[root[0]];
      d.scenes[0].nodes.push(skinNode)
    }else node.children=[skinNode,root[0]];
    d.skins=[{name:'Studio_Skeleton',joints:ids,skeleton:root[0],inverseBindMatrices:add(matrices,'MAT4')}];
  } else {
    check(!rig,'Ce modèle possède déjà un squelette.');
    if(m.cleanJoints)attr.JOINTS_0=add(m.cleanJoints,'VEC4',34962);
  }

  const selected=new Set();
  for(const clip of clips){
    check(named(clip.name) && !selected.has(clip.name) && list(clip.tracks,1,512),ANIM);
    selected.add(clip.name);
  }
  d.animations=keep?(d.animations??[]).filter((a,i)=>{
    if(!a.name)a.name=m.animations[i];
    return !selected.has(a.name);
  }):[];
  const timesMap=new Map(),bound=d.skins[0].joints;
  let total=0;
  for(const clip of clips){
    const a={name:clip.name,samplers:[],channels:[]},used=new Set();
    if((clip.name==='combo'||clip.name==='kick_combo')&&typeof clip.pattern==='string'&&/^[GD]{2,8}$/.test(clip.pattern))
      a.extras={sync30Pattern:clip.pattern};
    for(const {bone,path,times,values} of clip.tracks){
      const key=bone+'_'+path;
      check(validIndex(bone,bound.length)&&!used.has(key)&&['translation','rotation'].includes(path),ANIM);
      used.add(key);
      checkTrack(times,values,path);
      check(times.length>=2&&times[times.length-1]>0 && (total+=times.length)<=2000000,ANIM);
      if(!timesMap.has(times))timesMap.set(times,add(times,'SCALAR'));
      const input=timesMap.get(times),output=add(values,path==='rotation'?'VEC4':'VEC3');
      a.channels.push({sampler:a.samplers.length,target:{node:bound[bone],path}});
      a.samplers.push({input,output,interpolation:'LINEAR'});
    }
    d.animations.push(a);
  }
  if(!d.animations.length)delete d.animations;
  check((d.animations?.length??0)<=128,ANIM);

  return pack(d,parts)
}

// Only used on an explicitly requested working copy. Keep the indexed
// bind geometry, materials and ancestor transforms. Discard old joint and
// animation data instead of remapping unrelated joints by position.
export function staticCopy(m){
  if(!m.bones.length)return m;
  const d=JSON.parse(m.json),attr=d.meshes[0].primitives[0].attributes;
  const parents=new Map();
  d.nodes.forEach((v,i)=>{for(const child of v.children??[])parents.set(child,i)});
  const chain=[];
  for(let i=m.mesh;i!==undefined;i=parents.get(i))chain.unshift(d.nodes[i]);
  d.nodes=chain.map((node,i)=>{
    const v={...node};
    delete v.skin;delete v.children;
    if(i+1<chain.length)v.children=[i+1];
    return v
  });
  d.scenes[0].nodes=[0];
  delete d.skins;delete d.animations;delete attr.JOINTS_0;delete attr.WEIGHTS_0;
  if(record(d.asset.extras))delete d.asset.extras.sync30Profile;
  const parts=d.bufferViews.map(v=>m.bin.subarray(v.byteOffset??0,(v.byteOffset??0)+v.byteLength));
  return inspect(pack(d,parts))
}
function pack(d,parts){
  const p=d.meshes[0].primitives[0],attr=p.attributes;
  const accessors=[],views=[],chunks=[],seen=new Map(),map=new Map();
  let length=0;
  function view(i){
    if(!seen.has(i)){
      const v=d.bufferViews[i];v.byteOffset=length;
      seen.set(i,views.push(v)-1);
      chunks.push(parts[i]);
      length+=align(v.byteLength);
    }
    return seen.get(i);
  }
  function remap(i){
    if(!map.has(i)){
      const a=d.accessors[i];a.bufferView=view(a.bufferView);
      map.set(i,accessors.push(a)-1);
    }
    return map.get(i);
  }
  for(const key of Object.keys(attr))attr[key]=remap(attr[key]);
  p.indices=remap(p.indices);
  for(const image of d.images??[])image.bufferView=view(image.bufferView);
  const skin=d.skins?.[0];
  if(skin?.inverseBindMatrices!==undefined)skin.inverseBindMatrices=remap(skin.inverseBindMatrices);
  for(const a of d.animations??[])for(const s of a.samplers){
    s.input=remap(s.input);s.output=remap(s.output);
  }
  d.accessors=accessors;d.bufferViews=views;d.buffers[0].byteLength=length;
  check(views.length<=8192 && accessors.length<=8192 && length<=LIMIT,SIZE);
  const json=new TextEncoder().encode(JSON.stringify(d)),meta=align(json.length),start=28+meta,size=start+length;
  check(meta<=META && size<=LIMIT,SIZE);
  const result=new ArrayBuffer(size),out=new Uint8Array(result),header=new DataView(result);
  [0x46546c67,2,size,meta,0x4e4f534a].forEach((value,i)=>header.setUint32(i*4,value,true));
  out.set(json,20);out.fill(32,20+json.length,20+meta);
  header.setUint32(start-8,length,true);header.setUint32(start-4,0x004e4942,true);
  chunks.forEach((v,i)=>out.set(v,start+views[i].byteOffset));
  return result;
}

export function writeGLB(m,rig,clips,keep=true,profile=null){
  try{return write(m,rig,clips,keep,profile)}
  catch(e){if(e instanceof StudioError)throw e;throw new StudioError(INVALID)}
}
