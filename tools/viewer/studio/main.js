import * as T from 'three';
import {OrbitControls} from 'three/addons/controls/OrbitControls.js';
import {clone} from 'three/addons/utils/SkeletonUtils.js';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {robot} from './robot.js';
import {inspect,writeGLB} from './codec.js';
import {autoRig} from './rig.js';
import {makeClip,floorSamples} from './motions.js';
import {openConsole} from './console.js';

const $=id=>document.getElementById(id);
const groups={
  'À pied':{idle:'Repos',walk:'Marche',run:'Course',jump:'Saut',crouch:'Accroupi',crouch_walk:'Pas accroupi'},
  'Action':{attack_melee:'Attaque',attack_energy:'Énergie',defend:'Parade',dodge:'Esquive',roll:'Roulade',hit:'Impact'},
  'Exploration':{drive:'Conduite',fly:'Vol',hover:'Vol stationnaire',swim:'Nage',climb:'Escalade',land:'Réception'},
  'Gestes':{wave:'Salut',dance:'Danse',rap:'Rap',defeat:'Défaite'}
};
const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
const cyclic=new Set(['idle','walk','run','drive','fly','hover','swim','rap','climb','crouch_walk','dance','defend']);
const native=window.StudioAndroid;
const initial={shoulder:0,hip:0,knee:0,width:1};
const sliders={shoulder:['Hauteur des épaules',-7,7],hip:['Hauteur du bassin',-6,6],knee:['Hauteur des genoux',-6,6],width:['Largeur des épaules',80,120]};
const nextPaint=()=>new Promise(resolve=>setTimeout(resolve,32));
const press=(b,v)=>b.setAttribute('aria-pressed',String(v));
const scene=new T.Scene(),camera=new T.PerspectiveCamera(36,1,.005,200),pivot=new T.Group();
let renderer,orbit,grid,shadow,project,helper,action,mixer,play=false,frame=0,last=0;
let active='run',group=Object.keys(groups)[0],loop=true,side=false;
let controller=null,pending=0,mode='',url='',frozen=false;
let selection=new Set(ids),draft,keep=true;
const num=n=>n.toLocaleString('fr-FR',{maximumFractionDigits:2});
function notice(text='',ok=false){
  $('notice').textContent=text;$('notice').hidden=!text;$('notice').className=ok?'good':'';
  if(text)window.scrollTo(0,0)
}
function busy(msg=''){
  $('step').textContent=msg;$('busy').hidden=!msg
}
function error(e){
  console.warn(e);
  const known=e&&typeof e.message==='string'&&e.message.length<=185;
  notice(known?e.message:'Impossible de préparer ce fichier. Essaie un bipède debout au format GLB.')
}
function forgetURL(){
  if(url)URL.revokeObjectURL(url);
  url='';$('download').hidden=true;$('download').removeAttribute('href')
}
function release(obj){
  obj?.traverse(o=>{
    if(!o.isMesh)return;
    o.skeleton?.dispose();o.geometry.dispose();
    for(const mat of [o.material].flat()){for(const t of Object.values(mat))if(t?.isTexture){t.image?.close?.();t.dispose()}mat.dispose()}
  })
}
function draw(){
  if(!controller&&renderer&&!frozen&&!document.hidden)renderer.render(scene,camera)
}
function resize(){
  if(!renderer||controller)return;
  const w=$('stage').clientWidth,h=$('stage').clientHeight;
  if(!w||!h)return;
  renderer.setSize(w,h,false);
  camera.aspect=w/h;camera.updateProjectionMatrix();draw()
}
function rotate(profile){
  if(!orbit)return;
  side=profile;$('angle').textContent=side?'Face':'Profil';
  // Center the model above the console button.
  const range=Math.max(4.05,3.8/camera.aspect);
  camera.position.set(profile?range:range*.38,1.34,profile?0:range*.925);
  orbit.target.set(0,.76,0);orbit.update();draw()
}
function initScene(){
  renderer=new T.WebGLRenderer({canvas:$('canvas'),antialias:true,alpha:true,powerPreference:'low-power'});
  renderer.setPixelRatio(Math.min(1.75,devicePixelRatio||1));
  scene.add(pivot,new T.HemisphereLight(0xfffcf5,0xa1bad4,1.95));
  const key=new T.DirectionalLight(0xfff7f0,2.1),rim=new T.DirectionalLight(0xd0eeff,1.9);
  key.position.set(3,5,4);rim.position.set(-4,2,-3);scene.add(key,rim);
  grid=new T.GridHelper(16,54,0x93d8cf,0x93d8cf);
  grid.material.transparent=true;grid.material.opacity=.16;grid.position.y=-.008;scene.add(grid);
  const ring=new T.Mesh(new T.RingGeometry(.56,.565,72),new T.MeshBasicMaterial({color:0x9ff4dc,side:T.DoubleSide,transparent:true,opacity:.65}));
  ring.rotation.x=-Math.PI*.5;scene.add(ring);
  shadow=new T.Mesh(new T.CircleGeometry(.51,48),new T.MeshBasicMaterial({color:0x0b1c25,transparent:true,opacity:.35,depthWrite:false}));
  shadow.rotation.x=-Math.PI*.5;shadow.scale.y=.61;scene.add(shadow);
  orbit=new OrbitControls(camera,renderer.domElement);orbit.minDistance=.9;orbit.maxDistance=10;orbit.enablePan=true;
  orbit.maxPolarAngle=Math.PI*.81;orbit.minPolarAngle=.22;
  orbit.addEventListener('change',draw);
  new ResizeObserver(resize).observe($('stage'));
  $('canvas').addEventListener('webglcontextlost',e=>{e.preventDefault();pause();notice('Aperçu suspendu. Ferme les autres vues 3D si nécessaire.')});
  $('canvas').addEventListener('webglcontextrestored',()=>{notice();resize()});
  resize();rotate(false)
}
function count(){
  const n=selection.size;
  $('choose').textContent=n?'Valider les animations · '+n:'Choisir les animations';
  $('choose').disabled=!project
}
function clock(){
  if(!action)return;
  const duration=action.getClip().duration;
  $('time').value=Math.round(1000*action.time/duration);
  $('seconds').textContent=(action.time/project.speed[active]).toFixed(2).replace('.',',')+' s';
  $('play').textContent=play?'Pause':action.time>=duration-.000001?'Rejouer':'Lire'
}
function tick(t){
  frame=0;if(!play||controller||frozen||document.hidden)return;
  if(t-last>=32){
    mixer.update(last?Math.min((t-last)/1000,.1):0);last=t;
    draw();clock()
  }
  schedule()
}
function schedule(){
  if(play&&!frame&&!document.hidden&&!controller&&!frozen)frame=requestAnimationFrame(tick)
}
function pause(){
  play=false;last=0;cancelAnimationFrame(frame);frame=0;clock()
}
function resume(){
  if(!action)return;
  if(action.time>=action.getClip().duration-.000001)action.reset().play();
  action.paused=false;play=true;last=0;clock();schedule()
}
function setLoop(){
  action.setLoop(loop?T.LoopRepeat:T.LoopOnce,loop?Infinity:1);action.clampWhenFinished=true;press($('loop'),loop)
}
function select(id){
  if(!project)return;
  pause();active=id;mixer.stopAllAction();
  action=mixer.clipAction(project.clips.get(id));action.reset();
  loop=cyclic.has(id);setLoop();
  const speed=project.speed[id];action.timeScale=speed;
  $('badge').textContent=titles[id];
  $('speed').value=Math.round(100*speed);$('rate').textContent='× '+num(speed);
  camera.fov=id==='jump'&&project.lift?42:36;camera.updateProjectionMatrix();
  action.play();mixer.update(0);resume();
  for(const b of $('gestures').children)press(b,b.dataset.id===id);
  draw()
}
function category(name){
  group=name;
  for(const b of $('categories').children)press(b,b.textContent===name);
  $('gestures').replaceChildren();
  for(const [id,title] of Object.entries(groups[name])){
    const b=document.createElement('button');b.textContent=title;b.dataset.id=id;b.onclick=()=>select(id);
    press(b,id===active);$('gestures').append(b)
  }
}
function frameModel(p){
  pause();mixer?.stopAllAction();
  if(helper){scene.remove(helper);helper.dispose()}
  pivot.clear();release(project?.model);
  project=p;
  const model=p.model;
  pivot.position.set(0,0,0);pivot.scale.setScalar(1);
  model.updateMatrixWorld(true);
  const box=new T.Box3().setFromObject(model),center=box.getCenter(new T.Vector3());
  const scale=1.8/Math.max(.00001,box.max.y-box.min.y);
  pivot.add(model);pivot.scale.setScalar(scale);pivot.position.set(-center.x*scale,-box.min.y*scale,-center.z*scale);
  model.traverse(o=>{if(o.isSkinnedMesh)o.frustumCulled=false});
  mixer=new T.AnimationMixer(model);mixer.addEventListener('finished',()=>{play=false;last=0});
  helper=new T.SkeletonHelper(model);
  helper.material.depthTest=false;helper.material.transparent=true;helper.renderOrder=10;
  helper.setColors(new T.Color(0xffc258),new T.Color(0x75ffd0));helper.visible=p.show;scene.add(helper);press($('bones'),p.show);
  $('fileName').textContent=p.name+' · '+p.bones.length+' articulations';
  $('meta').textContent=num(p.m.index.length/3)+' triangles · '+(p.demo?'Robot d’essai':p.rig?'Squelette estimé':'Squelette importé');
  $('consoleStart').disabled=false;count();
  category(group);select(active);rotate(side)
}
function make(p,id,speed=1,lift=p.lift){
  return makeClip(id,p.bones,{speed,lift,support:p.support})
}
async function prepare(input,name,opts=null){
  const key=++pending;
  const demo=!input,redo=!!opts;
  pause();notice();busy(redo?'Ajustement des articulations…':'Lecture du personnage…');
  try{
    await nextPaint();if(key!==pending)return;
    const fixture=demo?robot():null;
    const m=redo?project.m:inspect(fixture?.buffer??await input());
    if(key!==pending)return;
    busy('Préparation des articulations…');await nextPaint();if(key!==pending)return;
    const adjust=opts?.adjust||{...initial};
    const rig=redo&&project.demo?project.rig:fixture?.rig??(m.bones.length?null:autoRig(m.pos,m.index,adjust));
    const bones=rig?.bones??m.bones;
    const data=rig??m.skinData;
    const support=floorSamples(m.pos,data?.joints,data?.weights,bones);
    const p={m,rig,bones,support,adjust,name,demo:redo?project.demo:demo,lift:opts?.lift??true,
      show:redo&&project.show,speed:redo?project.speed:Object.fromEntries(ids.map(k=>[k,1]))};
    busy('Préparation des 22 aperçus…');await nextPaint();if(key!==pending)return;
    // Always use the checked local document, never resolve URIs supplied by a file.
    const all=ids.map(id=>make(p,id));
    const buffer=writeGLB(m,rig,all,false);
    const instance=await new GLTFLoader().parseAsync(buffer,'');
    if(key!==pending){release(instance.scene);return}
    p.clips=new Map(instance.animations.map(c=>[c.name,c]));
    if(ids.some(id=>!p.clips.get(id)?.tracks?.length)){release(instance.scene);throw new Error('Un aperçu est incomplet.')}
    p.model=instance.scene;
    if(!redo){active='run';group=Object.keys(groups)[0];side=false;keep=true;selection=new Set(ids)}
    forgetURL();frameModel(p);
    if(!redo&&!demo)notice(rig?'Squelette estimé. Vérifie les articulations avec « Ajuster ».':'Squelette existant conservé. Vérifie la pose avant de valider.',true);
    if(redo)notice('Ajustements appliqués à la copie.',true)
  }catch(e){if(key===pending)error(e)}
  finally{if(key===pending)busy()}
}
function stopConsole(){
  if(!controller)return;
  const old=controller;controller=null;old.destroy();
  $('console').hidden=true;$('work').hidden=false;document.body.classList.remove('locked');
  resize();select(active)
}
async function launch(){
  if(!project||controller)return;
  pause();notice();busy('Ouverture du terrain…');await nextPaint();
  try{
    // Build the control rig from the original bind pose, not from a frozen frame.
    mixer.stopAllAction();project.model.updateMatrixWorld(true);
    const model=clone(project.model);
    const clips=[...project.clips.values()].map(clip=>{
      const c=clip.clone(),rate=project.speed[c.name];
      if(c.name==='jump'&&!project.lift){
        const src=make(project,'jump',1,true);
        const dst=c.tracks.find(t=>t.name.endsWith('.position'));
        const pos=src.tracks.find(t=>t.path==='translation');
        if(dst&&pos)dst.values=pos.values.slice()
      }
      if(rate!==1){for(const tr of c.tracks)tr.scale(1/rate);c.resetDuration()}
      return c
    });
    $('console').hidden=false;document.body.classList.add('locked');
    controller=openConsole({host:$('console'),model,clips,onExit:stopConsole});
    $('work').hidden=true
  }catch(e){
    $('console').hidden=true;document.body.classList.remove('locked');select(active);error(e)
  }finally{busy()}
}
function closeSheet(){
  mode='';$('sheet').hidden=true;document.body.classList.remove('locked');count()
}
function selectionText(){
  const names=project.m.animations,other=names.filter(name=>!draft.has(name));
  const same=names.length-other.length;
  const extras=$('keep').checked?other.length:0;
  $('accept').disabled=!draft.size;
  $('accept').textContent=draft.size?'Générer le GLB · '+(draft.size+extras)+' mouvement'+(draft.size+extras>1?'s':''):'Sélectionne un mouvement';
  $('keepRow').hidden=!names.length;
  $('existing').textContent=names.length?(same?same+' action(s) du même nom seront remplacées dans la copie. ':'')+
    (other.length?other.length+' autre(s) animation(s) '+(extras?'conservée(s).':'exclue(s).'):''):'';
  for(const el of $('selection').querySelectorAll('input'))el.checked=draft.has(el.value)
}
function openSheet(type){
  if(!project)return;
  pause();mode=type;
  const list=type==='list';
  $('list').hidden=!list;$('adjustments').hidden=list;
  $('sheetTitle').textContent=list?'Mes animations':'Ajuster le personnage';
  $('sheet').hidden=false;document.body.classList.add('locked');$('sheet').firstElementChild.scrollTop=0;
  if(list){
    draft=new Set(selection);$('keep').checked=keep;selectionText()
  }else{
    const manual=!!project.rig&&!project.demo;
    $('rigHelp').textContent=manual?'Décale les articulations selon la hauteur du modèle. La largeur règle l’écartement entre les deux épaules.':'Les articulations de ce modèle sont déjà définies. Importe un GLB statique pour ajuster ses repères.';
    $('sliders').hidden=!manual;
    for(const k of Object.keys(sliders)){$(k).value=Math.round(project.adjust[k]*100);$(k).oninput()}
    $('lift').checked=project.lift;$('accept').disabled=false;$('accept').textContent='Appliquer et revoir en 3D'
  }
}
function exportBuffer(p){
  const clips=[...selection].map(id=>make(p,id,p.speed[id]));
  const buffer=writeGLB(p.m,p.rig,clips,keep);
  const check=inspect(buffer);
  if(!check.bones.length||clips.some(({name})=>!check.animations.includes(name))||check.index.length!==p.m.index.length)
    throw new Error('Fichier incomplet. Export annulé.');
  return buffer
}
async function generate(){
  if(!draft.size)return;
  selection=new Set(draft);keep=$('keep').checked;
  closeSheet();notice();busy('Génération des mouvements…');await nextPaint();
  try{
    const bytes=exportBuffer(project);
    const file=project.name.replace(/[^a-zA-Z0-9._ -]/g,'-').slice(0,64)+'-anime.glb';
    forgetURL();
    if(native){
      busy('Préparation de la copie…');await nextPaint();
      if(!native.begin(file,bytes.byteLength))throw new Error('Impossible de préparer la copie.');
      const src=new Uint8Array(bytes),size=131072;
      for(let i=0;i<src.length;i+=size){
        const end=Math.min(i+size,src.length);
        let chunk='';
        for(let k=i;k<end;k+=8192)chunk+=String.fromCharCode(...src.subarray(k,Math.min(end,k+8192)));
        if(!native.chunk(btoa(chunk)))throw new Error('Copie interrompue. Vérifie l’espace disponible.');
        if(i%(size*16)===0){busy('Copie · '+Math.round(end*100/src.length)+' %');await nextPaint()}
      }
      busy('Choisis un dossier…');native.finish()
    }else{
      const a=$('download');url=URL.createObjectURL(new Blob([bytes],{type:'model/gltf-binary'}));
      a.href=url;a.download=file;a.hidden=false;a.click();busy();
      notice('Copie prête · '+file+' · '+num(bytes.byteLength/1e6)+' Mo',true)
    }
  }catch(e){native?.cancel();busy();error(e)}
}
function startUI(){
  for(const [name,items] of Object.entries(groups)){
    const b=document.createElement('button');b.textContent=name;b.onclick=()=>category(name);$('categories').append(b);
    const h=document.createElement('h3');h.textContent=name;$('selection').append(h);
    for(const [id,title] of Object.entries(items)){
      const label=document.createElement('label'),cb=document.createElement('input');
      cb.type='checkbox';cb.value=id;
      cb.onchange=()=>{if(cb.checked)draft.add(id);else draft.delete(id);selectionText()};
      label.append(cb,document.createTextNode(title));$('selection').append(label)
    }
  }
  for(const [key,[title,min,max]] of Object.entries(sliders)){
    const label=document.createElement('label'),o=document.createElement('output'),input=document.createElement('input');
    label.htmlFor=key;label.append(document.createTextNode(title),o);
    input.id=key;input.type='range';input.min=min;input.max=max;
    input.oninput=()=>{o.textContent=(Number(input.value)>0&&key!=='width'?'+':'')+input.value+' %'};
    $('sliders').append(label,input)
  }
  $('open').onclick=()=>native?native.open():$('file').click();
  $('file').onchange=e=>{
    const f=e.target.files[0];e.target.value='';if(!f)return;
    if(f.size>64*1024*1024){notice('Fichier supérieur à 64 Mio.');return}
    prepare(()=>f.arrayBuffer(),f.name.replace(/\.glb$/i,''))
  };
  $('play').onclick=()=>play?pause():resume();
  $('loop').onclick=()=>{if(!action)return;loop=!loop;setLoop();if(loop&&!play)resume()};
  $('bones').onclick=()=>{if(helper){project.show=helper.visible=!helper.visible;press($('bones'),helper.visible);draw()}};
  $('angle').onclick=()=>rotate(!side);
  $('time').oninput=e=>{
    if(!action)return;
    const v=Number(e.target.value)/1000;pause();action.reset().play();
    action.time=Math.min(v,1-1e-8)*action.getClip().duration;mixer.update(0);clock();draw()
  };
  $('speed').oninput=e=>{
    if(!action)return;
    project.speed[active]=Number(e.target.value)/100;action.timeScale=project.speed[active];
    $('rate').textContent='× '+num(project.speed[active]);clock();forgetURL()
  };
  $('consoleStart').onclick=launch;
  $('choose').onclick=()=>openSheet('list');$('adjust').onclick=()=>openSheet('adjust');
  $('close').onclick=closeSheet;
  $('current').onclick=()=>{draft=new Set([active]);$('keep').checked=false;selectionText()};
  $('none').onclick=()=>{draft.clear();selectionText()};$('all').onclick=()=>{draft=new Set(ids);selectionText()};
  $('keep').onchange=selectionText;
  $('defaultRig').onclick=()=>{for(const k of Object.keys(sliders)){$(k).value=initial[k]*100;$(k).oninput()}$('lift').checked=true};
  $('accept').onclick=()=>{
    if(mode==='list')return generate();
    const adjust=Object.fromEntries(Object.keys(initial).map(k=>[k,Number($(k).value)/100]));
    closeSheet();prepare(()=>null,project.name,{adjust,lift:$('lift').checked})
  };
  $('demo').onclick=()=>prepare(null,'Robot');
  $('back').hidden=!native;
  $('back').onclick=()=>native?.back();
  document.addEventListener('visibilitychange',()=>document.hidden?window.studioPause():window.studioResume());
  document.addEventListener('keydown',e=>{if(e.key==='Escape')window.studioBack()})
}
window.studioPause=()=>{frozen=true;pause();controller?.pause()};
window.studioResume=()=>{frozen=false;controller?.resume();draw()};
window.studioSaved=(ok,text)=>{busy();notice(text,ok)};
window.studioMessage=message=>{busy();notice(message)};
window.studioBack=()=>{
  if(controller){stopConsole();return true}
  if(mode){closeSheet();return true}
  return !$('busy').hidden
};
window.studioLoad=(uri,filename)=>{
  if(!/^https:\/\/modeliseur\.local\/model\/[a-f0-9-]+\.glb$/.test(uri))return;
  prepare(async()=>{
    const r=await fetch(uri);if(!r.ok)throw new Error('Fichier inaccessible. Ouvre-le de nouveau.');
    return r.arrayBuffer()
  },String(filename).replace(/\.glb$/i,''))
};
try{
  startUI();initScene();prepare(null,'Robot')
}catch(e){busy();notice('Le lecteur 3D demande WebGL 2. Vérifie la disponibilité de WebView ou ouvre la démo dans Chrome.');console.error(e)}
