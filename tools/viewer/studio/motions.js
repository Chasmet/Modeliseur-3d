// Local glTF motion synthesis. In the character frame +Y is up, +Z is forward.
// Distances are relative to the measured legs, not to the file's unit system.
import { Vector3, Quaternion, Euler } from 'three';

const DURATION = Object.freeze({
  idle: 3.2, walk: 1.08, run: .68, jump: 1.05, crouch: 1.8,
  attack_melee: .86, attack_energy: 1.14, hit: .62, defeat: 1.52,
  dodge: .88, defend: 2, drive: 3.2, fly: 2.4, hover: 2.6, swim: 1.6,
  wave: 2.25, rap: 2, climb: 1.8, roll: 1.18, crouch_walk: 1.36,
  land: .64, dance: 2.4
});
const LOOP = new Set(['idle','walk','run','drive','fly','hover','swim','rap',
  'climb','crouch_walk','dance','defend']);
const SIDES = [['_R',-1],['_L',1]];
const {PI,sin,cos,sqrt,abs,min,max} = Math;
const TAU = 2*PI;
const v = (x=0,y=0,z=0)=>new Vector3(x,y,z);
const quat = ()=>new Quaternion();
const rot = (x=0,y=0,z=0)=>quat().setFromEuler(new Euler(x,y,z,'YXZ'));
const inv = q=>q.clone().invert();
const clamp = (x,a,b)=>max(a,min(b,x));
function ease(x) {
  x=clamp(x,0,1);
  return x*x*x*(10+x*(6*x-15));
}
function pulse(t,a,b,c,d) {
  return ease((t-a)/(b-a))-ease((t-c)/(d-c));
}

// Project a bend direction into the plane perpendicular to the limb.
function tangent(offset,axis) {
  return offset.clone().addScaledVector(axis,-axis.dot(offset));
}
function chain(first,second,third,positions) {
  const u=positions[second].clone().sub(positions[first]);
  const w=positions[third].clone().sub(positions[second]);
  const rest=u.clone().add(w), reach=u.length()+w.length();
  if (min(u.length(),w.length())<1e-8 || rest.length()<1e-8)
    throw new Error('Articulations confondues. Vérifie la pose de repos.');
  const anchor=tangent(u,rest.clone().normalize());
  return {first,second,third,u,w,rest,reach,anchor};
}

// Two-bone inverse kinematics. Preserve the bind bend near the rest pose
// (including a slightly backwards knee) and gradually turn it toward the pole.
function solve(chain,target,pole,parentDelta,tipDelta,set) {
  const {first,second,third,u,w,rest,anchor,reach}=chain;
  const dir=target.clone().normalize();
  const dist=clamp(target.length(),abs(u.length()-w.length())+reach*1e-7,reach);
  const x=(u.lengthSq()-w.lengthSq()+dist*dist)/(2*dist);
  const radius=sqrt(max(0,u.lengthSq()-x*x));
  const bend=tangent(pole,dir);
  if (bend.lengthSq()<1e-14) bend.copy(tangent(v(1,0,0),dir));
  bend.normalize();
  const blend=ease(sqrt(target.distanceTo(rest)/reach)*3.65);
  if (blend<1 && anchor.lengthSq()>1e-14) {
    const start=tangent(anchor,dir).normalize();
    const arc=Math.atan2(dir.dot(start.clone().cross(bend)),start.dot(bend));
    bend.copy(start.applyAxisAngle(dir,arc*blend));
  }
  const elbow=dir.clone().multiplyScalar(x).addScaledVector(bend,radius);
  const top=quat().setFromUnitVectors(u.clone().normalize(),elbow.clone().normalize());
  const low=quat().setFromUnitVectors(w.clone().normalize(),
    dir.multiplyScalar(dist).sub(elbow).normalize());
  set(first,inv(parentDelta).multiply(top));
  set(second,inv(top).multiply(low));
  if (tipDelta) set(third,inv(low).multiply(tipDelta));
}

