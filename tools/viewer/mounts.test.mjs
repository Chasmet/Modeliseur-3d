import test from 'node:test';
import assert from 'node:assert/strict';
import * as T from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {createMounts,mountPads} from './studio/mounts.js';
import {inspect,writeGLB} from './studio/codec.js';
import {sampleBody,make,attach,measureSupport,parkInstance} from './studio/pipeline.js';
import {createTerrain} from './studio/terrain.js';
const terrain=createTerrain(new T.Scene());
const forward={x:0,y:1,sprint:true,pressed:()=>false};
const dt=1/30;
async function playground(profile='human',getAsset=parkInstance){
  const scene=new T.Scene(),base=new T.Group(),pose=new T.Group();
  const fixture=sampleBody('human'),mesh=inspect(fixture.buffer),rig=attach(mesh,'human',{},fixture);
  const player={profile:'human',bones:rig.bones,support:measureSupport(mesh,rig,'human')};
  const ids='idle board exit_vehicle mount dismount ride ride_fly ride_bike pilot pilot_air'.split(' ');
  const glb=writeGLB(mesh,rig,ids.map(id=>make(player,id)),false,'human');
  const avatar=await new GLTFLoader().parseAsync(glb,'');
  const hips=avatar.scene.getObjectByName('Hips'),mixer=new T.AnimationMixer(avatar.scene);
  let action;
  function play(id,once){
    mixer.stopAllAction();
    action=mixer.clipAction(avatar.animations.find(c=>c.name===id));
    action.reset().setLoop(once?T.LoopOnce:T.LoopRepeat,once?1:Infinity).play();
    action.clampWhenFinished=!!once;
    clips.push(id)
  }
  const events=[],errors=[],clips=[],models=new Map();
  scene.add(base);base.add(pose);pose.add(avatar.scene);
  const joints=new Map();avatar.scene.traverse(b=>{if(b.isBone)joints.set(b.name,b)});
  async function load(kind){
    const data=await getAsset(kind);
    models.set(kind,data.model);
    return data
  }
  const course=createMounts({scene,terrain,base,pose,joints,profile,load,
    use:play,read:()=>action,notify:text=>errors.push(text),onChange:id=>events.push(id)});
  function tick(n=1,input){
    let state;
    for(let i=0;i<n;i++){
      state=course.update(dt,input);mixer.update(dt);
      course.sync();
      assert.ok(base.position.toArray().every(Number.isFinite));
    }
    return state
  }
  function approach(kind){
    const {x,z}=terrain.spawns[kind];
    base.position.set(x,terrain.ground(x,z),z);
    assert.equal(course.nearby()?.kind,kind);
    assert.ok(course.enter(kind));
    assert.equal(course.nearby(),null);
    tick(37);assert.equal(course.active,kind)
  }
  function seated(){
    const a=course.active,asset=models.get(a),spine=asset.getObjectByName('Spine'),seat=(spine||asset.getObjectByName('Seat')).children.find(b=>!b.isBone);
    const target=seat.getWorldPosition(new T.Vector3());
    target.add(new T.Vector3(0,.095,0).applyQuaternion(seat.getWorldQuaternion(new T.Quaternion())));
    assert.ok(hips.getWorldPosition(new T.Vector3()).distanceTo(target)<1e-5,a+' · glissement sur la selle')
  }
  return {course,base,pose,models,joints,events,errors,clips,tick,approach,seated}
}

