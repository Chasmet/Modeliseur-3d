// Local glTF motion synthesis. In the character frame +Y is up, +Z is forward.
// Distances are relative to the measured legs, not to the file's unit system.
import { Vector3, Quaternion, Euler } from 'three';

const DURATION = Object.freeze({
  idle: 3.2, walk: 1.08, run: .68, jump: 1.05, crouch: 1.8,
  attack_melee: .86, attack_energy: 1.14, hit: .62, defeat: 1.52,
  dodge: .88, dodge_left: .68, dodge_right: .68, defend: 2, drive: 3.2, fly: 2.4, hover: 2.6, swim: 1.64,
  swim_idle: 2.45, swim_dive: 1.21, breaststroke: 2.27,
  wave: 2.25, rap: 2, climb: 1.8, roll: 1.18, crouch_walk: 1.36,
  land: .64, dance: 2.4,
  sprint: .57, walk_back: 1.23, strafe_left: 1.04, strafe_right: 1.04,
  turn_left: 3.28, turn_right: 3.28, jump_forward: 1.18, fall: 1.64,
  crawl: 1.42, sit: 1.42, stand_up: 1.24, kneel: 1.45, push: 1.36, pull: 1.52,
  carry: 1.27, punch_left: .68, punch_right: .76, kick: 1.08, kick_left: 1.08,
  combo: .38, kick_combo: .79, // Nominal seconds per beat before accents.
  hurt_back: .83, cheer: 2.32, clap: 1.13, point: 1.94, look: 3.45,
  bow: 2.13, stretch: 3.84
});
const LOOP = new Set(['idle','walk','run','drive','fly','hover','swim','swim_idle','swim_dive','breaststroke','rap',
  'climb','crouch_walk','dance','defend','sprint','walk_back','strafe_left','strafe_right',
  'turn_left','turn_right','fall','crawl','push','pull','carry','clap','look','combo','kick_combo']);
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
  // The pelvis width varies across models. Leave space between the feet
  // even when a wide bind pose is brought into a streamlined kick.
  const sockets=abs(positions[legs._L.first].x-positions[legs._R.first].x);
  const alignment=clamp(.142-sockets/(2*L),-.135,.11);
  return {names,hips,legs,arms,L,rest,local,positions,parent,bones,alignment};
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

// A single deterministic timeline for preview and export. Each beat includes
// a distinct return, even when two consecutive beats use the same limb.
function sequence(id,pattern) {
  const sides=typeof pattern==='string' && /^[GD]{2,8}$/.test(pattern)?pattern:'GDGD';
  const pad=id==='combo'?.158:.106;
  let end=pad;
  const beats=Array.from(sides,(side,i)=>{
    const start=end;
    const accent=i===sides.length-1?1.09:side===sides[i-1]?.94:i%2?.97:1.03;
    const length=DURATION[id]*accent;
    end+=length;
    return {start,length,sign:side==='G'?1:-1};
  });
  const duration=end+pad;
  return {pattern:sides,duration,beats,at(t) {
    const time=t*duration;
    const beat=beats.find(b=>time<b.start+b.length)||beats[beats.length-1];
    return {sign:beat.sign,phase:clamp((time-beat.start)/beat.length,0,1),
      ready:pulse(time,0,pad,duration-pad,duration)};
  }};
}

// The controller can play a single beat of the actual exported series. The
// loaded duration already reflects the speed chosen in the manual editor.
export function beatWindow(id,pattern,index,duration){
  const plan=sequence(id,pattern),beat=plan.beats[index],scale=duration/plan.duration;
  return {start:beat.start*scale,end:(beat.start+beat.length)*scale}
}