function measure(bones) {
  const names=new Map(bones.map((b,i)=>[b.name,i]));
  const required=name=>{
    const i=names.get(name);
    if(i===undefined) throw new Error('Articulation nécessaire introuvable ('+name+').');
    return i;
  };
  const hips=required('Hips');
  const rest=bones.map(b=>quat().fromArray(b.rotation||[0,0,0,1]).normalize());
  const local=bones.map(b=>v().fromArray(b.translation));
  const basis=[], positions=[], visiting=new Set();
  function visit(i) {
    if (basis[i]) return;
    if (!bones[i] || visiting.has(i)) throw new Error('Hiérarchie du squelette invalide.');
    visiting.add(i);
    const p=bones[i].parent;
    if (p>=0) visit(p);
    basis[i]=p>=0?basis[p].clone().multiply(rest[i]):rest[i].clone();
    positions[i]=p>=0?local[i].clone().applyQuaternion(basis[p]).add(positions[p]):local[i].clone();
    visiting.delete(i);
  }
  bones.forEach((b,i)=>visit(i));
  const parent=bones.map(b=>b.parent>=0?basis[b.parent]:quat());
  const legs={},arms={};
  for (const [s] of SIDES) {
    legs[s]=chain(required('UpperLeg'+s),required('LowerLeg'+s),required('Foot'+s),positions);
    arms[s]=chain(required('UpperArm'+s),required('ForeArm'+s),required('Hand'+s),positions);
  }
  const L=(legs._L.reach+legs._R.reach)*.5;
  if(!Number.isFinite(L)||L<1e-7) throw new Error('Longueur de jambe invalide.');
  return {names,hips,legs,arms,L,rest,local,positions,parent,bones};
}

// Keep extremal vertices for each dominant joint in 26 directions. Additional
// evenly spaced samples cover the blended regions. The envelope is reused for
// all poses instead of skinning hundreds of thousands of vertices per frame.
export function floorSamples(pos,joints,weights,bones) {
  if (!pos || !joints || !weights || !bones?.length || pos.length%3 ||
      joints.length!==pos.length/3*4 || weights.length!==joints.length) return null;
  const bins=bones.length*27, limits=new Float64Array(bins).fill(-Infinity);
  const corners=new Int32Array(bins).fill(-1);
  const samples=new Set(),period=max(1,Math.floor(pos.length/3/2800));
  let floor=Infinity;
  for(let i=0,k=0;i<pos.length;i+=3,k+=4) {
    const x=pos[i],y=pos[i+1],z=pos[i+2];
    floor=min(floor,y);
    let at=k;
    for(let n=k+1;n<k+4;n++)if(weights[n]>weights[at])at=n;
    let bin=27*joints[at];
    for(let a=-1;a<=1;a++)for(let b=-1;b<=1;b++) {
      const row=a*x+b*y;
      for(let c=-1;c<=1;c++,bin++){
        const d=row+c*z;
        if(d>limits[bin]){limits[bin]=d;corners[bin]=i;}
      }
    }
    if(i/3%period===0)samples.add(i);
  }
  for(const i of corners)if(i>=0)samples.add(i);
  const points=new Float32Array(samples.size*3);
  const indices=new Uint16Array(samples.size*4);
  const influences=new Float32Array(samples.size*4);
  let p=0,k=0;
  for (const i of samples) {
    points[p++]=pos[i];points[p++]=pos[i+1];points[p++]=pos[i+2];
    const l=i/3*4, sum=weights[l]+weights[l+1]+weights[l+2]+weights[l+3];
    if(!sum)return null;
    for(let j=l;j<l+4;j++,k++){
      indices[k]=joints[j]*4;influences[k]=weights[j]/sum;
    }
  }
  return {points,indices,influences,floor};
}

