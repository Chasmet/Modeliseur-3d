// Opt-in only. Work on the JSON returned by readGlb and never write to the
// source bytes. The regular Motion inspector must still accept the result.
import {readGlb,MOTION_GLB_LIMIT} from '../lossless-glb.js';
import {inspectPreviewTextures} from '../compression/preview.js';

const WEBP='EXT_texture_webp',pad=n=>Math.ceil(n/4)*4;
const check=(ok,message='Les données des expressions du visage sont invalides.')=>{
  if(!ok)throw new Error(message)
};
const array=(a,max)=>Array.isArray(a)&&a.length<=max;
const index=(a,i)=>Number.isInteger(i)&&i>=0&&i<a.length;
const targets=d=>array(d.meshes,512)&&d.meshes.some(m=>array(m?.primitives,512)&&m.primitives.some(p=>p?.targets!==undefined));
export function hasFaceTargets(buffer){
  return targets(readGlb(buffer,MOTION_GLB_LIMIT).doc)
}

// Bound even the streams being discarded. A shared accessor is scanned
// once. Sparse targets can be dropped without expanding them into memory.
function detach(d,bin){
  check(array(d.nodes,512)&&array(d.accessors,8192)&&array(d.animations??[],128));
  const seen=new Set(),sizes=[],data=new DataView(bin.buffer,bin.byteOffset,bin.byteLength);
  let total=0;
  function scan(a,count,width,indices=false){
    check(index(d.bufferViews,a.bufferView));
    const view=d.bufferViews[a.bufferView],offset=a.byteOffset??0,start=(view.byteOffset??0)+offset;
    const unit=indices?({5121:1,5123:2,5125:4})[a.componentType]:4;
    const row=width*unit,stride=view.byteStride??row;
    check(Number.isInteger(unit)&&Number.isSafeInteger(offset)&&offset>=0&&start%unit===0&&
      Number.isInteger(stride)&&stride>=row&&stride<=252&&stride%unit===0&&
      offset+(count-1)*stride+row<=view.byteLength&&(total+=count*row)<=MOTION_GLB_LIMIT);
    let previous=-1;
    for(let i=0,at=start;i<count;i++,at+=stride){
      if(indices){
        const n=unit===1?data.getUint8(at):unit===2?data.getUint16(at,true):data.getUint32(at,true);
        check(n>previous&&n<indices);previous=n
      }else for(let j=0;j<width;j++)check(Number.isFinite(data.getFloat32(at+4*j,true)))
    }
  }
  function stream(i,type,count){
    check(index(d.accessors,i));
    const a=d.accessors[i],width=type==='SCALAR'?1:type==='VEC3'?3:4;
    check(a.type===type&&a.componentType===5126&&!a.normalized&&Number.isInteger(a.count)&&
      a.count>0&&a.count<=3300000&&a.count===count);
    if(seen.has(i))return;
    seen.add(i);
    if(a.bufferView!==undefined)scan(a,count,width);
    else check(a.sparse);
    if(a.sparse){
      const s=a.sparse;
      check(Number.isInteger(s.count)&&s.count>0&&s.count<=count);
      scan(s.indices,s.count,1,count);scan(s.values,s.count,width)
    }
  }
  function clearWeights(item,n){
    if(item.weights!==undefined)check(n&&array(item.weights,n)&&item.weights.length===n&&item.weights.every(Number.isFinite));
    delete item.weights
  }
  for(const mesh of d.meshes){
    check(array(mesh.primitives,512)&&mesh.primitives.length);
    const n=mesh.primitives[0].targets?.length??0;
    sizes.push(n);
    for(const p of mesh.primitives){
      check(p.targets===undefined?!n:n&&array(p.targets,256)&&p.targets.length===n);
      const count=d.accessors[p.attributes.POSITION]?.count;
      for(const target of p.targets??[]){
        check(target&&Object.keys(target).length);
        for(const [key,i] of Object.entries(target)){
          check(['POSITION','NORMAL','TANGENT'].includes(key)&&p.attributes[key]!==undefined);
          stream(i,'VEC3',count)
        }
      }
      delete p.targets
    }
    clearWeights(mesh,n);
    if(n&&mesh.extras)delete mesh.extras.targetNames
  }
  for(const node of d.nodes)clearWeights(node,sizes[node.mesh]);
  for(const clip of d.animations??[]){
    check(array(clip.channels,512)&&clip.channels.length&&array(clip.samplers,512));
    for(const {target,sampler} of clip.channels){
      check(index(d.nodes,target.node)&&index(clip.samplers,sampler));
      const s=clip.samplers[sampler],path=target.path,times=d.accessors[s.input]?.count;
      check(['weights','translation','rotation','scale'].includes(path)&&['LINEAR','STEP','CUBICSPLINE'].includes(s.interpolation??'LINEAR'));
      stream(s.input,'SCALAR',times);
      const weights=path==='weights',dim=weights?sizes[d.nodes[target.node].mesh]:1;
      stream(s.output,weights?'SCALAR':path==='rotation'?'VEC4':'VEC3',times*dim*(s.interpolation==='CUBICSPLINE'?3:1))
    }
  }
  delete d.animations
}

