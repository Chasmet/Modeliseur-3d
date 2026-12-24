// Animal poses in the model's rest frame (+Y up, +Z forward, +X left).
// Each output channel is converted back to the joint's own glTF basis.
import {Vector3, Quaternion, Euler} from 'three';
import {gait,stride,gaitBody} from './gait.js';
import {flightPose,flightLeg} from './flight.js';
import {attackPose,attackLeg,attackSeconds} from './animal-attacks.js';

const {PI,sin,cos,min,max,sqrt,abs}=Math, TAU=2*PI;
const v=(x=0,y=0,z=0)=>new Vector3(x,y,z);
const q=()=>new Quaternion();
const rot=(x=0,y=0,z=0)=>q().setFromEuler(new Euler(x,y,z,'YXZ'));
const inv=r=>r.clone().invert();
const clamp=(x,lo=0,hi=1)=>max(lo,min(hi,x));
const phase=x=>x-Math.floor(x);
const ease=x=>{x=clamp(x);return x*x*(3-2*x)};
const rise=(x,a,b)=>ease((x-a)/(b-a));
const pulse=(x,a,b,c,d)=>rise(x,a,b)-rise(x,c,d);
const seconds={
  idle:3.2,walk:1.04,run:.68,sprint:.54,jump:1.02,land:.61,crouch:.94,
  dodge_left:.66,dodge_right:.66,swim:1.16,swim_idle:2,swim_dive:1.02,
  ...attackSeconds,look:3.9,eat:2.56,sleep:4.7,shake:1.42,hit:.56,
  fly:1.24,hover:1.04,glide:3.4,takeoff:1.56,touchdown:1.5,flap:.94,tail_wag:.8,roar:2.33
};
const loops=new Set('idle walk run sprint swim swim_idle swim_dive look eat sleep fly hover glide flap tail_wag'.split(' '));
const profiles={
  quad:{tempo:1,drive:1,tail:1},
  beast:{tempo:1.13,drive:1.15,tail:.76},
  bird:{tempo:.68,drive:.8,tail:.36},
  dragon:{tempo:1.29,drive:.91,tail:.68}
};

function measure(bones,profile){
  const names=new Map(bones.map((b,i)=>[b.name,i]));
  function joint(name){
    if(!names.has(name))throw new Error('Squelette animal incomplet. Articulation attendue · '+name);
    return names.get(name)
  }
  const hips=joint('Hips'),bird=profile==='bird',winged=bird||profile==='dragon';
  joint('Chest');joint('Head');
  const rest=bones.map(b=>q().fromArray(b.rotation||[0,0,0,1]).normalize());
  const local=bones.map(b=>v().fromArray(b.translation));
  const points=[],basis=[],order=[],pending=new Set();
  function visit(i){
    if(points[i])return;
    if(!bones[i]||pending.has(i))throw new Error('Hiérarchie animale incorrecte.');
    const parent=bones[i].parent;
    pending.add(i);
    if(parent>=0)visit(parent);
    pending.delete(i);
    points[i]=local[i].clone();
    basis[i]=rest[i].clone();
    if(parent>=0){
      points[i].applyQuaternion(basis[parent]).add(points[parent]);
      basis[i].premultiply(basis[parent])
    }
    order.push(i)
  }
  bones.forEach((_,i)=>visit(i));
  const parents=bones.map(b=>b.parent<0?q():basis[b.parent]);
  const legs=[];
  for(const sign of [1,-1]){
    const end=sign===1?'_L':'_R';
    if(winged){joint('Wing'+end);joint('WingTip'+end)}
    for(const prefix of bird?['Hind']:['Hind','Fore']){
      const [a,b,c]=['Upper','Lower','Paw'].map(k=>joint(prefix+k+end));
      const u=points[b].clone().sub(points[a]),w=points[c].clone().sub(points[b]);
      const top=u.length(),low=w.length(),reach=top+low;
      if(!Number.isFinite(reach)||min(top,low)<=reach*1e-6||bones[b].parent!==a||bones[c].parent!==b)
        throw new Error('Vérifie les articulations des pattes.');
      const fore=prefix==='Fore',axis=u.clone().add(w).normalize();
      const pole=u.clone().addScaledVector(axis,-u.dot(axis));
      if(pole.length()<reach*.012)pole.set(0,0,bird||fore?-1:1);
      legs.push({a,b,c,fore,sign,top,low,reach,pole:pole.normalize(),u:u.normalize(),w:w.normalize()})
    }
  }
  const L=legs.reduce((s,leg)=>s+leg.reach,0)/legs.length;
  return {profile,bones,names,hips,points,local,rest,parents,order,legs,L,bird,winged,...profiles[profile]}
}

