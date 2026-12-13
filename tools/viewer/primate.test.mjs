import test from 'node:test';
import assert from 'node:assert/strict';
import {Vector3,Quaternion} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {bipedDemo} from './studio/biped-demo.js';
import {inspect,writeGLB} from './studio/codec.js';
import {catalogue,importedProfile} from './studio/profiles.js';
import {makeClip,floorSamples,primateMetrics} from './studio/motions.js';

const {rig,buffer}=bipedDemo('ape'),raw=inspect(buffer);
const {bones,joints,weights}=rig,profile='ape';
const support=floorSamples(raw.pos,joints,weights,bones);
const options={profile,support},metrics=primateMetrics(bones),cat=catalogue(profile);
const ids='idle walk run sprint jump crouch crouch_walk walk_back land hit look dodge dodge_left dodge_right grab hang swing brachiate climb drop attack_melee chest_beat ground_slam'.split(' ');
const clips=Object.fromEntries(ids.map(id=>[id,makeClip(id,bones,options)]));
const sides=['_R','_L'];

// Forward kinematics on actual glTF tracks, independent from the IK solver.
function frames({tracks}){
  const pos=[],rot=[];
  for(const t of tracks)(t.path==='translation'?pos:rot)[t.bone]=t.values;
  return Array.from(tracks[0].times,(_,f)=>{
    const p=[],q=[],result={};
    bones.forEach(({name,parent,translation,rotation},i)=>{
      const x=new Vector3(),r=new Quaternion();
      pos[i]?x.fromArray(pos[i],f*3):x.fromArray(translation);
      if(rot[i])r.fromArray(rot[i],f*4);
      else if(rotation)r.fromArray(rotation);
      if(parent>=0){x.applyQuaternion(q[parent]).add(p[parent]);r.premultiply(q[parent])}
      p[i]=x;q[i]=r;result[name]=x;
    });
    return result;
  });
}
function joined(a,b){
  for(const track of clips[a].tracks){
    const other=clips[b].tracks.find(t=>t.bone===track.bone&&t.path===track.path);
    const pos=track.path==='translation',C=pos?Vector3:Quaternion;
    const x=new C().fromArray(track.values,track.values.length-(pos?3:4));
    const y=new C().fromArray(other.values);
    assert.ok((pos?x.distanceTo(y):x.normalize().angleTo(y.normalize()))<1e-5,
      a+' → '+b+' · '+bones[track.bone].name);
  }
}
test('Singe · GLB réimportable, poses raccordées et bras sans retournement',async()=>{
  for(const id of ids){
    assert.ok(cat.ids.includes(id));
    if(cat.cyclic.has(id))joined(id,id);
    for(const {path,values} of clips[id].tracks){
      assert.ok(values.every(Number.isFinite));
      if(path==='rotation')for(let k=4;k<values.length;k+=4){
        const q=new Quaternion().fromArray(values,k);
        assert.ok(Math.abs(1-q.length())<1e-5);
        assert.ok(q.angleTo(new Quaternion().fromArray(values,k-4))<.6,id);
      }
    }
  }
  for(const id of ['jump','crouch','land','look','hit','dodge','dodge_left','dodge_right','attack_melee','chest_beat','ground_slam']){
    joined('idle',id);joined(id,'idle');
  }
  joined('idle','grab');joined('grab','hang');joined('hang','swing');joined('swing','drop');joined('drop','idle');
  const bytes=writeGLB(raw,rig,Object.values(clips),false,profile);
  const reopened=inspect(bytes);
  assert.equal(importedProfile(reopened),profile);
  assert.deepEqual(reopened.animations,ids);
  assert.deepEqual(reopened.pos,raw.pos);
  const parsed=await new GLTFLoader().parseAsync(bytes,'');
  assert.ok(parsed.animations.every(a=>a.validate()));
  assert.throws(()=>makeClip('grab',bones,{profile:'human'}));
});

test('Singe · mains ancrées pendant le balancement et changement de prise alterné',()=>{
  const hold=frames(clips.hang)[0];
  for(const id of ['hang','swing','brachiate','climb']){
    const poses=frames(clips[id]),n=poses.length-1,axis=id==='climb'?'y':'z';
    const travel=metrics[id]||0;
    for(const side of sides){
      const key='Hand'+side;
      const start=id==='climb'||id==='brachiate'?Math.round(n*(side==='_L'?.5:0)):0;
      const count=travel?Math.floor(n*.53):n;
      const first=poses[start][key];
      if(!travel)assert.ok(first.distanceTo(hold[key])<1e-5);
      for(let i=1;i<=count;i++){
        const point=poses[(start+i)%n][key].clone();
        point[axis]+=travel*i/n;
        assert.ok(point.distanceTo(first)<.001,id+' '+key+' '+i);
      }
    }
    if(id==='swing'){
      const depth=poses.map(p=>p.Hips.z);
      assert.ok(Math.max(...depth)-Math.min(...depth)>1);
    }
  }
});

test('Singe · la vitesse de la manette compense le recul des mains et des pieds',()=>{
  for(const id of ['walk','run','sprint','walk_back','crouch_walk']){
    const poses=frames(clips[id]),n=poses.length-1;
    const stride=metrics[id]/n;
    for(const limb of ['Foot','Hand'])for(const side of sides){
      const key=limb+side;
      let contacts=0;
      for(let i=1;i<=n;i++){
        const d=poses[i][key].clone().sub(poses[i-1][key]);
        d.z+=stride;
        if(d.length()<.0001)contacts++;
      }
      assert.ok(contacts>n*.22&&contacts<n*.76,id+' '+key);
    }
  }
  const jump=frames(clips.jump),flat=frames(makeClip('jump',bones,{...options,lift:false}));
  const mid=Math.floor(jump.length*.5);
  assert.ok(jump[mid].Hips.y-flat[mid].Hips.y>.33);
});

test('Singe · métriques adaptées aux GLB désaxés et aux unités du fichier',()=>{
  const shifted=bones.map(b=>({...b,translation:b.translation.map((d,i)=>d*50+(b.parent<0?[24,9,-11][i]:0))}));
  const next=primateMetrics(shifted);
  for(const [key,value] of Object.entries(metrics)){
    const offset=({centerX:24,branchY:9,branchZ:-11,trunkZ:-11})[key]||0;
    assert.ok(Math.abs(next[key]-value*50-offset)<1e-5,key);
  }
});
