import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,Vector3,LoopOnce} from 'three';
import validator from 'gltf-validator';
import {sampleBody,make,attach} from './studio/pipeline.js';
import {inspect,writeGLB} from './studio/codec.js';
import {verifyExport,withTrajectory} from './studio/living/export.js';

const fixture=sampleBody('quad'),m=inspect(fixture.buffer),rig=attach(m,'quad',{},fixture);
const clips=['walk','idle'].map(id=>({...make({profile:'quad',bones:rig.bones,lift:true},id),name:'Sync · '+id}));
const original=writeGLB(m,rig,clips,true,'quad');
const frames=[
  {t:10,x:2,y:0,z:-2,yaw:0,action:'walk',localTime:.1},
  {t:10.5,x:3,y:.1,z:-2,yaw:.3,action:'walk',localTime:.18},
  {t:11,x:4,y:.2,z:0,yaw:Math.PI/2,action:'idle',localTime:.37}
];
const offset=[-1,.25,.5];
async function valid(bytes){
  const {issues}=await validator.validateBytes(new Uint8Array(bytes));
  assert.equal(issues.numErrors,0,JSON.stringify(issues.messages));
}
function vertexAt(asset,index,time){
  const mixer=new AnimationMixer(asset.scene);
  const a=mixer.clipAction(asset.animations[index]).setLoop(LoopOnce,1).play();
  a.clampWhenFinished=true;
  mixer.update(time);asset.scene.updateMatrixWorld(true);
  let sample;
  asset.scene.traverse(mesh=>{
    if(mesh.isSkinnedMesh)sample=mesh.getVertexPosition(3,new Vector3()).applyMatrix4(mesh.matrixWorld)
  });
  mixer.stopAllAction();mixer.uncacheRoot(asset.scene);
  return sample
}

test('Décor vivant · le trajet rejoue le mouvement des os, le pivot et le déplacement en unités du GLB',async()=>{
  const before=original.slice(0),saved=withTrajectory(original,frames,2,offset);
  assert.deepEqual(original,before);
  await valid(saved);
  const {asset,report}=await verifyExport(saved,m);
  assert.match(report,/3 animation/);
  assert.deepEqual(asset.animations.map(c=>c.name),['Sync · walk','Sync · idle','Trajet']);
  assert.equal(asset.animations[2].duration,1);
  const expected=vertexAt(asset,1,.37).add(new Vector3(...offset))
    .applyAxisAngle(new Vector3(0,1,0),Math.PI/2).sub(new Vector3(...offset)).add(new Vector3(1,.1,1));
  assert.ok(expected.distanceTo(vertexAt(asset,2,1))<1e-5);
  assert.ok(vertexAt(asset,0,.1).distanceTo(vertexAt(asset,2,0))<1e-5);
  const again=withTrajectory(saved,frames,2);
  assert.deepEqual(inspect(again).animations,['Sync · walk','Sync · idle','Trajet','Trajet 2']);
  await valid(again)
});

test('Décor vivant · la trajectoire fonctionne aussi en animation de nœud sans armature',async()=>{
  const saved=withTrajectory(fixture.buffer,frames,1);
  await valid(saved);
  const {asset}=await verifyExport(saved);
  assert.equal(asset.animations[0].name,'Trajet');
  assert.equal(asset.animations[0].tracks.length,2);
  const more=withTrajectory(saved,frames.map(f=>({...f,action:'Trajet'})),1);
  assert.equal((await verifyExport(more)).asset.animations.length,2)
});

test('Décor vivant · les copies altérées ou les captures invalides sont bloquées',async()=>{
  assert.throws(()=>withTrajectory(original,[frames[0],frames[0]],2),/instants/);
  assert.throws(()=>withTrajectory(original,frames,0),/Échelle/);
  assert.throws(()=>withTrajectory(original,frames.map(f=>({...f,x:NaN})),2),/Trajet/);
  assert.throws(()=>withTrajectory(original,[frames[0]],1),/positions/);
  assert.throws(()=>withTrajectory(original,Array(3602).fill(frames[0]),2),/positions/);
  await assert.rejects(verifyExport(original.slice(0,-8)));
  await assert.rejects(verifyExport(fixture.buffer),/Aucune animation/);
  const changed=inspect(fixture.buffer.slice(0));
  changed.pos[0]+=.001;
  await assert.rejects(verifyExport(original,changed),/sommets/);
  const lost=inspect(fixture.buffer.slice(0));
  lost.doc.materials[0].alphaMode='BLEND';
  await assert.rejects(verifyExport(original,lost),/matériaux/);
});

test('Décor vivant · une capture complète de deux minutes conserve les 3 601 positions sans saut de cap',async()=>{
  const frames=Array.from({length:3601},(_,i)=>({
    t:i/30,x:i/300,y:.1*Math.sin(i/120),z:0,yaw:i%2?Math.PI-.01:-Math.PI+.01,action:'walk',localTime:(i%30)/30
  }));
  const saved=withTrajectory(original,frames,1);
  const {asset}=await verifyExport(saved,m);
  const clip=asset.animations[2],spin=clip.tracks[1].values;
  assert.equal(clip.duration,120);
  assert.equal(clip.tracks[0].times.length,3601);
  for(let i=4;i<spin.length;i+=4)assert.ok(spin[i+1]*spin[i-3]+spin[i+3]*spin[i-1]>.99);
});
