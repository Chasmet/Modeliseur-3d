import * as T from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,writeGLB} from '../codec.js';
import {orient} from '../orient.js';
import {importedProfile,suggestProfile} from '../profiles.js';
import {sampleSpecies,buildMotion,SPECIES} from './species.js';
import {createAgent,MOVING} from './behavior.js';

export const sizes={rabbit:1,otter:1.55,horse:2.1,snake:1.6,giraffe:2.65,bird:1.62,shark:1.9,
  turtle:1.1,frog:.8,squirrel:.93,crab:1.05,human:1.9,fish:.95};
const names={rabbit:'lapin lapereau bunny rabbit',otter:'loutre otter',snake:'serpent snake cobra python',
  lizard:'lezard lizard gecko',giraffe:'girafe giraffe',crab:'crabe crab',frog:'grenouille frog',
  squirrel:'ecureuil squirrel',human:'humain human personnage robot',bird:'oiseau bird aigle eagle'};
export function recognize(name,m){
  const words=name.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').split(/[^a-z]+/);
  for(const [key,list] of Object.entries(names))if(list.split(' ').some(k=>words.includes(k)))return key;
  const profile=importedProfile(m)??suggestProfile(name,'custom');
  return Object.prototype.hasOwnProperty.call(SPECIES,profile)?profile:'custom'
}

export function actor(config,source=null){
  const a=createAgent(config);
  return Object.assign(a,{stock:!source,source,mapping:config.mapping??{},nativeClip:config.nativeClip,frames:config.frames??[],
    mount:{point:'hand',x:0,y:0,z:0,...config.mount}})
}

export function disposeObject(root){
  const maps=new Set(),mats=new Set();
  root?.removeFromParent();
  root?.traverse(o=>{
    o.skeleton?.dispose();o.geometry?.dispose();
    if(o.material)for(const m of [o.material].flat())mats.add(m)
  });
  for(const m of mats){
    for(const v of Object.values(m))if(v?.isTexture)maps.add(v);
    m.dispose()
  }
  for(const m of maps){m.dispose();m.source?.data?.close?.()}
}
export function disposeActor(a){
  const r=a.runtime;if(!r)return;
  r.mixer.stopAllAction();r.original?.mixer.stopAllAction();
  disposeObject(r.root);disposeObject(r.box);
  a.runtime=null
}

function layer(asset){
  const model=asset.scene;
  model.traverse(o=>{if(o.isMesh){o.castShadow=true;o.receiveShadow=true;o.frustumCulled=false}});
  const mixer=new T.AnimationMixer(model);
  return {model,mixer,clips:new Map(asset.animations.map(c=>[c.name,c])),current:null}
}
export async function buildActor(a,parsed){
  const fixture=a.stock?sampleSpecies(a.species):null;
  const source=a.source??fixture.buffer;
  let m=parsed??inspect(source);
  if(!m.bones.length)m=orient(m);
  const motion=buildMotion(m,a.species,{mapping:a.mapping,profile:a.profile,fixture});
  const names=new Set(m.animations),generated=new Map();
  const clips=motion.clips.map(c=>{
    let name='Sync · '+c.name;
    for(let i=2;names.has(name);i++)name='Sync · '+c.name+' '+i;
    names.add(name);generated.set(c.name,name);return {...c,name}
  });
  let bytes=m.bin.buffer;
  if(clips.length)bytes=writeGLB(m,motion.rig,clips,true,motion.profile);
  const view=layer(await new GLTFLoader().parseAsync(bytes,''));
  const root=new T.Group(),center=new T.Group();root.add(center);center.add(view.model);
  const bounds=new T.Box3().setFromObject(view.model),size=bounds.getSize(new T.Vector3());
  const extent=Math.max(size.x,size.y,size.z);
  if(!(extent>0&&Number.isFinite(extent))){disposeObject(root);throw new Error('Dimensions du modèle incorrectes.')}
  const scale=(sizes[a.species]??1.48)/extent;
  root.scale.setScalar(scale);bounds.getCenter(center.position).negate();center.position.y=-bounds.min.y;
  let original=null;
  try{
    if(!m.bones.length&&a.source&&a.originalClips?.length){
      original=layer(await new GLTFLoader().parseAsync(source,''));
      original.model.visible=false;center.add(original.model)
    }
  }catch(e){disposeObject(root);throw e}
  const joints=[];
  view.model.traverse(o=>{if(!joints.length&&o.skeleton)joints.push(...o.skeleton.bones)});
  const box=a.profile==='human'?new T.Mesh(new T.BoxGeometry(.24,.22,.24),new T.MeshStandardMaterial({color:0xd89044,roughness:.72})):null;
  if(box)box.castShadow=true;
  const rt={...view,root,center,scale,box,original,bytes,m,generated,joints,bind:motion.bones,elapsed:0};
  a.runtime=rt;
  a.bones=motion.bones.map(b=>b.name);
  a.missing=motion.missing;
  a.gestures=[...generated.keys()];
  a.clips=[...(original??view).clips.keys()].filter(k=>original||!generatedHas(generated,k));
  if(a.clip&&!a.gestures.includes(a.clip)&&!a.clips.includes(a.clip))a.clip='';
  return a
}
function generatedHas(map,name){
  for(const v of map.values())if(name===v)return true;
  return false
}
export async function setup(a,parsed=null){
  const m=parsed??(a.source?inspect(a.source):null);
  a.originalClips=m?.sourceAnimations??[];
  return buildActor(a,m)
}

