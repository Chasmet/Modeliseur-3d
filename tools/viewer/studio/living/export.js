// Bake just this actor. No weather, collision geometry or controller state
// is serialised. All source accessors stay read-only, even for interleaved data.
import {Quaternion} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,LIMIT} from '../codec.js';
import {inspectPlayback} from '../../compression/preview.js';

const check=(condition,message)=>{if(!condition)throw new Error(message)};
const defaults={translation:[0,0,0],rotation:[0,0,0,1],scale:[1,1,1]};
const sizeOf=path=>path==='rotation'?4:3;
const segment=(m,id)=>{
  const view=m.doc.bufferViews[id],start=view.byteOffset??0;
  return m.bin.subarray(start,start+view.byteLength)
};

// inspect() validates the entire input, then may create a static working
// copy for auto-rigging. Native object animations must use the original graph.
function validated(buffer,m=inspect(buffer)){
  if(m.bin.buffer===buffer)return m;
  const length=new DataView(buffer).getUint32(12,true);
  const doc=JSON.parse(new TextDecoder().decode(new Uint8Array(buffer,20,length)));
  return {doc,bin:new Uint8Array(buffer,28+length)}
}

function channels(m,frames){
  const {doc,bin}=m,cache=new Map(),targets=new Map(),samplers=new Map();
  function numbers(id){
    if(cache.has(id))return cache.get(id);
    const a=doc.accessors[id],v=doc.bufferViews[a.bufferView];
    const width={SCALAR:1,VEC3:3,VEC4:4}[a.type],step=(v.byteStride??4*width)/4;
    const offset=bin.byteOffset+(v.byteOffset??0)+(a.byteOffset??0);
    const raw=new Float32Array(bin.buffer,offset,(a.count-1)*step+width);
    let data=raw;
    if(step!==width){
      data=new Float32Array(width*a.count);
      for(let i=0;i<a.count;i++)for(let j=0;j<width;j++)data[i*width+j]=raw[i*step+j];
    }
    cache.set(id,data);
    return data
  }
  const names=new Map((doc.animations??[]).map((clip,i)=>[clip.name||'Clip_'+(i+1),clip]));
  const poses=frames.map(frame=>{
    const clip=names.get(frame.clipName)??names.get('Sync · '+frame.action)??names.get(frame.action);
    if(!clip)return null;
    if(!samplers.has(clip)){
      const paths=new Map();
      let duration=0;
      for(const {target,sampler} of clip.channels){
        const s=clip.samplers[sampler],times=numbers(s.input);
        const key=target.node+'/'+target.path;
        targets.set(key,target);
        paths.set(key,{times,values:numbers(s.output),step:s.interpolation==='STEP'});
        duration=Math.max(duration,times[times.length-1]);
      }
      samplers.set(clip,{paths,duration})
    }
    const {paths,duration}=samplers.get(clip);
    const t=frame.localTime??0;
    check(Number.isFinite(t)&&t>=0,'Temps local du mouvement invalide.');
    return {paths,t:duration&&t>duration?t%duration:t}
  });
  return {targets,poses}
}

function evaluate(track,time,rest,out,k,width){
  if(!track){out.set(rest,k);return}
  const {times,values,step}=track;
  let lo=0,hi=times.length;
  while(lo+1<hi){
    const mid=(lo+hi)>>1;
    if(times[mid]<=time)lo=mid;else hi=mid;
  }
  const a=lo*width,b=hi*width;
  if(step||hi===times.length||time<=times[lo]){
    for(let i=0;i<width;i++)out[k+i]=values[a+i];
    return
  }
  const f=(time-times[lo])/(times[hi]-times[lo]);
  if(width===4)Quaternion.slerpFlat(out,k,values,a,values,b,f);
  else for(let i=0;i<3;i++)out[k+i]=values[a+i]+f*(values[b+i]-values[a+i]);
}

// A single parent moves the armature, not each skinned mesh separately.
// glTF ignores mesh-node transforms for skinning. The added parent is neutral
// for all pre-existing clips, and local scene coordinates remain unchanged.
function motionRoot(doc){
  const scene=doc.scenes[0],skin=doc.skins?.[0],children=scene.nodes.slice();
  if(skin){
    const parents=new Map();
    doc.nodes.forEach((v,i)=>v.children?.forEach(c=>parents.set(c,i)));
    let id=skin.joints[0];
    while(parents.has(id))id=parents.get(id);
    children.splice(0,children.length,id);
  }
  const id=doc.nodes.length;
  check(id<512,'Trop de nœuds pour ajouter le trajet. Simplifie le modèle.');
  doc.nodes.push({name:'Sync_Travel_'+id,children});
  scene.nodes=scene.nodes.filter(n=>!children.includes(n));
  scene.nodes.push(id);
  return id
}

