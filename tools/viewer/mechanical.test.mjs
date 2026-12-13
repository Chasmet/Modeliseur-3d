import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,BoxGeometry,CylinderGeometry,LoopOnce,Quaternion,Vector3} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {mechanicalCatalogue,mechanicalClip,mechanicalDemo,mechanicalFits,mechanicalMeters,
  mechanicalProfiles,mechanicalRig,createTransmission} from './studio/mechanical.js';
import {inspect,writeGLB} from './studio/codec.js';

const actuator={car:'FrontWheel_L',bike:'FrontWheel',boat:'Propeller',plane:'Propeller',heli:'Rotor'};
const wheelTurn={car:'Axle_L',bike:'Fork',boat:'Rudder',plane:'Aileron_L',heli:'Chassis'};
const angle=(a,b)=>a.angleTo(b);
function bind(type){
  const original=inspect(mechanicalDemo(type));
  const rig=mechanicalRig(original.pos,original.index,type);
  const cat=mechanicalCatalogue(type);
  const clips=cat.ids.map(name=>mechanicalClip(name,rig.bones,type));
  const glb=writeGLB(original,rig,clips,false,type);
  return {original,rig,cat,clips,glb}
}

for(const type of Object.keys(mechanicalProfiles)){
  test('Mécanique, siège et animations GLB · '+type,async()=>{
    const {original,rig,cat,clips,glb}=bind(type);
    const m=inspect(glb),n=original.pos.length/3;
    assert.deepEqual(m.animations,cat.ids);
    assert.ok(Math.abs((m.box.max[2]-m.box.min[2])-mechanicalMeters[type])<.001);
    assert.equal(m.doc.asset.extras.sync30Profile,type);
    for(const k of Object.keys(mechanicalProfiles))assert.equal(mechanicalFits(m.bones,k),k===type);
    for(let i=0;i<n;i++){
      assert.equal(rig.weights[i*4],1);
      assert.equal(rig.weights[4*i+1]+rig.weights[4*i+2]+rig.weights[4*i+3],0)
    }
    const asset=await new GLTFLoader().parseAsync(glb,'');
    const {scene,animations}=asset;
    const mixer=new AnimationMixer(scene);
    let mesh;
    scene.traverse(o=>{if(o.isSkinnedMesh)mesh=o});
    const names=new Map(mesh.skeleton.bones.map(b=>[b.name,b]));
    const pivot=names.get(actuator[type]),steer=names.get(wheelTurn[type]),seat=names.get('Seat');
    const position=new Vector3(),world=new Vector3(),target=new Vector3();
    const actuatorId=m.bones.findIndex(b=>b.name===actuator[type]);
    const reference=motion=>{
      mixer.stopAllAction();
      const clip=animations.find(c=>c.name===motion);
      const a=mixer.clipAction(clip).setLoop(LoopOnce,1);
      a.clampWhenFinished=true;a.play();
      return clip
    };
    const seek=t=>{mixer.setTime(t);scene.updateMatrixWorld(true);mesh.skeleton.update()};
    reference('left');seek(.134);const left=steer.quaternion.clone();
    reference('right');seek(.134);assert.ok(angle(left,steer.quaternion)>.09);
    reference('run');
    seek(0);
    const held=seat.getWorldPosition(new Vector3());
    assert.ok(held.y>.4&&held.y<1.6);
    let best=-1,vertex=-1;
    pivot.getWorldPosition(target);
    for(let i=0;i<n;i++)if(rig.joints[i*4]===actuatorId){
      const d=mesh.getVertexPosition(i,position).distanceTo(target);
      if(d>best){best=d;vertex=i}
    }
    assert.ok(best>.1&&vertex>=0);
    mesh.getVertexPosition(vertex,world);
    seek(.049);
    const current=mesh.getVertexPosition(vertex,position);
    assert.ok(Math.abs(current.distanceTo(pivot.getWorldPosition(target))-best)<1e-5);
    assert.ok(current.distanceTo(world)>.08,'Pièce mobile rigide');
    const delta=held.distanceTo(seat.getWorldPosition(target));
    assert.ok(delta<.10,'Siège lié au châssis');
    for(const clip of clips){
      const slower=mechanicalClip(clip.name,m.bones,type,{speed:.5,lift:false});
      assert.ok(slower.tracks.every(t=>t.values.every(Number.isFinite)));
      assert.ok(slower.tracks[0].times.at(-1)===clip.tracks[0].times.at(-1)*2);
      for(const tr of clip.tracks)if(tr.path==='rotation'){
        const first=new Quaternion().fromArray(tr.values),at=new Quaternion();
        for(let i=0;i<tr.times.length;i++){
          at.fromArray(tr.values,i*4);
          assert.ok(Math.abs(at.length()-1)<1e-5);
          if(i)assert.ok(at.dot(new Quaternion().fromArray(tr.values,i*4-4))>0)
        }
        if(cat.cyclic.has(clip.name))assert.ok(first.normalize().angleTo(at.normalize())<1e-5)
      }
    }
    if(type==='plane'||type==='heli'){
      const lift=reference('takeoff');seek(lift.duration);
      const root=names.get('Root'),height=root.position.y;
      assert.ok(height>.46);
      reference('fly');seek(0);assert.ok(Math.abs(root.position.y-height)<1e-5);
      const land=reference('touchdown');seek(0);assert.ok(Math.abs(root.position.y-height)<1e-5);
      seek(land.duration);assert.ok(Math.abs(root.position.y)<1e-5);
      const fixed=mechanicalClip('fly',rig.bones,type,{lift:false});
      assert.ok(fixed.tracks[0].values.every((v,k)=>k%3!==1||Math.abs(v)<1e-5))
    }
    const runLive=createTransmission(type,names);
    runLive(.01,5);
    const q0=pivot.quaternion.clone();
    runLive(.02,5);
    assert.ok(q0.angleTo(pivot.quaternion)>.01);
    if(type==='bike'||type==='car'){
      const q=pivot.quaternion.clone();runLive(.04,0);
      assert.ok(angle(q,pivot.quaternion)<1e-6);
      runLive(.02,-5);
      assert.ok(angle(q0,pivot.quaternion)<1e-6)
    }
    mixer.stopAllAction();
  });
}