// Only the vertical row of each skinning matrix is needed for contacts.
function floorGap(support,rest,points,turns) {
  const {indices,influences,points:p,floor}=support;
  const rows=new Float64Array(rest.length*4);
  for(let i=0;i<rest.length;i++) {
    const {x,y,z,w}=turns[i];
    const a=2*(x*y+z*w), b=1-2*(x*x+z*z), c=2*(y*z-x*w);
    rows[4*i]=a;rows[4*i+1]=b;rows[4*i+2]=c;
    rows[4*i+3]=points[i].y-a*rest[i].x-b*rest[i].y-c*rest[i].z;
  }
  let bottom=Infinity;
  for(let i=0,k=0;i<p.length;i+=3) {
    let y=0;
    for(let n=0;n<4;n++,k++){
      if(!influences[k])continue;
      const r=indices[k];
      y+=influences[k]*(rows[r]*p[i]+rows[r+1]*p[i+1]+rows[r+2]*p[i+2]+rows[r+3]);
    }
    bottom=min(bottom,y);
  }
  return bottom-floor;
}

// Estimate support from the moving skeleton rather than lowering the pelvis
// on a timer. In the middle of a roll the back and shoulders carry the load.
function keepAboveFloor(rig,delta,hip) {
  const {names,hips,L,legs,positions}=rig;
  const ankle=min(positions[legs._R.third].y,positions[legs._L.third].y);
  const root=positions[names.get('Root')];
  const floor=root && root.y<ankle && root.y>ankle-.35*L ? root.y : ankle-.15*L;
  const center=positions[hips], low=center.y+hip.y;
  let gap=low-.235*L-floor;
  const points=[],turns=[];
  points[hips]=center.clone().add(hip);
  turns[hips]=delta.get(hips)||quat();
  function world(i) {
    if (points[i]) return;
    const p=rig.bones[i].parent;
    if (p<0) {
      points[i]=positions[i];turns[i]=quat();return;
    }
    world(p);
    points[i]=positions[i].clone().sub(positions[p]).applyQuaternion(turns[p]).add(points[p]);
    turns[i]=turns[p].clone().multiply(delta.get(i)||quat());
  }
  if(rig.support) {
    for(let i=0;i<positions.length;i++)world(i);
    const sampled=floorGap(rig.support,positions,points,turns);
    if(Number.isFinite(sampled)&&abs(sampled)<1.8*L) {
      hip.y-=sampled;
      return;
    }
  }
  function contact(name,radius) {
    const i=names.get(name);
    if(i===undefined)return;
    world(i);
    const r=radius===null?positions[i].y-floor:min(radius*L,positions[i].y-floor);
    gap=min(gap,points[i].y-r-floor);
  }
  contact('Spine',.26);
  contact('Chest',.275);
  contact('Neck',.15);
  contact('Head',.242);
  for(const [side] of SIDES) {
    contact('UpperArm'+side,.12);contact('ForeArm'+side,.094);
    contact('Hand'+side,.14);contact('LowerLeg'+side,.10);
    contact('Foot'+side,null);contact('Toe'+side,.071);
  }
  hip.y-=gap;
}

