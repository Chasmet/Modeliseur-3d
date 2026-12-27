import {Euler,Quaternion,Vector3} from 'three';
import {attach,make,measureSupport} from '../pipeline.js';
import {catalogue,importedProfile,fitsProfile,isMarine,isBiped} from '../profiles.js';
import {contactSolver} from './species-contact.js';
import {sampleAnimal} from './species-models.js';
import {crabKeys,snakeKeys,crawlRig} from './species-crawl.js';
import {motionsFor,profileFor,ACTION_LABELS} from './behavior.js';

const labels={
  rabbit:'Lapin',otter:'Loutre',snake:'Serpent',lizard:'Lézard',giraffe:'Girafe',horse:'Cheval',
  turtle:'Tortue',fish:'Poisson',shark:'Requin',crab:'Crabe',octopus:'Pieuvre',bird:'Oiseau',
  frog:'Grenouille',squirrel:'Écureuil',human:'Humanoïde',quad:'Quadrupède',custom:'Personnalisé'
};
const templates={custom:'human',snake:'leviath',horse:'horse',turtle:'turtle',fish:'fish',
  shark:'shark',octopus:'octopus',bird:'bird',human:'human'};
export const SPECIES=Object.fromEntries(Object.entries(labels).map(([id,label])=>
  [id,{label,profile:profileFor(id),body:templates[id]??'quad'}]));
const own=(o,k)=>Object.prototype.hasOwnProperty.call(o,k);
export function sampleSpecies(id){
  if(!own(SPECIES,id))throw new Error('Choisis une espèce.');
  return sampleAnimal(id,SPECIES[id].body)
}
const sides=['_L','_R'];
const both=names=>sides.flatMap(s=>names.split(' ').map(n=>n+s));
const biped=['Hips',...both('UpperArm ForeArm Hand UpperLeg LowerLeg Foot')];
function needed(id){
  const core=['Hips','Head','Chest'];
  switch(id){
    case 'human':case 'custom':return biped;
    case 'snake':return snakeKeys;
    case 'crab':return crabKeys;
    case 'octopus':return [...core,...Array.from({length:8},(_,j)=>'Arm'+(j+1)+'Link1'),'Arm8Link8'];
    case 'turtle':return [...core,...both('ForePaddle1 RearPaddle1')];
    case 'fish':case 'shark':return [...core,'Vertebra1','Caudal1_Top',...both('Pectoral1')];
    case 'bird':return [...core,...both('HindUpper HindLower HindPaw Wing WingTip')];
    default:return [...core,...both('ForeUpper ForeLower ForePaw HindUpper HindLower HindPaw')]
  }
}
export function usefulBones(id){
  const names=needed(id);
  if(['crab','snake'].includes(id))return names.slice();
  return [...new Set([...names,'Spine','Chest','Neck','Head','Jaw','Tail','TailTip',...both('Ear')])]
}

// Never permute the skin's actual joint IDs or modify node names in the GLB.
// Labels exist only in this retargeting view of the immutable bind pose.
function remap(bones,id,mapping){
  const allowed=new Set(usefulBones(id)),byIndex=new Map(),claimed=new Set();
  for(const [key,i] of Object.entries(mapping??{})){
    if(!allowed.has(key)||i===null||i==='')continue;
    if(!Number.isInteger(i)||i<0||i>=bones.length||byIndex.has(i))
      throw new Error('Attribue un os distinct à chaque articulation.');
    byIndex.set(i,key);claimed.add(key)
  }
  return bones.map((b,i)=>{
    const ear=/^Ear[. _-]([lr])$/i.exec(b.name);
    const name=ear?'Ear_'+ear[1].toUpperCase():b.name;
    return {...b,name:byIndex.get(i)??(claimed.has(name)?'Source_'+i:name)}
  })
}
const {sin,cos,PI,max,min}=Math,tau=2*PI;
const ease=t=>{t=max(0,min(1,t));return t*t*(3-2*t)};
const pulse=(t,a,b,c,d)=>ease((t-a)/(b-a))-ease((t-c)/(d-c));
export function frame(bones){
  const rotation=bones.map(b=>new Quaternion().fromArray(b.rotation??[0,0,0,1]).normalize());
  const world=[],parent=[],inverse=[],names=new Map();
  function visit(i){
    if(world[i])return world[i];
    const b=bones[i];
    parent[i]=b.parent<0?new Quaternion():visit(b.parent);
    inverse[i]=parent[i].clone().invert();
    names.set(b.name,i);
    return world[i]=parent[i].clone().multiply(rotation[i])
  }
  bones.forEach((b,i)=>visit(i));
  return {bones,rotation,parent,inverse,names}
}

