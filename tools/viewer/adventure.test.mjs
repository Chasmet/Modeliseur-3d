import test from 'node:test';
import assert from 'node:assert/strict';
import {AnimationMixer,Quaternion,Vector3,LoopOnce} from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {robot} from './studio/robot.js';
import {bipedDemo} from './studio/biped-demo.js';
import {inspect,writeGLB} from './studio/codec.js';
import {floorSamples} from './studio/motions.js';
import {animalRig} from './studio/animal-rig.js';
import {animalClip} from './studio/animal-motions.js';
import {horseDemo,horseSeat,horseClip,adventureClip,adventureLoops,adventureGroups} from './studio/adventure.js';

const ids=Object.keys(Object.assign({},...Object.values(adventureGroups)));
const loader=new GLTFLoader();

function checkRotation(clip,loop){
  for(const {path,times,values} of clip.tracks){
    assert.ok(values.every(Number.isFinite));
    const n=path==='rotation'?4:3;
    assert.equal(values.length,n*times.length);
    if(loop)assert.deepEqual(values.slice(-n),values.slice(0,n));
    if(n===4){
      const last=new Quaternion().fromArray(values);
      for(let k=4;k<values.length;k+=4){
        const q=new Quaternion().fromArray(values,k);
        assert.ok(Math.abs(q.length()-1)<1e-5);
        assert.ok(q.angleTo(last)<.62,clip.name+' · retournement');
        last.copy(q)
      }
    }
  }
}
function join(a,b){
  for(const track of a.tracks){
    const next=b.tracks.find(t=>t.bone===track.bone&&t.path===track.path);
    const rotation=track.path==='rotation';
    const point=()=>rotation?new Quaternion():new Vector3();
    const x=point().fromArray(track.values,track.values.length-(rotation?4:3));
    const y=point().fromArray(next.values);
    assert.ok((rotation?x.normalize().angleTo(y.normalize()):x.distanceTo(y))<1e-5,a.name+' → '+b.name);
  }
}

// Measure contacts on decoded GLB data, independent of the motion solver.
function playback({scene,animations},scale=1){
  const mixer=new AnimationMixer(scene);
  return (name,keys,n=48)=>{
    const clip=animations.find(a=>a.name===name);
    assert.ok(clip.validate());
    mixer.stopAllAction();
    const action=mixer.clipAction(clip).reset().setLoop(LoopOnce,1).play();
    action.clampWhenFinished=true;
    const points=keys.map(k=>scene.getObjectByName(k));
    return Array.from({length:n+1},(_,i)=>{
      mixer.setTime(clip.duration*i/n);scene.updateMatrixWorld(true);
      return points.map(b=>b.getWorldPosition(new Vector3()).multiplyScalar(scale))
    })
  }
}

for(const profile of ['human','ape','humanoid']){
  test('Parcours et pilotage · 19 clips, prises, appuis et selle · '+profile,async()=>{
    const {buffer,rig}=profile==='human'?robot():bipedDemo(profile);
    const m=inspect(buffer),{bones}=rig;
    const support=floorSamples(m.pos,rig.joints,rig.weights,bones);
    assert.equal(ids.length,19);
    const clips=Object.fromEntries(ids.map(id=>[id,adventureClip(id,bones,profile,{support})]));
    for(const id of ids)checkRotation(clips[id],adventureLoops.has(id));
    for(const [a,b] of [['vine_grab','vine_swing'],['branch_grab','branch_hang'],['mount','ride'],
      ['ride','dismount'],['board','pilot'],['pilot','exit_vehicle']])join(clips[a],clips[b]);
    assert.equal(adventureClip('idle',bones,profile),null);
    assert.throws(()=>adventureClip('vault',bones,profile,{speed:0}));
    const bytes=writeGLB(m,rig,Object.values(clips),false,profile);
    const imported=inspect(bytes);
    assert.deepEqual(imported.animations,ids);
    const scale=1.8/(m.box.max[1]-m.box.min[1]);
    const play=playback(await loader.parseAsync(bytes,''),scale);
    for(const id of ['branch_hang','vine_swing','climb_tree','climb_ladder','climb_rock','climb_rope']){
      const points=play(id,['Hand_L','Hand_R'],52);
      const climb=id.startsWith('climb_');
      for(const side of [0,1]){
        const first=climb?26*side:0;
        const origin=points[first][side];
        if(!climb)assert.ok(Math.abs(origin.y-(id==='branch_hang'?2.06:side?2.02:2.1))<.013);
        for(let i=1;i<=(climb?26:52);i++){
          const current=points[first+i][side].clone();
          if(climb)current.y+=.58*i/52;
          assert.ok(current.distanceTo(origin)<.014,id+' · glissement sous charge')
        }
      }
    }
    for(const id of ['ride','ride_fly','ride_bike','pilot','pilot_air']){
      const points=play(id,['Hips','Foot_L','Foot_R']);
      for(const [hips,left,right] of points){
        assert.ok(hips.distanceTo(points[0][0])<1e-6);
        assert.ok(left.x>0&&right.x<0&&left.y<hips.y&&right.y<hips.y);
        if(id==='ride')assert.ok(left.x-right.x>.74)
      }
    }
    const clip=adventureClip('vault',bones,profile,{support,lift:false,speed:1.75});
    const track=clip.tracks[0],high=clips.vault.tracks[0];
    assert.ok(Math.abs(track.times.at(-1)-.84/1.75)<1e-5);
    const index=Math.floor(track.times.length/2),peak=index*3+1;
    const u=(index/(track.times.length-1)-.155)/.68;
    assert.ok(Math.abs((high.values[peak]-track.values[peak])*scale-.79*4*u*(1-u))<1e-5)
  })
}

test('Cheval · sabots d’appui pendant le cabré et la ruade',async()=>{
  const m=inspect(horseDemo()),rig=animalRig(m.pos,m.index,'quad');
  assert.equal(rig.warning,'');
  assert.ok(m.box.min[2]<horseSeat[2]&&horseSeat[2]<m.box.max[2]);
  assert.ok(m.box.max[1]>horseSeat[1]&&m.index.length/3<8000);
  assert.equal(horseClip('idle',rig.bones),null);
  const idle=animalClip('idle',rig.bones,'quad');
  const clips=['rear','horse_kick'].map(id=>horseClip(id,rig.bones));
  const parsed=await loader.parseAsync(writeGLB(m,rig,clips,false,'horse'),'');
  const play=playback(parsed);
  for(const clip of clips){
    checkRotation(clip,false);join(clip,idle);join(idle,clip);
    const pairs=clip.name==='rear'?['Hind','Fore']:['Fore','Hind'];
    const poses=play(clip.name,pairs.flatMap(l=>[l+'Paw_L',l+'Paw_R']),96);
    for(const i of [0,1]){
      const foot=poses[0][i];
      assert.ok(poses.every(row=>row[i].distanceTo(foot)<.001));
      assert.ok(poses.some(row=>row[i+2].y>foot.y+.77));
      assert.ok(poses.every(row=>row[i+2].y>=poses[0][i+2].y-.007))
    }
  }
});