function sample(id,t,rig,lift) {
  const {names,hips,legs,arms,L,positions}=rig;
  const theta=TAU*t, s=sin(theta), c=cos(theta), b=sin(2*theta);
  const delta=new Map();
  const set=(i,q)=>{ if (i!==undefined) delta.set(i,q); };
  const turn=(name,x=0,y=0,z=0)=>set(names.get(name),rot(x,y,z));
  const upper=(s,x,y,z,flex,wrist=0)=>{
    turn('UpperArm'+s,x,y,z);
    turn('ForeArm'+s,flex);
    turn('Hand'+s,wrist);
  };
  const hip=v();
  const shift=(x,y,z)=>hip.set(x*L,y*L,z*L);
  // Ankle positions are measured in the original model frame. Subtract
  // both pelvis travel and the motion of the hip sockets due to pelvis yaw.
  function plant(side,sign,ankle=v(),pitch=0) {
    const leg=legs[side], pelvis=delta.get(hips)||quat();
    const center=positions[leg.first].clone().sub(positions[hips]);
    const displacement=center.clone().applyQuaternion(pelvis).sub(center).add(hip);
    const aim=leg.rest.clone().add(ankle).sub(displacement);
    solve(leg,aim,v(.16*sign,0,1),pelvis,rot(pitch),set);
  }
  const both=()=>{ for(const [side,sign] of SIDES) plant(side,sign); };
  function scarf(flex,yaw=0) {
    turn('Scarf_01',flex,yaw);
    turn('Scarf_02',flex*.46,yaw*.51);
    turn('Scarf_03',-.18*flex,.23*yaw);
  }
  switch(id) {
    case 'idle': {
      turn('Spine',.018*s,.026*c);
      turn('Chest',-.03*s);
      turn('Head',.028*s,.105*sin(theta-.4),.02*c);
      for(const [side,sign] of SIDES) upper(side,.028*sign*c,0,.022*sign*s,-.053+.035*s);
      scarf(.05*sin(theta-.6));
      break;
    }
    case 'walk':
    case 'run':
    case 'crouch_walk': {
      const run=id==='run', low=id==='crouch_walk';
      const stance=run?.35:.59, stride=run?.375:low?.215:.29;
      // Phase zero is heel strike for the right foot. During contact the
      // foot moves backwards at constant speed, so a game can match it.
      const offset=theta-PI*stance;
      const weight=cos(offset);
      const bounce=weight*weight;
      const wave=-sin(offset);
      const height=low?-.218-.021*bounce:run?-.025-.126*bounce:-.071+.048*bounce;
      shift(-(run?.021:.045)*weight,height,low?-.145:0);
      turn('Spine',low?.275:run?.16:.052,.048*wave,.023*weight);
      turn('Chest',low?.11:.016,(run?.15:.10)*wave);
      turn('Neck',low?-.21:run?-.103:-.033);
      turn('Head',low?-.1:-.028,-.105*wave,-.016*weight);
      for (const [side,sign] of SIDES) {
        const f=(t+(sign>0?.5:0))%1;
        const leg=legs[side];
        const swing=clamp((f-stance)/(1-stance),0,1);
        const step=sin(PI*swing);
        const reach=f<=stance ? stride*(1-2*f/stance)
          : -stride*cos(PI*swing)-(run?.20:.09)*sin(TAU*swing)*step;
        const heel=(run?.485:low?.105:.16)*step**1.65*(1+.50*cos(PI*swing));
        const pitch=(run?.94:.43)*step*sin(PI*(.71-swing));
        const target=v(-leg.rest.x*.55,heel*L,reach*L-leg.rest.z);
        plant(side,sign,target,pitch);
        const push=sign*wave;
        upper(side,-(run?.65:low?.25:.35)*push+(run?.13:0),0,
          sign*(.045+.018*weight),run?-1.03-.19*push:low?-.76-.08*push:-.25-.14*push);
      }
      scarf((run?.32:.12)+.08*sin(2*theta-.4),.1*wave);
      break;
    }
    case 'jump':
    case 'land': {
      const jump=id==='jump';
      const take=.235, down=.75;
      const air=jump?clamp((t-take)/(down-take),0,1):0;
      const weight=jump?pulse(t,0,.135,.135,take)+pulse(t,down,.855,.855,1)
        :pulse(t,0,.28,.33,1);
      const tuck=sin(PI*air)**2;
      const altitude=lift?4*air*(1-air)*.41:0;
      shift(0,altitude-.134*weight,-.077*weight);
      turn('Spine',.29*weight+.08*tuck);
      turn('Neck',-.21*weight-.06*tuck);
      const reach=jump?pulse(t,.125,.31,.52,.79):0;
      for (const [side,sign] of SIDES) {
        plant(side,sign,v(0,(altitude+.128*tuck)*L,(.045+.071*sign)*tuck*L),.19*tuck);
        upper(side,.31*weight-1.11*reach,0,sign*(.09*weight+.33*reach),-.52*reach-.27*weight);
      }
      scarf(.25*reach-.18*weight);
      break;
    }
    case 'crouch': {
      const dip=pulse(t,0,.33,.61,.955);
      const lean=.75*dip+.25*pulse(t,0,.29,.59,.925);
      const hold=pulse(t,.025,.355,.635,.98);
      shift(0,-.268*dip,-.19*dip);
      both();
      turn('Spine',.25*lean);
      turn('Chest',.138*lean);
      turn('Neck',-.226*lean);
      turn('Head',-.095*hold);
      for(const [side,sign] of SIDES) upper(side,-.20*hold,.044*sign*hold,.025*sign*hold,-.35*hold);
      scarf(-.24*hold);
      break;
    }
    case 'defend': {
      shift(0,-.084+.008*s,-.041);
      both(); turn('Spine',.18+.017*s,.14);
      turn('Neck',-.125,-.1);
      for (const [side,sign] of SIDES) {
        upper(side,-.49-.107*sign+.025*c,-.22*sign,-.04*sign,-1.69+.06*sign);
        turn('ForeArm'+side,-1.69+.06*sign,-.48*sign,-.12*sign);
      }
      break;
    }
    case 'attack_melee':
    case 'attack_energy': {
      const two=id==='attack_energy';
      const charge=pulse(t,0,.28,two?.41:.29,two?.57:.455);
      const extend=pulse(t,two?.37:.265,two?.58:.465,two?.67:.50,.91);
      const guard=pulse(t,0,.23,.57,.97);
      shift((two?0:-.037)*charge,-.076*charge-.032*extend,-.053*charge+.075*extend);
      both();
      turn('Spine',.067*charge+.12*extend,two?0:-.165*charge+.18*extend);
      turn('Chest',-.053*charge,two?0:-.30*charge+.34*extend);
      turn('Head',-.11*extend,two?0:.32*charge-.38*extend);
      for(const [side,sign] of SIDES) {
        const k=two||sign<0?extend:0;
        upper(side,.23*charge-1.42*k-.22*(guard-k),-.18*sign*k,
          sign*(.17*charge+.032*k),-1.36*max(0,guard-k)-.08*k,.13*k);
      }
      scarf(.27*extend,-.25*charge);
      break;
    }
    case 'hit': {
      const recoil=pulse(t,0,.205,.26,.89),bow=pulse(t,.16,.50,.53,1);
      shift(0,-.061*recoil-.035*bow,-.09*recoil);
      both();turn('Spine',-.27*recoil+.12*bow,.16*recoil,.054*recoil);
      turn('Head',-.24*recoil+.16*bow,-.19*recoil);
      for(const [side,sign] of SIDES) upper(side,-.27*recoil,0,.21*sign*recoil,-.53*bow);
      scarf(-.2*recoil);break;
    }
    case 'defeat': {
      const drop=ease((t-.06)/.65), flatten=ease((t-.28)/.46),hit=pulse(t,.69,.76,.76,.95);
      shift(0,-.98*drop+.055*hit,-.57*drop);
      turn('Hips',-1.55*flatten+.19*hit);
      turn('Spine',-.10*pulse(t,0,.18,.22,.52)+.08*hit);
      turn('Head',.17*drop+.14*hit,.39*drop);
      for(const [side,sign] of SIDES) {
        const fold=pulse(t,0,.32,.4,.73);
        turn('UpperLeg'+side,-.58*fold-.08*drop,0,.11*sign*drop);
        turn('LowerLeg'+side,1.16*fold+.12*drop);
        turn('Foot'+side,-.51*fold-.12*drop);
        upper(side,-.47*fold-.05*drop,0,sign*(.52*drop+.20*fold),-.23*drop);
      }
      turn('Scarf_01',-.32*flatten,.92*flatten);
      keepAboveFloor(rig,delta,hip);
      break;
    }
    case 'dodge': {
      const slip=pulse(t,0,.41,.49,1);
      const duck=pulse(t,0,.28,.55,.93);
      shift(-.29*slip,-.19*duck,-.09*duck);
      both();turn('Spine',.2*duck,-.16*slip,.38*slip); turn('Head',-.22*duck,0,-.20*slip);
      for (const [side,sign] of SIDES) upper(side,-.26*duck,0,.14*sign*slip,-1.08*duck);
      break;
    }
    case 'drive': {
      shift(0,-.38,0);
      const steer=.27*s+.07*sin(2*theta);
      turn('Spine',-.035,.027*s,.034*s);
      turn('Head',.04,.23*sin(theta+.2),-.024*s);
      for (const [side,sign] of SIDES) {
        const pedal=(sign<0?.08:.022)*sin(theta+.4);
        turn('UpperLeg'+side,-1.36+.45*pedal,0,.077*sign);
        turn('LowerLeg'+side,1.01-.67*pedal);
        turn('Foot'+side,.12+pedal);
        const arm=arms[side];
        const goal=v(sign*(-.13+.035*c),-.31+sign*.44*steer,.78);
        solve(arm,goal.multiplyScalar(arm.reach),v(.31*sign,-1,0),
          quat(),null,set);
        turn('Hand'+side,-.03,0,steer);
      }
      break;
    }
    case 'fly':
    case 'swim': {
      const swim=id==='swim';
      shift(0,.029*(swim?b:s),0);
      turn('Hips',swim?1.50+.035*b:1.32+.042*s,0,swim?.18*s:.047*c);
      turn('Spine',swim?-.04:-.126,0,swim?.08*s:0);
      turn('Chest',-.15,0,swim?.15*s:.027*c);
      turn('Neck',-.45);turn('Head',-.39,swim?.53*max(0,s):.14*c);
      for (const [side,sign] of SIDES) {
        const q=theta+(sign<0?PI:0);
        turn('UpperLeg'+side,(swim?.25:.05)*sign*b+.05);
        turn('LowerLeg'+side,.073+(swim?.38:.095)*max(0,-sign*b));
        turn('Foot'+side,.57);
        if(swim) upper(side,-PI+q,sign*.08,sign*(.23+.065*cos(q)),-.36-.38*sin(q));
        else upper(side,-2.61+.034*s,0,sign*.046,-.12);
      }
      scarf(.51+.14*b,.1*s);break;
    }
    case 'hover': {
      shift(0,.031*s,0);turn('Spine',-.064+.033*c);turn('Head',.09,.22*c);
      for(const [side,sign] of SIDES) {
        turn('UpperLeg'+side,-.21+.08*sign+.058*c);
        turn('LowerLeg'+side,.41-.14*sign+.085*c);turn('Foot'+side,.31);
        upper(side,.12,.023*s,sign*(.41+.082*s),-.21+.045*s);
      }
      scarf(.21+.11*c);break;
    }
    case 'wave': {
      const wave=pulse(t,0,.24,.74,1), swing=wave*sin(theta*3);
      turn('Spine',.032*wave,.147*wave,-.071*wave);turn('Head',-.017*wave,-.09*wave,.166*wave);
      turn('UpperArm_R',-.29*wave,0,-1.67*wave);
      turn('ForeArm_R',-.26*wave,.06*wave,-.73*wave-.265*swing);
      turn('Hand_R',-.25*wave,0,-.43*swing);
      scarf(.049*wave);break;
    }
    case 'rap':
    case 'dance': {
      const rap=id==='rap', beat=.5-.5*cos(theta*4);
      shift((rap?.057:.19)*s,-.055-(rap?.042:.13)*beat-.027*s*s,-.032*beat);
      both();
      turn('Spine',.063*beat,.173*c,(rap?.037:.184)*s);
      turn('Chest',.042*beat,.16*c);turn('Head',.105*sin(4*theta-.29),-.26*c,-.08*s);
      for(const [side,sign] of SIDES) {
        if(rap) upper(side,-.45-.30*sign*s,-.19*sign,.2*sign,-.86-.43*sign*b);
        else upper(side,-.79-.38*sign*c,0,sign*(.79+.66*sign*s),-.77-.51*sign*b);
      }
      scarf(.21*b,.091*s);break;
    }
    case 'climb': {
      shift(.072*s,.049*b,0);turn('Spine',.19,-.114*s);
      turn('Neck',-.28);turn('Head',-.26,.093*s);
      for (const [side,sign] of SIDES) {
        upper(side,-1.74-.85*sign*c,-.074*sign,.06*sign,-.69+.58*sign*c);
        turn('UpperLeg'+side,-.69+.51*sign*c,0,.09*sign);
        turn('LowerLeg'+side,1.09-.76*sign*c);
        turn('Foot'+side,-.31+.23*sign*c);
      }
      break;
    }
    case 'roll': {
      const tuck=pulse(t,0,.24,.76,1);
      const spin=ease((t-.13)/.74);
      shift(0,-.66*tuck+.16*tuck*sin(PI*spin)**2,0);
      turn('Hips',TAU*spin);turn('Spine',.62*tuck);turn('Chest',.39*tuck);turn('Head',.45*tuck);
      for (const [side,sign] of SIDES) {
        turn('UpperLeg'+side,-1.58*tuck,0,.057*tuck*sign);
        turn('LowerLeg'+side,2.06*tuck);turn('Foot'+side,-.29*tuck);
        upper(side,-1.18*tuck,0,.08*sign*tuck,-.86*tuck);
      }
      turn('Scarf_01',-.23*tuck,.84*tuck);
      keepAboveFloor(rig,delta,hip);
      break;
    }
  }
  return {hip,delta};
}

