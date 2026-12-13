import * as T from 'three';
import {animalStride} from './animal-motions.js';
import {mechanicalMeters,createTransmission,isMechanical} from './mechanical.js';
import {horseSeat} from './adventure-horse.js';

const {PI,sin,cos,abs,min,max,hypot}=Math;
const {damp,clamp,smoothstep:stage,lerp}=T.MathUtils;
const v=()=>new T.Vector3();
const flight=[['takeoff','Décoller'],['touchdown','Atterrir'],['up','Monter'],['down','Baisser'],['speed','Turbo'],['brake','Frein'],['leave','Descendre']];
const road=[['gas','Accélérer'],['brake','Frein'],['down','Reculer'],['speed','Turbo'],['leave','Sortir']];
export const mountPads={
  horse:[['jump','Saut'],['speed','Galop'],['brake','Arrêt'],['leave','Descendre']],
  dragon:flight,car:road,bike:road,boat:road,plane:flight,heli:flight
};
// Half extents describe solid bodies, excluding turnable blades, tails,
// wings and the accessible space under the leading edge of each wing.
const mounts={
  horse:{name:'Cheval',prompt:'Monter à cheval',rider:'ride',w:.41,d:1.04,focus:1.33,range:5.7,fast:10,animal:true},
  dragon:{name:'Dragon',prompt:'Monter sur le dragon',rider:'ride_fly',w:.66,d:1.41,focus:1.36,range:7.6,fast:14,animal:true,air:true},
  car:{name:'Voiture',prompt:'Entrer en voiture',rider:'pilot',w:.95,d:1.86,focus:.78,range:5.9,fast:21},
  bike:{name:'Moto',prompt:'Monter à moto',rider:'ride_bike',w:.37,d:1.07,focus:.95,range:5.1,fast:23},
  boat:{name:'Bateau',prompt:'Embarquer',rider:'pilot',w:.90,d:1.86,focus:.68,range:6.4,fast:13},
  plane:{name:'Avion',prompt:'Piloter l’avion',rider:'pilot_air',w:.63,d:2.41,focus:.91,range:8.1,fast:25,air:true},
  heli:{name:'Hélicoptère',prompt:'Piloter l’hélico',rider:'pilot_air',w:.91,d:1.75,focus:1.1,range:8.2,fast:18,air:true}
};
const turn=(a,b,t)=>a+Math.atan2(sin(b-a),cos(b-a))*t;
const phases={takeoff:'Décollage',fly:'Vol',approach:'Approche',touchdown:'Atterrissage',jump:'Saut'};
const gait={walk:'Pas',run:'Trot',sprint:'Galop'};
const getRadius=a=>min(.85,a.w);
const within=(p,a,r)=>{
  const dx=p.x-a.p.x,dz=p.z-a.p.z;
  return abs(dx*cos(a.yaw)-dz*sin(a.yaw))<a.w+r&&abs(dx*sin(a.yaw)+dz*cos(a.yaw))<a.d+r
};
function release({model,shared}){
  model.removeFromParent();
  model.traverse(o=>{
    if(!o.isMesh)return;
    o.skeleton?.dispose();
    if(shared)return;
    o.geometry.dispose();
    for(const material of [o.material].flat()){
      for(const field of Object.values(material))if(field?.isTexture){field.image?.close?.();field.dispose()}
      material.dispose()
    }
  })
}