test('Maillage indépendant, décentré, quatre roues et une coque soudée',()=>{
  const pos=[],index=[],groups=[];
  function append(g,x,y,z,label){
    const from=pos.length/3;
    g.scale(2,2,2).translate(2*x-7,2*y+.4,2*z+8);
    for(const value of g.attributes.position.array)pos.push(value);
    for(const value of g.index.array)index.push(from+value);
    groups.push({from,to:pos.length/3,label});
    g.dispose()
  }
  append(new BoxGeometry(1.37,.78,3.8),0,.76,0,'Chassis');
  for(const z of [-1.25,1.25])for(const x of [-.792,.792]){
    append(new CylinderGeometry(.31,.31,.215,20).rotateZ(Math.PI/2),x,.31,z,
      (z>0?'FrontWheel':'RearWheel')+(x>0?'_L':'_R'))
  }
  const p=new Float32Array(pos),ix=new Uint32Array(index);
  const rig=mechanicalRig(p,ix,'car');
  for(const {from,to,label} of groups){
    for(let i=from;i<to;i++)assert.equal(rig.bones[rig.joints[i*4]].name,label)
  }
  assert.equal(rig.warning,'');
  const welded=mechanicalRig(p.slice(0,groups[0].to*3),ix.slice(0,36),'car');
  assert.match(welded.warning,/difficiles/);
  assert.throws(()=>mechanicalRig(p,new Uint32Array([0,1,999999]),'car'));
  assert.throws(()=>mechanicalClip('fly',rig.bones,'car'))
})
