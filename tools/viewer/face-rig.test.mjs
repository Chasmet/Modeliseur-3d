import test from 'node:test';
import assert from 'node:assert/strict';
import {Vector3} from 'three';
import {faceLandmarks,faceRig} from './studio/face-rig.js';
import {faceDemo} from './studio/face-demo.js';
import {inspect,writeGLB} from './studio/codec.js';

function positions(bones){
  const world=[],out={};
  for(const [i,{name,parent,translation}] of bones.entries()){
    const v=new Vector3(...translation);
    if(parent>=0)v.add(world[parent]);
    world[i]=v;out[name]=v
  }
  return out
}

test('Visage · analyse d’un buste statique, coordonnées locales et copie GLB',()=>{
  const mesh=inspect(faceDemo().buffer);
  assert.equal(mesh.bones.length,0);
  const a=faceLandmarks(mesh.pos),r=faceRig(mesh.pos,mesh.index);
  const p=positions(r.bones);
  assert.ok(Math.abs(p.Eye_R.x+.5)<.2&&Math.abs(p.Eye_R.y-3.15)<.28);
  assert.ok(Math.abs(p.LipTop.y-2.24)<.28);
  assert.equal(r.bones[r.bones.find(b=>b.name==='LipBottom').parent].name,'Jaw');
  assert.equal(r.bones[r.bones.find(b=>b.name==='HairTip_L').parent].name,'HairSide_L');
  const moved=mesh.pos.map((v,k)=>v*2.7+[1,-5,2][k%3]);
  const b=faceLandmarks(moved);
  for(const key of Object.keys(a))assert.ok(Math.abs(a[key]-b[key])<.002,key);
  const copy=inspect(writeGLB(mesh,r,[],false,'face'));
  assert.deepEqual(copy.pos,mesh.pos);assert.deepEqual(copy.index,mesh.index);
  assert.equal(copy.doc.asset.extras.sync30Profile,'face');
  assert.deepEqual(copy.bones.map(b=>b.name),r.bones.map(b=>b.name));
  const mass=new Float64Array(r.bones.length);
  for(let i=0;i<r.joints.length;i+=4){
    let sum=0;
    for(let k=i;k<i+4;k++){
      assert.ok(r.joints[k]<mass.length&&r.weights[k]>=0&&r.weights[k]<=1);
      mass[r.joints[k]]+=r.weights[k];sum+=r.weights[k]
    }
    assert.ok(Math.abs(1-sum)<.00001)
  }
  r.bones.forEach((v,i)=>{if(v.name!=='Root')assert.ok(mass[i]>0,v.name)})
});

test('Visage · corps entier, repères manuels, protection des jambes, doublons UV',()=>{
  const pos=new Float32Array([
    -3,0,-1,3,0,1,-1,3,0,0,7,0,
    .5,9,.5,-.5,9,.5,.5,9,.5,.5,9.095,.5,
    0,10,0,0,8.05,.51,.51,9.22,.55,.13,8.43,.68,
    1.24,8.47,-.5,0,8.93,-1
  ]);
  const index=new Uint16Array([0,1,2,2,3,4,4,5,6,6,7,8,8,9,10,10,11,12,12,13,0]);
  const adjust={centerX:.5,eyeY:.9,mouthY:.805,hairline:.978,eyeSpan:1/6,eyeDepth:.75};
  const r=faceRig(pos,index,adjust),p=positions(r.bones);
  assert.ok(p.Eye_L.distanceTo(new Vector3(.5,9,.5-.186))<.001);
  assert.ok(Math.abs(p.LipTop.y-8.105)<.00001);
  const weights=i=>Object.fromEntries(Array.from({length:4},(_,j)=>j+4*i)
    .filter(j=>r.weights[j]>0).map(j=>[r.bones[r.joints[j]].name,r.weights[j]]));
  for(let i=0;i<3;i++)assert.deepEqual(weights(i),{Root:1});
  assert.deepEqual(weights(4),weights(6));
  assert.ok(weights(4).Eye_L>.5&&weights(5).Eye_R>.5);
  assert.ok(weights(7).LidTop_L>0);
  assert.ok(weights(9).LipTop>0&&weights(10).Brow_L>0&&weights(11).Nose_L>0);
  assert.ok(weights(12).HairSide_L>0&&!weights(13).Eye_L);
  const bald=faceRig(pos,index,{...adjust,faceHair:0});
  assert.ok(!bald.joints.some((i,k)=>bald.weights[k]&&bald.bones[i].name.startsWith('Hair')))
});

test('Visage · refus des formes plates et triangles impossibles',()=>{
  assert.throws(()=>faceLandmarks(new Float32Array(24)),/volume/);
  const pos=new Float32Array([0,0,0,1,1,1,0,1,1,0,0,1]);
  assert.throws(()=>faceRig(pos,new Uint16Array([0,1,4])),/Triangle/);
  pos[0]=NaN;
  assert.throws(()=>faceRig(pos,new Uint16Array([0,1,2])),/volume/)
});
