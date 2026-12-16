// Sync Compression: lossless, local GLB buffer-view compression (EXT_meshopt_compression).
// No quantization, vertex remap, triangle reorder, image transcode or animation rewrite.
import {MeshoptEncoder,MeshoptDecoder} from 'meshoptimizer';

const EXT='EXT_meshopt_compression', MIB=1024*1024, MAX=64*MIB, META=4*MIB;
// Motion opts into a larger working file. All other workshops keep their 64 MiB cap.
export const MOTION_GLB_LIMIT=96*MIB;
const SAFE=new Set(['KHR_materials_unlit','KHR_materials_clearcoat','KHR_materials_transmission','KHR_materials_volume','KHR_materials_ior','KHR_materials_specular','KHR_materials_emissive_strength','KHR_materials_sheen','KHR_materials_iridescence','KHR_materials_anisotropy','KHR_texture_transform','KHR_mesh_quantization','KHR_lights_punctual','KHR_materials_variants','EXT_texture_webp','KHR_texture_basisu']);
const check=(x,msg='GLB invalide ou non pris en charge.')=>{if(!x)throw new Error(msg)};
const integer=(n,min,max)=>Number.isSafeInteger(n)&&n>=min&&n<=max;
const align=n=>Math.ceil(n/4)*4;
const equal=(a,b)=>a.length===b.length&&a.every((v,i)=>v===b[i]);
const copy=x=>JSON.parse(JSON.stringify(x));
const list=x=>Array.isArray(x)?x:[];
const viewBytes=(bin,offset,length)=>{check(integer(offset,0,bin.length)&&integer(length,1,bin.length-offset));return bin.subarray(offset,offset+length)};
function checkSize(size,limit){
  check(limit===MAX||limit===MOTION_GLB_LIMIT);
  check(size>=28,'GLB incomplet.');
  check(size<=limit,`Taille maximale : ${limit/MIB} Mio par GLB.`);
}
function inspectJSON(doc,compressed){
  let entries=0;
  function walk(x,depth){
    check(depth<64&&++entries<300000);
    if(typeof x==='number')check(Number.isFinite(x)&&(!Number.isInteger(x)||Number.isSafeInteger(x)));
    if(!x||typeof x!=='object')return;
    for(const k of Object.keys(x)){
      check(!['__proto__','constructor','prototype'].includes(k));
      // Do not dereference external or embedded URI resources. GLB must be self-contained.
      check(k!=='uri','Les ressources doivent être intégrées au GLB.');
      if(k==='extensions'){
        check(x[k]&&typeof x[k]==='object'&&!Array.isArray(x[k]));
        for(const ext of Object.keys(x[k]))check(SAFE.has(ext)||(compressed&&ext===EXT),'Extension non prise en charge : '+ext);
      }
      walk(x[k],depth+1);
    }
  }
  for(const k of ['extensionsUsed','extensionsRequired'])if(doc[k]!==undefined){
    check(Array.isArray(doc[k])&&new Set(doc[k]).size===doc[k].length);
    for(const e of doc[k])check(SAFE.has(e)||(compressed&&e===EXT),'Extension non prise en charge : '+e);
  }
  walk(doc,0);
}
export function readGlb(input,limit=MAX){
  const u=input instanceof Uint8Array?input:new Uint8Array(input);
  checkSize(u.length,limit);
  const bounded=(n,min=0)=>integer(n,min,limit);
  const d=new DataView(u.buffer,u.byteOffset,u.byteLength);
  check(d.getUint32(0,true)===0x46546c67&&d.getUint32(4,true)===2&&d.getUint32(8,true)===u.length);
  const n=d.getUint32(12,true),p=20+n;
  check(integer(n,4,META)&&n%4===0&&p+8<=u.length&&d.getUint32(16,true)===0x4e4f534a);
  const doc=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(u.subarray(20,p)));
  const len=d.getUint32(p,true);
  check(len%4===0&&p+8+len===u.length&&d.getUint32(p+4,true)===0x004e4942);
  check(doc&&doc.asset?.version==='2.0'&&Array.isArray(doc.buffers)&&Array.isArray(doc.bufferViews)&&doc.bufferViews.length>0&&doc.bufferViews.length<=8192);
  const compressed=list(doc.extensionsUsed).includes(EXT);
  inspectJSON(doc,compressed);
  check(doc.buffers.length===(compressed?2:1)&&bounded(doc.buffers[0].byteLength,1)&&doc.buffers[0].byteLength<=len&&len-doc.buffers[0].byteLength<4);
  if(compressed){
    check(list(doc.extensionsRequired).includes(EXT)&&doc.buffers[1]?.extensions?.[EXT]?.fallback===true&&bounded(doc.buffers[1].byteLength,1),'GLB Meshopt non compatible avec la décompression locale.');
  }
  const bin=u.subarray(p+8,p+8+doc.buffers[0].byteLength);
  let total=0;
  for(const v of doc.bufferViews){
    check(v&&bounded(v.byteLength,1)&&bounded(v.byteOffset??0)&&integer(v.buffer,0,compressed?1:0));
    check((v.byteOffset??0)+v.byteLength<=doc.buffers[v.buffer].byteLength);
    total+=align(v.byteLength);check(total<=limit,`Le GLB décompressé dépasserait ${limit/MIB} Mio.`);
    const e=v.extensions?.[EXT];
    if(e){
      check(compressed&&v.buffer===1&&e.buffer===0&&bounded(e.byteOffset??0)&&bounded(e.byteLength,1)&&bounded(e.count,1)&&integer(e.byteStride,1,256)&&e.count*e.byteStride===v.byteLength);
      check(v.byteStride===undefined||v.byteStride===e.byteStride);
      check(e.filter===undefined||e.filter==='NONE','Compression avec filtre non prise en charge dans cet outil sans perte.');
      check(e.mode==='ATTRIBUTES'?e.byteStride%4===0:e.mode==='INDICES'?e.byteStride===2||e.byteStride===4:e.mode==='TRIANGLES'?(e.byteStride===2||e.byteStride===4)&&e.count%3===0:false);
      viewBytes(bin,e.byteOffset??0,e.byteLength);
    }else{
      check(v.buffer===0);viewBytes(bin,v.byteOffset??0,v.byteLength);
    }
  }
  return {doc,bin,compressed,byteLength:u.length};
}
function writeGlb(doc,parts,byteLength,limit){
  doc.buffers[0].byteLength=byteLength;
  const json=new TextEncoder().encode(JSON.stringify(doc)),meta=align(json.length),bin=align(byteLength),size=28+meta+bin;
  check(meta<=META,'Les métadonnées du GLB dépassent 4 Mio.');
  check(size<=limit,`Le GLB final dépasserait ${limit/MIB} Mio.`);
  const out=new Uint8Array(size),d=new DataView(out.buffer);
  d.setUint32(0,0x46546c67,true);d.setUint32(4,2,true);d.setUint32(8,size,true);
  d.setUint32(12,meta,true);d.setUint32(16,0x4e4f534a,true);
  out.fill(32,20,20+meta);out.set(json,20);
  d.setUint32(20+meta,bin,true);d.setUint32(24+meta,0x004e4942,true);
  for(const [offset,data] of parts)out.set(data,28+meta+offset);
  return out;
}
function decodedView(m,i){
  const v=m.doc.bufferViews[i],e=v.extensions?.[EXT];
  if(!e)return viewBytes(m.bin,v.byteOffset??0,v.byteLength);
  const bytes=new Uint8Array(v.byteLength);
  MeshoptDecoder.decodeGltfBuffer(bytes,e.count,e.byteStride,viewBytes(m.bin,e.byteOffset??0,e.byteLength),e.mode,'NONE');
  return bytes;
}
function plainDoc(doc){
  const d=copy(doc);
  d.buffers=d.buffers.slice(0,1);
  delete d.buffers[0].byteLength;
  for(const v of d.bufferViews){
    delete v.byteOffset;delete v.buffer;
    if(v.extensions?.[EXT]){delete v.extensions[EXT];if(!Object.keys(v.extensions).length)delete v.extensions}
  }
  for(const k of ['extensionsUsed','extensionsRequired'])if(d[k]?.includes(EXT)){
    d[k]=d[k].filter(x=>x!==EXT);if(!d[k].length)delete d[k];
  }
  return d;
}
function semanticJSON(doc){
  // Canonical property order is only for checking; actual metadata remains untouched.
  const norm=x=>Array.isArray(x)?x.map(norm):x&&typeof x==='object'?Object.fromEntries(Object.keys(x).sort().map(k=>[k,norm(x[k])])):x;
  return JSON.stringify(norm(plainDoc(doc)));
}
async function verify(before,after){
  await MeshoptDecoder.ready;
  check(semanticJSON(before.doc)===semanticJSON(after.doc),'Métadonnées, scènes, matériaux ou animations modifiés.');
  for(let i=0;i<before.doc.bufferViews.length;i++)check(equal(decodedView(before,i),decodedView(after,i)),'Données modifiées après décompression : bloc '+i);
}
const widths={SCALAR:1,VEC2:2,VEC3:3,VEC4:4,MAT2:4,MAT3:9,MAT4:16};
const sizes={5120:1,5121:1,5122:2,5123:2,5125:4,5126:4};
function layout(doc,i,view,accessors){
  if(view.extensions&&Object.keys(view.extensions).length)return null;
  if(list(doc.images).some(im=>im.bufferView===i))return null;
  if(view.target===34963){
    if(accessors.length!==1||accessors[0].type!=='SCALAR'||(accessors[0].byteOffset??0)!==0)return null;
    const stride=sizes[accessors[0].componentType];
    if((stride!==2&&stride!==4)||accessors[0].count*stride!==view.byteLength)return null;
    return {stride,mode:'INDICES'};
  }
  let stride=view.byteStride;
  if(stride===undefined){
    if(accessors.length!==1||(accessors[0].byteOffset??0)!==0)return null;
    const a=accessors[0];stride=widths[a.type]*sizes[a.componentType];
    if(a.count*stride!==view.byteLength)return null;
  }
  if(!integer(stride,4,256)||stride%4!==0||view.byteLength%stride!==0)return null;
  return {stride,mode:'ATTRIBUTES'};
}
export async function compressGlb(input,progress=()=>{},options={},limit=MAX){
  const effort=options.effort??'balanced';
  check(effort==='balanced'||effort==='maximum','Réglage de compression inconnu.');
  const compressAnimations=options.compressAnimations!==false;
  const m=readGlb(input,limit);
  if(m.compressed)return {bytes:null,reason:'Ce GLB est déjà compressé avec Meshopt.',originalBytes:m.byteLength,compressedBytes:m.byteLength,blocks:0};
  await Promise.all([MeshoptEncoder.ready,MeshoptDecoder.ready]);
  check(MeshoptEncoder.supported&&MeshoptDecoder.supported,'WebAssembly indisponible sur ce téléphone.');
  // Reject meaningful unreferenced bytes instead of silently discarding them.
  let end=0;
  const ranges=m.doc.bufferViews.map(v=>[v.byteOffset??0,(v.byteOffset??0)+v.byteLength]).sort((a,b)=>a[0]-b[0]);
  for(const [start,stop] of ranges){if(start>end)check(m.bin.subarray(end,start).every(x=>x===0),'Données binaires hors des blocs : compression refusée pour préserver le fichier.');end=Math.max(end,stop)}
  check(m.bin.subarray(end).every(x=>x===0),'Données binaires hors des blocs : compression refusée.');
  const doc=copy(m.doc),parts=[],accessorsByView=new Map(),animationViews=new Set();let physical=0,logical=0,blocks=0;
  if(!compressAnimations)for(const animation of list(doc.animations))for(const sampler of list(animation.samplers)){
    for(const id of [sampler.input,sampler.output]){
      const a=doc.accessors?.[id];
      if(a?.bufferView!==undefined)animationViews.add(a.bufferView);
      if(a?.sparse){animationViews.add(a.sparse.indices?.bufferView);animationViews.add(a.sparse.values?.bufferView)}
    }
  }
  for(const a of list(doc.accessors)){
    if(a.bufferView!==undefined){const items=accessorsByView.get(a.bufferView)??[];items.push(a);accessorsByView.set(a.bufferView,items)}
  }
  for(let i=0;i<doc.bufferViews.length;i++){
    const v=doc.bufferViews[i],data=decodedView(m,i),l=animationViews.has(i)?null:layout(doc,i,v,accessorsByView.get(i)??[]);
    let encoded=null;
    if(l&&data.length>=256){
      try{
        let result=MeshoptEncoder.encodeGltfBuffer(data,data.length/l.stride,l.stride,l.mode,0);
        // Try every supported effort, retaining the smallest exact v0 stream.
        // Encoding effort never reduces float precision or applies a filter.
        if(effort==='maximum'&&l.mode==='ATTRIBUTES')for(const level of [0,1,3]){
          const candidate=MeshoptEncoder.encodeVertexBufferLevel(data,data.length/l.stride,l.stride,level,0);
          if(candidate.length<result.length)result=candidate;
        }
        if(align(result.length)+192<align(data.length)){
          const test=new Uint8Array(data.length);
          MeshoptDecoder.decodeGltfBuffer(test,data.length/l.stride,l.stride,result,l.mode,'NONE');
          check(equal(data,test),'Le codec ne conserve pas les octets.');
          encoded=result;
        }
      }catch(e){if(e.message==='Le codec ne conserve pas les octets.')throw e;encoded=null}
    }
    if(encoded){
      v.buffer=1;v.byteOffset=logical;
      v.extensions={...v.extensions,[EXT]:{buffer:0,byteOffset:physical,byteLength:encoded.length,byteStride:l.stride,count:data.length/l.stride,mode:l.mode,filter:'NONE'}};
      logical+=align(data.length);parts.push([physical,encoded]);physical+=align(encoded.length);blocks++;
    }else{
      v.buffer=0;v.byteOffset=physical;parts.push([physical,data]);physical+=align(data.length);
    }
    if(i%16===0)progress(i+1,doc.bufferViews.length);
  }
  if(!blocks)return {bytes:null,reason:'Aucune réduction sûre supplémentaire.',originalBytes:m.byteLength,compressedBytes:m.byteLength,blocks:0};
  doc.buffers.push({byteLength:logical,extensions:{[EXT]:{fallback:true}}});
  doc.extensionsUsed=[...list(doc.extensionsUsed),EXT];doc.extensionsRequired=[...list(doc.extensionsRequired),EXT];
  const bytes=writeGlb(doc,parts,physical,limit);
  if(bytes.length>=m.byteLength)return {bytes:null,reason:'La copie compressée ne serait pas plus petite.',originalBytes:m.byteLength,compressedBytes:m.byteLength,blocks:0};
  await verify(m,readGlb(bytes,limit));progress(doc.bufferViews.length,doc.bufferViews.length);
  return {bytes,originalBytes:m.byteLength,compressedBytes:bytes.length,blocks};
}
export async function expandGlb(input,limit=MAX){
  // Preserve ordinary GLBs as-is; decode only the extension supported by this tool.
  const u=input instanceof Uint8Array?input:new Uint8Array(input);
  const raw=new DataView(u.buffer,u.byteOffset,u.byteLength);
  checkSize(u.length,limit);
  const n=raw.getUint32(12,true);check(integer(n,4,META)&&20+n<=u.length);
  const json=JSON.parse(new TextDecoder().decode(u.subarray(20,20+n)));
  if(!list(json.extensionsUsed).includes(EXT))return u;
  const m=readGlb(u,limit);await MeshoptDecoder.ready;check(MeshoptDecoder.supported);
  const d=plainDoc(m.doc);let len=0;
  for(const view of d.bufferViews){
    view.buffer=0;view.byteOffset=len;len+=align(view.byteLength);
  }
  // Validate total size before decoding. Keep at most one temporary decoded view.
  function* parts(){
    for(let i=0;i<d.bufferViews.length;i++)yield [d.bufferViews[i].byteOffset,decodedView(m,i)];
  }
  const bytes=writeGlb(d,parts(),len,limit);await verify(m,readGlb(bytes,limit));return bytes;
}