// Directions in the thorax frame: lateral, towards the crown, then towards
// the sternum. Curves pass through the catch, pull, push, exit and recovery.
// Interpolating directions rather than positions keeps both bone lengths.
const CRAWL = [
  [.08,.986,.15, .02,.93,.36],
  [.21,.92,.32, -.08,.75,.66],
  [.56,.72,.44, -.28,.21,.94],
  [.70,.27,.68, -.42,-.19,.88],
  [.51,-.37,.78, -.40,-.68,.61],
  [.33,-.80,.51, -.18,-.87,.45],
  [.25,-.97,.05, -.10,-.95,.32],
  [.35,-.84,-.43, -.02,-.88,.47],
  [.68,-.46,-.57, .15,-.43,.89],
  [.84,.19,-.50, .14,.23,.96],
  [.71,.66,-.24, -.25,.83,.50],
  [.31,.95,.05, -.18,.97,.14]
];
const BREAST = [
  [.05,.99,.08, -.28,.95,.12],
  [.09,.99,.09, -.12,.98,.17],
  [.40,.89,.16, .26,.91,.33],
  [.79,.58,.21, .14,.69,.72],
  [.87,.22,.42, -.58,.34,.74],
  [.71,-.24,.66, -.83,.50,.23],
  [.35,-.39,.84, -.68,.71,-.11],
  [.18,.52,.83, -.57,.81,-.15],
  [.17,.90,.38, -.43,.90,-.05],
  [.08,.99,.13, -.33,.94,.06],
  [.05,.99,.08, -.28,.95,.12],
  [.05,.99,.08, -.28,.95,.12]
];
function stroke(keys,phase){
  const n=keys.length, k=phase*n, i=Math.floor(k), t=k-i;
  const a=keys[(i+n-1)%n],b=keys[i%n],c=keys[(i+1)%n],d=keys[(i+2)%n];
  return b.map((x,j)=>x+.5*t*(c[j]-a[j]+t*(2*a[j]-5*x+4*c[j]-d[j]+t*(3*x-a[j]-3*c[j]+d[j]))));
}
function swimArm(arm,sign,directions,wrist,set){
  const [x,y,z,fx,fy,fz]=directions;
  const elbow=v(x*sign,y,z).normalize(),fore=v(fx*sign,fy,fz).normalize();
  // Swing via the outside of the shoulder. A direct bind-to-overhead arc
  // has an antipodal singularity when the resting arm hangs vertically.
  const side=v(sign);
  const top=quat().setFromUnitVectors(side,elbow).multiply(
    quat().setFromUnitVectors(arm.u.clone().normalize(),side));
  const relative=quat().setFromUnitVectors(arm.w.clone().normalize(),fore.applyQuaternion(inv(top)));
  set(arm.first,top);set(arm.second,relative);set(arm.third,rot(wrist));
}
function swimLeg(leg,sign,pitch,bend,spread,open,point,set){
  // Use measured bind directions. Wide feet in a standing pose should
  // become a narrow flutter kick without changing the imported geometry.
  const down=v(0,-1,0);
  const thigh=rot(pitch,0,spread*sign).multiply(
    quat().setFromUnitVectors(leg.u.clone().normalize(),down));
  const shin=rot(pitch+bend,0,(spread+open)*sign).multiply(
    quat().setFromUnitVectors(leg.w.clone().normalize(),down));
  set(leg.first,thigh);
  set(leg.second,inv(thigh).multiply(shin));
  set(leg.third,inv(shin).multiply(rot(point,sign*open*.67,sign*open*.3)));
}