// Some portrait GLBs supply only an embedded WebP. Preserve its dimensions
// and alpha by converting to PNG on the device, with no second lossy encode.
async function png(bytes){
  check(typeof createImageBitmap==='function'&&typeof document!=='undefined','Le décodage WebP est indisponible sur cet appareil.');
  const image=await createImageBitmap(new Blob([bytes],{type:'image/webp'}));
  const canvas=document.createElement('canvas');
  try{
    check(image.width<=4096&&image.height<=4096,'Texture supérieure à 4 096 pixels.');
    canvas.width=image.width;canvas.height=image.height;
    canvas.getContext('2d').drawImage(image,0,0);
    const blob=await new Promise(resolve=>canvas.toBlob(resolve,'image/png'));
    check(blob?.type==='image/png','Échec de la conversion de texture.');
    return new Uint8Array(await blob.arrayBuffer())
  }finally{image.close();canvas.width=canvas.height=0}
}

// Keep only live accessors and views. Large expression deltas would
// otherwise stay resident during fitting and every preview.
async function rebuild(d,bin){
  const views=[],accessors=[],parts=[],mapped=new Map(),used=new Map();
  let length=0;
  function block(i){
    check(index(d.bufferViews,i));
    const v=d.bufferViews[i],at=v.byteOffset??0;
    return bin.subarray(at,at+v.byteLength)
  }
  function append(view,bytes){
    views.push({...view,byteOffset:length,byteLength:bytes.length});parts.push(bytes);
    length+=pad(bytes.length);check(length<=MOTION_GLB_LIMIT,'La copie du visage dépasse 96 Mio.');
    return views.length-1
  }
  function view(i){
    if(!used.has(i))used.set(i,append(d.bufferViews[i],block(i)));
    return used.get(i)
  }
  function keep(i){
    check(index(d.accessors,i));
    if(!mapped.has(i)){
      const a=d.accessors[i];
      check(!a.sparse,'Les attributs de base du maillage doivent être continus.');
      mapped.set(i,accessors.push({...a,bufferView:view(a.bufferView)})-1)
    }
    return mapped.get(i)
  }
  for(const m of d.meshes)for(const p of m.primitives){
    for(const key of Object.keys(p.attributes))p.attributes[key]=keep(p.attributes[key]);
    if(p.indices!==undefined)p.indices=keep(p.indices)
  }
  check(array(d.skins??[],1)&&array(d.images??[],32)&&array(d.textures??[],64));
  for(const skin of d.skins??[])if(skin.inverseBindMatrices!==undefined)skin.inverseBindMatrices=keep(skin.inverseBindMatrices);
  for(const t of d.textures??[])if(t.extensions?.[WEBP]){
    const id=t.extensions[WEBP].source;
    check(index(d.images??[],id)&&d.images[id].mimeType==='image/webp');
    t.source=id;delete t.extensions[WEBP];
    if(!Object.keys(t.extensions).length)delete t.extensions
  }
  for(const key of ['extensionsRequired','extensionsUsed'])if(d[key]){
    d[key]=d[key].filter(name=>name!==WEBP);
    if(!d[key].length)delete d[key]
  }
  const images=d.images??[];
  if(images.some(im=>im.mimeType==='image/webp')){
    const textures=images.map((_,source)=>({source}));
    const {pixels}=inspectPreviewTextures({doc:{...d,textures},bin});
    check(pixels<=16777216,'Les textures du visage dépassent 16 mégapixels.')
  }
  for(const im of images){
    if(im.mimeType==='image/webp'){
      im.bufferView=append({buffer:0},await png(block(im.bufferView)));
      im.mimeType='image/png'
    }else im.bufferView=view(im.bufferView)
  }
  d.accessors=accessors;d.bufferViews=views;d.buffers[0].byteLength=length;
  const json=new TextEncoder().encode(JSON.stringify(d)),meta=pad(json.length),start=28+meta;
  check(meta<=4194304&&start+length<=MOTION_GLB_LIMIT,'La copie du visage dépasse les limites du studio.');
  const bytes=new Uint8Array(start+length),header=new DataView(bytes.buffer);
  [0x46546c67,2,bytes.length,meta,0x4e4f534a].forEach((n,i)=>header.setUint32(i*4,n,true));
  bytes.set(json,20);bytes.fill(32,20+json.length,20+meta);
  header.setUint32(start-8,length,true);header.setUint32(start-4,0x004e4942,true);
  parts.forEach((v,i)=>bytes.set(v,start+views[i].byteOffset));
  return bytes.buffer
}

export async function faceCopy(buffer){
  const {doc,bin,compressed}=readGlb(buffer,MOTION_GLB_LIMIT);
  if(!targets(doc))return buffer;
  check(!compressed,'Décompresse le GLB avant de préparer le visage.');
  try{
    detach(doc,bin);
    return await rebuild(doc,bin)
  }catch(error){
    if(error instanceof TypeError||error instanceof RangeError)throw new Error('Données du visage illisibles.');
    throw error
  }
}