// Apply a secondary rotation in the bind pose's global axes. This also
// handles Blender joints whose local +Y does not point up.
export function editor(skeleton,clip){
  const {rotation,names,inverse,parent,bones}=skeleton;
  const delta=new Quaternion(),out=new Quaternion(),euler=new Euler(),vec=new Vector3();
  function turn(name,angles,replace=false){
    const bone=names.get(name);
    if(bone===undefined)return;
    let track=clip.tracks.find(tr=>tr.path==='rotation'&&tr.bone===bone);
    if(!track){
      const times=clip.tracks[0].times;
      track={path:'rotation',bone,times,values:new Float32Array(times.length*4)};
      clip.tracks.push(track);replace=true
    }
    const {times,values}=track;
    for(let i=0;i<times.length;i++){
      const t=times[i]/times[times.length-1],k=4*i;
      const [x=0,y=0,z=0]=angles(t,tau*t);
      delta.setFromEuler(euler.set(x,y,z,'YXZ'));
      if(replace)out.copy(rotation[bone]);else out.fromArray(values,k);
      out.premultiply(parent[bone]).premultiply(delta).premultiply(inverse[bone]).normalize();
      if(k&&out.x*values[k-4]+out.y*values[k-3]+out.z*values[k-2]+out.w*values[k-1]<0)
        out.set(-out.x,-out.y,-out.z,-out.w);
      out.toArray(values,k)
    }
  }
  function offset(name,translation){
    const bone=names.get(name);
    if(bone===undefined)return;
    let track=clip.tracks.find(tr=>tr.path==='translation'&&tr.bone===bone);
    if(!track){
      const times=clip.tracks[0].times;
      track={path:'translation',bone,times,values:new Float32Array(times.length*3)};
      for(let j=0;j<times.length;j++)track.values.set(bones[bone].translation,j*3);
      clip.tracks.push(track)
    }
    const {times,values}=track;
    for(let i=0;i<times.length;i++){
      const t=times[i]/times[times.length-1];
      vec.fromArray(translation(t,tau*t)).applyQuaternion(inverse[bone]);
      values[3*i]+=vec.x;values[3*i+1]+=vec.y;values[3*i+2]+=vec.z
    }
  }
  return {turn,offset}
}

function special(skel,id,action){
  const snake=id==='snake',moving=action==='slither'||action==='turn'||action==='sidestep';
  const seconds=moving?snake?1.52:1.04:3.26;
  const count=Math.ceil(seconds*30),times=Float32Array.from({length:count+1},(_,i)=>seconds*i/count);
  const pivot=skel.names.get(snake?'Head':'Hips'),values=new Float32Array(3*times.length);
  for(let i=0;i<times.length;i++)values.set(skel.bones[pivot].translation,i*3);
  const clip={name:action,tracks:[{path:'translation',bone:pivot,times,values}]};
  const {turn}=editor(skel,clip);
  if(snake){
    // Sample absolute tangent angles, then difference successive vertebrae
    // to avoid accumulating rotation as the number of segments increases.
    const chain=skel.names.has('Link_49')?Array.from({length:51},(_,i)=>i%10?'Link_'+i:snakeKeys[i/10]):snakeKeys;
    const amp=moving?.73:action==='look'?.27:action==='rest'?.057:.116;
    const bend=(u,a)=>amp*sin(a-9.4*u)+ (action==='turn'?.94*(.45-u)*(1-.48*cos(a)):0);
    chain.forEach((name,i)=>turn(name,(_,a)=>{
      const u=i/(chain.length-1);
      return [0,bend(u,a)-(i?bend((i-1)/(chain.length-1),a):0)]
    }))
  }else{
    for(const s of [-1,1]){
      const tag=s===1?'_L':'_R';
      for(let j=0;j<4;j++){
        const key='Leg'+(j+1);
        // Tripod pairs alternate sides. The swing phase is short so
        // at least four feet remain on the beach.
        const lift=a=>moving?max(0,sin(a+j*PI+s*PI/2))**2:0;
        turn(key+tag,(_,a)=>[0,moving?.086*cos(a+j*PI+s*PI/2):0,.235*s*lift(a)]);
        turn(key+'End'+tag,(_,a)=>[0,0,-.183*s*lift(a)])
      }
      turn('Pincer'+tag,(_,a)=>[-.075+.117*sin(a+.45*s),s*.073*cos(a),.068*s*cos(a)]);
      turn('PincerEnd'+tag,(_,a)=>[0,0,.135*s*sin(a-.5)]);
    }
    turn('Hips',(_,a)=>[0,(action==='look'?.38:.026)*sin(a),0])
  }
  return clip
}