// Solve a two-segment limb in world space. An ankle planted during stance
// stays fixed despite roll and flexion of the spine above the leg.
function solve(leg,offset,parent,delta,paw){
  const {a,b,c,u,w,top,low,reach,pole}=leg;
  // Solve in leg lengths. A miniature rig has the same knee angles and
  // direction thresholds as its full-size counterpart.
  const length=offset.length()/reach,thigh=top/reach,shin=low/reach;
  const d=clamp(length,abs(thigh-shin)+1e-6,1);
  const direction=length>1e-10?offset.clone().normalize():v(0,-1);
  const bend=pole.clone().addScaledVector(direction,-direction.dot(pole));
  if(bend.lengthSq()<1e-9)bend.crossVectors(direction,abs(direction.x)<.8?v(1):v(0,1));
  const x=(thigh*thigh-shin*shin+d*d)/(2*d);
  const knee=direction.clone().multiplyScalar(x).addScaledVector(bend.normalize(),sqrt(max(0,thigh*thigh-x*x)));
  const upper=q().setFromUnitVectors(u,knee.clone().normalize());
  const lower=q().setFromUnitVectors(w,direction.multiplyScalar(d).sub(knee).normalize());
  delta[a]=inv(parent).multiply(upper);
  delta[b]=inv(upper).multiply(lower);
  delta[c]=inv(lower).multiply(paw)
}

// Four beats for walking, diagonal pairs for trotting, a staggered gallop
// at high speed. Match the backward paw velocity on both sides of toe-off.
export function animalStride(id,bones,profile){
  if(!['walk','run','sprint'].includes(id))return 0;
  return gait(id,measure(bones,profile)).distance
}

