import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,LoopOnce,Vector3} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {animalDemo} from './studio/animal-demo.js';
import {animalRig} from './studio/animal-rig.js';
import {animalClip} from './studio/animal-motions.js';
import {inspect,writeGLB} from './studio/codec.js';

const modes=['idle','takeoff','hover','fly','flap','glide','touchdown'];
function joins(a,b){
  a.tracks.forEach(({bone,path,values},i)=>{
    const next=b.tracks[i],n=path==='rotation'?4:3;
    assert.equal(next.bone,bone);
    for(let k=0;k<n;k++)assert.ok(Math.abs(values.at(k-n)-next.values[k])<1e-5,
      a.name+' → '+b.name+' · '+bone+' '+path)
  })
}
for(const profile of ['bird','dragon']){
  const raw=inspect(animalDemo(profile));
  const rig=animalRig(raw.pos,raw.index,profile);
  const {bones,joints,weights}=rig;
  const joint=name=>bones.findIndex(b=>b.name===name);
  test('Épaule, poignet et extrémité de chaque aile · '+profile,()=>{
    const mass=new Float64Array(bones.length);
    for(let i=0;i<weights.length;i++)mass[joints[i]]+=weights[i];
    for(const side of ['_L','_R']){
      const [a,b,c]=['Wing','WingWrist','WingTip'].map(name=>joint(name+side));
      assert.equal(bones[b].parent,a);assert.equal(bones[c].parent,b);
      for(const i of [a,b,c])assert.ok(mass[i]>1)
    }
    // Old imports have only a shoulder and a tip. Collapse the two
    // bind translations and exercise the same generator on this hierarchy.
    const retained=bones.filter(b=>!b.name.startsWith('WingWrist'));
    const short=retained.map(b=>{
      let p=bones[b.parent],{translation}=b;
      if(p?.name.startsWith('WingWrist')){
        translation=translation.map((v,k)=>v+p.translation[k]);p=bones[p.parent]
      }
      return {...b,translation,parent:retained.indexOf(p)}
    });
    const legacy=animalClip('fly',short,profile);
    const tip=legacy.tracks.find(tr=>short[tr.bone].name==='WingTip_L');
    assert.ok(tip.values.every(Number.isFinite));
    const z=tip.values.filter((_,k)=>k%4===2);
    assert.ok(Math.max(...z)>.15&&Math.min(...z)<-.15)
  });

  for(const lift of [true,false]){
    test('Vol, décalage des ailes et appuis du GLB · '+profile+' · hauteur '+lift,async()=>{
      const clips=modes.map(id=>animalClip(id,bones,profile,{lift}));
      const [idle,take,hover]=clips,land=clips.at(-1);
      joins(idle,take);joins(take,hover);joins(hover,land);joins(land,idle);
      const glb=writeGLB(raw,rig,clips,false,profile);
      const {scene,animations}=await new GLTFLoader().parseAsync(glb,'');
      const mixer=new AnimationMixer(scene);
      let mesh;
      scene.traverse(o=>{if(o.isSkinnedMesh)mesh=o});
      const position=name=>scene.getObjectByName(name).getWorldPosition(new Vector3());
      const paw=position('HindPaw_L'),v=new Vector3();
      const wings=[];
      let outer=0;
      for(let i=0;i<raw.pos.length;i+=3){
        if(raw.pos[i]>raw.pos[outer])outer=i;
        if(bones[joints[i/3*4]].name.startsWith('Wing'))wings.push(i/3)
      }
      for(const clip of animations.slice(1)){
        const action=mixer.clipAction(clip).setLoop(LoopOnce,1).play();
        action.clampWhenFinished=true;
        const inner=[],tip=[];
        for(let i=0;i<=64;i++){
          const t=i/64;
          mixer.setTime(clip.duration*t);
          scene.updateMatrixWorld(true);
          mesh.skeleton.update();
          for(const j of wings)assert.ok(mesh.getVertexPosition(j,v).y>-.002,clip.name+' · aile au sol');
          const y=position('Wing_L').y;
          inner.push(position('WingWrist_L').y-y);
          tip.push(mesh.getVertexPosition(outer/3,v).y-y);
          if((clip.name==='takeoff'&&t<.22)||(clip.name==='touchdown'&&t>.72))
            assert.ok(position('HindPaw_L').distanceTo(paw)<.002,clip.name+' · patte en appui')
        }
        // The wrist leads the outer feathers on each of two beats.
        if(['fly','hover','flap'].includes(clip.name)){
          for(const start of [0,32]){
            const trough=a=>a.indexOf(Math.min(...a.slice(start,start+32)),start);
            assert.ok(trough(tip)>trough(inner),clip.name+' · retard perdu');
            assert.ok(Math.min(...tip.slice(start,start+32))<-.38)
          }
        }else if(clip.name==='glide'){
          assert.ok(Math.max(...tip)-Math.min(...tip)<.6)
        }
        mixer.stopAllAction()
      }
    })
  }
}
