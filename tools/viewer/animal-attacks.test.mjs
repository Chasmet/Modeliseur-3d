import test from 'node:test';
import assert from 'node:assert/strict';
import {Vector3,Quaternion} from 'three';
import {animalRig} from './studio/animal-rig.js';
import {animalDemo} from './studio/animal-demo.js';
import {animalClip} from './studio/animal-motions.js';
import {attackNames} from './studio/animal-attacks.js';
import {inspect} from './studio/codec.js';

function rig(profile){
  const {pos,index}=inspect(animalDemo(profile));
  return animalRig(pos,index,profile).bones
}
// Forward kinematics on the exported channels, including the shared
// torso correction. Sampling the input curves alone would miss IK flips.
function trajectory(bones,clip){
  const frames=clip.tracks[0].times.length;
  const result=[];
  const q=new Quaternion(),prev=new Quaternion();
  for(let f=0;f<frames;f++){
    const points=bones.map(b=>new Vector3().fromArray(b.translation));
    const rotation=bones.map(()=>new Quaternion());
    for(const {bone,path,values} of clip.tracks){
      if(path==='translation')points[bone].fromArray(values,3*f);
      else{
        q.fromArray(values,4*f).normalize();rotation[bone].copy(q);
        if(f)assert.ok(q.angleTo(prev.fromArray(values,4*f-4).normalize())<.46,
          clip.name+' · rotation brusque de '+bones[bone].name+' à la trame '+f)
      }
    }
    const pose={};
    bones.forEach(({name,parent},i)=>{
      if(parent>=0){
        points[i].applyQuaternion(rotation[parent]).add(points[parent]);
        rotation[i].premultiply(rotation[parent])
      }
      pose[name]=points[i]
    });
    result.push(pose)
  }
  return result
}
for(const profile of ['quad','beast','bird','dragon']){
  test('Attaques au sol · appuis et trajectoires · '+profile,()=>{
    const bones=rig(profile);
    for(const id of Object.keys(attackNames(profile))){
      if(['talon_dive','air_strike'].includes(id))continue;
      const poses=trajectory(bones,animalClip(id,bones,profile));
      const first=poses[0],last=poses.at(-1),feet=Object.keys(first).filter(n=>n.includes('Paw'));
      for(const key of Object.keys(first))assert.ok(first[key].distanceTo(last[key])<.0001,id+' · '+key);
      const floor=poses.map(p=>Math.min(...feet.map(k=>p[k].y-first[k].y)));
      assert.ok(Math.min(...floor)>-.001,id);
      const pounce=id==='attack_melee'&&profile!=='bird';
      assert.ok(pounce?Math.max(...floor)>.25:Math.max(...floor)<.001,id);
      const forward=k=>Math.max(...poses.map(p=>p[k].z-first[k].z));
      if(id==='claw'){
        assert.ok(forward('ForePaw_L')>.65&&forward('ForePaw_R')<.001);
        assert.ok(Math.max(...poses.map(p=>p.ForePaw_L.y-first.ForePaw_L.y))>.35)
      }
      if(id==='bite'||id==='attack_melee')assert.ok(forward('Head')>.15);
      if(id==='charge')assert.ok(forward('Head')>.35&&forward('ForePaw_R')>.35);
      if(id==='wing_slap')assert.ok(forward('WingTip_L')>forward('WingTip_R')+.25);
      if(id==='tail_sweep'){
        const side=poses.map(p=>p.TailTip.x);
        assert.ok(Math.max(...side)>.4&&Math.min(...side)<-.4)
      }
    }
  })
}
function legacy(bones){
  const keep=bones.filter(b=>!b.name.startsWith('WingWrist'));
  return keep.map(b=>{
    const p=bones[b.parent];
    if(!p||keep.includes(p))return {...b,parent:keep.indexOf(p)};
    return {...b,parent:keep.indexOf(bones[p.parent]),translation:b.translation.map((v,i)=>v+p.translation[i])}
  })
}
test('Piqué · déploiement des pattes et raccord au vol plané sur les deux générations d’ailes',()=>{
  for(const [profile,id,foot] of [['bird','talon_dive','HindPaw_L'],['dragon','air_strike','ForePaw_L']]){
    const current=rig(profile);
    for(const bones of [current,legacy(current)]){
      const clip=animalClip(id,bones,profile),glide=animalClip('glide',bones,profile);
      const poses=trajectory(bones,clip);
      assert.ok(poses[Math.round(poses.length*.52)][foot].z-poses[0][foot].z>.5);
      clip.tracks.forEach(({values,path},i)=>{
        const n=path==='translation'?3:4;
        for(let k=0;k<n;k++){
          const start=glide.tracks[i].values[k];
          assert.ok(Math.abs(start-values[k])<.0001&&Math.abs(start-values.at(k-n))<.0001)
        }
      })
    }
  }
});