const localPoint=new T.Vector3(),worldPoint=new T.Vector3(),orientation=new T.Quaternion();
function cargo(a,env){
  const r=a.runtime,box=r.box;
  if(!box)return;
  const p=a.mount,slot=p.point==='back'?['Chest','Spine','Hips']:['Hand_R','Hand_L'];
  const index=slot.map(k=>r.bind.findIndex(b=>b.name===k)).find(i=>r.joints[i]);
  const joint=r.joints[index]??r.root;
  if(a.carrying){
    joint.getWorldPosition(worldPoint);r.root.getWorldQuaternion(orientation);
    localPoint.set(p.x,p.y,p.z+(p.point==='back'?-.24:.07)).applyQuaternion(orientation);
    box.position.copy(worldPoint.add(localPoint));box.quaternion.copy(orientation);r.dropped=false
  }else if(!r.dropped||a.action==='pickup'){
    const x=a.x+.4*Math.sin(a.yaw),z=a.z+.4*Math.cos(a.yaw);
    box.position.set(x,env.height(x,z)+.11,z);r.dropped=true
  }
}
function play(layer,clip,dt,a){
  if(!clip){layer.mixer.stopAllAction();layer.current=null;return}
  if(layer.current?.getClip()!==clip){
    const previous=layer.current;
    const next=layer.mixer.clipAction(clip).reset();
    if(!a.clip&&MOVING.has(a.action))next.time=(a.phase*.37)%clip.duration;
    next.play();
    if(previous)previous.crossFadeTo(next,.19,false);
    layer.current=next;
  }
  const moving=!a.clip&&a.moving;
  layer.current.timeScale=a.clip?1:moving?T.MathUtils.clamp(a.velocity/(a.speed||1),.55,1.9)*a.tempo:a.tempo;
  layer.mixer.update(dt)
}
export function pose(a,dt,env){
  const r=a.runtime;
  r.root.position.set(a.x,a.y,a.z);
  r.root.rotation.y=a.yaw;
  const manual=a.clip&&a.nativeClip!==false&&a.clips.includes(a.clip);
  const src=manual&&r.original?r.original:r;
  if(r.original){r.original.model.visible=src===r.original;r.model.visible=src===r}
  const name=manual?a.clip:r.generated.get(a.clip||a.action)??r.generated.get('idle');
  const clip=src.clips.get(name)??(!r.generated.size&&a.autonomy!=='off'?src.clips.values().next().value:null);
  play(src,clip,a.paused?0:dt,a);
  r.active=src.current;
  cargo(a,env)
}
export function restart(a){
  const r=a.runtime;
  for(const layer of [r,r.original])if(layer){layer.mixer.stopAllAction();layer.current=null}
  r.dropped=false;r.active=null
}
