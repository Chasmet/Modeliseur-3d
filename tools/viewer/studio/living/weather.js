import * as T from 'three';
import {height,shore} from './weather-shore.js';
import {sky} from './weather-sky.js';

export const EFFECTS=Object.freeze({
  wind:'Vent',clouds:'Nuages',rain:'Pluie',snow:'Neige',fog:'Brume',storm:'Orage',
  dust:'Poussière',river:'Courant de rivière',waves:'Vagues',foam:'Écume',
  splash:'Éclaboussures',cycle:'Jour et nuit'
});

const {min,max,sin,cos,hypot}=Math;
const gains={wind:.63,clouds:.73,dust:.66,waves:.58,foam:.86,splash:.95};
const clamp=(value,lo,hi,fallback)=>Number.isFinite(value)?max(lo,min(hi,value)):fallback;
export function defaultWeather(){
  return Object.fromEntries(Object.keys(EFFECTS).map(id=>[id,{
    enabled:id in gains,intensity:gains[id]??.62,zone:{x:0,z:0,r:14}
  }]))
}

// Recycle a finite pool rather than allocate geometry for each paw print.
// The distance accumulator on each actor is independent of render speed.
function trails(root,random){
  const pool=Array.from({length:116},()=>({life:0}));
  const parts=new T.InstancedMesh(new T.IcosahedronGeometry(1,0),
    new T.MeshBasicMaterial({transparent:true,opacity:.65,depthWrite:false}),pool.length);
  const rings=new T.InstancedMesh(new T.RingGeometry(.87,1,18),
    new T.MeshBasicMaterial({color:0xbffff8,transparent:true,opacity:.65,depthWrite:false,side:T.DoubleSide}),pool.length);
  parts.name='Gouttes et sable';rings.name='Sillage';
  for(const mesh of [parts,rings]){
    mesh.count=0;mesh.instanceMatrix.setUsage(T.DynamicDrawUsage);
    mesh.frustumCulled=false;mesh.renderOrder=3;root.add(mesh)
  }
  const sea=new T.Color(0xd0ffff),sand=new T.Color(0xe4c492),tmp=new T.Object3D();
  let tracks=new WeakMap(),next=0;
  function reset(){
    tracks=new WeakMap();next=0;
    for(const p of pool)p.life=0;
    rings.count=parts.count=0
  }
  function emit(agent,strength,burst,light){
    const wet=agent.inWater;
    const n=wet?(burst?12:3):4;
    for(let i=0;i<Math.ceil((light?.5:1)*n*strength);i++){
      const p=pool[next++%pool.length],angle=random()*Math.PI*2;
      p.x=agent.x;p.z=agent.z;p.y=wet?.03:height(p.x,p.z)+.018;
      p.vx=.31*cos(angle);p.vz=.31*sin(angle);
      p.vy=(.6+random())*(wet?(burst?1.82:1):.16);
      p.wet=wet;p.ring=wet&&i===0;p.age=0;
      p.life=p.ring?.82:wet?.43:.68;
      p.size=(.012+.036*random())*Math.sqrt(strength)
    }
  }
  return {reset,update(dt,agents,amount,light){
    if(dt>0)for(const a of agents){
      if(a.paused)continue;
      let track=tracks.get(a);
      if(!track){
        track={last:a.distance??0,wet:a.inWater};tracks.set(a,track);continue
      }
      const burst=!track.wet&&a.inWater;
      if(a.distance<track.last)track.last=a.distance;
      const moved=a.distance-track.last>max(.17,(a.radius??.24)*.88);
      if(burst||moved&&a.moving&&(a.grounded||a.inWater)){
        const strength=amount(a.inWater?'splash':'dust',a.x,a.z);
        if(strength>.03)emit(a,strength,burst,light);
        track.last=a.distance;
      }
      track.wet=a.inWater
    }
    rings.count=parts.count=0;
    for(const p of pool){
      if(!p.life)continue;
      const t=p.age+=dt,u=t/p.life;
      if(u>=1){p.life=0;continue}
      if(p.ring){
        tmp.position.set(p.x,.047,p.z);tmp.rotation.set(-Math.PI/2,0,0);
        tmp.scale.setScalar(.055+.47*u);tmp.updateMatrix();
        rings.setMatrixAt(rings.count++,tmp.matrix)
      }else{
        const y=p.y+p.vy*t-(p.wet?3.7*t*t:0);
        if(p.wet&&y<0){p.life=0;continue}
        tmp.position.set(p.x+p.vx*t,y,p.z+p.vz*t);
        tmp.scale.setScalar(p.size*(1-u)*(p.wet?1:1+3*u));tmp.updateMatrix();
        parts.setColorAt(parts.count,p.wet?sea:sand);parts.setMatrixAt(parts.count++,tmp.matrix)
      }
    }
    if(parts.instanceColor)parts.instanceColor.needsUpdate=true;
    parts.instanceMatrix.needsUpdate=true;rings.instanceMatrix.needsUpdate=true
  }}
}

