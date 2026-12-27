// SYNC3D01 | manifest size (u32 LE) | UTF-8 manifest | unique local GLBs.
// No paths or links are resolved when a project is reopened.
import {inspect,LIMIT} from '../codec.js';
import {createAgent,DEFAULT_ACTIONS,actionsFor} from './behavior.js';
import {SPECIES,usefulBones} from './species.js';
import {defaultWeather} from './weather.js';

export const PROJECT_LIMIT=256*1024*1024,MAX_ACTORS=16;
const MAGIC='SYNC3D01',META=16*1024*1024;
const invalid='Scène incomplète ou paramètres invalides.';
function check(value,message=invalid){if(!value)throw new Error(message)}
const own=(o,k)=>Object.prototype.hasOwnProperty.call(o,k);
const safe=k=>!['__proto__','constructor','prototype'].includes(k);
const object=o=>!!o&&typeof o==='object'&&!Array.isArray(o);
function num(x,lo=-1e9,hi=1e9){check(Number.isFinite(x)&&x>=lo&&x<=hi);return x}
function flag(x){check(typeof x==='boolean');return x}
function str(x,max=512){check(typeof x==='string'&&x.length<=max&&!/[\x00-\x1f]/.test(x));return x}
function option(x,values){check(values.includes(x));return x}
function point(p){check(object(p));return {x:num(p.x,-40,40),z:num(p.z,-40,40)}}
function pose(p){return {...point(p),y:num(p.y,-40,40),yaw:num(p.yaw)}}
function zone(p,limit){return {...point(p),r:num(p.r,.5,limit)}}
function cameraVector(v){check(Array.isArray(v)&&v.length===3);return v.map(n=>num(n,-500,500))}

function trajectory(frames){
  check(Array.isArray(frames)&&frames.length<=3601,'Trajet trop long.');
  return frames.map((f,i)=>{
    const t=num(f.t,0);
    check(!i||t>frames[i-1].t&&t-frames[0].t<=120.05,'Instants de capture invalides.');
    const item={t,...pose(f),action:str(f.action),localTime:num(f.localTime??0,0)};
    if(f.clipName!=null)item.clipName=str(f.clipName);
    return item
  })
}

// Copy just the engine fields. Runtime graphs, decoded assets, DOM controls,
// mixers and native URIs are deliberately not part of the project format.
function actorData(a){
  check(object(a)&&own(SPECIES,str(a.species))&&own(DEFAULT_ACTIONS,str(a.profile)));
  check(str(a.id,128)&&safe(a.id)&&str(a.name));
  const agent=createAgent(a);
  for(const [key,value] of Object.entries(agent)){
    if(typeof value==='number')agent[key]=num(a[key],-1e9,key==='rng'?0xffffffff:1e9);
    else if(typeof value==='string')agent[key]=str(a[key]);
    else if(typeof value==='boolean')agent[key]=flag(a[key]);
  }
  option(agent.autonomy,['off','light','active']);
  option(agent.group,['solo','scatter','together','follow','school','herd']);
  num(agent.frequency,1,30);num(agent.speed,0,5);num(agent.radius,.05,3);
  num(agent.tempo,.1,10);num(agent.altitude,0,20);
  check(Number.isInteger(agent.rng)&&agent.rng>=0&&agent.rng<=0xffffffff);
  option(agent.side,[-1,1]);
  Object.assign(agent,pose(a));
  agent.origin=pose(a.origin);
  if(a.nativeClip!=null)agent.nativeClip=flag(a.nativeClip);
  agent.zone=zone(a.zone,12);
  const choices=actionsFor(a.species,a.profile);
  check(Array.isArray(a.allowed)&&a.allowed.length<=64&&a.allowed.every(id=>choices.includes(id)));
  if(a.target!=null)agent.target=point(a.target);
  if(a.branch!=null){
    const b=a.branch;
    agent.branch={...point(b),r:num(b.r,0,20),h:num(b.h,0,20),time:num(b.time,0)};
    if(b.checked!=null)agent.branch.checked=flag(b.checked);
    if(b.aim)agent.branch.aim=point(b.aim);
    if(b.endHeight!=null)agent.branch.endHeight=num(b.endHeight,0,20);
  }
  const mount=a.mount??{point:'hand',x:0,y:0,z:0};
  agent.mount={point:option(mount.point,['hand','back'])};
  for(const k of ['x','y','z'])agent.mount[k]=num(mount[k]??0,-1,1);
  const keys=usefulBones(agent.species);
  agent.mapping={};check(object(a.mapping??{}));
  for(const [key,i] of Object.entries(a.mapping??{})){
    check(safe(key)&&keys.includes(key)&&Number.isInteger(i)&&i>=0&&i<256);
    agent.mapping[key]=i
  }
  agent.stock=flag(a.stock??(a.source==null));
  agent.frames=trajectory(a.frames??[]);
  return agent
}

