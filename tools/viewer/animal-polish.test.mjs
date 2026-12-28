import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,LoopOnce,Quaternion,Vector3} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,writeGLB} from './studio/codec.js';
import {animalRig} from './studio/animal-rig.js';
import {animalDemo} from './studio/animal-demo.js';
import {animalClip} from './studio/animal-motions.js';

const motions=['idle','look','tail_wag','walk','run','sprint','jump'];
const range=values=>Math.max(...values)-Math.min(...values);

test('Les angles des pattes restent indépendants de l’échelle du squelette',()=>{
  const {pos,index}=inspect(animalDemo('quad'));
  const {bones}=animalRig(pos,index,'quad');
  for(const id of motions){
    const ref=animalClip(id,bones,'quad');
    for(const scale of [1e-9,1e6]){
      const scaled=bones.map(b=>({...b,translation:b.translation.map(x=>x*scale)}));
      const clip=animalClip(id,scaled,'quad');
      clip.tracks.forEach(({bone,path,values},i)=>{
        const base=ref.tracks[i].values;
        const unit=path==='translation'?scale:1;
        assert.ok(values.every((x,j)=>Math.abs(x/unit-base[j])<1e-5),id+' · '+bones[bone].name)
      })
    }
  }
  const flat=bones.map(b=>b.name==='HindPaw_L'?{...b,translation:[0,0,0]}:b);
  assert.throws(()=>animalClip('walk',flat,'quad'),/articulations des pattes/)
});

// Inspect the exported clips as a player would, including combined hip,
// spine, shoulder and neck rotations, and the final frame of each loop.
for(const profile of ['quad','beast']){
  test('Regard stabilisé, appuis et réception du saut après export · '+profile,async()=>{
    const source=inspect(animalDemo(profile));
    const rig=animalRig(source.pos,source.index,profile);
    const clips=motions.map(id=>animalClip(id,rig.bones,profile,{lift:false}));
    const bytes=writeGLB(source,rig,clips,false,profile);
    const {scene,animations}=await new GLTFLoader().parseAsync(bytes,'');
    const mixer=new AnimationMixer(scene);
    const paws=rig.bones.filter(b=>b.name.includes('Paw')).map(b=>b.name);
    const joints=[...paws,'Head','Chest','Hips'].map(name=>scene.getObjectByName(name));
    const pose=()=>Object.fromEntries(joints.map(o=>[o.name,o.getWorldPosition(new Vector3())]));
    const rest=pose();
    assert.equal(animations.length,motions.length);
    for(const animation of animations){
      const id=animation.name;
      const action=mixer.clipAction(animation);
      action.setLoop(LoopOnce,1).play();action.clampWhenFinished=true;
      const poses=Array.from(animation.tracks[0].times,t=>{mixer.setTime(t);return pose()});
      const amplitudes=(joint,axis)=>range(poses.map(p=>p[joint][axis]));
      for(const track of animation.tracks.filter(t=>t.name.endsWith('.quaternion'))){
        const q=new Quaternion(),prev=new Quaternion();
        for(let i=0;i<track.values.length;i+=4){
          q.fromArray(track.values,i).normalize();
          if(i)assert.ok(q.angleTo(prev)<.28,id+' · rotation brusque de '+track.name);
          prev.copy(q)
        }
        assert.ok(q.angleTo(prev.fromArray(track.values).normalize())<1e-5,id+' · raccord '+track.name)
      }
      if(['idle','look','tail_wag'].includes(id)){
        for(const k of paws)assert.ok(poses.every(p=>p[k].distanceTo(rest[k])<1e-5),id+' · patinage');
        assert.ok(amplitudes('Hips','x')>.02);
        if(id==='look')assert.ok(amplitudes('Head','x')>.25)
      }else if(id==='jump'){
        for(const k of paws)assert.ok(poses.every(p=>p[k].y>=rest[k].y-1e-5),k+' sous le sol');
        const landing=poses[Math.round((poses.length-1)*.77)];
        for(const side of ['_L','_R']){
          const fore='ForePaw'+side,hind='HindPaw'+side;
          assert.ok(landing[fore].distanceTo(rest[fore])<1e-5);
          assert.ok(landing[hind].y>rest[hind].y+.02)
        }
      }else{
        const ratio=amplitudes('Head','y')/amplitudes('Chest','y');
        assert.ok(ratio>0&&ratio<(id==='sprint'?.97:.8),id+' · oscillation de tête')
      }
      mixer.stopAllAction()
    }
  })
}
