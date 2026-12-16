import test from 'node:test';
import assert from 'node:assert/strict';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {MeshoptDecoder} from 'meshoptimizer';
import {compressGlb,expandGlb,readGlb,MOTION_GLB_LIMIT} from './lossless-glb.js';
import {inspect,writeGLB} from './studio/codec.js';
import {sampleBody,make,attach,measureSupport} from './studio/pipeline.js';

const align=n=>Math.ceil(n/4)*4;
function repack(doc,bin){
  const json=new TextEncoder().encode(JSON.stringify(doc)),meta=align(json.length),size=28+meta+align(bin.length);
  const bytes=new Uint8Array(size),d=new DataView(bytes.buffer);
  [0x46546c67,2,size,meta,0x4e4f534a].forEach((v,i)=>d.setUint32(i*4,v,true));
  bytes.fill(32,20,20+meta);bytes.set(json,20);
  d.setUint32(20+meta,align(bin.length),true);d.setUint32(24+meta,0x004e4942,true);bytes.set(bin,28+meta);
  return bytes;
}
function exactViews(a,b){
  const x=readGlb(a),y=readGlb(b);
  assert.equal(x.doc.bufferViews.length,y.doc.bufferViews.length);
  for(let i=0;i<x.doc.bufferViews.length;i++){
    const av=x.doc.bufferViews[i],bv=y.doc.bufferViews[i];
    assert.deepEqual(x.bin.subarray(av.byteOffset??0,(av.byteOffset??0)+av.byteLength),
      y.bin.subarray(bv.byteOffset??0,(bv.byteOffset??0)+bv.byteLength),'bufferView '+i);
  }
  for(const key of ['asset','accessors','meshes','materials','images','textures','samplers','nodes','skins','animations','scenes','scene','extras'])
    assert.deepEqual(x.doc[key],y.doc[key],key);
}
function animated(profile,ids){
  const sample=sampleBody(profile),source=inspect(sample.buffer),rig=attach(source,profile,{},sample);
  const project={profile,bones:rig.bones,support:measureSupport(source,rig,profile)};
  return writeGLB(source,rig,ids.map(id=>make(project,id,1,true)),false,profile);
}
for(const [profile,ids] of [['human',['idle','walk','run']],['dragon',['idle','fly','flap']]]){
  test('Compression GLB animé sans perte · '+profile,async()=>{
    const source=animated(profile,ids),original=inspect(source);
    const result=await compressGlb(source);
    assert.ok(result.bytes,'une réduction réelle doit être obtenue');
    assert.ok(result.compressedBytes<source.byteLength);
    const restored=await expandGlb(result.bytes);
    exactViews(source,restored);
    const decoded=inspect(restored.buffer);
    assert.deepEqual(decoded.pos,original.pos);assert.deepEqual(decoded.index,original.index);
    assert.deepEqual(decoded.bones,original.bones);assert.deepEqual(decoded.animations,original.animations);
    assert.ok(original.bones.length>=50);
    const loaded=await new GLTFLoader().setMeshoptDecoder(MeshoptDecoder).parseAsync(result.bytes.buffer,'');
    assert.deepEqual(loaded.animations.map(x=>x.name),ids);
    let skin;loaded.scene.traverse(o=>{if(o.isSkinnedMesh)skin=o});
    assert.equal(skin.skeleton.bones.length,original.bones.length);
    assert.equal((await compressGlb(result.bytes)).bytes,null);
    console.log(profile+': '+source.byteLength+' -> '+result.compressedBytes+' octets, '+result.blocks+' blocs vérifiés');
  })
}