function settings(s,actors){
  const ids=new Set(actors.map(a=>a.id));
  check(ids.size===actors.length,'Deux modèles ont le même identifiant.');
  for(const a of actors)if(!ids.has(a.leader)||a.leader===a.id)a.leader='';
  const selected=s.selected??actors[0]?.id??null;
  check(!actors.length||ids.has(selected));
  const weather=defaultWeather();
  for(const id of Object.keys(weather)){
    const o=s.weather?.[id]??weather[id];
    weather[id]={enabled:flag(o.enabled),intensity:num(o.intensity,0,1),zone:zone(o.zone,30)};
  }
  const state={actors,weather,selected:actors.length?selected:null,light:flag(s.light??false),
    rate:option(s.rate??1,[.25,.5,1,1.5,2]),playing:flag(s.playing??true)};
  if(s.camera)state.camera={position:cameraVector(s.camera.position),target:cameraVector(s.camera.target)};
  return state
}

// Detect accidental corruption of a GLB even in ranges that have no structural
// constraints (e.g. vertex colors). Hash collisions do not imply identity.
function fingerprint(bytes){
  let h=2166136261;
  for(let i=0;i<bytes.length;i++)h=Math.imul(h^bytes[i],16777619);
  return h>>>0
}
function count(s){
  check(object(s)&&Array.isArray(s.actors)&&s.actors.length<=MAX_ACTORS,'La scène accepte jusqu’à 16 modèles.');
}
export function saveProject(state){
  count(state);
  const buffers=[],table=[],refs=new Map();
  let total=0,expanded=0;
  const actors=state.actors.map(a=>{
    const row=actorData(a),source=a.source;
    if(source==null){check(row.stock,'Modèle absent du projet.');row.source=null;return row}
    check(!row.stock&&source instanceof ArrayBuffer&&source.byteLength<=LIMIT&&source.byteLength>=28);
    // Disk deduplication does not make the actors share their mixers or rigs.
    check((expanded+=source.byteLength)<=PROJECT_LIMIT,'Trop de copies à animer simultanément.');
    if(!refs.has(source)){
      const bytes=new Uint8Array(source),length=bytes.length,hash=fingerprint(bytes);
      let i=table.findIndex((b,j)=>b.length===length&&b.hash===hash&&buffers[j].every((v,k)=>v===bytes[k]));
      if(i<0){
        check((total+=length)<=PROJECT_LIMIT,'Le projet dépasse 256 Mio.');
        inspect(source);
        i=table.push({length,hash})-1;buffers.push(bytes)
      }
      refs.set(source,i)
    }
    row.source=refs.get(source);
    return row
  });
  const doc={...settings(state,actors),table};
  if(state.environment){
    const {name,source}=state.environment;
    check(str(name)&&source instanceof ArrayBuffer&&source.byteLength<=LIMIT);
    inspect(source);
    const bytes=new Uint8Array(source),length=bytes.length;
    total+=length;
    doc.environment={name,source:table.length};
    table.push({length,hash:fingerprint(bytes)});buffers.push(bytes)
  }
  const json=new TextEncoder().encode(JSON.stringify(doc));
  const size=12+json.length+total;
  check(json.length<=META&&size<=PROJECT_LIMIT,'Le projet ou ses trajets dépassent la capacité du studio.');
  const result=new Uint8Array(size);
  result.set(new TextEncoder().encode(MAGIC));
  new DataView(result.buffer).setUint32(8,json.length,true);
  result.set(json,12);let cursor=12+json.length;
  for(const bytes of buffers){result.set(bytes,cursor);cursor+=bytes.length}
  return result.buffer
}

