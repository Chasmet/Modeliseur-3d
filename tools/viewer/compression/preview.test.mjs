import test from 'node:test';
import assert from 'node:assert/strict';
import * as THREE from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {MeshoptDecoder} from 'meshoptimizer';
import {inspectPlayback,sampleClipTimes,inspectPreviewTextures} from './preview.js';
import {inspect,writeGLB} from '../studio/codec.js';
import {sampleBody,make,attach,measureSupport} from '../studio/pipeline.js';
import {compressGlb} from '../lossless-glb.js';

const noWait=async()=>{};
const pose=root=>{
  const result=[];
  root.traverse(node=>result.push([node.name,node.position.toArray(),node.quaternion.toArray(),node.scale.toArray(),node.morphTargetInfluences?.slice()]));
  return result;
};
async function fixture(profile,ids){
  const sample=sampleBody(profile),source=inspect(sample.buffer),rig=attach(source,profile,{},sample);
  const project={profile,bones:rig.bones,support:measureSupport(source,rig,profile)};
  const bytes=writeGLB(source,rig,ids.map(id=>make(project,id,1,true)),false,profile);
  return {bytes,loader:new GLTFLoader().setMeshoptDecoder(MeshoptDecoder)};
}
for(const [profile,ids] of [['human',['idle','walk','run']],['dragon',['idle','fly','flap']]]){
  test('Lecteur Compression : poses et squelette du '+profile+' original puis compressé',async()=>{
    const {bytes,loader}=await fixture(profile,ids);
    const compressed=await compressGlb(bytes);
    assert.ok(compressed.bytes);
    for(const input of [bytes,compressed.bytes]){
      const gltf=await loader.parseAsync(input instanceof ArrayBuffer?input:input.buffer,'');
      const originalPose=pose(gltf.scene);
      const result=await inspectPlayback(gltf.scene,gltf.animations,{expectedAnimations:ids.length,yieldTask:noWait});
      assert.equal(result.ok,true,result.errors.join('\n'));
      assert.equal(result.skeletons,1);
      assert.equal(result.animations.length,ids.length);
      assert.deepEqual(result.animations.map(a=>a.name),ids);
      assert.ok(result.sampledFrames>=ids.length*3);
      assert.ok(result.sampledVertices>=result.sampledFrames*3);
      assert.equal(result.checks.find(c=>c.id==='runtime-sampling').status,'warn');
      assert.deepEqual(pose(gltf.scene),originalPose,'le test restaure la pose originale');
    }
  });
}

test('Le test technique refuse les animations perdues par le lecteur',async()=>{
  const root=new THREE.Group();
  const result=await inspectPlayback(root,[],{expectedAnimations:1,yieldTask:noWait});
  assert.equal(result.ok,false);
  assert.equal(result.checks.find(c=>c.id==='runtime-animations').status,'fail');
  assert.match(result.errors.join(' '),/0 animation.*1/);
});

test('Une piste sans cible ne reçoit pas une validation positive',async()=>{
  const root=new THREE.Group();
  const clip=new THREE.AnimationClip('Manquante',1,[new THREE.VectorKeyframeTrack('Absent.position',[0,1],[0,0,0,1,1,1])]);
  const result=await inspectPlayback(root,[clip],{expectedAnimations:1,yieldTask:noWait});
  assert.equal(result.ok,false);
  assert.match(result.errors.join(' '),/Cible.*introuvable/);
});

test('Les valeurs non finies sont détectées même hors des instants échantillonnés',async()=>{
  const root=new THREE.Group(),node=new THREE.Object3D();node.name='Personnage';root.add(node);
  const times=Float32Array.from({length:100},(_,i)=>i/99),values=new Float32Array(300);
  values[51]=Infinity;
  const clip=new THREE.AnimationClip('Corrompue',1,[new THREE.VectorKeyframeTrack('Personnage.position',times,values)]);
  const result=await inspectPlayback(root,[clip],{yieldTask:noWait});
  assert.equal(result.ok,false);
  assert.match(result.errors.join(' '),/non finies/);
  assert.deepEqual(node.position.toArray(),[0,0,0]);
});

test('Les déformations morphologiques sont évaluées et restaurées',async()=>{
  const geometry=new THREE.BufferGeometry();
  geometry.setAttribute('position',new THREE.Float32BufferAttribute([0,0,0,1,0,0,0,1,0],3));
  geometry.morphAttributes.position=[new THREE.Float32BufferAttribute([0,0,0,2,0,0,0,2,0],3)];
  const mesh=new THREE.Mesh(geometry,new THREE.MeshBasicMaterial());mesh.name='Morph';mesh.updateMorphTargets();
  mesh.morphTargetInfluences[0]=.2;
  const root=new THREE.Group();root.add(mesh);
  const clip=new THREE.AnimationClip('Morphologie',1,[new THREE.NumberKeyframeTrack('Morph.morphTargetInfluences',[0,1],[0,1])]);
  const result=await inspectPlayback(root,[clip],{yieldTask:noWait});
  assert.equal(result.ok,true,result.errors.join(' '));
  assert.equal(result.skeletons,0);
  assert.equal(result.checks.find(c=>c.id==='runtime-skeleton').status,'na');
  assert.deepEqual(mesh.morphTargetInfluences,[.2]);
  assert.ok(result.sampledVertices>=9);
});

