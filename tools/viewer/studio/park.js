import {t,localizeTree} from './i18n.js';
import * as T from 'three';
import {writeGLB} from './codec.js';
import {isMarine,isMechanical,profiles} from './profiles.js';
import {parkInstance} from './pipeline.js';

// Session-local copies. Do not retain Android picker URLs, decoded images,
// mixers or complete animation libraries for imported secondary characters.
export const slots=new Map();
export function destination(profile){
  return profile==='dragon'||profile==='horse'||isMechanical(profile)?profile:null
}
export function stash(p,slot){
  const keep=[...slots].filter(([key])=>key!==slot).map(([,entry])=>entry);
  const buffer=writeGLB(p.m,p.rig,[],false,p.profile);
  const pixels=(p.m.doc.images?.length??0);
  const triangles=p.m.index.length/3;
  if(keep.reduce((n,x)=>n+x.buffer.byteLength,buffer.byteLength)>64*1024*1024||
      keep.reduce((n,x)=>n+x.triangles,triangles)>400000||
      keep.reduce((n,x)=>n+x.images,pixels)>8)
    throw new Error('Parc trop chargé. Retire un modèle ou réduis son maillage ou ses textures.');
  slots.set(slot,{buffer,triangles,images:pixels,profile:p.profile,name:p.name,speed:{...p.speed}})
}
export function parkMenu(p,activate){
  const root=document.getElementById('parkList'),add=document.getElementById('parkAdd');
  const hint=document.getElementById('parkHint'),status=document.getElementById('parkStatus');
  const key=destination(p.profile);
  hint.textContent=t(key?'Place ton modèle à la place du '+(key==='horse'?'cheval':key==='dragon'?'dragon':'véhicule')+' d’essai. Ouvre ensuite un bipède pour le piloter.':
    'Place ce modèle dans le décor puis ouvre un autre personnage. Les visiteurs marins nagent dans le lac.');
  function draw(){
    const slot=key??['guest1','guest2','guest3'].find(k=>!slots.has(k));
    root.replaceChildren();
    add.textContent=slot?t(slots.has(slot)?'Remplacer dans le parc':'Ajouter au parc')+' · '+t(profiles[p.profile].title):t('Trois visiteurs déjà placés');
    add.disabled=!slot;
    add.onclick=()=>{
      try{stash(p,slot);status.textContent=p.name+' · '+t('Ajouté. Ouvre un autre GLB ou démarre la manette.');draw()}
      catch(e){status.textContent=t(e.message)}
    };
    document.getElementById('parkCount').textContent=slots.size||'';
    for(const [id,entry] of slots){
      const row=document.createElement('div'),label=document.createElement('div');
      const open=document.createElement('button'),remove=document.createElement('button');
      row.className='row';label.className='grow';
      label.textContent=entry.name;
      const sub=document.createElement('small');sub.textContent=t(profiles[entry.profile].title)+' · '+t(id.startsWith('guest')?'Visiteur':'Pilotable');
      label.append(sub);
      open.className='soft';open.textContent=t('Ouvrir');open.onclick=()=>activate(entry);
      remove.textContent='✕';remove.setAttribute('aria-label',t('Retirer')+' '+entry.name);
      remove.onclick=()=>{slots.delete(id);status.textContent=t('Copie retirée du parc.');draw()};
      row.append(label,open,remove);root.append(row)
    }
  }
  status.textContent='';draw()
}

// Populate the scene incrementally so an Android frame can be displayed
// before the secondary characters finish skinning.
export function guests(scene,terrain,notify){
  let closed=false;
  const actors=[];
  const release=actor=>{
    actor.mixer.stopAllAction();actor.mixer.uncacheRoot(actor.model);
    actor.root.removeFromParent();
    actor.root.traverse(o=>{
      o.skeleton?.dispose();o.geometry?.dispose();
      if(o.material)for(const m of [o.material].flat()){
        for(const t of Object.values(m))if(t?.isTexture){t.image?.close?.();t.dispose()}
        m.dispose()
      }
    })
  };
  async function populate(){
    let land=0,sea=0;
    for(const [slot,entry] of slots){
      if(!slot.startsWith('guest'))continue;
      await new Promise(resolve=>setTimeout(resolve,25));
      if(closed)return;
      try{
        const {model,clips}=await parkInstance(entry.profile,entry,true);
        const box=new T.Box3().setFromObject(model),size=box.getSize(new T.Vector3()),center=box.getCenter(new T.Vector3());
        const marine=isMarine(entry.profile);
        const scale=Math.min(1.75/size.y,2.4/Math.max(size.x,size.z)),root=new T.Group();
        root.add(model);
        model.scale.setScalar(scale);model.position.set(-center.x*scale,-box.min.y*scale,-center.z*scale);
        const mixer=new T.AnimationMixer(model),actor={root,model,mixer,marine};
        if(closed){release(actor);break}
        if(marine){
          const {x,z}=terrain.spawns.water;
          actor.i=sea++;actor.x=x;actor.z=z-5-3*actor.i
        }else{
          root.position.set(-4-3*land++,0,-11.2);
          root.position.y=terrain.ground(root.position.x,root.position.z);
        }
        model.traverse(o=>{if(o.isSkinnedMesh)o.frustumCulled=false});
        mixer.clipAction(clips[0]).play();scene.add(root);actors.push(actor);
      }catch{if(!closed)notify(t('Visiteur indisponible')+' · '+entry.name)}
    }
  }
  populate();
  return {update(dt,time,p){
    for(const a of actors){
      if(a.marine){
        const t=time*.43+Math.PI*a.i*.59;
        a.root.position.set(a.x+3*Math.sin(t),-3.85+.22*Math.sin(t*2),a.z+2*Math.cos(t));
        a.root.rotation.y=Math.atan2(3*Math.cos(t),-2*Math.sin(t))
      }
      a.root.visible=a.root.position.distanceToSquared(p)<42*42;
      if(a.root.visible)a.mixer.update(dt)
    }
  },dispose(){closed=true;actors.forEach(release);actors.length=0}}
}