function manifest(bytes){
  // Bound nesting and collection counts before parsing untrusted local JSON.
  let quoted=false,depth=0,entries=0;
  for(let i=0;i<bytes.length;i++){
    const c=bytes[i];
    if(quoted&&c===92){i++;continue}
    if(c===34)quoted=!quoted;
    if(quoted)continue;
    if(c===123||c===91)check(++depth<=12);
    if(c===125||c===93)check(--depth>=0);
    if(c===44||c===58)check(++entries<=1100000);
  }
  try{
    return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes),(key,value)=>{
      check(safe(key)&&(typeof value!=='number'||Number.isFinite(value)));
      return value
    })
  }catch{throw new Error(invalid)}
}
export function readProject(buffer){
  check(buffer instanceof ArrayBuffer&&buffer.byteLength>12&&buffer.byteLength<=PROJECT_LIMIT);
  check(new TextDecoder().decode(new Uint8Array(buffer,0,8))===MAGIC,'Choisis un projet .syncscene compatible.');
  const length=new DataView(buffer).getUint32(8,true);
  check(length>0&&length<=META&&length<=buffer.byteLength-12);
  const doc=manifest(new Uint8Array(buffer,12,length));
  count(doc);
  check(Array.isArray(doc.table)&&doc.table.length<=doc.actors.length+(doc.environment?1:0)&&object(doc.weather));
  let cursor=12+length;
  const offsets=doc.table.map(entry=>{
    check(object(entry)&&Number.isInteger(entry.length)&&entry.length>=28&&entry.length<=LIMIT);
    const start=cursor;cursor+=entry.length;
    check(cursor<=buffer.byteLength);
    return start
  });
  check(cursor===buffer.byteLength);
  const used=new Set();
  let expanded=0;
  const actors=doc.actors.map(a=>{
    const agent=actorData(a),i=a.source;
    if(i===null)check(agent.stock);
    else{
      check(!agent.stock&&Number.isInteger(i)&&i>=0&&i<doc.table.length);
      check((expanded+=doc.table[i].length)<=PROJECT_LIMIT,'Trop de copies à ouvrir simultanément.');
      used.add(i)
    }
    return agent
  });
  if(doc.environment!=null){
    const e=doc.environment;
    check(object(e)&&str(e.name)&&Number.isInteger(e.source)&&e.source===doc.table.length-1&&e.source>=0&&!used.has(e.source));
    used.add(e.source)
  }
  check(used.size===doc.table.length);
  const result=settings(doc,actors);
  const sources=doc.table.map(({length,hash},i)=>{
    const start=offsets[i];
    check(fingerprint(new Uint8Array(buffer,start,length))===hash,'Un modèle du projet est endommagé.');
    const source=buffer.slice(start,start+length);
    const originalClips=inspect(source).sourceAnimations??[];
    return {source,originalClips}
  });
  if(doc.environment)result.environment={name:doc.environment.name,source:sources[doc.environment.source].source};
  actors.forEach((a,i)=>{
    const data=sources[doc.actors[i].source];
    a.source=data?.source??null;
    a.originalClips=data?.originalClips.slice()??[]
  });
  return result
}