function pose(id,t,rig,lift){
  const {hips,names,points,bones,order,legs,L,bird,winged,drive,tail}=rig;
  const a=TAU*t,s=sin(a),c=cos(a),twice=sin(2*a);
  const walking=id==='walk'||id==='run'||id==='sprint';
  const dive=id==='talon_dive'||id==='air_strike';
  const flight=winged?flightPose(dive?'glide':id,t,rig,lift):null;
  const attack=attackPose(id,t,rig,lift,dive?flight:null);
  const water=id.startsWith('swim'),dodge=id.startsWith('dodge');
  const delta=bones.map(q),shift=v(),turns=[],moved=[];
  const set=(name,x,y,z)=>{if(names.has(name))delta[names.get(name)]=rot(x,y,z)};
  let pitch=0,yaw=0,roll=0,spine=0,sway=0,neck=0,head=0,look=0,tilt=0;
  let tailLift=0,tailYaw=(.15*s+.045*twice)*tail,tailLag=.14*sin(a-.8)*tail;
  let air=0,hop=0,tuck=0;
  // Wing rotations are mirrored. Folded wings sweep alongside the flanks.
  let sweep=bird?1.13:.88,dihedral=bird?.09:.27,tip=.41,lag=-.16,twist=.03;
  if(walking){
    const body=gaitBody(id,t,rig);
    shift.set(body.x,body.y,body.z);
    ({pitch,yaw,roll,spine,sway,neck,head,look,tilt,tailLift,tailYaw,tailLag}=body);
    sweep+=body.sweep;dihedral+=body.dihedral;
  }else if(water){
    const idle=id==='swim_idle',dive=id==='swim_dive';
    shift.set(.028*s,(idle?.048:.027)*twice,0);
    pitch=(dive?.19:bird?.055:-.028)+.024*twice;
    roll=.083*s;sway=.075*sin(a-.65);
    neck=(dive?.08:-.14)-.042*twice;
    head=dive?.04:.105;look=-.055*s;tilt=-.46*roll;
    tailYaw=.27*tail*sin(a-.9);tailLag=.25*tail*sin(a-1.58);
    if(bird&&dive){sweep=.8+.23*c;dihedral=.22*twice;lag=.23*sin(2*a-.95)}
  }else if(attack||flight){
    const body=attack||flight;
    ({pitch,yaw,roll,spine,sway,neck,head,look,tilt,tailLift,tailYaw,tailLag,hop}=body);
    shift.copy(body.shift);
    if(flight)({sweep,dihedral,tip,lag,twist}=flight);
  }else if(id==='jump'||id==='land'||dodge){
    const land=id==='land',sign=id==='dodge_left'?1:-1;
    const squat=land?pulse(t,0,.22,.31,.94):pulse(t,0,.14,.17,.29)+.85*pulse(t,.71,.815,.84,1);
    const u=clamp((t-.225)/.53);
    const riseArc=4*u*(1-u);
    air=land?0:pulse(t,.205,.41,.61,.785);
    hop=land?0:(dodge?.17:lift?.91:0)*riseArc;
    shift.y=-(dodge?.17:.245)*squat;
    pitch=.084*squat-.2*sin(TAU*u)*air;
    neck=-.71*pitch;tailLift=-.12*squat+.19*air;
    if(dodge){
      const lean=pulse(t,.04,.32,.6,.98);
      shift.x=sign*.166*lean;roll=-sign*.184*lean;sway=sign*.136*lean;
      look=-.37*sway;tailYaw=.23*sign*lean
    }
    dihedral+=.49*air;sweep-=.56*air;
  }else if(id==='crouch'||id==='sleep'||id==='eat'){
    const sleep=id==='sleep',eat=id==='eat';
    tuck=sleep?.95: eat?.34+.06*twice:rise(t,.04,.91);
    shift.set(0,-(sleep?.45:.31)*tuck,-.095*tuck);
    pitch=eat?.13+.035*twice:.043*tuck;
    spine=sleep?.063+.014*s:.042*tuck;
    neck=eat?.64+.114*twice:sleep?.46+.02*s:.17*tuck;
    head=eat?.39+.13*cos(2*a-.4):sleep?.31+.021*c:-.085*tuck;
    look=sleep?.47:eat?.13*s:0;
    tailYaw=sleep?.73:.16*s;tailLag=sleep?.55:.15*sin(a-.6);
    tailLift=sleep?.2:.076*tuck;
  }else if(id==='hit'||id==='roar'){
    const hit=id==='hit',roar=!hit;
    const load=hit?0:pulse(t,0,.21,.23,.43);
    const push=hit?pulse(t,0,.18,.23,.85):pulse(t,.18,.42,.71,1);
    shift.set(hit?.095*push:0,-.17*load-(hit?.133:.043)*push,(-.112*load+(hit?-.154:.157)*push)*drive);
    pitch=.08*load+(hit?.084:-.065)*push;
    roll=(hit?.14:.035)*push;
    spine=roar?-.05*push:.027*load;
    neck=(roar?-.43+.034*sin(9*a):.21)*push-.163*load;
    head=(roar?-.28:-.30)*push+.1*load;
    look=hit?-.28*push:.049*load;
    tailLift=.21*push;tailYaw=.18*push;tailLag=.22*load;
    dihedral+=.38*push;sweep-=.41*push;
  }else{
    const shake=id==='shake'?pulse(t,0,.14,.79,1):0;
    const wag=id==='tail_wag';
    shift.y=-.016*(1-c);
    roll=shake*.087*sin(4*a-1.85);
    spine=-.018*(1-c);
    sway=.094*shake*sin(4*a-1);
    neck=.032*sin(a-.43);head=-.014*s;
    look=id==='look'?.67*sin(a-.23):shake?.33*sin(4*a):.061*s;
    tilt=id==='look'?.14*twice:.26*shake*sin(4*a+.56);
    tailYaw=wag?.64*s+.079*twice:tailYaw;
    tailLag=wag?.47*sin(a-.7):tailLag;
    tailLift=wag?.14+.078*twice:.04*s;
    if(!winged){
      // Look, hold, then turn the other way. The shoulders and tail
      // balance the turn while the planted paws stay in place.
      const gaze=id==='look'?pulse(t,.025,.166,.28,.48)-.78*pulse(t,.497,.642,.79,.984):0;
      const sniff=id==='idle'?pulse(t,.18,.24,.25,.32)+.64*pulse(t,.335,.392,.408,.49):0;
      if(id==='look'){look=.66*gaze;tilt=.105*gaze+.036*twice}
      shift.x=(wag?-.017:.025)*s+.048*gaze;
      shift.z=.028*sniff+.009*(1-c);
      roll-=.018*s+.037*gaze;
      sway+=.096*gaze-(wag?.09:0)*s;
      neck+=.066*sniff-.045*abs(gaze);
      head+=.029*sniff;
      tailYaw-=.13*gaze;tailLag-=.105*gaze
    }
    dihedral+=.041*c;sweep-=.028*s
  }
  shift.multiplyScalar(L);
  set('Hips',pitch,yaw,roll);
  set('Spine',spine*.6,sway*.59,0);
  set('Chest',spine*.4,sway*.41,-.27*roll);
  set('Neck',neck,.41*look,tilt*.35);
  set('Head',head,.59*look,tilt*.65);
  set('Tail',tailLift,tailYaw,0);set('TailTip',.61*tailLift,tailLag,0);
  if(winged)for(const sign of [1,-1]){
    const side=sign===1?'_L':'_R';
    if(attack){
      const w=attack.wing(sign);
      set('Wing'+side,...w.base);
      set('WingWrist'+side,...w.wrist);
      set('WingTip'+side,...w.tip)
    }else{
      set('Wing'+side,twist,sign*sweep,sign*dihedral);
      set('WingTip'+side,flight?flight.tipTwist:-twist*.59,sign*tip,sign*lag);
      if(flight)set('WingWrist'+side,flight.wristTwist,sign*flight.wristSweep,sign*flight.wristBend)
    }
  }

  // Positions after torso motion, before leg constraints.
  for(const i of order){
    const parent=bones[i].parent;
    if(parent<0){turns[i]=delta[i];moved[i]=points[i].clone()}
    else{
      turns[i]=turns[parent].clone().multiply(delta[i]);
      moved[i]=points[i].clone().sub(points[parent]).applyQuaternion(turns[parent]).add(moved[parent])
    }
    if(i===hips)moved[i].add(shift)
  }
  const goals=legs.map(leg=>{
    const {fore,sign,reach}=leg;
    const offset=points[leg.c].clone().sub(moved[leg.a]);
    let toe=0;
    if(walking){
      const step=stride(id,t,leg,rig);
      offset.add(v(step.x,step.y,step.z));toe=step.pitch
    }else if(water){
      const low=id==='swim_idle',u=phase(t-(sign===1?0:.5)-(fore?.5:0));
      const beat=TAU*u,take=low?.44:1;
      const sweep=take*.43*cos(beat);
      offset.set(sign*.095,-.665-take*.164*sin(beat),sweep-(bird?.237:0)).multiplyScalar(reach);
      toe=take*.42*sin(beat-.56)
    }else if(attack){
      toe=attackLeg(attack,leg,offset)
    }else if(flight){
      toe=flightLeg(flight,leg,offset)
    }else if(id==='jump'&&!winged){
      // The hind legs finish pushing after the forelegs have folded.
      // Reach forward in descent and land on the forepaws first.
      const fold=fore?pulse(t,.17,.365,.605,.755):pulse(t,.225,.465,.67,.835);
      const extend=rise(t,.43,.68);
      const goal=v(sign*.052,fore?-.52-.25*extend:-.59,fore?.10+.26*extend:-.21+.30*extend).multiplyScalar(reach);
      // Retain toe clearance even when vertical root motion is disabled.
      goal.y=max(goal.y,offset.y+.10*reach);
      offset.lerp(goal,fold);
      toe=fold*(fore?.48-.72*extend:.38-.2*extend)
    }else if(air>0){
      const goal=v(sign*.057,-.59,fore?.165:-.093);
      offset.lerp(goal.multiplyScalar(reach),air);
      toe=.41*air
    }
    return {leg,offset,toe}
  });
  // Lower the shared torso just enough for the longest extension. This
  // avoids clipping and prevents one planted paw from dragging the others.
  // A soft maximum prevents a sharp change in knee angle when support
  // passes from one foot to another. Reserve some flexion in fast gaits.
  const softness=L*(walking?.035:.005);
  const reachRatio=walking?.983:.9998;
  let drop=0;
  for(const {leg,offset} of goals){
    const maxY=sqrt(max(0,leg.reach**2*reachRatio-offset.x**2-offset.z**2));
    const need=-offset.y-maxY;
    drop=max(drop,need)+softness*Math.log1p(Math.exp(-abs(need-drop)/softness))
  }
  for(const {leg,offset,toe} of goals){
    offset.y+=drop;
    solve(leg,offset,turns[bones[leg.a].parent],delta,rot(toe))
  }
  // Compensate part of the actual rise of the shoulders after solving
  // contacts. Limit the angle on short necks and preserve gaze direction.
  const n=names.get('Neck'),h=names.get('Head');
  if(walking&&!winged&&n!==undefined&&bones[h].parent===n){
    const lever=(points[h].z-points[n].z)/L;
    const drift=(moved[h].y-drop-points[h].y)/L+(id==='walk'?.076:id==='run'?.093:.145);
    const adjust=rot(.16*Math.tanh(.63*drift*lever/((lever*lever+.16*.16)*.16)));
    delta[n].multiply(adjust);
    delta[h].premultiply(adjust.invert())
  }
  shift.y+=hop*L-drop;
  return {shift,delta}
}

