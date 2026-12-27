import test from 'node:test';
import assert from 'node:assert/strict';
import validator from 'gltf-validator';
import {hasFaceTargets,faceCopy} from './studio/face-copy.js';
import {inspect} from './studio/codec.js';
import {readGlb} from './lossless-glb.js';

function fixture(edit=()=>{}){
  // Interleave base data and expression data at the view level. UVs must
  // not move when the unused views are removed and their IDs renumbered.
  const arrays=[
    new Float32Array([0,0,0,1,0,0,0,1,1]),new Float32Array([0,0,0,0,.2,0,0,.1,0]),
    new Float32Array([0,0,1,0,0,1]),new Float32Array([0,1]),new Float32Array([0,1])
  ];
  let length=0;
  const bufferViews=arrays.map(a=>{
    const byteOffset=length;length+=a.byteLength;
    return {buffer:0,byteOffset,byteLength:a.byteLength}
  });
  const attributes={POSITION:0,TEXCOORD_0:2};
  const d={asset:{version:'2.0'},scene:0,scenes:[{nodes:[0]}],nodes:[{mesh:0,weights:[0]}],
    buffers:[{byteLength:length}],bufferViews,
    accessors:arrays.map((_,bufferView)=>({bufferView,type:['VEC3','VEC3','VEC2','SCALAR','SCALAR'][bufferView],
      componentType:5126,count:bufferView<3?3:2})),
    materials:[{name:'Peau',pbrMetallicRoughness:{roughnessFactor:.8}}],
    meshes:[{weights:[0],extras:{targetNames:['eyeBlink'],info:'portrait'},primitives:[{attributes,material:0,targets:[{POSITION:1}]}]}],
    animations:[{name:'Blink',samplers:[{input:3,output:4}],channels:[{sampler:0,target:{node:0,path:'weights'}}]}]};
  Object.assign(d.accessors[0],{min:[0,0,0],max:[1,1,1]});
  edit(d,arrays);
  const text=new TextEncoder().encode(JSON.stringify(d)),meta=Math.ceil(text.length/4)*4;
  const out=new Uint8Array(28+meta+length),header=new DataView(out.buffer);
  [0x46546c67,2,out.length,meta,0x4e4f534a].forEach((v,i)=>header.setUint32(i*4,v,true));
  out.fill(32,20,20+meta);out.set(text,20);
  header.setUint32(20+meta,length,true);header.setUint32(24+meta,0x004e4942,true);
  arrays.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+meta+bufferViews[i].byteOffset));
  return out.buffer
}

test('Visage · copie neutre compacte, UV et matériau conservés, original inchangé',async()=>{
  const source=fixture(),before=source.slice(0);
  assert.ok(hasFaceTargets(source));
  assert.throws(()=>inspect(source));
  const result=await faceCopy(source),{doc,bin}=readGlb(result),{pos}=inspect(result);
  assert.deepEqual(source,before);
  assert.ok(result.byteLength<source.byteLength);
  assert.deepEqual([...pos],[0,0,0,1,0,0,0,1,1]);
  assert.equal(doc.meshes[0].weights,undefined);
  assert.equal(doc.nodes[0].weights,undefined);
  assert.deepEqual(doc.meshes[0].extras,{info:'portrait'});
  assert.equal(doc.animations,undefined);
  assert.equal(doc.materials[0].name,'Peau');
  assert.equal(doc.meshes[0].primitives[0].attributes.TEXCOORD_0,1);
  assert.deepEqual([...new Float32Array(bin.buffer,bin.byteOffset+doc.bufferViews[1].byteOffset,6)],[0,0,1,0,0,1]);
  assert.equal((await validator.validateBytes(new Uint8Array(result))).issues.numErrors,0);
  assert.equal(hasFaceTargets(result),false);
  assert.equal(await faceCopy(result),result)
});

test('Visage · refus des cibles, pistes, ressources et textures mal formées',async()=>{
  for(const edit of [
    d=>d.meshes[0].primitives[0].targets[0].POSITION=999,
    d=>d.meshes[0].weights=[0,1],
    d=>d.accessors[1].count=9,
    d=>d.accessors[1].byteOffset=8,
    d=>d.animations[0].channels[0].target.node=2,
    d=>d.animations[0].samplers[0].input=99,
    d=>d.buffers[0].uri='externe.bin',
    d=>d.images=[{bufferView:0,mimeType:'image/webp'}],
    (_,data)=>data[1][0]=NaN
  ])await assert.rejects(faceCopy(fixture(edit)))
});