// Build a socket in rest space once. A saddle follows the animated spine,
// a mechanical seat follows the actual suspension, pitch and bank.
function build(a,asset,scene){
  const {kind,animal}=a,{model,clips,bones}=asset;
  const root=new T.Group(),anchor=new T.Group();
  const box=new T.Box3().setFromObject(model),center=box.getCenter(v()),size=box.getSize(v());
  if(!(size.z>1e-6&&size.y>1e-6&&size.x>1e-6))throw new Error('Dimensions du modèle incorrectes.');
  const scale=animal?(kind==='dragon'?min(2.24/size.y,5.55/size.x,5.6/size.z):asset.custom?min(2.18/size.y,3.8/size.z):1)
    :mechanicalMeters[kind]/size.z;
  const joints=new Map();
  model.traverse(o=>{
    if(!o.isSkinnedMesh)return;
    o.frustumCulled=false;
    o.skeleton.bones.forEach((b,i)=>joints.set(bones[i]?.name||b.name,b))
  });
  const joint=joints.get(animal?'Spine':'Seat');
  if(!joint)throw new Error('Assise non trouvée.');
  const seat=new T.Object3D();
  if(animal){
    const target=kind==='horse'?v().fromArray(horseSeat):new T.Vector3(0,1.30,-.10);
    if(asset.custom){
      // Estimate the top of a reasonably straight back from a narrow band
      // along the midline, excluding tall ears, wings and the neck.
      joint.getWorldPosition(target);
      let top=target.y+size.y*.12;
      model.traverse(o=>{
        if(!o.isMesh)return;
        const pos=o.geometry.attributes.position,pt=v();
        for(let i=0;i<pos.count;i++){
          pt.fromBufferAttribute(pos,i).applyMatrix4(o.matrixWorld);
          if(abs(pt.x-target.x)<size.y*.075&&abs(pt.z-target.z)<size.y*.095)top=max(top,pt.y)
        }
      });
      target.y=min(box.max.y,top)
    }
    seat.position.copy(joint.worldToLocal(target))
  }
  // Cancel any imported rest rotation. Seat axes now describe only the
  // animated posture, independent of authoring conventions in the GLB.
  seat.quaternion.copy(joint.getWorldQuaternion(new T.Quaternion()).invert());
  joint.add(seat);
  if(animal){
    const origin=joints.get('Root')?.getWorldPosition(v());
    if(origin){center.z=origin.z;center.x=origin.x}
  }
  anchor.add(model);root.add(anchor);
  anchor.scale.setScalar(scale);anchor.position.set(-center.x*scale,-box.min.y*scale,-center.z*scale);
  const bank=new Map(clips.map(c=>[c.name,c])),strides={};
  if(animal)for(const id of Object.keys(gait))strides[id]=animalStride(id,bones,kind==='dragon'?kind:'quad')*scale;
  const shadow=new T.Mesh(new T.CircleGeometry(1,16),new T.MeshBasicMaterial({color:0x102837,opacity:.23,depthWrite:false,transparent:true}));
  shadow.rotation.x=-PI/2;shadow.scale.set(a.w*1.14,a.d,1);
  scene.add(root,shadow);
  const control=joints.get(kind==='bike'?'Fork':'Steering');
  Object.assign(a,{...asset,control,transmit:createTransmission(kind,joints),root,p:root.position,seat,shadow,bank,strides,mixer:new T.AnimationMixer(model),lag:0});
}
function animate(a,id,rate=1,once=false){
  const clip=a.bank.get(id)||a.bank.get('idle');
  if(!clip)return;
  if(a.clip!==clip){
    const prev=a.action,next=a.mixer.clipAction(clip);
    next.reset().setLoop(once?T.LoopOnce:T.LoopRepeat,once?1:Infinity);
    next.clampWhenFinished=once;
    if(prev){
      if(a.strides[a.clip.name]&&a.strides[id])next.time=prev.time/a.clip.duration*clip.duration;
      prev.fadeOut(.16);next.fadeIn(.16)
    }
    a.action=next.play();a.clip=clip
  }
  a.action.timeScale=rate
}
const duration=(a,id,defaultTime)=>a.bank.get(id)?.duration||defaultTime;
function setPhase(a,key,seconds){
  a.phase=key;a.elapsed=0;a.duration=seconds;a.startHeight=a.altitude;
  if(['takeoff','touchdown','jump'].includes(key))animate(a,key,1,true)
}
// Aim for a clear landing beyond the obstacle. Keep the time of push-off
// and touchdown in the same part of the animation, even for an imported
// horse with an edited speed. Level ground remains the reference over gaps.
function jump(a,terrain,manual){
  const front=cos(a.yaw),side=sin(a.yaw);
  const clip=duration(a,'jump',1.02),durationSec=1.56;
  if(front&&terrain.obstacles){
    const {hurdle,gap}=terrain.obstacles;
    for(const o of [hurdle,gap]){
      if(abs(front)<.64)break;
      const center=(o.z-a.p.z)/front;
      const half=o.depth/(2*abs(front)),entry=center-half;
      if(center<0||entry>1.55+max(0,a.speed)*.194)continue;
      if(abs(a.p.x+center*side-o.x)>o.width*.5+.2)continue;
      const start=max(0,entry-1.10),end=center+half+1.10;
      setPhase(a,'jump',durationSec);
      a.leap={start,end,last:0,runOut:.35+min(1.02,max(0,a.speed)*.14),y:a.p.y};
      return true
    }
  }
  if(manual){
    setPhase(a,'jump',clamp(clip,1.28,1.64));a.leap=null;
    return true
  }
  return false
}
function drive(a,dt,{x,y,sprint,pressed},terrain,blocked,notify){
  if(a.kind==='horse'&&!a.phase&&y>.11&&!pressed('brake'))jump(a,terrain,false);
  const {kind,p,phase,animal}=a;
  const plane=kind==='plane',heli=kind==='heli',boat=kind==='boat';
  const airborne=phase==='fly'||phase==='approach',approach=phase==='approach';
  const braking=pressed('brake'),v=Number(pressed('up'))-Number(pressed('down'));
  let throttle=pressed('gas')?1:!a.air&&pressed('down')?-1:abs(y)>.11?y:0;
  if(sprint&&animal&&throttle>0)throttle=1;
  let desired=throttle*(throttle<0?3.5:sprint?a.fast:a.fast*.61);
  let clip,rate=1,once=false;
  a.elapsed+=dt;
  const u=clamp(a.elapsed/a.duration,0,1);
  let pitch=0,roll=0,drag=braking?7:throttle?2.45:2;
  if(airborne){
    // Plane stays above stall speed until final approach. Dragon and
    // helicopter can hover or turn in place above the takeoff point.
    desired=approach?(plane?7:0):plane?max(7,desired):desired;
    if(braking&&!approach)desired=plane?6:0;
    a.altitude=clamp(a.altitude+dt*(approach?-4.1:v*4.8),1.25,32);
    clip=approach&&animal?'glide':!plane&&abs(a.speed)<.65?'hover':'fly';
    pitch=approach?.087:heli?throttle*.13-v*.04:-v*.17;
    roll=x*(plane?.56:heli?.23:.41);
    rate=animal?(sprint?1.18:1):1;
  }else if(phase==='takeoff'||phase==='touchdown'){
    const take=phase==='takeoff';
    if(take){
      desired=plane?13:0;
      a.altitude=(plane?5.4:3.85)*stage(u,plane?.42:heli?.25:.235,1);
      pitch=plane?-.235*sin(PI*stage(u,.29,1)):0
    }else{
      desired=plane?7*(1-stage(u,0,.68)):0;drag=6;
      a.altitude=a.startHeight*(1-stage(u,0,.66));
      pitch=plane?-.095*sin(PI*stage(u,0,.70)):0
    }
    clip=phase;once=true
  }else if(phase==='jump'){
    // The exported horse clip folds its limbs but does not lift the root.
    // The central 53% is the ballistic part of the jump.
    const t=clamp((u-.225)/.53,0,1);
    a.altitude=4.905*(a.duration*.53)**2*t*(1-t);
    const leap=a.leap;
    if(leap&&dt){
      const distance=u<.225?leap.start*u/.225:u<.755?lerp(leap.start,leap.end,t):leap.end+leap.runOut*(u-.755)/.245;
      a.speed=(distance-leap.last)/dt;leap.last=distance
    }
    desired=a.speed;clip='jump';once=true;rate=duration(a,'jump',1.02)/a.duration
  }else if(animal){
    const gaitId=sprint?'sprint':abs(throttle)>.67?'run':'walk';
    const speed=a.strides[gaitId]/duration(a,gaitId,1);
    desired=throttle?Math.sign(throttle)*speed*(sprint?1.24:.60+.54*abs(throttle)):0;
    drag=braking?9:6.5
  }else if(a.air)desired=throttle*(plane?5:1.4);
  if(braking&&!phase)desired=0;
  a.speed=damp(a.speed,desired,drag,dt);
  if(abs(a.speed)<.028)a.speed=0;
  const steering=abs(x)>.105?x:0;
  a.steer=damp(a.steer,steering,9,dt);
  const turnRate=airborne?(plane?1.1:1.74):animal?2.0:heli?1.35:clamp(a.speed*.48,-1.7,1.7);
  if(!phase||phase==='fly')a.yaw-=a.steer*turnRate*dt;
  const g=terrain.ground,wet=terrain.water;
  const travel=a.speed*dt,dx=sin(a.yaw),dz=cos(a.yaw);
  const count=max(1,Math.ceil(abs(travel)/.21)),length=travel/count;
  const over=phase==='jump'&&a.leap;
  let ground=over?over.y:g(p.x,p.z);
  for(let i=0;i<count&&travel;i++){
    const nx=p.x+dx*length,nz=p.z+dz*length;
    const floor=over?over.y:g(nx,nz),inWater=wet(nx,nz);
    const level=max(ground,0)+a.altitude;
    const barrier=(inWater!==boat&&a.altitude<.28)||
      (airborne?floor>level-.42:!boat&&abs(floor-ground)>.34+a.altitude)||
      blocked(a,nx,nz,level);
    if(barrier){
      a.speed=0;
      if(phase==='takeoff'&&a.altitude<.1&&plane){
        setPhase(a,'',1);notify('Dégage la piste pour décoller.')
      }
      break
    }
    // A ridge passing below an aircraft must not lift it like a platform.
    if(airborne)a.altitude=level-max(floor,0);
    p.x=nx;p.z=nz;ground=floor;
  }
  if(approach&&a.altitude<1.27){
    // Never let an aircraft land on water, a wall or a parked vehicle.
    let clear=true;
    for(let i=0;i<=(plane?6:0);i++){
      const tx=p.x+dx*i,tz=p.z+dz*i,h=g(tx,tz);
      if(wet(tx,tz)||abs(h-ground)>.31||blocked(a,tx,tz,h)){clear=false;break}
    }
    if(clear)setPhase(a,'touchdown',duration(a,'touchdown',1.45));
    else{setPhase(a,'fly',1);notify('Choisis un sol sec et dégagé pour atterrir.')}
  }else if(once&&u>=1){
    setPhase(a,phase==='takeoff'?'fly':'',1);
    if(phase==='touchdown')a.speed=0
  }
  if(boat){
    roll=.035*sin(a.clock*2.7)+a.steer*a.speed*.017;
    pitch=.022*sin(a.clock*2.17)-.009*abs(a.speed)
  }else if(!phase){
    // Estimate both slopes across the axle span. Do not orient the model
    // along an abrupt drop at the edge of a bank.
    function slope(ax,az){
      const size=hypot(ax,az);
      return clamp(Math.atan2(g(p.x+ax,p.z+az)-g(p.x-ax,p.z-az),size*2),-.32,.32)
    }
    pitch=-slope(dx*a.d*.60,dz*a.d*.60);
    roll=slope(dz*a.w,-dx*a.w)+a.steer*min(1,abs(a.speed)*.12)*(kind==='bike'?.46:animal?.085:.024)
  }
  a.roll=damp(a.roll,roll,6.4,dt);a.pitch=damp(a.pitch,pitch,6.1,dt);
  const baseHeight=boat?-.42+.037*sin(a.clock*2.8):max(0,ground);
  p.y=baseHeight+a.altitude;
  a.root.rotation.set(a.pitch,a.yaw,a.roll,'YXZ');
  a.shadow.position.set(p.x,max(ground,0)+.022,p.z);
  a.shadow.rotation.z=a.yaw;a.shadow.material.opacity=.23/(1+a.altitude*.27);
  if(!clip){
    const speed=abs(a.speed);
    if(animal){
      const pace=id=>a.strides[id]/duration(a,id,1);
      clip=speed<.05?'idle':speed>pace('sprint')*.76?'sprint':speed>pace('run')*.69?'run':'walk';
      if(clip!=='idle')rate=a.speed/pace(clip)
    }else{
      clip=speed<.05?'idle':braking?'brake':a.speed<0?'reverse':a.steer<-.24?'left':a.steer>.24?'right':speed>10?'sprint':'run';
      if(!boat&&!heli&&clip!=='idle'&&clip!=='brake')rate=speed/(clip==='sprint'?12:clip==='reverse'?3:6)
    }
  }
  // Start the phase on the next tick if a transition just finished.
  if(a.phase===phase||!a.phase)animate(a,clip,rate,once);
  a.mixer.update(dt);a.transmit?.(dt,a.speed,a.altitude,a.steer,a.phase);
  return phases[a.phase]||(animal?gait[clip]:null)||a.name
}