export function withTrajectory(buffer,frames,scale=1,offset=[0,0,0]){
  check(Array.isArray(frames)&&frames.length>=2&&frames.length<=3601&&frames.every(f=>f&&typeof f==='object'),'Enregistre de 2 à 3 601 positions par trajet.');
  check(Number.isFinite(scale)&&scale>0&&offset.length===3&&offset.every(Number.isFinite),'Échelle ou centre du modèle invalide.');
  const n=frames.length,first=frames[0],times=new Float32Array(n);
  const position=new Float32Array(n*3),rotation=new Float32Array(n*4);
  for(let i=0;i<n;i++){
    const {t,x,y,z,yaw}=frames[i];
    times[i]=t-first.t;
    check([t,x,y,z,yaw].every(Number.isFinite)&&(!i||times[i]>times[i-1])&&times[i]<=120.05,
      'Trajet invalide. Vérifie la durée et les instants de capture.');
    // Convert world displacement back to authoring units, rotating about
    // the same local foot point as the preview, relative to the first frame.
    const c=Math.cos(yaw),s=Math.sin(yaw);
    position[3*i]=(x-first.x)/scale+(c-1)*offset[0]+s*offset[2];
    position[3*i+1]=(y-first.y)/scale;
    position[3*i+2]=(z-first.z)/scale-s*offset[0]+(c-1)*offset[2];
    const a=Math.sin(yaw/2),b=Math.cos(yaw/2),k=4*i;
    const sign=i&&rotation[k-3]*a+rotation[k-1]*b<0?-1:1;
    rotation[k+1]=sign*a;rotation[k+3]=sign*b;
  }
  check(position.every(x=>Math.abs(x)<1e6),'Le trajet est trop étendu pour les unités du modèle.');
  const m=validated(buffer),d=m.doc,{targets,poses}=channels(m,frames);
  const list=d.animations??(d.animations=[]);
  const used=list.reduce((sum,c)=>sum+c.channels.reduce((s,ch)=>s+d.accessors[c.samplers[ch.sampler].input].count,0),0);
  check(list.length<128&&targets.size+2<=512&&used+(targets.size+2)*n<=2000000,
    'Le trajet contient trop de pistes ou de positions. Enregistre une séquence plus courte.');
  let name='Trajet';
  for(let i=2;list.some(c=>c.name===name);i++)name='Trajet '+i;
  const clip={name,channels:[],samplers:[]},root=motionRoot(d);
  // Append aligned float blocks after the original BIN chunk, preserving
  // byte offsets of images, vertex buffers and every previously saved clip.
  const parts=[m.bin];
  let length=m.bin.length;
  function add(data,type){
    const bufferView=d.bufferViews.push({buffer:0,byteOffset:length,byteLength:data.byteLength})-1;
    length+=data.byteLength;
    check(length<=LIMIT,'La copie avec son trajet dépasse la limite du studio. Réduis la durée.');
    parts.push(new Uint8Array(data.buffer));
    const a={bufferView,componentType:5126,type,count:n};
    if(type==='SCALAR'){a.min=[0];a.max=[times[n-1]]}
    return d.accessors.push(a)-1
  }
  const input=add(times,'SCALAR');
  function track(target,data){
    const output=add(data,target.path==='rotation'?'VEC4':'VEC3');
    const sampler=clip.samplers.push({input,output,interpolation:'LINEAR'})-1;
    clip.channels.push({target,sampler})
  }
  track({node:root,path:'translation'},position);
  track({node:root,path:'rotation'},rotation);
  for(const [key,target] of targets){
    const {node,path}=target,width=sizeOf(path),rest=d.nodes[node][path]??defaults[path];
    const out=new Float32Array(width*n);
    let transition=-1;
    for(let i=0;i<n;i++){
      const pose=poses[i],k=i*width;
      evaluate(pose?.paths.get(key),pose?.t,rest,out,k,width);
      if(i&&pose?.paths!==poses[i-1]?.paths)transition=i-1;
      if(transition<0)continue;
      // Smooth a clip change without interpolating across the whole route.
      const f=(times[i]-times[transition])/.16,at=transition*width;
      if(f>=1){transition=-1;continue}
      if(width===4)Quaternion.slerpFlat(out,k,out,at,out,k,f);
      else for(let j=0;j<3;j++)out[k+j]=out[at+j]+f*(out[k+j]-out[at+j]);
    }
    track({node,path},out)
  }
  list.push(clip);
  d.buffers[0].byteLength=length;
  const json=new TextEncoder().encode(JSON.stringify(d)),meta=Math.ceil(json.length/4)*4,total=28+meta+length;
  check(meta<=4*1024*1024&&total<=LIMIT&&d.accessors.length<=8192&&d.bufferViews.length<=8192,
    'Le trajet est trop long pour ce fichier. Réduis la durée de capture.');
  const result=new Uint8Array(total),header=new DataView(result.buffer);
  [0x46546c67,2,total,meta,0x4e4f534a].forEach((value,i)=>header.setUint32(4*i,value,true));
  result.fill(32,20,20+meta);result.set(json,20);
  header.setUint32(20+meta,length,true);header.setUint32(24+meta,0x004e4942,true);
  let start=28+meta;
  for(const part of parts){result.set(part,start);start+=part.length}
  return result.buffer
}