test('Texture embarquée et métadonnées conservées octet pour octet',async()=>{
  const source=animated('human',['idle','walk']),m=readGlb(source);
  const image=new Uint8Array(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jT7sAAAAASUVORK5CYII=','base64'));
  const d=JSON.parse(JSON.stringify(m.doc)),offset=align(m.bin.length),bin=new Uint8Array(align(offset+image.length));
  bin.set(m.bin);bin.set(image,offset);
  d.images=[{bufferView:d.bufferViews.length,mimeType:'image/png',name:'Original'}];d.bufferViews.push({buffer:0,byteOffset:offset,byteLength:image.length});
  d.textures=[{source:0}];d.extras={project:'Texture intacte',custom:[1,2,3]};
  d.materials=d.materials??[{}];d.materials[0].pbrMetallicRoughness={...(d.materials[0].pbrMetallicRoughness??{}),baseColorTexture:{index:0}};
  d.buffers[0].byteLength=bin.length;
  const input=repack(d,bin),r=await compressGlb(input);
  assert.ok(r.bytes);const restored=await expandGlb(r.bytes);exactViews(input,restored);
  const c=readGlb(r.bytes),v=c.doc.bufferViews[c.doc.images[0].bufferView];
  assert.equal(v.buffer,0);assert.equal(v.extensions,undefined);
  assert.deepEqual(c.bin.subarray(v.byteOffset,v.byteOffset+v.byteLength),image);
});

test('Pas de faux gain; extensions inconnues et ressources externes refusées',async()=>{
  const doc={asset:{version:'2.0'},buffers:[{byteLength:12}],bufferViews:[{buffer:0,byteLength:12}],accessors:[{bufferView:0,componentType:5126,type:'VEC3',count:1}]};
  const source=repack(doc,new Uint8Array(12));assert.equal((await compressGlb(source)).bytes,null);
  assert.deepEqual(await expandGlb(source),source);
  await assert.rejects(compressGlb(repack({...doc,extensionsUsed:['VENDOR_unknown']},new Uint8Array(12))),/Extension/);
  await assert.rejects(compressGlb(repack({...doc,buffers:[{byteLength:12,uri:'https://example.invalid/a.bin'}]},new Uint8Array(12))),/intégrées/);
});

test('Le décodeur refuse taille, stride et filtre falsifiés avant allocation',async()=>{
  const r=await compressGlb(animated('human',['idle']));
  assert.ok(r.bytes);const m=readGlb(r.bytes);
  const change=fn=>{const d=JSON.parse(JSON.stringify(m.doc)),v=d.bufferViews.find(x=>x.extensions?.EXT_meshopt_compression);fn(v.extensions.EXT_meshopt_compression);return repack(d,m.bin)};
  await assert.rejects(expandGlb(change(e=>e.count=1000000000)));
  await assert.rejects(expandGlb(change(e=>e.byteStride=999)));
  await assert.rejects(expandGlb(change(e=>e.filter='EXPONENTIAL')));
});

test('Motion accepte plus de 64 Mio sans relever le plafond des autres ateliers',async()=>{
  const mib=1024*1024;
  assert.equal(MOTION_GLB_LIMIT,96*mib);
  const size=64*mib+4096;
  const doc={asset:{version:'2.0'},buffers:[{byteLength:size}],
    bufferViews:[{buffer:0,byteLength:64*mib},{buffer:0,byteOffset:64*mib,byteLength:4096}],
    accessors:[{bufferView:1,componentType:5126,type:'SCALAR',count:1024}]};
  const source=repack(doc,new Uint8Array(size));
  source[source.length-4097]=21;
  await assert.rejects(expandGlb(source),/64 Mio/);
  await assert.rejects(compressGlb(source),/64 Mio/);
  assert.equal(await expandGlb(source,MOTION_GLB_LIMIT),source);
  const {bytes}=await compressGlb(source,undefined,{},MOTION_GLB_LIMIT);
  assert.ok(bytes.length>64*mib&&bytes.length<source.length);
  const restored=await expandGlb(bytes,MOTION_GLB_LIMIT);
  const parsed=readGlb(restored,MOTION_GLB_LIMIT);
  assert.equal(parsed.bin.length,size);
  assert.equal(parsed.bin[64*mib-1],21);
  assert.ok(Buffer.from(parsed.bin.buffer,parsed.bin.byteOffset,parsed.bin.length)
    .equals(readGlb(source,MOTION_GLB_LIMIT).bin));
  await assert.rejects(expandGlb(new Uint8Array(MOTION_GLB_LIMIT+1),MOTION_GLB_LIMIT),/96 Mio/);
  await assert.rejects(expandGlb(source,Infinity));
});

test('Réglages maximum et animations intactes : précision inchangée et aucune promesse de gain fictif',async()=>{
  const source=animated('human',['idle','walk','run']);
  const balanced=await compressGlb(source,()=>{},{effort:'balanced'});
  const maximum=await compressGlb(source,()=>{},{effort:'maximum'});
  assert.ok(maximum.bytes.length<=balanced.bytes.length);
  exactViews(source,await expandGlb(maximum.bytes));
  const geometry=await compressGlb(source,()=>{},{effort:'maximum',compressAnimations:false});
  assert.ok(geometry.bytes);exactViews(source,await expandGlb(geometry.bytes));
  const model=readGlb(geometry.bytes);
  for(const animation of model.doc.animations)for(const sampler of animation.samplers)for(const index of [sampler.input,sampler.output]){
    const view=model.doc.bufferViews[model.doc.accessors[index].bufferView];
    assert.equal(view.extensions?.EXT_meshopt_compression,undefined,'Les blocs d’animation restent non compressés');
  }
  await assert.rejects(compressGlb(source,()=>{},{effort:'lossy'}),/inconnu/);
});