// Aim each forearm at the actual steering wheel or handlebar. Keep the
// elbow on the side selected by the animated pose, clamp unreachable
// controls to anatomical reach and never scale or translate arm bones.
function gripSolver(joints){
  const A=v(),B=v(),C=v(),target=v(),axis=v(),pole=v(),ab=v(),bc=v(),forward=v();
  const quat=()=>new T.Quaternion(),rotate=quat(),parent=quat(),world=quat(),driver=quat(),hand=quat();
  const arms=[];
  let changed=false;
  for(const sign of [-1,1]){
    const [upper,lower,palm]=['UpperArm','ForeArm','Hand'].map(k=>joints.get(k+(sign>0?'_L':'_R')));
    if(upper&&lower?.parent===upper&&palm?.parent===lower)arms.push({
      sign,upper,lower,palm,arm:quat(),forearm:quat(),wrist:quat()
    })
  }
  function aim(bone,from,to){
    rotate.setFromUnitVectors(from.normalize(),to.normalize());
    bone.getWorldQuaternion(world);
    bone.parent.getWorldQuaternion(parent).invert();
    bone.quaternion.copy(parent.multiply(rotate).multiply(world)).normalize()
  }
  function apply(a){
    if(!a.control||!arms.length)return;
    const bike=a.kind==='bike';
    a.control.getWorldQuaternion(driver);
    forward.set(0,0,1).applyQuaternion(a.seat.getWorldQuaternion(world));
    for(const {sign,upper,lower,palm,arm,forearm,wrist} of arms){
      arm.copy(upper.quaternion);forearm.copy(lower.quaternion);wrist.copy(palm.quaternion);
      upper.getWorldPosition(A);lower.getWorldPosition(B);palm.getWorldPosition(C);
      palm.getWorldQuaternion(hand);
      a.control.getWorldPosition(target);
      // The centre of the grip is just ahead of the wrist joint.
      if(bike)pole.set(sign*.333,.23,-.19);
      else{
        // Slide along the angled rim at full lock rather than forcing a
        // short arm to cross the steering column.
        const yaw=a.control.rotation.z,slip=clamp(yaw,-.84,.84)-yaw;
        pole.set(sign*.18*cos(slip),sign*.18*sin(slip)*cos(.4),-sign*.18*sin(slip)*sin(.4))
      }
      target.add(pole.applyQuaternion(driver)).addScaledVector(forward,-.05);
      const u=ab.subVectors(B,A).length(),l=bc.subVectors(C,B).length();
      if(min(u,l)<1e-5)continue;
      axis.subVectors(target,A);
      if(axis.lengthSq()<1e-9)continue;
      const d=clamp(axis.length(),abs(u-l)+1e-6,u+l-1e-6);
      axis.normalize();
      pole.copy(ab).addScaledVector(axis,-axis.dot(ab));
      if(pole.lengthSq()<1e-9)pole.crossVectors(axis,forward);
      if(pole.lengthSq()<1e-9)continue;
      const len=(d*d+u*u-l*l)/(2*d);
      pole.setLength(Math.sqrt(max(0,u*u-len*len))).addScaledVector(axis,len);
      aim(upper,ab,pole);
      lower.getWorldPosition(B);palm.getWorldPosition(C);
      aim(lower,bc.subVectors(C,B),axis.multiplyScalar(d).add(A).sub(B));
      palm.quaternion.copy(lower.getWorldQuaternion(parent).invert().multiply(hand));
      changed=true
    }
  }
  // Three can reuse the last sampled value. Undo IK first so switching
  // actions and pausing never bake a correction into the next sample.
  function restore(){
    if(!changed)return;
    for(const {upper,lower,palm,arm,forearm,wrist} of arms){
      upper.quaternion.copy(arm);lower.quaternion.copy(forearm);palm.quaternion.copy(wrist)
    }
    changed=false
  }
  return {apply,restore}
}

