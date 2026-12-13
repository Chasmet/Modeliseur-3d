import {Euler,Quaternion,Vector3} from 'three';
import {plain} from './catalog.js';
import {blueprint} from './mechanical-demo.js';
export {mechanicalDemo} from './mechanical-demo.js';

export const mechanicalProfiles={
  car:{title:'Voiture',description:'Roues, essieux et direction',demo:'Roadster'},
  bike:{title:'Moto',description:'Deux roues et fourche pivotante',demo:'Moto de piste'},
  boat:{title:'Bateau',description:'Hélice et gouvernail',demo:'Vedette'},
  plane:{title:'Avion',description:'Hélice, train et gouvernes',demo:'Monoplan'},
  heli:{title:'Hélicoptère',description:'Rotor principal et rotor de queue',demo:'Hélicoptère'}
};
export const isMechanical=p=>typeof p==='string'&&Object.prototype.hasOwnProperty.call(mechanicalProfiles,p);
export const mechanicalMeters={car:3.865,bike:2.226,boat:4.202,plane:5.238,heli:6.673};
const markers={car:'FrontWheel_L',bike:'Fork',boat:'Propeller',plane:'Aileron_L',heli:'Rotor'};
export function mechanicalFits(bones,profile){
  if(!isMechanical(profile))return false;
  const names=new Set(bones.map(b=>b.name));
  return ['Root','Chassis','Seat',markers[profile]].every(k=>names.has(k))&&
    (profile!=='boat'||!names.has('Aileron_L')&&names.has('Rudder'))
}
export function mechanicalCatalogue(profile){
  if(!isMechanical(profile))throw new Error('Choisis un véhicule.');
  const plane=profile==='plane',heli=profile==='heli',boat=profile==='boat',air=plane||heli;
  const groups={
    [boat?'Navigation':air?'Pilotage':'Conduite']:{
      idle:heli?'Au sol':'Ralenti',run:boat?'Croisière':plane?'Roulage':heli?'Translation':'Rouler',
      sprint:boat?'Pleine puissance':plane?'Pleine poussée':heli?'Vol rapide':'Accélération',
      left:'Virage gauche',right:'Virage droit',brake:boat||heli?'Ralentir':'Freinage',reverse:plane?'Repoussage':'Marche arrière'}
  };
  if(air)groups.Vol={takeoff:'Décollage',fly:'Vol de croisière',...(heli?{hover:'Vol stationnaire'}:{}),touchdown:'Atterrissage'};
  const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
  const cyclic=new Set(ids.filter(id=>!['brake','takeoff','touchdown'].includes(id)));
  const packs=Object.fromEntries(Object.entries(groups).map(([k,v])=>[k,Object.keys(v).join(' ')]));
  const matches=(id,group,q)=>plain([group,titles[id],id,mechanicalProfiles[profile].title].join(' ')).includes(plain(q));
  return {groups,titles,ids,cyclic,packs,matches}
}
const clamp=(v,a,b)=>Math.max(a,Math.min(v,b));
const sig=x=>x>0?'_L':'_R';

