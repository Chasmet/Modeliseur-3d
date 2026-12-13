import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,LoopOnce,Quaternion,SphereGeometry,Vector3} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,writeGLB} from './studio/codec.js';
import {isMarine,marineProfiles,marineCatalogue,marineDemo,marineRig,marineFits,marineClip} from './studio/marine.js';

function countWeights({bones,joints,weights}){
  const mass=new Float64Array(bones.length);
  for(let i=0;i<joints.length;i+=4){
    let sum=0;
    for(let k=i;k<i+4;k++){
      assert.ok(joints[k]<bones.length&&weights[k]>=0&&weights[k]<=1);
      mass[joints[k]]+=weights[k];sum+=weights[k]
    }
    assert.ok(Math.abs(1-sum)<.00001)
  }
  return mass
}
function movement(track){
  const {values}=track;
  return values.some((v,i)=>Math.abs(v-values[i%4])>.0001)
}
for(const profile of Object.keys(marineProfiles)){
  test('Anatomie et nage après export GLB · '+profile,async()=>{
    assert.ok(isMarine(profile));
    const {ids,cyclic,packs}=marineCatalogue(profile);
    for(const id of ['sprint','attack_melee','swim','swim_dive','swim_idle','rise','turn_left','turn_right','dodge_left','dodge_right'])assert.ok(ids.includes(id));
    for(const list of Object.values(packs))for(const id of list.split(' '))assert.ok(ids.includes(id));
    const m=inspect(marineDemo(profile));
    assert.equal(m.bones.length,0);
    const rig=marineRig(m.pos,m.index,profile);
    const mass=countWeights(rig);
    assert.ok(rig.bones.length>=50);
    const clips=ids.map(id=>marineClip(id,rig.bones,profile));
    const active=new Set();
    for(const c of clips)for(const tr of c.tracks){
      if(tr.path==='rotation'&&movement(tr))active.add(tr.bone);
      if(cyclic.has(c.name)){
        const n=tr.path==='rotation'?4:3;
        for(let i=0;i<n;i++)assert.ok(Math.abs(tr.values[i]-tr.values.at(i-n))<1e-5,c.name+' · boucle')
      }
    }
    rig.bones.forEach((b,i)=>{
      assert.ok(active.has(i),b.name+' immobile');
      assert.ok(mass[i]>.01,b.name+' sans influence')
    });
    const data=writeGLB(m,rig,clips,false,profile),decoded=inspect(data);
    assert.ok(marineFits(decoded.bones,profile));assert.equal(decoded.doc.asset.extras.sync30Profile,profile);
    assert.deepEqual(decoded.animations,ids);
    assert.deepEqual(decoded.index,m.index);assert.deepEqual(decoded.pos,m.pos);
    const swim=marineClip('swim',decoded.bones,profile,{speed:2,lift:false});
    const second=inspect(writeGLB(decoded,null,[swim],true,profile));
    assert.equal(second.animations.length,ids.length);
    const {scene,animations}=await new GLTFLoader().parseAsync(data,'');
    const mixer=new AnimationMixer(scene);
    let skin;
    scene.traverse(o=>{if(o.isSkinnedMesh)skin=o});
    const sample=(id,t)=>{
      const action=mixer.clipAction(animations.find(a=>a.name===id));
      mixer.stopAllAction();
      action.reset().setLoop(LoopOnce,1).play();action.clampWhenFinished=true;
      mixer.update(t*action.getClip().duration);
      scene.updateMatrixWorld(true);skin.skeleton.update()
    };
    const position=name=>scene.getObjectByName(name).getWorldPosition(new Vector3());
    const direction=()=>new Vector3(0,0,1).applyQuaternion(scene.getObjectByName('Hips').getWorldQuaternion(new Quaternion()));
    assert.ok(animations.find(a=>a.name==='sprint').duration<animations.find(a=>a.name==='swim').duration);
    assert.ok(Math.abs(animations.find(a=>a.name==='swim').duration-2*swim.tracks[0].times.at(-1))<.0001);
    sample('swim_dive',.21);assert.ok(direction().y<-.26);
    sample('rise',.21);assert.ok(direction().y>.26);
    sample('dodge_left',.41);assert.ok(direction().x>.13);
    sample('dodge_right',.41);assert.ok(direction().x<-.13);
    for(const clip of animations){
      sample(clip.name,.36);
      for(let j=0;j<m.pos.length/3;j+=13){
        const point=skin.getVertexPosition(j,new Vector3());
        assert.ok(point.length()<2.8,clip.name+' · sommet non fini ou hors de portée')
      }
    }
    if(profile==='turtle'){
      sample('tuck',0);const length=position('Head').distanceTo(position('Chest'));
      sample('tuck',.49);assert.ok(position('Head').distanceTo(position('Chest'))<length*.81);
      sample('swim',.28);const y=position('ForePaddle12_L').y;
      sample('swim',.8);assert.ok(Math.abs(position('ForePaddle12_L').y-y)>.45)
    }else if(profile==='octopus'){
      const tips=Array.from({length:8},(_,i)=>'Arm'+(i+1)+'Link8');
      sample('jet',0);const start=tips.map(position);
      sample('jet',.49);
      tips.forEach((name,i)=>assert.ok(position(name).distanceTo(start[i])>.15))
    }else{
      const positions=[];
      for(let k=0;k<16;k++){
        sample('swim',k/16);
        positions.push(position('Vertebra20').sub(position('Hips')))
      }
      const range=key=>Math.max(...positions.map(p=>p[key]))-Math.min(...positions.map(p=>p[key]));
      if(profile==='dolphin'||profile==='whale')assert.ok(range('y')>range('x')*1.6);
      else assert.ok(range('x')>range('y')*1.6);
      if(profile==='shark'||profile==='leviath'){
        sample('attack_melee',.303);assert.ok(scene.getObjectByName('Jaw').rotation.x>.33);
        sample('attack_melee',.632);assert.ok(scene.getObjectByName('Jaw').rotation.x<.08)
      }
    }
  })
}
test('Ancrage marin • maillage continu, translation et échelle de l’import',()=>{
  const geometry=new SphereGeometry(1,45,38).scale(.82,.6,1.3);
  const pos=geometry.attributes.position.array,index=geometry.index.array;
  const shifted=Float32Array.from(pos,(v,i)=>v*12+[23,-72,54][i%3]);
  const a=marineRig(pos,index,'fish'),b=marineRig(shifted,index,'fish');
  assert.ok(countWeights(a).filter(w=>w>.01).length>=50);
  assert.ok(countWeights(b).filter(w=>w>.01).length>=50);
  const p=new Vector3().fromArray(a.bones[0].translation).multiplyScalar(12).add(new Vector3(23,-72,54));
  assert.ok(p.distanceTo(new Vector3().fromArray(b.bones[0].translation))<.0001);
  assert.throws(()=>marineRig(pos,[1,2,pos.length],'fish'));
  assert.throws(()=>marineClip('swim',a.bones,'octopus'));
  assert.throws(()=>marineClip('swim',a.bones,'fish',{speed:0}));
  geometry.dispose()
});
