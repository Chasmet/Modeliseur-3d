import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,Vector3} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,writeGLB} from './studio/codec.js';
import {catalogue,isBiped} from './studio/profiles.js';
import {sampleBody,make,attach,measureSupport} from './studio/pipeline.js';
import {refineRig,refineClip,primaryBones} from './studio/anatomy.js';
import {animalClip} from './studio/animal-motions.js';
import {autoRig} from './studio/rig.js';
import {makeClip} from './studio/motions.js';

const profiles=['human','humanoid','ape','quad','horse','beast','bird','dragon'];
function audit(profile,rig,source){
  const {joints,weights,bones}=rig;
  const {index,pos}=source;
  assert.ok(bones.length>=51,'50 déformeurs en plus de la racine');
  const used=new Uint8Array(pos.length/3);
  for(const i of index)used[i]=1;
  const mass=new Float64Array(bones.length);
  for(let i=0;i<joints.length;i+=4){
    const seen=new Set();
    let sum=0;
    for(let k=i;k<i+4;k++){
      assert.ok(joints[k]<bones.length&&weights[k]>=0&&weights[k]<=1);
      if(!weights[k])continue;
      assert.ok(!seen.has(joints[k]));
      seen.add(joints[k]);sum+=weights[k];
      if(used[i/4])mass[joints[k]]+=weights[k]
    }
    assert.ok(Math.abs(sum-1)<1e-6)
  }
  for(const [i,b] of bones.entries()){
    if(b.parent<0)continue;
    assert.ok(b.parent<i,'ordre de la chaîne');
    assert.ok(mass[i]>.06,profile+' · poids absent pour '+b.name);
    assert.ok(b.translation.every(Number.isFinite));
  }
}
for(const profile of profiles){
  test('Déformations anatomiques vérifiées dans le GLB · '+profile,async()=>{
    const sample=sampleBody(profile),source=inspect(sample.buffer);
    const rig=attach(source,profile,{},sample);
    const {bones}=rig;
    audit(profile,rig,source);
    assert.equal(refineRig(rig,source.pos,source.index,profile),rig);
    const project={profile,bones,support:measureSupport(source,rig,profile)};
    const {ids,cyclic}=catalogue(profile);
    const clips=ids.map(id=>make(project,id,1.22,true));
    const glb=writeGLB(source,rig,clips,false,profile),roundTrip=inspect(glb);
    assert.deepEqual(roundTrip.bones.map(b=>b.name),bones.map(b=>b.name));
    assert.deepEqual(roundTrip.animations,ids);
    assert.equal(attach(roundTrip,profile),null,'pas de second squelette');
    const changed=new Set();
    for(const clip of clips){
      const end=clip.tracks[0].times.at(-1);
      for(const {bone,times,values,path} of clip.tracks){
        const n=path==='rotation'?4:3;
        assert.equal(times.at(-1),end);
        if(cyclic.has(clip.name)&&bone>=26){
          for(let k=0;k<n;k++)assert.ok(Math.abs(values[k]-values.at(k-n))<1e-5,
            'boucle '+clip.name+' / '+bones[bone].name)
        }
        if(values.some((v,i)=>Math.abs(v-values[i%n])>1e-5))changed.add(bone)
      }
    }
    // A joint must be weighted on a rendered triangle AND actually vary
    // in the bank. Static reference transforms do not count.
    for(const [i,b] of bones.entries())if(b.parent>=0)
      assert.ok(changed.has(i),profile+' · canal statique '+b.name);
    const {scene,animations}=await new GLTFLoader().parseAsync(glb,'');
    let skin;
    scene.traverse(o=>{if(o.isSkinnedMesh)skin=o});
    assert.equal(skin.skeleton.bones.length,bones.length);
    const mixer=new AnimationMixer(scene),temp=new Vector3(),target=new Vector3();
    function compare(name,id,phase){
      const bone=bones.findIndex(b=>b.name===name);
      let best=-1,weight=0;
      for(let i=0;i<rig.joints.length;i++){
        if(rig.joints[i]===bone&&rig.weights[i]>weight){best=i>>2;weight=rig.weights[i]}
      }
      assert.ok(best>=0,name);
      const clip=animations.find(a=>a.name===id);
      mixer.clipAction(clip).play();
      mixer.setTime(phase*clip.duration);scene.updateMatrixWorld(true);
      const location=()=>skin.applyBoneTransform(best,temp.fromArray(source.pos,3*best));
      target.copy(location());
      // Neutralise only this one bone. Testing against the same whole-body
      // pose isolates the local deformation from any motion of the root.
      const joint=skin.skeleton.bones[bone];
      joint.quaternion.identity();joint.position.fromArray(bones[bone].translation);
      scene.updateMatrixWorld(true);
      assert.ok(target.distanceTo(location())>1e-6,id+' · déplacement de '+name);
      mixer.stopAllAction();
    }
    compare('LidUpper_L','idle',.63);
    if(isBiped(profile)){
      compare('MiddleBase_R','branch_hang',.3);
      compare('Thumb_L','ride',.45)
    }else{
      compare('Jaw',profile==='bird'?'eat':'roar',.51);
      compare(profile==='bird'?'Fan1':'TailEnd',profile==='bird'?'fly':'tail_wag',.37)
    }
    if(profile==='bird'||profile==='dragon')compare(profile==='bird'?'Feather4_L':'WingRay4_L','flap',.375);
    const updated=make({...project,bones:roundTrip.bones},'idle',1.22,true);
    const again=inspect(writeGLB(roundTrip,null,[updated],true,profile));
    assert.equal(again.animations.length,ids.length);
    assert.equal(again.bones.length,bones.length)
  })
}