// Cluster the imported mesh by indexed triangle connectivity. A wheel, blade
// or rudder is a solid, so a connected part is never split across two joints.
function components(pos,index,local){
  const n=pos.length/3,group=new Int32Array(n);
  for(let i=0;i<n;i++)group[i]=i;
  function root(i){
    while(i!==group[i]){group[i]=group[group[i]];i=group[i]}
    return i
  }
  for(let i=0;i<index.length;i+=3){
    const j=root(index[i]);group[root(index[i+1])]=j;group[root(index[i+2])]=j
  }
  const box=new Float32Array(n*6);
  for(let i=0;i<n;i++){
    const j=group[i]=root(i),b=6*j;
    if(i===j){for(let d=0;d<3;d++)box[b+d]=box[b+d+3]=local[i*3+d]}
  }
  for(let i=0;i<n;i++){
    const b=group[i]*6;
    for(let d=0;d<3;d++){
      const v=local[i*3+d];
      if(v<box[b+d])box[b+d]=v;
      if(v>box[b+3+d])box[b+3+d]=v
    }
  }
  return {box,group}
}
function classify(type,x,y,z,w,h,d,pivots){
  const a=Math.abs(x),side=sig(x),stationary='Chassis';
  if(type==='car'||type==='bike'||type==='plane'){
    const car=type==='car',bike=type==='bike';
    const name=car?(z>0?'FrontWheel':'RearWheel')+side:bike?(z>0?'FrontWheel':'RearWheel'):
      z<-.75?'TailWheel':'Gear'+side;
    const [u,v,t]=pivots[name],r=v;
    if(Math.abs(x-u)<(car?.25:bike?.148:.159)&&Math.hypot(y-v,z-t)<r*1.12&&
      w<(car?.54:.38)&&d<=r*2.52&&h<=r*2.52)return name;
    if(bike&&z>.206&&y>.36&&h<1.13&&d<.72&&(z>.495||y>1.04))return 'Fork';
    if(type==='plane'){
      if(z>2.065&&Math.hypot(x,y-1.026)<1.02&&d<.43)return 'Propeller';
      if(a>1.025&&Math.abs(z)<.215&&d<.485&&h<.411)return 'Aileron'+side;
      if(z<-2.24&&y>1.06&&w<.24&&d<.425)return 'Rudder';
      if(z<-2.266&&y>.782&&h<.204&&d<.39)return 'Elevator'
    }
  }
  if(type==='heli'){
    if(y>2.25&&h<.55)return 'Rotor';
    if(x<-.062&&z<-2.52&&Math.hypot(y-1.68,z+3.14)<.626&&w<.40&&h<1.17)return 'TailRotor'
  }
  if(type==='boat'&&a<.45&&z<-1.52&&d<.68){
    if(y<.46&&z<-1.84&&w<.48&&h<.48)return 'Propeller';
    if(y<1.21&&w<.62)return 'Rudder'
  }
  if(pivots.Steering){
    const [,sy,sz]=pivots.Steering;
    if(a<.253&&Math.hypot(y-sy,z-sz)<.21&&w<.48&&d<.27&&h<.426)return 'Steering'
  }
  return stationary
}
// Fit axle centres on the lower contact patch, before transferring labels.
// Geometry is normalised per axis, then returned to the file's native frame.
function alignWheels(type,local,pivots,box,group,factors){
  if(!['car','bike','plane'].includes(type))return;
  for(const [name,q] of Object.entries(pivots)){
    if(!/Wheel|^Gear/.test(name))continue;
    const [x,y,z]=q;
    let lo=Infinity,hi=-Infinity,lateral=Infinity,outer=-Infinity;
    for(let j=0;j<local.length;j+=3){
      const X=local[j],Y=local[j+1],Z=local[j+2];
      if(Y>y*.37||Math.abs(X-x)>(type==='bike'?.28:.34)||Math.abs(Z-z)>y*1.69)continue;
      lo=Math.min(lo,Z);hi=Math.max(hi,Z);lateral=Math.min(lateral,X);outer=Math.max(outer,X)
    }
    if(hi>=lo){q[0]=(lateral+outer)/2;q[2]=(lo+hi)/2}
    // An isolated cylindrical tread gives the actual axle height even
    // on a tall truck or an aircraft with unusually small wheels. Check
    // roundness in physical coordinates, before any anisotropic fit.
    let best=Infinity;
    for(let i=0;i<group.length;i++)if(i===group[i]){
      const b=i*6,w=box[b+3]-box[b],h=box[b+4]-box[b+1],d=box[b+5]-box[b+2];
      if(box[b+1]>y*.35||h<y*.75||h>y*3.35||d<y*.75||d>y*3.35||w<y*.08||w>y*1.76)continue;
      const X=box[b]+w/2,Z=box[b+2]+d/2;
      const roundness=Math.abs(Math.log((h*factors[1])/(d*factors[2])));
      if(roundness>.27||Math.abs(X-x)>.36||Math.abs(Z-z)>y*1.82)continue;
      const score=roundness+Math.abs(X-x)+Math.abs(Z-z)+Math.abs(box[b+1])*3;
      if(score>=best)continue;
      best=score;q[0]=X;q[1]=box[b+1]+h/2;q[2]=Z
    }
    if(type==='car'&&z>0)pivots['Axle'+sig(x)]=q.slice()
  }
}
export function mechanicalRig(pos,index,profile,options={}){
  if(!isMechanical(profile))throw new Error('Choisis un véhicule.');
  if(!(pos instanceof Float32Array)||pos.length<12||pos.length%3||pos.length>2400000||!index||
     !index.length||index.length%3||index.length>2400000)throw new Error('Maillage mécanique incomplet ou trop dense.');
  const n=pos.length/3;
  const low=[Infinity,Infinity,Infinity],high=[-Infinity,-Infinity,-Infinity];
  for(let i=0;i<pos.length;i++){
    const d=i%3,v=pos[i];
    if(!Number.isFinite(v))throw new Error('Sommet incorrect.');
    low[d]=Math.min(low[d],v);high[d]=Math.max(high[d],v)
  }
  for(const v of index)if(v<0||v>=n||!Number.isInteger(v))throw new Error('Triangle hors du maillage.');
  const ref=blueprint(profile),size=high.map((v,i)=>v-low[i]);
  if(size.some(v=>v<1e-8)||size[0]>size[2]*(profile==='plane'?5:1.55)){
    const e=new Error('Place le véhicule à plat, l’avant dirigé vers toi.');e.name='RigPoseError';e.assisted=false;throw e
  }
  const factors=size.map((v,i)=>v/(ref.max[i]-ref.min[i]));
  const pivots=Object.fromEntries(ref.joints.map(j=>[j.name,j.p.slice()]));
  const input=(key,lo,hi,def=0)=>Number.isFinite(options[key])?clamp(options[key],lo,hi):def;
  const local=new Float32Array(pos.length);
  let authored=ref.buffers[0].length===pos.length;
  for(let i=0;i<pos.length;i++){
    const k=i%3;
    local[i]=(pos[i]-low[k])/factors[k]+ref.min[k];
    if(authored&&Math.abs(local[i]-ref.buffers[0][i])>.00002)authored=false
  }
  // An authored mesh retains its exact rigid-part boundaries, including
  // disjoint trim. Other shapes use independently fitted component bounds.
  let mapping=ref.mapping;
  const ids=new Map(ref.joints.map((v,i)=>[v.name,i]));
  if(!authored){
    const {box,group}=components(pos,index,local);
    alignWheels(profile,local,pivots,box,group,factors);
    mapping=new Uint16Array(n);
    for(let i=0;i<n;i++)if(i===group[i]){
      const b=6*i,w=box[b+3]-box[b],h=box[b+4]-box[b+1],d=box[b+5]-box[b+2];
      const part=classify(profile,box[b]+w/2,box[b+1]+h/2,box[b+2]+d/2,w,h,d,pivots);
      mapping[i]=ids.get(part)
    }
    for(let i=0;i<n;i++)mapping[i]=mapping[group[i]]
  }
  const extent=ref.max.map((v,i)=>v-ref.min[i]);
  for(const [key,p] of Object.entries(pivots)){
    if(/Wheel|^Gear|^Axle/.test(key))p[0]*=input('width',.8,1.2,1);
    if(key==='Seat'){
      p[1]+=extent[1]*input('hip',-.06,.06);p[2]+=extent[2]*input('knee',-.06,.06)
    }
    if(['Steering','Fork','Rotor','Propeller'].includes(key))p[1]+=extent[1]*input('shoulder',-.07,.07)
  }
  const points=ref.joints.map(j=>pivots[j.name].map((v,d)=>low[d]+(v-ref.min[d])*factors[d]));
  const bones=ref.joints.map(({name,parent},i)=>{
    const parentId=parent?ids.get(parent):-1;
    return {name,parent:parentId,translation:points[i].map((v,d)=>parent?v-points[parentId][d]:v)}
  });
  const joints=new Uint16Array(n*4),weights=new Float32Array(n*4);
  const active=new Set();
  for(let i=0;i<n;i++){joints[i*4]=mapping[i];weights[i*4]=1;active.add(mapping[i])}
  let warning='';
  if(!authored){
    const rotating=ref.joints.filter(j=>/Wheel|Gear|Propeller|Rotor/.test(j.name));
    if(rotating.some(j=>!active.has(ids.get(j.name))))warning='Pièces mobiles difficiles à isoler. Pour les faire tourner, sépare les roues ou hélices du corps dans le même maillage.'
  }
  return {bones,joints,weights,warning}
}