export function animalClip(id,bones,profile,{speed=1,lift=true,stepShape}={}){
  if(!Object.prototype.hasOwnProperty.call(profiles,profile)||!Object.prototype.hasOwnProperty.call(seconds,id))throw new Error('Mouvement animal indisponible.');
  if(!(Number.isFinite(speed)&&speed>0))throw new Error('Vitesse incorrecte.');
  const rig=measure(bones,profile),duration=seconds[id]*rig.tempo;
  const rate=['idle','sleep','look'].includes(id)?30:['run','sprint','jump','dodge_left','dodge_right'].includes(id)?100:60;
  rig.gait=gait(id,rig);
  if(rig.gait&&stepShape){
    rig.gait.clearance=stepShape.clearance;
    rig.gait.duty=clamp(rig.gait.duty+stepShape.stance,.21,.76)
  }
  const frames=max(32,Math.ceil(duration*rate));
  const times=Float32Array.from({length:frames+1},(_,i)=>duration*i/frames/speed);
  const tracks=[],position=new Float32Array(3*(frames+1));
  tracks.push({bone:rig.hips,path:'translation',times,values:position});
  const rotations=bones.map(()=>new Float32Array(4*(frames+1)));
  const first=pose(id,0,rig,lift);
  for(let f=0;f<=frames;f++){
    const {shift,delta}=!f||(f===frames&&loops.has(id))?first:pose(id,f/frames,rig,lift);
    shift.clone().applyQuaternion(inv(rig.parents[rig.hips])).add(rig.local[rig.hips]).toArray(position,3*f);
    for(let i=0;i<bones.length;i++){
      const values=rotations[i],p=4*f;
      const out=inv(rig.parents[i]).multiply(delta[i]).multiply(rig.parents[i]).multiply(rig.rest[i]).normalize();
      if(f&&out.x*values[p-4]+out.y*values[p-3]+out.z*values[p-2]+out.w*values[p-1]<0)
        out.set(-out.x,-out.y,-out.z,-out.w);
      out.toArray(values,p)
    }
  }
  rotations.forEach((values,bone)=>{
    if(bone!==rig.names.get('Root'))tracks.push({bone,path:'rotation',times,values})
  });
  return {name:id,tracks}
}
export {measure as measureAnimal, solve as placePaw, pose as basePose};