test('Le contrôle du squelette détecte une matrice de liaison invalide',async()=>{
  const {bytes,loader}=await fixture('human',['idle']);
  const gltf=await loader.parseAsync(bytes,'');
  gltf.scene.traverse(node=>{if(node.isSkinnedMesh)node.skeleton.boneInverses[0].elements[0]=NaN});
  const result=await inspectPlayback(gltf.scene,gltf.animations,{yieldTask:noWait});
  assert.equal(result.ok,false);
  assert.match(result.errors.join(' '),/liaison.*invalide/);
});

test('L’échantillonnage reste borné avec de nombreuses clés',()=>{
  const times=Float32Array.from({length:10000},(_,i)=>i/9999),values=new Float32Array(30000);
  const clip=new THREE.AnimationClip('Longue',1,[new THREE.VectorKeyframeTrack('Node.position',times,values)]);
  const selected=sampleClipTimes(clip);
  assert.ok(selected.length<=12);
  for(const time of [0,.5,1])assert.ok(selected.includes(time));
  assert.deepEqual([...selected].sort((a,b)=>a-b),selected);
});

function previewImages(images){
  let length=0;
  const views=images.map(({data})=>{const view={buffer:0,byteOffset:length,byteLength:data.length};length+=data.length;return view});
  const bin=new Uint8Array(length);
  images.forEach(({data},i)=>bin.set(data,views[i].byteOffset));
  return {bin,doc:{bufferViews:views,images:images.map(({mime},i)=>({bufferView:i,mimeType:mime})),textures:images.map((_,source)=>({source}))}};
}
function pngHeader(width,height){
  const data=Uint8Array.from(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jT7sAAAAASUVORK5CYII=','base64'));
  const view=new DataView(data.buffer);view.setUint32(16,width,false);view.setUint32(20,height,false);
  return {data,mime:'image/png'};
}
test('Les dimensions PNG sont limitées avant tout décodage de texture',()=>{
  assert.equal(inspectPreviewTextures(previewImages([pngHeader(2048,2048)])).pixels,2048*2048);
  assert.throws(()=>inspectPreviewTextures(previewImages([pngHeader(8193,1)])),/8 192/);
  assert.throws(()=>inspectPreviewTextures(previewImages([pngHeader(5000,5000),pngHeader(5000,5000)])),/32 millions/);
  assert.equal(inspectPreviewTextures(previewImages([pngHeader(4000,4000),pngHeader(4000,4000)])).pixels,32_000_000);
});
test('Les dimensions JPEG et WebP utilisent leurs en-têtes natifs',()=>{
  const jpeg=Uint8Array.from([255,216,255,192,0,11,8,0,100,0,200,1,1,17,0,255,218]);
  assert.equal(inspectPreviewTextures(previewImages([{data:jpeg,mime:'image/jpeg'}])).pixels,20_000);
  const webp=new Uint8Array(30),view=new DataView(webp.buffer);
  webp.set(new TextEncoder().encode('RIFF'));view.setUint32(4,22,true);webp.set(new TextEncoder().encode('WEBPVP8X'),8);view.setUint32(16,10,true);
  webp[24]=99;webp[27]=199;
  assert.equal(inspectPreviewTextures(previewImages([{data:webp,mime:'image/webp'}])).pixels,20_000);
  webp[20]=2;
  assert.throws(()=>inspectPreviewTextures(previewImages([{data:webp,mime:'image/webp'}])),/WebP animé/);
  jpeg[9]=0x20;jpeg[10]=0x01;
  assert.throws(()=>inspectPreviewTextures(previewImages([{data:jpeg,mime:'image/jpeg'}])),/8 192/);
});
test('Une texture mal formée ou nécessitant un décodeur absent ne reçoit pas de feu vert',()=>{
  assert.throws(()=>inspectPreviewTextures(previewImages([{data:new Uint8Array(33),mime:'image/png'}])),/PNG illisible/);
  const ktx=previewImages([{data:new Uint8Array(50),mime:'image/ktx2'}]);
  ktx.doc.extensionsRequired=['KHR_texture_basisu'];ktx.doc.textures=[{extensions:{KHR_texture_basisu:{source:0}}}];
  assert.throws(()=>inspectPreviewTextures(ktx),/décodeur requis/);
});