const TAU=Math.PI*2;
const ease=u=>u*u*(3-2*u);
const speedAt={run:6,sprint:12,left:6,right:6,reverse:-3,brake:6,takeoff:6,touchdown:6};
export function mechanicalClip(id,bones,profile,{speed=1,lift=true}={}){
  const cat=mechanicalCatalogue(profile);
  if(!cat.ids.includes(id)||!mechanicalFits(bones,profile))throw new Error('Animation incompatible avec ce véhicule.');
  if(!(Number.isFinite(speed)&&speed>0))throw new Error('Vitesse incorrecte.');
  const plane=profile==='plane',heli=profile==='heli',boat=profile==='boat',bike=profile==='bike';
  const flying=plane||heli;
  const airborne=['fly','takeoff','touchdown','hover'].includes(id);
  const turn=id==='left'?1:id==='right'?-1:0;
  const fast=id==='sprint',braking=id==='brake',idle=id==='idle',back=id==='reverse';
  const driving=!idle&&!airborne,km=speedAt[id]||0;
  // Integral turns keep spokes and propellers continuous across a loop.
  const radius=bike?.323:plane?.184:.336;
  const turns=km?Math.round(km/(TAU*radius)):0;
  const duration=airborne?1.88:braking?1.18:idle?2:km&&!heli&&!boat?TAU*radius*turns/km:1.28;
  const zTurns=Math.round(duration*(idle?1.5:back?-3:fast?9:6));
  const mainTurns=Math.round(duration*(idle?.78:fast?5:3.75));
  const steps=Math.ceil(duration*60);
  const times=Float32Array.from({length:steps+1},(_,i)=>duration*i/steps/speed);
  const tracks=[],angle=new Euler(),q=new Quaternion();
  const chassis=bones.find(b=>b.name==='Chassis'),scale=Math.abs(chassis.translation[1])/blueprint(profile).joints[1].p[1];
  for(let i=0;i<bones.length;i++){
    const bone=bones[i],key=bone.name;
    if(key==='Seat')continue;
    const values=new Float32Array(4*times.length),rest=new Quaternion().fromArray(bone.rotation||[0,0,0,1]);
    const translate=key==='Root'||key==='Chassis'?new Float32Array(3*times.length):null;
    let dynamic=false;
    for(let k=0;k<=steps;k++){
      const u=k/steps,cycle=u*TAU,wave=Math.sin(cycle),bump=Math.sin(cycle*2);
      const air=!airborne?0:id==='takeoff'?ease(u):id==='touchdown'?1-ease(u):1;
      const pitch=(id==='takeoff'?-1:id==='touchdown'?1:0)*Math.sin(Math.PI*u)**2;
      const drift=braking?2*u-u*u:airborne?(id==='takeoff'?u*u:2*u-u*u):u;
      const brake=braking?Math.sin(Math.PI*u)**2:0;
      const steer=turn*(1-.09*wave);
      const cruise=idle?.15:fast?1:.64;
      let x=0,y=0,z=0,dy=0;
      if(key==='Root'){
        if(lift&&airborne)dy=scale*air*(heli?.58:.57)
      }else if(key==='Chassis'){
        if(boat){
          dy=scale*(.038*wave+.012*bump)*cruise;
          x=.027*wave-.067*cruise+.091*brake;z=.036*bump-.177*steer
        }else if(heli){
          const inFlight=airborne?air:idle||!lift?0:1;
          dy=scale*inFlight*(.043*wave+(lift&&!airborne?.251:0));
          x=(.027*wave+.109*(driving?(back?-1:1):id==='fly'?.88:0)-.206*brake)*inFlight;
          z=inFlight*(-.205*steer+.014*bump)
        }else if(plane){
          dy=scale*(air*.027*wave-.013*brake);
          x=air*(.01*bump-.049)+pitch*.078+.022*brake;
          z=.029*wave*air
        }else{
          dy=scale*(.009*cruise*bump-.016*brake);
          x=.009*cruise*wave+(bike?.112:.063)*brake-(fast?.022:0);
          z=(bike?lift?-.205:0:.036)*steer
        }
      }else if(key.startsWith('Axle'))y=steer*(key.endsWith('_L')=== (turn>0)?.354:.284);
      else if(key==='Fork')y=.227*steer;
      else if(key==='Steering')z=steer*(flying?.405:1.04);
      else if(/Wheel|^Gear/.test(key)){
        if(km)x=TAU*(key==='TailWheel'?Math.round(turns*.184/.117):turns)*drift*(braking?.5:1)
      }else if(key==='Rotor')y=TAU*mainTurns*u;
      else if(key==='TailRotor')x=-TAU*mainTurns*u*3;
      else if(key==='Propeller')z=TAU*zTurns*(braking?drift:u);
      else if(key==='Rudder')y=(boat?.515:-.372)*steer;
      else if(key==='Elevator')x=.328*pitch+.197*brake+.024*wave*air;
      else if(key.startsWith('Aileron'))x=(key.endsWith('_L')?1:-1)*(.396*steer-.058*wave*air)+.207*brake;
      if(translate){
        const t=bone.translation;
        translate.set([t[0],t[1]+dy,t[2]],k*3)
      }
      if(x||y||z)dynamic=true;
      q.setFromEuler(angle.set(x,y,z,'YXZ')).multiply(rest).normalize();
      const p=4*k;
      if(k&&q.x*values[p-4]+q.y*values[p-3]+q.z*values[p-2]+q.w*values[p-1]<0)q.set(-q.x,-q.y,-q.z,-q.w);
      q.toArray(values,p)
    }
    if(translate)tracks.push({bone:i,path:'translation',times,values:translate});
    if(dynamic)tracks.push({bone:i,path:'rotation',times,values})
  }
  return {name:id,tracks}
}