test('Bipèdes statiques composés de pièces, mains isolées, compatibilité des anciens squelettes',()=>{
  for(const profile of profiles.filter(isBiped)){
    const fixture=sampleBody(profile),src=inspect(fixture.buffer);
    const rig=refineRig(autoRig(src.pos,src.index,{assisted:true}),src.pos,src.index,profile);
    audit(profile,rig,src);
    const right=rig.bones.findIndex(b=>b.name==='MiddleTip_R');
    const left=rig.bones.findIndex(b=>b.name==='MiddleTip_L');
    for(let k=0;k<rig.joints.length;k++){
      const j=rig.joints[k],x=src.pos[3*(k>>2)];
      if(j===right||j===left)assert.ok(j===left?x>.15:x<-.15)
    }
    const legacy=inspect(writeGLB(src,fixture.rig,[],false,profile));
    const old=makeClip('walk',legacy.bones,{profile});
    assert.equal(refineClip(old,legacy.bones,profile),old);
    assert.equal(attach(legacy,profile),null)
  }
})

test('Continuité jusqu’aux plumes et aux griffes pendant le décollage et la réception',()=>{
  for(const profile of ['bird','dragon']){
    const fixture=sampleBody(profile),source=inspect(fixture.buffer);
    const {bones}=attach(source,profile,{},fixture);
    const sequence=['idle','takeoff','hover','touchdown','idle'];
    const clips=sequence.map(name=>make({profile,bones},name,1,true));
    for(let i=1;i<clips.length;i++){
      const a=clips[i-1],b=clips[i];
      for(const path of ['rotation','translation'])for(const [bone,joint] of bones.entries()){
        const rest=path==='rotation'?[0,0,0,1]:joint.translation;
        const values=c=>c.tracks.find(tr=>tr.bone===bone&&tr.path===path)?.values||rest;
        const end=values(a),start=values(b);
        for(let k=0;k<rest.length;k++)assert.ok(Math.abs(end.at(k-rest.length)-start[k])<1e-5,
          a.name+' / '+b.name+' '+joint.name)
      }
    }
  }
})

test('Calcul mobile des chaînes animales, résultat identique avec ou sans les os secondaires',()=>{
  for(const profile of ['quad','beast','bird','dragon','horse']){
    const source=inspect(sampleBody(profile).buffer);
    const {bones}=attach(source,profile);
    const body=primaryBones(bones);
    assert.ok(body.length<bones.length);
    assert.equal(primaryBones(body),body);
    const id=profile==='bird'||profile==='dragon'?'flap':'run';
    const make=chain=>refineClip(animalClip(id,chain,profile==='horse'?'quad':profile),bones,profile);
    assert.deepEqual(make(body),make(bones))
  }
})