// Lightweight mode drops GPU shadow maps but keeps a contact reference for
// each grounded actor. Align the ellipse with the local beach slope.
function contactShadows(root){
  const maxActors=48;
  const shade=new T.InstancedMesh(new T.CircleGeometry(1,16).rotateX(-Math.PI/2),
    new T.MeshBasicMaterial({color:0x18272b,transparent:true,opacity:.2,depthWrite:false}),maxActors);
  shade.name='Ombres légères';shade.count=0;shade.frustumCulled=false;
  shade.instanceMatrix.setUsage(T.DynamicDrawUsage);root.add(shade);
  const tmp=new T.Object3D();
  return (agents,light)=>{
    shade.count=0;shade.visible=light;
    if(!light)return;
    for(const a of agents){
      if(a.inWater||!a.grounded||shade.count>=maxActors)continue;
      const {x,z}=a,r=a.radius||.25;
      tmp.position.set(x,height(x,z)+.014,z);
      tmp.rotation.set(-Math.atan((height(x,z+.1)-height(x,z-.1))*5),0,0);
      tmp.rotateY(a.yaw||0);
      tmp.scale.set(.73*r,1,1.21*r);tmp.updateMatrix();
      shade.setMatrixAt(shade.count++,tmp.matrix)
    }
    shade.instanceMatrix.needsUpdate=true
  }
}

export function createWorld(scene,renderer){
  const prev={background:scene.background,fog:scene.fog,shadow:renderer?.shadowMap?.enabled};
  const root=new T.Group();root.name='Berge';scene.add(root);
  let seed=127;
  function random(){seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296}
  const obstacles=[],trees=[],shelter={x:-4.5,z:4.5};
  const coast=new T.Group();root.add(coast);
  const beach=shore(coast,random,obstacles,trees,shelter);
  const air=sky(scene,root,random),dust=trails(root,random),contacts=contactShadows(root);
  const defaults=defaultWeather(),rules={},initialSeed=seed;
  let time=0,first=true,dead=false;
  function amount(id,x,z){
    const rule=rules[id];
    if(!rule?.value)return 0;
    const d=hypot(x-rule.x,z-rule.z);
    return rule.value*(1-T.MathUtils.smoothstep(d,.76*rule.r,rule.r))
  }
  function reset(){
    time=0;first=true;seed=initialSeed;air.reset();dust.reset();
    for(const key of Object.keys(rules))delete rules[key]
  }
  function update(dt,agents=[],settings=defaults,lightMode=false){
    if(dead)return;
    const t=clamp(dt,0,1,0);time+=t;
    const k=first?1:1-Math.exp(-t*2.35);
    for(const id of Object.keys(EFFECTS)){
      const opt=settings?.[id]??defaults[id],zone=opt.zone;
      const x=clamp(zone?.x,-18,18,0),z=clamp(zone?.z,-18,18,0),r=clamp(zone?.r,.14,30,14);
      const rule=rules[id]??={value:0,x,z,r};
      const gain=opt.enabled?clamp(opt.intensity,0,1,0):0;
      rule.value+=(gain-rule.value)*k;
      if(Math.abs(rule.value-gain)<.0006)rule.value=gain;
      rule.x=x;rule.z=z;rule.r=r
    }
    first=false;
    if(renderer?.shadowMap)renderer.shadowMap.enabled=!lightMode;
    const brightness=air.update(t,time,rules,amount,lightMode);
    if(!coast.visible){scene.fog.density*=.28;return}
    beach(time,rules,amount,brightness,lightMode);
    contacts(agents,lightMode);dust.update(t,agents,amount,lightMode)
  }
  function dispose(){
    if(dead)return;dead=true;
    root.removeFromParent();
    const materials=new Set();
    root.traverse(o=>{
      o.geometry?.dispose();if(o.material)materials.add(o.material);
      if(o.isInstancedMesh||o.isLight)o.dispose?.()
    });
    for(const mat of materials)mat.dispose();
    scene.background=prev.background;scene.fog=prev.fog;
    if(renderer?.shadowMap)renderer.shadowMap.enabled=prev.shadow
  }
  function showShore(visible){
    coast.visible=visible;
    for(const n of root.children)if(['Ombres légères','Sillage','Gouttes et sable'].includes(n.name))n.visible=visible
  }
  return {coast,showShore,height,water:(x,z)=>z<0,level:0,bounds:9,obstacles,shelter,trees,
    rain:(x,z)=>amount('rain',x,z),update,reset,dispose}
}