// A live wheel rolls with distance, not mixer time. Integrate after crossfades
// so reversing, coasting and switching from a turn never resets spoke phase.
export function createTransmission(profile,joints){
  if(!isMechanical(profile))return null;
  const wheels=[],plane=profile==='plane',heli=profile==='heli',boat=profile==='boat';
  const hub=joints.get('Rotor')||joints.get('Propeller'),tail=joints.get('TailRotor');
  const hubFloor=joints.get('Root')?.getWorldPosition(new Vector3()).y||0;
  for(const [name,bone] of joints){
    if(!/Wheel|^Gear/.test(name))continue;
    const nominal=profile==='bike'?.323:plane?name==='TailWheel'?.117:.184:.336;
    const measured=bone.getWorldPosition(new Vector3()).y-hubFloor;
    const r=clamp(measured,nominal*.4,nominal*2.35);
    wheels.push({bone,r,side:name.endsWith('_L')?1:name.endsWith('_R')?-1:0,angle:0})
  }
  let phase=0,rev=heli?.72:boat?.31:1.75,coast=0;
  return (dt,speed,altitude=0,steer=0,state='')=>{
    const airborne=altitude>.055;
    const v=Math.abs(speed);
    coast=airborne?coast*Math.exp(-dt*.82):speed;
    const inside=clamp(steer,-1,1)*Math.min(.165,1.3/Math.max(1,v));
    for(const w of wheels){
      w.angle=(w.angle+dt*coast*(1+w.side*inside)/w.r)%TAU;
      w.bone.rotation.x=w.angle
    }
    if(hub){
      const target=heli?(airborne||state==='takeoff'?3.45:.72+Math.min(1.7,v)):
        boat?(v<.05?.31:Math.sign(speed)*Math.min(6,.5+v*.45)):
        airborne?7:1.75+Math.min(5.25,v*.461);
      rev+=(target-rev)*(1-Math.exp(-dt*(heli?3:6)));
      phase=(phase+dt*TAU*rev)%TAU;
      if(heli){hub.rotation.y=phase;if(tail)tail.rotation.x=-3*phase}
      else hub.rotation.z=phase
    }
  }
}