function sample(id,t,rig,lift,beat) {
  const {names,hips,legs,arms,L,positions,alignment}=rig;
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
  // Reach targets use shoulder-relative units in the moving chest frame.
  function reachHand(side,sign,target,scale,out) {
    const arm=arms[side];
    solve(arm,target.multiplyScalar(scale*arm.reach),v(sign*out,-1,0),quat(),null,set);
  }
  if(rig.gait){
    const waiting=id==='idle',fast=id==='run'||id==='sprint',sprint=id==='sprint';
    const ape=rig.gait==='ape';
    const strength=waiting?0:sprint?1.18:fast?1:.75;
    const stance=fast?.406:.639;
    const rock=cos(theta-PI*stance),swing=sin(theta-PI*stance);
    const stepAt=(phase,extent,lift)=>{
      const u=clamp((phase-stance)/(1-stance),0,1);
      const z=phase<=stance?1-2*phase/stance:-cos(PI*u);
      const h=sin(PI*u)**2;
      return {z:z*extent*strength,up:lift*h*strength}
    };
    if(ape){
      // A low, diagonal knuckle gait. Adapt torso height to arm reach
      // rather than stretching an ordinary biped's wrists to the floor.
      const tilt=waiting?.95:1.168+.048*b;
      const sway=waiting?.29:1;
      turn('Hips',tilt,.077*swing*sway);
      turn('Spine',.308,-.108*swing*sway,.042*rock*sway);
      turn('Chest',.09,-.136*swing*sway);
      turn('Neck',-.532);turn('Head',-.557,.13*swing);
      const floor=rig.support?.floor??(min(positions[legs._R.third].y,positions[legs._L.third].y)-.15*L);
      const shoulder={};
      function shoulderFrame(i){
        if(i===hips)return {p:v(),q:delta.get(i)};
        if(i<0)return {p:v(),q:quat()};
        const parent=rig.bones[i].parent;
        const frame=shoulderFrame(parent);
        const offset=parent<0?v():positions[i].clone().sub(positions[parent]);
        frame.p.add(offset.applyQuaternion(frame.q));
        frame.q=frame.q.clone().multiply(delta.get(i)||quat());
        return frame;
      }
      let height=0;
      for(const [side] of SIDES){
        const arm=arms[side],parent=rig.bones[arm.first].parent;
        const frame=shoulderFrame(parent);
        if(parent>=0)frame.p.add(positions[arm.first].clone().sub(positions[parent]).applyQuaternion(frame.q));
        shoulder[side]=frame;
        height+=(.866*arm.reach+.131*L-frame.p.y)*.5;
      }
      const y=clamp(height/L,.535,.919)+(waiting?.054+.013*s:.033*b*strength);
      shift(-.059*rock*strength,y+(floor-positions[hips].y)/L,-.093);
      for(const [side,sign] of SIDES){
        const f=(t+(sign>0?.5:0))%1;
        const foot=stepAt(f,fast?.307:.223,fast?.24:.156);
        plant(side,sign,v(.118*sign,foot.up,foot.z-.167).multiplyScalar(L),.314*foot.up);
        const arm=arms[side],hand=stepAt((f+.5)%1,fast?.278:.232,.187);
        const frame=shoulder[side];
        const dy=.139+hand.up-y-frame.p.y/L;
        const target=v(sign*.048-hip.x/L,dy,hand.z+.091).multiplyScalar(L);
        // Soften the last few degrees of elbow extension near full reach.
        const ratio=target.length()/arm.reach;
        if(ratio>.9)target.setLength(arm.reach*(.9+.096*Math.tanh((ratio-.9)/.096)));
        solve(arm,target,v(sign*.55,-.03,-1),frame.q,rot(.073+.249*hand.up),set);
      }
    }else{
      // A broad, weighty gait. The shoulders lag each footfall.
      const load=waiting?.012*b:.073*rock*rock;
      shift(-(waiting?.017:.09)*rock,-.12-load,-.059);
      turn('Hips',.098,-.128*swing*strength);
      turn('Spine',.268+.347*load,.194*strength*swing,.054*rock);
      turn('Chest',.054,.182*strength*sin(theta-PI*stance-.43));
      turn('Neck',-.212);turn('Head',-.147,-.092*swing);
      for(const [side,sign] of SIDES){
        const foot=stepAt((t+(sign>0?.5:0))%1,fast?.358:.312,fast?.286:.18);
        plant(side,sign,v(.111*sign,foot.up,foot.z).multiplyScalar(L),foot.up);
        upper(side,-.19+.731*sign*swing*strength,0,sign*(.27+.055*rock),
          -.428-.367*strength+.162*sign*rock*strength);
      }
    }
    scarf(.227+.102*b,.194*swing);
    return {hip,delta};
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
    case 'dodge_left':
    case 'dodge_right': {
      const dir=id==='dodge_left'?1:-1;
      // The controller drives travel. The local offset is a weight
      // transfer, so a sequence of dodges cannot accumulate root drift.
      const load=pulse(t,0,.18,.21,.41),dash=pulse(t,.105,.385,.562,.864);
      const land=pulse(t,.49,.695,.733,1);
      const duck=.152*load+.088*dash+.183*land;
      shift(dir*(-.045*load+.178*dash+.052*land),-duck,-.31*duck);
      turn('Hips',.07*dash,-.112*dir*dash);
      turn('Spine',.89*duck,.214*dir*dash,-dir*(.289*dash-.064*land));
      turn('Chest',.031*dash,.103*dir*dash,-.091*dir*dash);
      turn('Head',-.89*duck,-.169*dir*dash,.24*dir*dash);
      for(const [side,sign] of SIDES){
        const lead=sign===dir,step=lead?pulse(t,.104,.291,.347,.554):pulse(t,.35,.544,.617,.829);
        const offset=lead?.292*pulse(t,.114,.341,.50,.759):.156*pulse(t,.392,.611,.702,.958);
        plant(side,sign,v(dir*offset*L,.148*step*L,(lead?.038:-.027)*step*L),.128*step);
        upper(side,-.21*load+(lead?-.34:.41)*dash-.38*land,0,
          sign*(.108*load+(lead?.134:.54)*dash+.14*land),-.97*load-(lead?1.08:.56)*dash-.68*land);
      }
      scarf(.182*dash,-.248*dir*dash);break;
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
    case 'swim': {
      // One breath per full stroke. Hip, ribs and shoulders roll with a
      // small phase lag. The free elbow leads the wrist above the surface.
      const breath=pulse(t,.515,.69,.765,.946);
      const roll=-sin(theta+.21);
      shift(.014*s,.011*b+.023*breath,0);
      turn('Hips',1.516+.012*b,.15*roll);
      turn('Spine',-.027,.121*roll);
      turn('Chest',-.036-.033*breath,-.176*sin(theta+.36));
      turn('Neck',-.134-.056*breath,.323*breath-.094*roll);
      turn('Head',-.153-.063*breath,.687*breath-.19*roll);
      for(const [side,sign] of SIDES){
        const phase=(t+(sign<0?.5:0))%1;
        swimArm(arms[side],sign,stroke(CRAWL,phase),-.083-.19*pulse(phase,.075,.22,.37,.56),set);
        const q=3*theta+(sign<0?PI:0);
        swimLeg(legs[side],sign,-.102-.123*sin(q),.185+.15*cos(q-.74),alignment+.018,-.036,
          1.086+.079*cos(q-1.08),set);
      }
      scarf(.48+.09*b,.105*roll);
      break;
    }
    case 'breaststroke': {
      // The legs recover as the hands draw in, then close after the
      // forward reach. The last quarter is a long, horizontal glide.
      const breath=pulse(t,.12,.43,.48,.73);
      const fold=pulse(t,.29,.50,.53,.73);
      const sweep=pulse(t,.38,.55,.62,.795);
      const glide=pulse(t,.55,.708,.77,.94);
      shift(0,.026*breath-.017*fold+.018*glide,0);
      turn('Hips',1.524-.105*breath);
      turn('Spine',-.038-.119*breath);
      turn('Chest',-.03-.196*breath);
      turn('Neck',-.182-.229*breath);
      turn('Head',-.143-.266*breath);
      for(const [side,sign] of SIDES){
        swimArm(arms[side],sign,stroke(BREAST,t),-.15*breath,set);
        swimLeg(legs[side],sign,-.042-.72*fold,.098+1.70*fold,
          alignment+.361*fold+.238*sweep,.404*sweep-.43*fold,1.11-.568*fold+.20*glide,set);
      }
      scarf(.37+.18*breath);break;
    }
    case 'swim_dive': {
      // Streamlined dolphin kick: motion travels from chest to feet.
      const q=theta-.98;
      shift(0,.031*s,.017*c);
      turn('Hips',1.555+.072*s);
      turn('Spine',-.048-.112*sin(theta+.35));
      turn('Chest',-.025-.049*sin(theta+.67));
      turn('Neck',-.13+.067*s);
      turn('Head',-.146+.032*s);
      for(const [side,sign] of SIDES){
        swimArm(arms[side],sign,[.022,1,.031+.053*c,-.39,.93,.051+.048*c],.026*c,set);
        swimLeg(legs[side],sign,-.15+.234*sin(q),.286+.24*sin(q-1.45),alignment+.01,-.024,
          1.138+.174*sin(q-1.98),set);
      }
      scarf(.458+.152*c);break;
    }
    case 'swim_idle': {
      // Upright sculling and opposed circular eggbeater strokes.
      shift(.025*s,-.068+.029*b,-.046);
      turn('Hips',.137,.109*s,.044*c);
      turn('Spine',.046,-.057*s);
      turn('Chest',-.047,-.098*s);
      turn('Neck',-.101);
      turn('Head',-.081,.16*s);
      for(const [side,sign] of SIDES){
        const q=theta+(sign<0?PI:0);
        swimArm(arms[side],sign,[.82+.13*c,-.34+.121*b,.355-.132*c,
          .583*cos(theta-.45)-.21,.13+.128*b,.80-.15*c],.27*s,set);
        swimLeg(legs[side],sign,-.73+.24*sin(q),1.07+.35*cos(q),.29+.078*cos(q),
          .351*sin(q-.45),.585+.235*sin(q-1.28),set);
      }
      scarf(.084*b,.113*s);break;
    }
    case 'fly': {
      shift(0,.029*s,0);
      turn('Hips',1.32+.042*s,0,.047*c);
      turn('Spine',-.126);
      turn('Chest',-.15,0,.027*c);
      turn('Neck',-.45);turn('Head',-.39,.14*c);
      for(const [side,sign] of SIDES) {
        turn('UpperLeg'+side,.05*sign*b+.05);
        turn('LowerLeg'+side,.073+.095*max(0,-sign*b));
        turn('Foot'+side,.57);
        upper(side,-2.61+.034*s,0,sign*.046,-.12);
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
    case 'sprint': {
      // Short ground contact, long flight and a high trailing ankle. The
      // supporting foot crosses the midline slightly as the hips rotate.
      const stance=.295;
      const weight=cos(theta-PI*stance), swing=sin(theta-PI*stance);
      shift(-.023*weight,-.037-.16*weight*weight,0);
      turn('Hips',0,-.108*swing);
      turn('Spine',.242,.18*swing,-.029*weight);
      turn('Chest',.046,.18*swing);turn('Neck',-.174);
      turn('Head',-.09,-.18*swing);
      for(const [side,sign] of SIDES) {
        const f=(t+(sign>0?.5:0))%1;
        const u=clamp((f-stance)/(1-stance),0,1);
        const leg=legs[side],h=sin(PI*u);
        const z=f<=stance?.418*(1-2*f/stance):-.418*cos(PI*u)-.206*sin(TAU*u)*h;
        const y=.428*h*h*(1+.45*cos(PI*u));
        plant(side,sign,v(-.71*leg.rest.x,L*y,L*z-leg.rest.z),1.04*h*sin(PI*(.67-u)));
        upper(side,.146+.908*sign*swing,0,.079*sign,-1.23+.28*sign*swing,.044*sign);
      }
      scarf(.48+.092*b,-.12*weight);
      break;
    }
    case 'walk_back':
    case 'carry': {
      const carrying=id==='carry', dir=carrying?1:-1;
      const stance=carrying?.64:.615;
      const weight=cos(theta-PI*stance), swing=sin(theta-PI*stance);
      shift(-.048*weight,-.088+.036*weight*weight,carrying?-.033:0);
      turn('Spine',carrying?-.07:.035,dir*.046*swing,.016*weight);
      turn('Chest',carrying?-.015:.011,carrying?.012*swing:-.096*swing);
      turn('Head',carrying?.19:.032,carrying?.051*swing:.23+.23*sin(theta-.75));
      for(const [side,sign] of SIDES){
        const f=(t+(sign>0?.5:0))%1;
        const u=clamp((f-stance)/(1-stance),0,1),h=sin(PI*u);
        const leg=legs[side];
        const z=(carrying?.227:.261)*dir*(f<=stance?1-2*f/stance:-cos(PI*u));
        plant(side,sign,v(-.31*leg.rest.x,L*.13*h*h,L*z-leg.rest.z),
          (carrying?.29:-.32)*h*sin(PI*(.65-u)));
        if(carrying){
          reachHand(side,sign,v(-.078*sign,-.46,.63),1,.94);
          turn('Hand'+side,-.11,sign*.71);
        }else upper(side,-.278*sign*swing,0,.065*sign,-.24-.12*sign*swing);
      }
      scarf(.105+.061*b,-.074*swing);
      break;
    }
    case 'strafe_left':
    case 'strafe_right': {
      const dir=id==='strafe_left'?1:-1;
      const stance=.57,weight=cos(theta-PI*stance);
      shift(.037*dir*weight,-.121+.045*weight*weight,-.063);
      turn('Spine',.126,.04*dir,-.092*dir);
      turn('Chest',.015,.153*dir);
      turn('Head',-.073,.211*dir,.054*dir);
      for(const [side,sign] of SIDES) {
        const lead=dir===sign;
        const f=(t+(lead?0:.5))%1;
        const u=clamp((f-stance)/(1-stance),0,1),h=sin(PI*u);
        const dx=.172*dir*(f<=stance?1-2*f/stance:-cos(PI*u));
        // The trailing foot closes the stance without crossing the other.
        const width=abs(positions[legs[side].third].x-positions[hips].x)/L;
        const safe=max(.0,.225-width);
        plant(side,sign,v((dx+sign*safe)*L,.139*L*h*h,(lead?.026:-.023)*L));
        upper(side,-.323-.082*sign*dir*weight,0,sign*(.23+.075*h),-.61-.115*weight*sign);
      }
      scarf(.06*b,.16*dir);
      break;
    }
    case 'turn_left':
    case 'turn_right': {
      // Eight pivot steps. Keep the yaw of the planted foot fixed in world
      // space until the swing, then rotate it to the next landing location.
      const dir=id==='turn_left'?1:-1, yaw=theta*dir;
      const stance=.55, radius=TAU/4, swing=sin(4*theta);
      const pelvis=rot(0,yaw);
      set(hips,pelvis);
      hip.set(.036*swing*L,(-.072-.014*cos(theta*8))*L,0).applyQuaternion(pelvis);
      turn('Spine',.062,.081*dir,.024*swing);
      turn('Chest',0,.104*dir-.043*swing);
      turn('Head',.03,.168*dir+.064*swing);
      for(const [side,sign] of SIDES){
        const leg=legs[side];
        const u=(4*t+(sign===dir?0:.5))%1;
        const liftPhase=clamp((u-stance)/(1-stance),0,1);
        const footYaw=yaw+dir*radius*(.5*stance-u+ease(liftPhase));
        const pivot=rot(0,footYaw);
        const target=positions[leg.third].clone().sub(positions[hips]).applyQuaternion(pivot);
        target.y+=.112*L*sin(PI*liftPhase)**2;
        const socket=positions[leg.first].clone().sub(positions[hips]).applyQuaternion(pelvis);
        const pole=v(.165*sign,0,1).applyQuaternion(pelvis);
        solve(leg,target.sub(socket).sub(hip),pole,pelvis,pivot,set);
        upper(side,-.071+.18*sign*swing,0,.087*sign,-.29);
      }
      scarf(.107,-.28*dir);
      break;
    }
    case 'jump_forward': {
      const start=.23, end=.73;
      const air=clamp((t-start)/(end-start),0,1);
      const prep=pulse(t,0,.116,.13,start);
      const impact=pulse(t,end,.826,.85,1);
      const fold=sin(PI*air)**2,load=prep+impact;
      const height=lift?1.32*air*(1-air):0;
      // Forward travel survives at the end of the clip. Both feet land
      // at the new origin; the loading/recovery phases use fixed ankle IK.
      const advance=1.28*(air-.067*sin(TAU*air)/TAU);
      shift(0,height-.197*load,advance-.129*load);
      turn('Spine',.341*load+.207*fold);
      turn('Chest',.074*load+.04*fold);
      turn('Neck',-.24*load-.117*fold);
      const liftArms=pulse(t,.126,.31,.52,.79);
      for(const [side,sign] of SIDES){
        const legZ=advance+(.108+.237*sign)*fold;
        plant(side,sign,v(0,L*(height+(.176+.04*sign)*fold),legZ*L),(.276-.16*sign)*fold);
        upper(side,.588*prep-1.42*liftArms-.56*impact,0,sign*(.15*load+.2*liftArms),-.25*load-.34*liftArms);
      }
      scarf(.378*fold-.167*load);
      break;
    }
    case 'fall': {
      // Free-fall pose. The game controls altitude and vertical velocity.
      shift(.016*s,.014*c,0);
      turn('Hips',.13+.042*c,0,.055*s);
      turn('Spine',-.24+.08*s);turn('Neck',.22);turn('Head',.076,.224*c);
      for(const [side,sign] of SIDES) {
        turn('UpperLeg'+side,-.33+.172*sign*c,0,sign*.153);
        turn('LowerLeg'+side,.72-.242*sign*s);turn('Foot'+side,.28+.06*c);
        upper(side,-.48+.172*sign*s,0,sign*(1.64+.196*sign*c),-.55+.146*sign*b);
      }
      scarf(-.68+.13*b,.135*s);
      break;
    }
    case 'crawl': {
      // Diagonal hand and knee pairs alternate on a low four-point stance.
      shift(.064*s,-.62+.023*b,0);
      turn('Hips',1.33,.092*s,.061*c);
      turn('Spine',.125+.054*b,-.151*s);
      turn('Chest',.066,-.09*s,.104*c);
      turn('Neck',-.463);turn('Head',-.396,.118*s);
      for(const [side,sign] of SIDES){
        const k=sign*s, active=max(0,sign*c)**2, free=max(0,-sign*c)**2;
        turn('UpperLeg'+side,-1.36+.363*k-.219*active,0,.158*sign);
        turn('LowerLeg'+side,1.42-.221*k+.304*active);
        turn('Foot'+side,.322);
        upper(side,-1.255-.384*k+.215*free,0,.063*sign,-.238-.595*free,-.68);
      }
      scarf(-.31+.075*b);
      keepAboveFloor(rig,delta,hip);
      break;
    }
    case 'sit':
    case 'stand_up': {
      const phase=id==='sit'?t:1-t;
      const seated=ease((phase-.061)/.78);
      const lean=pulse(phase,0,.37,.53,.98);
      shift(0,-.452*seated,-.426*seated+.043*lean);
      both();
      turn('Spine',.308*lean-.055*seated);
      turn('Chest',.102*lean);
      turn('Neck',-.195*lean+.062*seated);
      for(const [side,sign] of SIDES) {
        upper(side,-.314*lean-.228*seated,-.058*sign*seated,
          .056*sign*seated,-.21*lean-.937*seated,.135*seated);
      }
      scarf(-.15*lean);
      break;
    }
    case 'kneel': {
      // Right knee to the ground, left ankle under the other knee.
      const down=ease((t-.123)/.708), step=ease((t-.018)/.46);
      const bow=pulse(t,.2,.447,.632,.99);
      const length=legs._R.u.length()/L;
      const depth=clamp(.992-length,.388,.635);
      shift(.046*bow,-depth*down-.029*bow,-.053*down);
      plant('_L',1,v(0,.134*sin(PI*step)**2*L,.445*step*L));
      const slide=ease((t-.104)/.69);
      const toes=.126*slide+.056*sin(PI*slide);
      plant('_R',-1,v(-.25*legs._R.rest.x*slide,L*toes,-(.58*L+legs._R.rest.z)*slide),1.24*slide);
      turn('Spine',.106*down+.241*bow);
      turn('Head',.163*down-.106*bow);
      upper('_L',-.311*down,0,.053*down,-.846*down);
      upper('_R',.061*down,0,-.087*down,-.237*down);
      scarf(-.076*down);
      break;
    }
    case 'push':
    case 'pull': {
      const pushing=id==='push';
      const load=.5-.5*c;
      const force=ease(load);
      const extend=pushing?force:1-force;
      const lean=pushing?.088+.233*force:.16-.371*force;
      shift(.026*s,-.135+.056*force,(pushing?.118:-.17)*force);
      both();
      turn('Spine',lean,.054*s);turn('Chest',.064*extend);
      turn('Neck',-.67*lean);turn('Head',-.23*lean);
      for(const [side,sign] of SIDES){
        const target=v(-sign*(pushing?.087:.223),pushing?-.052:-.312,.48+.456*extend);
        reachHand(side,sign,target,1,pushing?.705:.39);
        turn('Hand'+side,pushing?-.612:-.029,.045*sign);
      }
      scarf(.093*s);
      break;
    }
    case 'punch_left':
    case 'punch_right':
    case 'combo': {
      const cover=beat?beat.ready:pulse(t,0,.242,.658,1);
      const extension=beat?pulse(beat.phase,.028,.445,.501,.96):0;
      const left=beat?(beat.sign>0?extension:0)
        :id==='punch_left'?pulse(t,.221,.437,.472,.701):0;
      const right=beat?(beat.sign<0?extension:0)
        :id==='punch_right'?pulse(t,.21,.484,.527,.727):0;
      const load=beat?.24*pulse(beat.phase,0,.126,.136,.37):pulse(t,0,.205,.226,.389);
      const twist=right-left+load*(beat?beat.sign*.49:id==='punch_right'?-.49:.49);
      shift(.059*twist,-.084*cover+.034*(left+right),-.067*load+.079*(left+right));
      both();turn('Spine',.098*cover,.195*twist,.038*twist);
      turn('Chest',.022*cover,.29*twist);
      turn('Head',-.05*cover,-.387*twist);
      for(const [side,sign] of SIDES){
        const punch=sign>0?left:right;
        const guard=cover-punch;
        upper(side,-.406*guard-1.407*punch,-.267*sign*guard,
          sign*(.042*guard+.062*punch),-1.83*guard-.138*punch,.061*guard);
      }
      scarf(.133*cover,.22*twist);
      break;
    }
    case 'kick_combo': {
      const {phase,sign,ready}=beat;
      const balance=pulse(phase,0,.263,.734,1);
      const raise=pulse(phase,.095,.368,.638,.903);
      const extend=pulse(phase,.308,.484,.515,.699);
      shift(-sign*.145*balance,-.048*ready-.022*balance,-.055*raise);
      // Both soles are locked while changing sides. Interpolate the moving
      // ankle in position space so it leaves and returns to the same point.
      for (const [side,k] of SIDES) {
        if(k!==sign||!raise) plant(side,k);
        else {
          const leg=legs[side];
          const target=leg.rest.clone().sub(hip).lerp(
            v(k*.059,-.57+.439*extend,.19+.778*extend).multiplyScalar(leg.reach),raise);
          solve(leg,target,v(.16*k,.76*raise,1),quat(),rot(-.109*raise+.354*extend),set);
        }
        upper(side,-.359*ready+(sign===k?.518:-.186)*raise,0,
          k*(.063*ready+(sign===k?.29:.095)*balance),-1.28*ready+.462*raise);
      }
      turn('Spine',-.214*raise,-sign*.184*raise,sign*.072*balance);
      turn('Chest',-.085*extend,-sign*.19*extend);
      turn('Neck',.211*raise,sign*.217*extend);
      scarf(.172*extend,-sign*.165*raise);
      break;
    }
    case 'kick_left':
    case 'kick': {
      const mirror=id==='kick'?1:-1;
      const support=pulse(t,0,.211,.787,1);
      const chamber=pulse(t,.089,.362,.646,.912);
      const extend=pulse(t,.31,.478,.502,.654);
      shift(mirror*.16*support,-.052*support,-.076*chamber);
      plant('_L',1);
      plant('_R',-1);
      const moving=mirror>0?'_R':'_L',other=mirror>0?'_L':'_R';
      const leg=legs[moving];
      const unweight=ease(chamber/.5);
      const swingKick=(joint,rotation)=>set(joint,delta.get(joint).slerp(rotation,unweight));
      swingKick(leg.first,rot(-1.297*chamber-.321*extend,mirror*.081*support,-mirror*.042*support));
      swingKick(leg.second,rot(1.73*chamber-1.56*extend));
      swingKick(leg.third,rot(-.117*chamber+.355*extend));
      turn('Spine',-.214*chamber,mirror*.184*chamber,-mirror*.072*support);
      turn('Chest',-.085*extend,mirror*.19*extend);
      turn('Neck',.211*chamber,-mirror*.217*extend);
      upper(moving,.255*chamber,0,-mirror*.43*support,-.65*support);
      upper(other,-.636*chamber,0,mirror*.156*support,-.847*support);
      scarf(.172*extend,mirror*.165*chamber);break;
    }
    case 'hurt_back': {
      const lurch=pulse(t,0,.207,.252,.809);
      const recover=pulse(t,.191,.445,.501,.964);
      shift(.043*recover,-.108*recover,.096*lurch-.05*recover);
      both();
      turn('Spine',.427*lurch+.134*recover,-.086*lurch);
      turn('Chest',.176*lurch,-.326*recover);
      turn('Head',-.21*lurch+.216*recover,-.626*recover);
      upper('_L',-.61*lurch,0,.45*lurch,-.63*recover);
      upper('_R',.48*recover,0,-.276*lurch,-.716*recover);
      scarf(.36*lurch,-.157*recover);
      break;
    }
    case 'cheer': {
      const rise=pulse(t,.04,.304,.746,.997);
      const pumps=rise*(1-cos(theta*4))*.5;
      const prep=pulse(t,0,.109,.115,.269);
      shift(.076*rise*s,-.121*prep-.043*pumps-.018*rise,0);
      both();turn('Spine',-.108*rise+.084*prep,0,.096*rise*s);
      turn('Head',-.181*rise,.234*rise*s);
      for(const [side,sign] of SIDES){
        upper(side,-.167*rise,0,sign*(2.35*rise-.297*pumps),
          -.359*rise-.497*pumps,.218*rise);
      }
      scarf(.169*rise*s);break;
    }
    case 'clap': {
      // Two contacts per cycle, with a brief dwell near the chest centre.
      const aperture=ease(.5+.5*cos(theta*2));
      turn('Spine',.027*b);turn('Head',.05-.037*b);
      for(const [side,sign] of SIDES) {
        const arm=arms[side];
        const sx=positions[arm.first].x-positions[hips].x;
        const x=sign*(.113+.381*aperture)-sx/arm.reach;
        reachHand(side,sign,v(x,-.115+.068*b,.627-.134*aperture),1,.712);
        turn('Hand'+side,-.141,-.246*sign);
      }
      break;
    }
    case 'point': {
      const arm=pulse(t,.097,.386,.751,.958);
      const head=pulse(t,0,.22,.791,1);
      shift(-.036*head,-.027*head,.024*arm);
      both();turn('Spine',.04*arm,-.157*head);
      turn('Head',-.103*head,-.214*head);
      upper('_R',-1.467*arm,-.142*arm,-.083*arm,-.12*arm);
      upper('_L',.144*arm,0,.063*head,-.204*head);
      scarf(.05*head);
      break;
    }
    case 'look': {
      const left=pulse(t,0,.141,.286,.471);
      const right=pulse(t,.358,.582,.749,.993);
      const gaze=left-right;
      turn('Spine',.036*(left+right),.186*gaze);
      turn('Chest',0,.224*gaze);
      turn('Neck',0,.229*gaze);
      turn('Head',-.198*left+.179*right,.531*gaze,-.092*gaze);
      for(const [side,sign] of SIDES)upper(side,-.052*gaze*sign,0,0,-.085*(left+right));
      scarf(-.09*s,.14*gaze);break;
    }
    case 'bow': {
      const bend=pulse(t,.059,.414,.621,.962);
      const nod=pulse(t,0,.31,.687,1);
      shift(0,-.081*bend,-.129*bend);
      both();turn('Spine',.615*bend);turn('Chest',.272*bend);
      turn('Head',.254*nod);turn('Neck',.1*nod);
      for(const [side,sign] of SIDES)upper(side,-.74*bend,0,.035*bend*sign,-.21*bend);
      scarf(-.329*bend);break;
    }
    case 'stretch': {
      const rise=pulse(t,0,.221,.778,1);
      const sway=pulse(t,.183,.334,.382,.529)-pulse(t,.49,.619,.661,.797);
      turn('Spine',-.044*rise,.022*rise,.201*sway);
      turn('Chest',-.098*rise,0,.176*sway);
      turn('Head',-.162*rise,0,-.078*sway);
      for(const [side,sign] of SIDES){
        turn('UpperArm'+side,-.222*rise,0,sign*2.821*rise);
        turn('ForeArm'+side,-.148*rise,0,.49*sign*rise);
        turn('Hand'+side,-.136*rise,0,.32*sign*rise);
      }
      scarf(-.09*rise,.186*sway);break;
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
export function makeClip(id,bones,{speed=1,lift=true,support=null,pattern='GDGD',profile='human'}={}) {
  if (!Object.prototype.hasOwnProperty.call(DURATION,id)) throw new Error('Mouvement inconnu.');
  if (!Number.isFinite(speed)||speed<=0) throw new Error('Vitesse incorrecte.');
  const rig=measure(bones);
  rig.support=support;
  const plan=id==='combo'||id==='kick_combo'?sequence(id,pattern):null;
  const pace=profile==='ape'?{idle:2.91,walk:1.24,run:.78,sprint:.64}:
    profile==='humanoid'?{idle:4.15,walk:1.41,run:.94,sprint:.71}:null;
  if(pace&&Object.prototype.hasOwnProperty.call(pace,id))rig.gait=profile;
  const duration=plan?.duration??pace?.[id]??DURATION[id];
  const frames=Math.ceil(duration*(id==='idle'?30:['jump','land','dodge','crouch','jump_forward','sprint','kick','kick_left','kick_combo'].includes(id)?100:60));
  const times=Float32Array.from({length:frames+1},(_,i)=>i*duration/frames/speed);
  const tracks=[];
  const data=new Map();
  const position=new Float32Array(3*(frames+1));
  let travel=false,first;
  for(let f=0;f<=frames;f++) {
    const pose=f===frames&&LOOP.has(id)?first:sample(id,f/frames,rig,lift,plan?.at(f/frames));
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
  return plan?{name:id,tracks,pattern:plan.pattern}:{name:id,tracks};
}
