import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,Quaternion,Vector3} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,writeGLB} from './studio/codec.js';
import {animalRig} from './studio/animal-rig.js';
import {animalClip,animalStride} from './studio/animal-motions.js';
import {animalDemo} from './studio/animal-demo.js';

const gaits=['walk','run','sprint'];
const bounds={walk:[.55,.72],run:[.37,.48],sprint:[.24,.37]};
const identity=new Quaternion();

// Measure the actual baked GLB, independent of the gait solver. Apply the
// controller's forward travel in world space before comparing contacts.
for(const profile of ['quad','beast','dragon','bird']){
  test('Appuis, rythme et suspension après export · '+profile,async()=>{
    const source=inspect(animalDemo(profile));
    const rig=animalRig(source.pos,source.index,profile);
    const clips=gaits.map(id=>animalClip(id,rig.bones,profile,{speed:1.3}));
    const bytes=writeGLB(source,rig,clips,false,profile);
    const {scene,animations}=await new GLTFLoader().parseAsync(bytes,'');
    const mixer=new AnimationMixer(scene);
    const paws=rig.bones.filter(b=>b.name.includes('Paw')).map(b=>scene.getObjectByName(b.name));
    const rest=paws.map(b=>b.getWorldPosition(new Vector3()));
    let skin;
    scene.traverse(o=>{if(o.isSkinnedMesh)skin=o});
    const sole=[];
    for(let i=0;i<source.pos.length/3;i++)if(source.pos[i*3+1]<.002)sole.push(i);
    assert.ok(sole.length);
    let lastSpeed=0;
    for(const animation of animations){
      const id=animation.name,distance=animalStride(id,rig.bones,profile);
      const speed=distance/animation.duration;
      assert.ok(speed>lastSpeed);lastSpeed=speed;
      const times=animation.tracks[0].times,count=times.length-1;
      const supports=paws.map(()=>[]),previous=[];
      let airborne=0;
      mixer.clipAction(animation).play();
      for(let i=0;i<count;i++){
        mixer.setTime(times[i]);scene.updateMatrixWorld(true);
        const world=paws.map(p=>p.getWorldPosition(new Vector3()));
        if(profile!=='bird')for(const side of [0,1]){
          assert.ok(world[side+2].z-world[side].z>.30,id+' · croisement des pattes')
        }
        let down=0;
        paws.forEach((paw,j)=>{
          const p=world[j],contact=Math.abs(p.y-rest[j].y)<1e-5;
          supports[j].push(contact);
          assert.ok(p.y>=rest[j].y-1e-5,id+' · patte sous le sol');
          if(!contact)return;
          down++;
          assert.ok(paw.getWorldQuaternion(new Quaternion()).angleTo(identity)<1e-4);
          p.z+=speed*times[i];
          if(i&&supports[j][i-1])assert.ok(p.distanceTo(previous[j])<1e-5,id+' · patinage');
          previous[j]=p
        });
        if(!down)airborne++;
        const floor=Math.min(...sole.map(k=>skin.applyBoneTransform(k,new Vector3().fromArray(source.pos,3*k)).y));
        assert.ok(floor>=-1e-5&&(!down||floor<.001),id+' · contact du maillage');
      }
      assert.equal(airborne===0,id==='walk');
      const contacts=supports.map(samples=>{
        const duration=samples.filter(Boolean).length/count;
        const [low,high]=bounds[id];
        assert.ok(duration>=low&&duration<=high,id+' · durée d’appui');
        const starts=samples.map((down,i)=>down&&!samples[(i+count-1)%count]?i/count:-1).filter(t=>t>=0);
        assert.equal(starts.length,1);
        return starts[0]
      });
      const [left,right,frontLeft,frontRight]=contacts;
      assert.equal(left,0);
      if(profile==='bird'||id!=='sprint')assert.ok(Math.abs(right-.5)<.04);
      if(profile!=='bird'){
        if(id==='walk')assert.ok(frontLeft>.15&&frontLeft<.3&&frontRight>.65&&frontRight<.8);
        if(id==='run')assert.ok(Math.abs(frontLeft-right)<.05&&frontRight<.05);
        if(id==='sprint')assert.ok(right>.06&&right<.18&&frontRight>.35&&frontLeft>frontRight+.06)
      }
      mixer.stopAllAction();
    }
  })
}