function landTurtle(skel,clip){
  const {turn}=editor(skel,clip);
  // On sand the forelimbs alternate rather than beating together. The
  // opposite hind paddle braces during each power stroke.
  for(const s of [-1,1])for(const fore of [true,false]){
    const tag=s===1?'_L':'_R';
    for(let j=1;j<=12;j++){
      const share=j===1?.71:.029;
      turn((fore?'ForePaddle':'RearPaddle')+j+tag,(_,a)=>{
        const phase=a+(fore?0:PI)+s*PI/2-j*.021;
        return [share*.105*sin(phase),s*share*.38*cos(phase),s*share*.2*max(0,sin(phase))**2]
      },true)
    }
  }
  turn('Hips',(_,a)=>[0,.045*sin(a),0],true);
  const tr=clip.tracks.find(t=>t.path==='translation'&&t.bone===skel.names.get('Hips'));
  if(tr)for(let k=0;k<tr.times.length;k++)tr.values.set(skel.bones[tr.bone].translation,k*3);
}

const alias={
  rest:'sleep',sniff:'idle',graze:'eat',drink:'eat',alert:'look',hop:'jump',
  trot:'run',gallop:'sprint',slide:'crouch',dive:'swim_dive',emerge:'swim',
  climb:'run',crawl:'walk',turn:'turn_left',pickup:'crouch',drop:'crouch'
};
export function generate(p,id,action,skel,bodyHeight){
  if(id==='snake'||id==='crab'){
    if(!motionsFor(id).includes(action))throw new Error(ACTION_LABELS[action]??action);
    return special(skel,id,action)
  }
  const marine=isMarine(p.profile),human=isBiped(p.profile);
  let base=alias[action]??action,rate=1;
  if(action==='rest'&&(marine||human))base=marine?'swim_idle':'sit';
  if(action==='rest'&&['lizard','frog','otter'].includes(id))base='idle';
  if(action==='land'&&id==='bird')base='touchdown';
  if(id==='rabbit'&&action==='sprint')base='jump';
  if(id==='turtle'&&action==='walk')base='idle';
  if(marine&&action==='emerge')base='rise';
  if(!catalogue(p.profile).ids.includes(base))throw new Error(ACTION_LABELS[action]??action);
  if(action==='hop')rate=id==='rabbit'?1.87:id==='frog'?1.12:1.48;
  if(action==='sprint'&&id==='rabbit')rate=2.57;
  if(action==='alert')rate=1.84;
  if(action==='sniff')rate=1.69;
  if(id==='lizard')rate=action==='crawl'?1.56:1.11;
  if(id==='giraffe')rate=action==='walk'?.77:.88;
  if(id==='otter'&&action==='trot')rate=1.32;
  if(id==='turtle'&&action==='walk')rate=2.38;
  const clip=make(p,base,rate,base==='jump');
  clip.name=action;
  const {turn,offset}=editor(skel,clip);
  if(action==='rest'&&base==='idle'){
    turn('Head',(_,a)=>[.049+.01*sin(a),.35+.019*sin(a)]);
    turn('Tail',(_,a)=>[.019,.429+.046*cos(a)]);
    turn('TailTip',(_,a)=>[0,.448-.03*sin(a)]);
  }
  if(action==='sniff'){
    turn('Neck',(_,a)=>[.31+.048*sin(3*a),.155*sin(a)]);
    turn('Head',(_,a)=>[.06*sin(6*a),.055*cos(2*a)]);
    turn('Jaw',(_,a)=>[.031*(1-cos(6*a))])
  }
  if(action==='drink'){
    turn('Neck',(_,a)=>[(id==='giraffe'?1.25:.21)+.048*sin(2*a)]);
    turn('Head',(_,a)=>[id==='giraffe'?-.79:.095,.021*sin(a)]);
    turn('Jaw',(_,a)=>[.074*(1-cos(4*a))]);
  }
  if(id==='giraffe'&&action==='walk'){
    turn('Neck',(_,a)=>[.047*cos(2*a),.061*sin(a)]);
    turn('Head',(_,a)=>[-.044*cos(2*a-.22),-.045*sin(a)])
  }
  if(id==='rabbit'){
    for(const s of [-1,1]){
      const ear=s===1?'Ear_L':'Ear_R';
      if(action==='alert')turn(ear,(t,a)=>{
        const rise=pulse(t,.06,.22,.71,.93);
        return [-.38+.55*rise+.075*sin(3*a+s),s*.32*rise,s*.15*rise]
      });
      if(base==='jump')turn(ear,(_,a)=>[-.18+.225*sin(a-.76),0,s*.044*sin(2*a)])
    }
    if(action==='hop'){
      const length=skel.bones[skel.names.get('HindLower_R')].translation;
      const amplitude=min(bodyHeight*.115,Math.hypot(...length)*.56);
      offset('Hips',t=>{const u=max(0,min(1,(t-.225)/.53));return [0,-amplitude*4*u*(1-u),0]})
    }
  }
  if(id==='otter'&&action==='slide'){
    // Stay low for the glide, with a folded hindquarters and the forepaws
    // pulled back. Keep the final pose for the transition into the water.
    turn('Neck',t=>[-.39*ease(t*2)]);
    turn('Tail',(_,a)=>[.029,.13*sin(a)]);
    for(const tag of sides){
      turn('ForeUpper'+tag,t=>[.41*ease(t*2)]);
      turn('HindUpper'+tag,t=>[.32*ease(t*2)])
    }
  }
  if((id==='otter'||id==='frog')&&action==='emerge'){
    turn('Hips',t=>[-.22*pulse(t,0,.3,.64,1)]);
    turn('Head',t=>[.144*pulse(t,.11,.39,.65,1)])
  }
  if(id==='frog'&&action==='swim')for(const s of [-1,1]){
    const tag=s===1?'_L':'_R';
    turn('HindUpper'+tag,(_,a)=>[.37*cos(a),s*.32*sin(a),s*.46*(.5+.5*cos(a))],true);
    turn('HindLower'+tag,(_,a)=>[-.68*(.5+.5*cos(a-.41))],true)
  }
  if((action==='climb'||action==='crawl')&&!human){
    if(action==='climb')turn('Hips',(_,a)=>[-1.16+.059*cos(2*a)]);
    turn('Spine',(_,a)=>[0,.174*sin(a),.059*cos(a)]);
    turn('Tail',(_,a)=>[id==='squirrel'?.38:0,.32*sin(a-.74)]);
    turn('TailTip',(_,a)=>[.053,.266*sin(a-1.6)])
  }
  if(id==='turtle'&&action==='walk')landTurtle(skel,clip);
  if(action==='pickup'||action==='drop'){
    // Sample a descent followed by a rise. Reverse reach timing so that
    // the hands approach with the load for a drop, leave with it for a lift.
    turn('Spine',t=>[.37*sin(PI*t)**2]);
    for(const tag of sides){
      turn('UpperArm'+tag,t=>[-.19-.28*ease(action==='pickup'?2*t-1:1-2*t)]);
      turn('ForeArm'+tag,t=>[-.52*ease(action==='pickup'?2*t-1:1-2*t)])
    }
  }
  return clip
}