const equal=(a,b)=>a.length===b.length&&a.every((v,i)=>v===b[i]);
function compareSource(source,model){
  const before=source instanceof ArrayBuffer?inspect(source):source;
  check(equal(before.pos,model.pos)&&equal(before.index,model.index),'Les sommets ou les triangles ont changé pendant l’export.');
  for(const key of ['materials','textures','samplers']){
    check(JSON.stringify(before.doc[key]??[])===JSON.stringify(model.doc[key]??[]),'Les matériaux ou les textures ont changé pendant l’export.');
  }
  const checked=new Set();
  function sameView(a,b){
    const key=a+'/'+b;
    if(checked.has(key))return true;
    if(before.doc.bufferViews[a].byteStride!==model.doc.bufferViews[b].byteStride||
      !equal(segment(before,a),segment(model,b)))return false;
    checked.add(key);
    return true
  }
  const original=before.doc.images??[],images=model.doc.images??[];
  check(images.length===original.length&&images.every((image,i)=>
    image.mimeType===original[i].mimeType&&sameView(original[i].bufferView,image.bufferView)),
    'Une image intégrée manque ou a changé pendant l’export.');
  const pieces=doc=>doc.meshes.flatMap(m=>m.primitives);
  const a=pieces(before.doc),b=pieces(model.doc);
  check(a.length===b.length&&a.every((p,i)=>p.material===b[i].material),'Les pièces ou les couleurs du modèle ont changé.');
  // Check original attribute data, not bufferView IDs renumbered during packing.
  for(let i=0;i<a.length;i++)for(const key of ['TEXCOORD_0','TEXCOORD_1','COLOR_0','NORMAL','TANGENT']){
    const left=before.doc.accessors[a[i].attributes[key]],right=model.doc.accessors[b[i].attributes[key]];
    if(!left&&!right)continue;
    check(left&&right&&left.type===right.type&&left.componentType===right.componentType&&left.count===right.count&&
      (left.byteOffset??0)===(right.byteOffset??0)&&!!left.normalized===!!right.normalized&&
      sameView(left.bufferView,right.bufferView),'Attribut de surface modifié · '+key);
  }
}

// Reopen the exact bytes that will be saved. Some loaders only log a warning
// on texture decode failure, so explicitly resolve referenced textures too.
export async function verifyExport(buffer,source=null){
  const model=inspect(buffer);
  if(source)compareSource(source,model);
  const {doc}=validated(buffer,model);
  check(doc.animations?.length,'Aucune animation à relire. Choisis un mouvement ou enregistre un trajet.');
  const asset=await new GLTFLoader().parseAsync(buffer,'');
  const textures=doc.textures?.length??0;
  try{
    for(let i=0;i<textures;i++){
      const loaded=await asset.parser.getDependency('texture',i);
      check(loaded?.image?.width>0&&loaded.image.height>0,'Texture non décodée dans l’aperçu · '+(i+1));
    }
    const result=await inspectPlayback(asset.scene,asset.animations,{expectedAnimations:doc.animations.length});
    check(result.ok,result.errors[0]||'Échec de la relecture des animations.');
    check(result.meshes>0&&result.sampledVertices>0&&(!doc.skins?.length||result.skeletons>0),'Maillage ou squelette absent de l’aperçu.');
    check(asset.animations.every((c,i)=>c.tracks.length===doc.animations[i].channels.length),
      'Une piste d’animation manque dans l’aperçu.');
    const count=asset.animations.length;
    const report=(count===1?'1 animation relue':count+' animations relues')+' · '+result.sampledFrames+' poses échantillonnées'+
      (source?' · géométrie comparée':'')+(textures===1?' · 1 texture décodée':textures?' · '+textures+' textures décodées':'')+'.';
    return {asset,report}
  }catch(error){
    asset.scene.traverse(node=>{
      node.geometry?.dispose();node.skeleton?.dispose();
      for(const mat of [node.material].flat())if(mat){
        for(const value of Object.values(mat))if(value?.isTexture)value.dispose();
        mat.dispose();
      }
    });
    throw error
  }
}