// The editor owns the player. The stable owns every secondary asset and
// its animations. No renderer, timers or extra render loops are started.
export function createMounts({scene,terrain,load,base,pose,joints,profile,use,read,notify=()=>{},onChange=()=>{}}){
  const solo=isMechanical(profile);
  const records=new Map(),hips=joints.get('Hips'),point=v(),socket=v(),probe=v();
  const seatRotation=new T.Quaternion(),baseRotation=new T.Quaternion(),grips=gripSolver(joints);
  const limit=(terrain.limit||78)-1;
  let ridden=null,transfer=null,disposed=false,waiting='',riderWeight=0;
  function blocked(a,x,z,y,r=getRadius(a)){
    if(abs(x)>limit||abs(z)>limit||terrain.blocked(x,z,y,r))return true;
    probe.set(x,y,z);
    for(const b of records.values()){
      if(a!==b&&abs(y-b.p.y)<2&&within(probe,b,r))return true
    }
    return false
  }
  function park(kind){
    const a=records.get(kind),spot=terrain.mounts[kind];
    if(!a||!spot)return false;
    a.speed=a.altitude=a.roll=a.pitch=a.steer=a.clock=0;
    a.yaw=spot.heading??PI;a.p.set(spot.x,kind==='boat'?-.42:terrain.ground(spot.x,spot.z),spot.z);
    a.root.rotation.set(0,a.yaw,0,'YXZ');
    a.shadow.position.set(a.p.x,max(0,a.p.y)+.022,a.p.z);a.shadow.rotation.z=a.yaw;
    a.shadow.material.opacity=.23;
    setPhase(a,'',1);a.mixer.stopAllAction();a.action=a.clip=null;
    animate(a,'idle');a.mixer.update(0);a.transmit?.(0,0);
    if(a===ridden){
      a.root.visible=a.shadow.visible=true;
      transfer=null;waiting='';base.position.copy(a.p);base.rotation.y=a.yaw;
      if(!solo)use(a.rider,false,true)
    }
    return true
  }
  function reset(){
    grips.restore();
    if(!solo&&ridden){
      pose.position.set(0,0,0);pose.rotation.set(0,0,0);pose.scale.setScalar(1);
      ridden=null;onChange(null)
    }
    waiting='';transfer=null;
    for(const kind of records.keys())park(kind)
  }
  async function populate(){
    for(const kind of solo?[profile]:Object.keys(mounts)){
      if(disposed)break;
      const a={kind,...mounts[kind]};
      let asset;
      try{
        asset=await load(kind);
        if(solo)asset.shared=true;
        if(disposed){release(asset);break}
        build(a,asset,scene);
        records.set(kind,a);park(kind);
        if(solo){
          ridden=a;pose.visible=false;
          base.position.copy(a.p);base.rotation.y=a.yaw;onChange(kind)
        }
      }catch(e){
        if(asset?.model)release(asset);
        if(!disposed)notify(a.name+' indisponible. Vérifie le modèle sélectionné.');
        continue
      }
      // Yield between GLB decodes to keep the thumbstick responsive.
      if(!solo)await new Promise(resolve=>setTimeout(resolve,12))
    }
  }
  const ready=populate();
  function nearby(p=base.position){
    if(ridden||solo||disposed)return null;
    let hit=null;
    for(const a of records.values()){
      if(abs(p.y-a.p.y)>1.16||!within(p,a,1.66))continue;
      const distance=hypot(a.p.x-p.x,a.p.z-p.z);
      if(!hit||distance<hit.distance)hit={kind:a.kind,label:a.prompt,distance}
    }
    return hit
  }
  function collide(pos){
    if(ridden)return false;
    let hit=false;
    for(const a of records.values()){
      if(abs(pos.y-a.p.y)>1.8)continue;
      const x=pos.x-a.p.x,z=pos.z-a.p.z,c=cos(a.yaw),s=sin(a.yaw);
      const side=c*x-s*z,along=s*x+c*z,dx=a.w+.25-abs(side),dz=a.d+.25-abs(along);
      if(dx<=0||dz<=0)continue;
      const u=dx<dz?dx*(side<0?-1:1):0,w=dx<dz?0:dz*(along<0?-1:1);
      pos.x+=u*c+w*s;pos.z+=-u*s+w*c;hit=true
    }
    return hit
  }
  function startTransfer(a,exit,foot,angle){
    const id=exit?(a.animal?'dismount':'exit_vehicle'):(a.animal?'mount':'board');
    use(id,true,true);
    const length=read?.()?.getClip()?.duration;
    transfer={exit,foot,angle,t:0,duration:length>0?length:a.animal?1.15:1.05};
    riderWeight=exit?1:0
  }
  function enter(kind){
    if(!kind||nearby()?.kind!==kind)return false;
    const a=records.get(kind);
    ridden=a;a.root.visible=a.shadow.visible=true;onChange(kind);
    pose.scale.setScalar(1);pose.rotation.set(0,0,0);pose.position.set(0,0,0);
    startTransfer(a,false,base.position.clone(),base.rotation.y);
    return true
  }
  function dismount(a){
    // Exit only onto solid, clear ground, including the boarding pontoon.
    // Try both sides, then the bow and stern and a wider ring by the quay.
    for(const radius of [.65,1.05,1.45]){
      for(const side of [PI/2,-PI/2,PI,0,PI*.32,-PI*.32,PI*.68,-PI*.68]){
        const d=radius+min(a.w/max(.001,abs(sin(side))),a.d/max(.001,abs(cos(side))));
        const x=a.p.x+d*sin(a.yaw+side),z=a.p.z+d*cos(a.yaw+side);
        const y=terrain.ground(x,z);
        if(terrain.water(x,z)||abs(a.p.y-y)>1.2||blocked(a,x,z,y,.29))continue;
        a.speed=0;animate(a,'idle');startTransfer(a,true,new T.Vector3(x,y,z),a.yaw+side);
        return true
      }
    }
    notify(a.kind==='boat'?'Approche-toi de la rive ou du quai.':'Déplace-toi vers un espace libre.');
    return false
  }
  function tap(id){
    const a=ridden;
    if(!a||disposed||!['jump','leave','takeoff','touchdown'].includes(id))return;
    if(solo&&id==='leave')return;
    if(transfer){if(!transfer.exit)waiting=id;return}
    if(id==='jump'&&a.kind==='horse'&&!a.phase){
      jump(a,terrain,true)
    }else if(id==='takeoff'&&a.air&&!a.phase){
      setPhase(a,'takeoff',duration(a,'takeoff',1.73))
    }else if(id==='touchdown'&&a.air){
      if(a.phase==='fly')setPhase(a,'approach',1);
      else if(a.phase==='takeoff')waiting=id
    }else if(id==='leave'){
      if(a.phase){notify('Attends le retour au sol pour descendre.');return}
      if(abs(a.speed)>.35){waiting=id;notify('Arrêt en cours…',1.2)}
      else dismount(a)
    }
  }
  const stop={x:0,y:0,sprint:false,pressed:key=>key==='brake'};
  function update(dt,input=stop){
    if(disposed)return null;
    grips.restore();
    const a=ridden;
    for(const b of records.values()){
      if(a===b)continue;
      const distance=b.p.distanceToSquared(base.position);
      b.root.visible=b.shadow.visible=distance<57*57;
      if(distance>24*24)continue;
      b.lag+=dt;
      if(b.lag>(distance>81?.1:.045)){
        b.clock+=b.lag;b.mixer.update(b.lag);b.transmit?.(b.lag,0);b.lag=0;
        if(b.kind==='boat')b.p.y=-.42+.037*sin(b.clock*2.8)
      }
    }
    if(!a)return null;
    a.clock+=dt;
    let label=a.name;
    if(transfer){
      const f=transfer;
      f.t=min(1,f.t+dt/f.duration);
      const t=f.exit?1-f.t:f.t;
      riderWeight=stage(t,.13,.86);
      base.position.lerpVectors(f.foot,a.p,stage(t,.18,.89));
      base.rotation.y=turn(f.angle,a.yaw,stage(t,.03,.77));
      a.mixer.update(dt);a.transmit?.(dt,a.speed,a.altitude,a.steer,a.phase);
      label=f.exit?'Descente':a.animal?'En selle':'Embarquement';
      if(f.t>=1){
        transfer=null;
        if(f.exit){
          pose.position.set(0,0,0);pose.rotation.set(0,0,0);
          ridden=null;waiting='';onChange(null);use('idle',false,true);
          return null
        }
        use(a.rider,false,true)
      }
    }else{
      riderWeight=1;
      if(waiting&&!(waiting==='leave'&&abs(a.speed)>.35)){
        const key=waiting;waiting='';tap(key)
      }
      const controls=waiting==='leave'||transfer?stop:input;
      label=drive(a,dt,controls,terrain,blocked,notify);
      base.position.copy(a.p);base.rotation.y=a.yaw;
      // The rider cycles with the moving saddle. Zero residual slip is
      // enforced by the socket after the player's animation mixer step.
      const rider=read?.();
      if(!solo&&!transfer&&rider&&a.action){
        const walking=a.strides[a.clip.name];
        const rhythm=a.animal&&(walking||a.clip.name==='fly');
        rider.timeScale=rhythm?a.action.timeScale*rider.getClip().duration/a.clip.duration:1;
        if(rhythm)rider.time=a.action.time/a.clip.duration*rider.getClip().duration-dt*rider.timeScale
      }
    }
    return {heading:base.rotation.y,speed:a.speed,altitude:a.altitude,label,focusY:a.focus+(a.kind==='boat'?.42:0),range:a.range,leaving:!!transfer?.exit}
  }
  function sync(){
    if(!ridden||solo||!hips)return;
    const a=ridden,w=riderWeight;
    a.seat.getWorldQuaternion(seatRotation);
    base.getWorldQuaternion(baseRotation).invert();
    seatRotation.premultiply(baseRotation);
    pose.quaternion.identity().slerp(seatRotation,w);
    pose.position.set(0,0,0);
    base.worldToLocal(a.seat.getWorldPosition(socket));
    base.worldToLocal(hips.getWorldPosition(point));
    socket.add(probe.set(0,.095,0).applyQuaternion(seatRotation));
    pose.position.set(socket.x-point.x,socket.y-point.y,socket.z-point.z).multiplyScalar(w);
    if(transfer)pose.position.y+=sin(PI*w)*(a.animal?.24:.17);
    else grips.apply(a)
  }
  function dispose(){
    if(disposed)return;
    grips.restore();disposed=true;transfer=null;ridden=null;
    if(solo)pose.visible=true;
    for(const a of records.values()){
      a.mixer.stopAllAction();a.mixer.uncacheRoot(a.model);
      a.root.removeFromParent();a.shadow.removeFromParent();
      a.shadow.geometry.dispose();a.shadow.material.dispose();
      release(a)
    }
    records.clear()
  }
  return {ready,nearby,collide,enter,tap,update,sync,reset,park,dispose,get active(){return ridden?.kind||null}}
}