const marineOnly=id=>['shark','octopus','fish'].includes(id);
const waterOrAir=new Set(['takeoff','glide','fly','land','dive','swim','emerge','climb']);
export function buildMotion(m,id,options={}){
  if(!own(SPECIES,id))throw new Error('Choisis une espèce.');
  const template=SPECIES[id];
  const profile=id==='custom'?(importedProfile(m)??template.body):template.body;
  const crawl=id==='snake'||id==='crab';
  let rig=null,bones=m.bones,clips=[],missing=[];
  const result=()=>({rig,bones,profile,clips,missing:[...new Set(missing)]});
  try{
    if(!bones.length){
      rig=crawl?crawlRig(m,id==='snake'):attach(m,profile,{},options.fixture);
      bones=rig.bones
    }
    bones=remap(bones,id,options.mapping);
    if(rig)rig={...rig,bones};
    const keys=needed(id==='custom'&&profile!=='human'?isBiped(profile)?'human':profile:id);
    for(const key of keys)if(bones.filter(b=>b.name===key).length!==1)missing.push(key);
    if(missing.length)return result();
    if(!crawl&&!fitsProfile(bones,profile)){
      missing.push('Choisis une anatomie compatible avec ce squelette.');return result()
    }
    const skeleton=frame(bones);
    const p={profile,bones,lift:true,support:measureSupport(m,rig,profile)};
    const height=m.box.max[1]-m.box.min[1];
    const actions=motionsFor(id,options.profile??template.profile);
    const contact=(!marineOnly(id)&&!crawl&&!isBiped(profile))?contactSolver(m,rig??m.skinData,bones):null;
    for(const action of actions){
      // A behavior profile never implies a replacement skeleton. Unavailable
      // gestures are reported instead of silently playing unrelated poses.
      if(!motionsFor(id).includes(action)&&!catalogue(profile).ids.includes(action)){
        missing.push(ACTION_LABELS[action]??action);continue
      }
      if(action==='alert'&&!sides.every(tag=>skeleton.names.has('Ear'+tag))){
        missing.push(...sides.map(s=>'Ear'+s).filter(k=>!skeleton.names.has(k)));continue
      }
      try{
        const clip=generate(p,id,action,skeleton,height);
        if(contact&&!waterOrAir.has(action)){
          const lift=contact(clip,id==='turtle');
          if(lift)editor(skeleton,clip).offset('Hips',lift)
        }
        clips.push(clip)
      }
      catch(error){missing.push(error.message||ACTION_LABELS[action]||action)}
    }
  }catch(error){missing.push(error.message||'Squelette incompatible.')}
  return result()
}