test('Sept GLB dans le parc, approche, montée et assise synchronisée avec les pièces mobiles',async()=>{
  const {course,base,models,joints,events,errors,clips,tick,approach,seated}=await playground();
  await course.ready;
  assert.deepEqual(errors,[]);
  assert.equal(models.size,7);
  assert.equal(course.nearby(),null);
  assert.equal(course.enter('car'),false);
  for(const kind of Object.keys(mountPads)){
    assert.equal(new Set(mountPads[kind].map(([id])=>id)).size,mountPads[kind].length);
    assert.ok(course.park(kind));
    approach(kind);seated();
    assert.ok(['ride','ride_bike','ride_fly','pilot','pilot_air'].includes(clips.at(-1)));
    const from=base.position.clone();
    if(kind!=='boat'){
      const running=tick(18,forward);
      assert.ok(running.speed>.15,kind+' · accélération');
      assert.ok(base.position.z<from.z,kind+' · +Z local vers -Z monde');
      seated()
    }
    if(kind==='horse'){
      course.tap('jump');
      const jump=tick(15,forward);
      assert.ok(jump.altitude>.26);seated();
      tick(37,forward);
      assert.ok(Math.abs(base.position.y)<.01)
    }
    if(['plane','dragon','heli'].includes(kind)){
      course.tap('takeoff');
      assert.equal(tick().label,'Décollage');
      const air=tick(65,forward);assert.ok(air.altitude>2);seated();
      course.tap('leave');assert.equal(course.active,kind);
      assert.ok(errors.pop().includes('retour au sol'));
      course.tap('touchdown');
      const landing=tick(135);
      assert.equal(landing.altitude,0);
      assert.equal(base.position.y,terrain.ground(base.position.x,base.position.z));seated()
    }
    course.tap('leave');tick(85);
    assert.equal(course.active,null,kind+' · retour à pied');
    assert.equal(clips.at(-1),'idle');
    assert.ok(!terrain.water(base.position.x,base.position.z));
    assert.equal(events.at(-2),kind);assert.equal(events.at(-1),null)
  }
  for(const kind of ['car','bike','boat']){
    course.reset();approach(kind);
    const model=models.get(kind),bike=kind==='bike',control=model.getObjectByName(bike?'Fork':'Steering');
    const seat=model.getObjectByName('Seat').children[0];
    for(const x of [0,.45,.75,-.75]){
      tick(10,{...forward,x});seated();
      const f=new T.Vector3(0,0,1).applyQuaternion(seat.getWorldQuaternion(new T.Quaternion()));
      for(const sign of [-1,1]){
        const wrist=joints.get('Hand'+(sign>0?'_L':'_R'));
        const hand=wrist.getWorldPosition(new T.Vector3()).addScaledVector(f,.05);
        hand.sub(control.getWorldPosition(new T.Vector3())).applyQuaternion(control.getWorldQuaternion(new T.Quaternion()).invert());
        if(bike)assert.ok(hand.distanceTo(new T.Vector3(sign*.333,.23,-.19))<.015,'Contact avec le guidon');
        else{
          hand.applyAxisAngle(new T.Vector3(1,0,0),.4);
          assert.ok(Math.abs(hand.length()-.18)<.015&&Math.abs(hand.z)<.015,kind+' · contact avec le volant')
        }
      }
    }
  }
  course.reset();
  base.position.set(5,0,-5);
  assert.ok(course.collide(base.position));assert.ok(base.position.distanceTo(new T.Vector3(5,0,-5))>.8);
  assert.equal(course.nearby()?.kind,'car');
  approach('boat');
  tick(30,forward);seated();assert.ok(terrain.water(base.position.x,base.position.z));
  const count=events.length;course.dispose();course.dispose();assert.equal(events.length,count);
  assert.ok([...models.values()].every(m=>m.parent===null))
});

test('Pilotage autonome, braquage, arrêt et retour au départ',async()=>{
  const {course,base,pose,errors,events,tick}=await playground('bike');
  await course.ready;
  assert.deepEqual(errors,[]);
  assert.equal(course.active,'bike');assert.ok(!pose.visible);
  const start=base.position.clone();
  const a=tick(15,{...forward,x:.5});assert.ok(a.speed>4);
  assert.ok(base.position.x>start.x);
  course.tap('leave');tick(30);assert.equal(course.active,'bike');
  course.reset();assert.ok(base.position.distanceTo(start)<1e-4);
  assert.equal(tick().speed,0);
  course.dispose();assert.ok(pose.visible);assert.deepEqual(events,['bike'])
});

test('Fermeture de la manette pendant un décodage GLB',async()=>{
  let end;
  const {course,events,errors}=await playground('human',()=>new Promise(resolve=>{end=resolve}));
  course.dispose();
  const model=new T.Mesh(new T.BoxGeometry(),new T.MeshStandardMaterial());
  let released=false;
  model.geometry.addEventListener('dispose',()=>{released=true});
  end({model});await course.ready;
  assert.equal(released,true);assert.deepEqual(events,[]);assert.deepEqual(errors,[])
});

test('Le cheval franchit automatiquement la barre et le vide avec le cavalier',async()=>{
  const {course,base,approach,seated,tick}=await playground();
  await course.ready;
  const horse=terrain.mounts.horse,spawn=terrain.spawns.horse;
  const x=horse.x,entry=spawn.x;
  try{
    horse.x=0;spawn.x=1.5;course.park('horse');
    approach('horse');
    let bar=false,gap=false;
    for(let i=0;i<220&&base.position.z>-18.2;i++){
      const state=tick(1,forward);
      seated();
      const p=base.position;
      assert.ok(p.y>=-.01,'Le cheval ne doit pas descendre dans le vide.');
      if(Math.abs(p.z+8)<.22){bar=true;assert.ok(state.altitude>.56)}
      if(Math.abs(p.z+15)<.6){gap=true;assert.ok(state.altitude>.32)}
    }
    assert.ok(bar&&gap&&base.position.z<-18,'Les deux obstacles doivent être dépassés.')
  }finally{horse.x=x;spawn.x=entry;course.dispose()}
});
