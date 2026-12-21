// Preview, touch controller, secondary actors and final export use the
// same bind poses and track names. Existing skins never get new indices.
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {wild,specialBody} from './fauna.js';
import {sampleAnimal} from './living/species-models.js';
import {crawlRig} from './living/species-crawl.js';
import {faceRig} from './face-rig.js';
import {faceDemo} from './face-demo.js';
import {faceClip} from './face-motion.js';
import {robot} from './robot.js';
import {inspect,writeGLB} from './codec.js';
import {catalogue,isAnimal,isBiped,isMarine,isMechanical,baseProfile} from './profiles.js';
import {marineDemo,marineRig,marineClip} from './marine.js';
import {mechanicalDemo,mechanicalRig,mechanicalClip} from './mechanical.js';
import {adventureClip,horseDemo,horseClip} from './adventure.js';
import {animalRig} from './animal-rig.js';
import {animalClip} from './animal-motions.js';
import {animalDemo} from './animal-demo.js';
import {bipedDemo} from './biped-demo.js';
import {autoRig} from './rig.js';
import {makeClip,floorSamples} from './motions.js';
import {refineRig,refineClip,primaryBones} from './anatomy.js';

export function sampleBody(profile){
  if(profile==='face')return faceDemo();
  if(wild(profile))return sampleAnimal(profile,'quad');
  if(isBiped(profile))return profile==='human'?robot():bipedDemo(profile);
  const buffer=isMarine(profile)?marineDemo(profile):isMechanical(profile)?mechanicalDemo(profile)
    :profile==='horse'?horseDemo():animalDemo(profile);
  return {buffer}
}
export function attach(m,profile,adjust={},fixture=null){
  if(m.bones.length)return null;
  if(profile==='face')return fixture?.rig??faceRig(m.pos,m.index,adjust);
  if(specialBody(profile))return crawlRig(m,profile==='snake');
  const {pos,index}=m,kind=baseProfile(profile);
  if(isMarine(profile))return marineRig(pos,index,profile,adjust);
  if(isMechanical(profile))return mechanicalRig(pos,index,profile,adjust);
  const rig=fixture?.rig??(isAnimal(profile)?animalRig(pos,index,kind,adjust):autoRig(pos,index,adjust));
  return refineRig(rig,pos,index,wild(profile)?kind:profile)
}
export function measureSupport(m,rig,profile){
  const skin=rig??m.skinData;
  return isBiped(profile)?floorSamples(m.pos,skin.joints,skin.weights,skin.bones??m.bones):null
}
export function make(p,id,speed=1,lift=p.lift,config=p.combat){
  const {profile,bones}=p,kind=baseProfile(profile);
  if(profile==='face')return faceClip(id,bones,{...p.face,speed});
  if(isMechanical(profile))return mechanicalClip(id,bones,profile,{speed,lift});
  if(isMarine(profile))return marineClip(id,bones,profile,{speed,lift});
  const args={speed,lift,stepShape:p.stepShape,support:p.support,profile,
    pattern:id==='combo'?config?.punch:id==='kick_combo'?config?.kick:undefined};
  const frame=isAnimal(profile)?primaryBones(bones):bones;
  const clip=isAnimal(profile)
    ?(profile==='horse'?horseClip(id,frame,args):null)??animalClip(id,frame,kind,args)
    :adventureClip(id,bones,profile,args)??makeClip(id,bones,args);
  return refineClip(clip,bones,profile)
}

// Only the motions used by the simulation are materialised for parked
// actors. A copy placed by the user already contains the required skin.
export async function parkInstance(profile,entry=null,visitor=false){
  const fixture=entry?null:sampleBody(profile);
  const m=inspect(entry?.buffer??fixture.buffer),rig=attach(m,profile,{},fixture);
  const bones=rig?.bones??m.bones;
  const required=visitor?[isMarine(profile)?'swim':'idle']:
    isMechanical(profile)?'idle run sprint left right reverse brake takeoff fly hover touchdown'.split(' '):
    'idle walk run sprint jump takeoff hover fly glide touchdown'.split(' ');
  const p={profile,bones,support:measureSupport(m,rig,profile)};
  const available=new Set(catalogue(profile).ids);
  if(specialBody(profile)&&visitor){
    const {buildMotion}=await import('./living/species.js');
    const idle=buildMotion(m,profile).clips.find(c=>c.name==='idle');
    const gltf=await new GLTFLoader().parseAsync(writeGLB(m,rig,[idle],false,profile),'');
    return {model:gltf.scene,bones,clips:gltf.animations,custom:!!entry}
  }
  const src=required.filter(id=>available.has(id)).map(id=>make(p,id,entry?.speed?.[id]??1,false));
  const bytes=writeGLB(m,rig,src,false,profile);
  const gltf=await new GLTFLoader().parseAsync(bytes,'');
  return {model:gltf.scene,bones,clips:gltf.animations,custom:!!entry}
}