/** Generate independent local translation / quaternion tracks for a glTF skin. */
export function makeClip(id,bones,{speed=1,lift=true,support=null}={}) {
  if (!Object.prototype.hasOwnProperty.call(DURATION,id)) throw new Error('Mouvement inconnu.');
  if (!Number.isFinite(speed)||speed<=0) throw new Error('Vitesse incorrecte.');
  const rig=measure(bones);
  rig.support=support;
  const frames=Math.ceil(DURATION[id]*(id==='idle'?30:['jump','land','dodge','crouch'].includes(id)?100:60));
  const times=Float32Array.from({length:frames+1},(_,i)=>i*DURATION[id]/frames/speed);
  const tracks=[];
  const data=new Map();
  const position=new Float32Array(3*(frames+1));
  let travel=false,first;
  for(let f=0;f<=frames;f++) {
    const pose=f===frames&&LOOP.has(id)?first:sample(id,f/frames,rig,lift);
    if (!f) first=pose;
    if (pose.hip.lengthSq()>0) travel=true;
    const h=rig.hips;
    pose.hip.clone().applyQuaternion(inv(rig.parent[h])).add(rig.local[h]).toArray(position,3*f);
    for(const [bone,q] of pose.delta) {
      let values=data.get(bone);
      if (!values) {
        values=new Float32Array(4*(frames+1));data.set(bone,values);
      }
      // Convert a rotation expressed in the model's rest axes to local glTF
      // axes. Keep quaternions on one hemisphere across each interpolation.
      const out=inv(rig.parent[bone]).multiply(q).multiply(rig.parent[bone])
        .multiply(rig.rest[bone]).normalize();
      const p=4*f;
      if(f&&out.x*values[p-4]+out.y*values[p-3]+out.z*values[p-2]+out.w*values[p-1]<0)
        out.set(-out.x,-out.y,-out.z,-out.w);
      out.toArray(values,p);
    }
  }
  if(travel)tracks.push({bone:rig.hips,path:'translation',times,values:position});
  for (const [bone,values] of data) tracks.push({bone,path:'rotation',times,values});
  return {name:id,tracks};
}
