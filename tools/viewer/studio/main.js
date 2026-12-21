import * as T from 'three';
import {faceOptions,portraitFrame,framePortrait,openFaceEditor} from './face-editor.js';
import {hasFaceTargets,faceCopy} from './face-copy.js';
import {choices,styled,studioCatalogue,initStyles} from './styles.js';
import {openStyle,labelFor} from './style-picker.js';
import {wild,specialBody} from './fauna.js';
import {verifyExport} from './living/export.js';
import {plain} from './catalog.js';
import {startLiving} from './living/controller.js';
let living;
import {OrbitControls} from 'three/addons/controls/OrbitControls.js';
import {clone} from 'three/addons/utils/SkeletonUtils.js';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {mapPanel} from './joint-picker.js';
import {sampleBody,measureSupport,attach,parkInstance} from './pipeline.js';
import {parkMenu,slots} from './park.js';
import {inspect,writeGLB,staticCopy} from './codec.js';
import {compressGlb,expandGlb,MOTION_GLB_LIMIT} from '../lossless-glb.js';
import {catalogue,profiles,importedProfile,suggestProfile,isAnimal,hasWings,fitsProfile,treeClips,isBiped,isMarine,isMechanical,groundDemo} from './profiles.js';
import {buildPicker,orientationHint} from './picker.js';
import {editSeries,readSeries} from './combat.js';
import {openConsole} from './console.js';

const $=id=>document.getElementById(id);
let {groups,ids,titles,cyclic,packs,matches}=catalogue('human');
import {orient} from './orient.js';
const native=window.StudioAndroid;
const initial={shoulder:0,hip:0,knee:0,width:1};
const sliders={shoulder:['Hauteur des épaules',-7,7],hip:['Hauteur du bassin',-6,6],knee:['Hauteur des genoux',-6,6],width:['Largeur des épaules',80,120]};
const nextPaint=()=>new Promise(resolve=>setTimeout(resolve,32));
const press=(b,v)=>b.setAttribute('aria-pressed',String(v));
const scene=new T.Scene(),camera=new T.PerspectiveCamera(36,1,.005,200),pivot=new T.Group();
let editCamera=null,closeEditor=null,closePortrait=false,ring;
let renderer,orbit,grid,shadow,project,helper,action,mixer,play=false,frame=0,last=0;
let active='run',loop=true,side=false;
let controller=null,pending=0,mode='',url='',frozen=false;
let selection=new Set(ids),queue=null,recovery=null;
const buttons=new Map(),sections=[];
const namesFor=s=>ids.filter(id=>s.has(id));
const stylesFor=(p,id)=>[...new Set([p.styles[id]??0,...p.pins[id]??[]])];
const totalClips=()=>namesFor(selection).reduce((sum,id)=>sum+(project?stylesFor(project,id).length:1),0)+($('keep').checked?project.m.animations.filter(n=>!selection.has(n)).length:0);
const num=n=>n.toLocaleString('fr-FR',{maximumFractionDigits:2});
function notice(text='',ok=false){
  $('notice').textContent=text;$('notice').hidden=!text;$('notice').className=ok?'good':'';
  if(text){
    if(!ok&&native?.browse){
      const b=document.createElement('button');b.textContent='Autre sélecteur';
      b.onclick=()=>native.browse();$('notice').append(b)
    }
    const hide=document.createElement('button');hide.textContent='✕';hide.setAttribute('aria-label','Fermer le message');
    hide.onclick=()=>notice();$('notice').append(hide);window.scrollTo(0,0)
  }
}
function busy(msg='',module='Sync Motion'){
  $('busyBrand').textContent=module;
  $('step').textContent=msg;$('busy').hidden=!msg
}
function error(e){
  console.warn(e);
  const known=e&&typeof e.message==='string'&&e.message.length<=185;
  notice(known?e.message:'Impossible de préparer ce fichier. Vérifie le type de corps et la position du modèle.')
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
  if(!controller&&renderer&&!frozen&&!document.hidden)renderer.render(scene,editCamera??camera)
}
function resize(){
  if(!renderer||controller)return;
  const w=$('stage').clientWidth,h=$('stage').clientHeight;
  if(!w||!h)return;
  renderer.setSize(w,h,false);
  camera.aspect=w/h;camera.updateProjectionMatrix();
  if(project?.portrait&&!recovery&&!editCamera)rotate(side);
  else draw()
}
function rotate(profile){
  if(!orbit)return;
  side=profile;$('angle').textContent=side?'Trois quarts':'Côté';
  if(project?.portrait&&!recovery){
    $('angle').textContent=side?'De face':'Trois quarts';
    $('portraitZoom').textContent=closePortrait?'Buste':'Gros plan';
    framePortrait(project,camera,orbit,side,closePortrait);draw();return
  }
  orbit.minDistance=.9;orbit.maxDistance=10;
  // Center the model above the console button.
  const animal=project&&!isBiped(project.profile),wide=hasWings(project?.profile)||isMechanical(project?.profile);
  const height=animal?project.height:1.8;
  const paws=isAnimal(project?.profile)&&!wide;
  const range=animal?Math.max(wide?4.3:paws?4.25:3.85,(wide?5.5:4.7)/camera.aspect):Math.max(4.05,3.8/camera.aspect);
  const yaw=profile?Math.PI/2:wide?.47:animal?.9:.39;
  const focal=height*(wide?.52:project?.profile==='ape'?.36:paws?.36:.43);
  camera.position.set(range*Math.sin(yaw),focal+(animal?1.18:.57),range*Math.cos(yaw));
  orbit.target.set(0,focal,0);orbit.update();draw()
}
function initScene(){
  renderer=new T.WebGLRenderer({canvas:$('canvas'),antialias:true,alpha:true,powerPreference:'low-power'});
  renderer.setPixelRatio(Math.min(1.75,devicePixelRatio||1));
  scene.add(pivot,new T.HemisphereLight(0xfffcf5,0xa1bad4,1.95));
  const key=new T.DirectionalLight(0xfff7f0,2.1),rim=new T.DirectionalLight(0xd0eeff,1.9);
  key.position.set(3,5,4);rim.position.set(-4,2,-3);scene.add(key,rim);
  grid=new T.GridHelper(16,54,0x93d8cf,0x93d8cf);
  grid.material.transparent=true;grid.material.opacity=.16;grid.position.y=-.008;scene.add(grid);
  ring=new T.Mesh(new T.RingGeometry(.56,.565,72),new T.MeshBasicMaterial({color:0x9ff4dc,side:T.DoubleSide,transparent:true,opacity:.65}));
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
  $('total').textContent=ids.length+' animations';
  $('choose').textContent=n?'Exporter GLB · '+totalClips():'Coche un mouvement';
  $('choose').disabled=!project||!n;
  $('sequence').disabled=!project||!n;
  $('keepRow').hidden=!project?.m.animations.length;
  for(const [id,{box,cell,preview}] of buttons){
    cell.classList.toggle('on',selection.has(id));
    box.checked=selection.has(id);
    cell.classList.toggle('chosen',id===active);
    preview.setAttribute('aria-label','Voir '+titles[id]);
  }
  for(const section of sections){
    const checked=section.ids.filter(id=>selection.has(id)).length;
    section.toggle.textContent=checked===section.ids.length?'Retirer le groupe':'Tout cocher';
    section.label.textContent=section.name+' · '+checked+'/'+section.ids.length;
  }
}
function filter(){
  const q=$('search').value;
  const group=$('faceGroup').value;
  let found=0;
  for(const sec of sections){
    let n=0;
    for(const id of sec.ids){
      const item=buttons.get(id);item.cell.hidden=!!group&&group!==sec.name||!matches(id,sec.name,q);
      if(!item.cell.hidden)n++;
    }
    sec.root.hidden=!n;sec.toggle.hidden=!!q;found+=n;
  }
  $('noMatches').hidden=found>0;$('scroll').scrollTop=0
}
function search(open){
  press($('searchButton'),open);$('search').hidden=!open;
  if(open){$('faceGroup').value='';filter();$('search').focus()}
  else{$('search').value='';filter()}
}
function change(next){
  stopQueue();selection=new Set(next);forgetURL();count()
}
function switchTab(manual){
  $('work').classList.toggle('manual',manual);
  $('tune').hidden=$('bones').hidden=!manual;
  press($('auto'),!manual);press($('manual'),manual);
  if(!manual&&helper){helper.visible=project.show=false;press($('bones'),false);draw()}
  if(manual&&buttons.has(active)){
    $('faceGroup').value='';search(false);
    requestAnimationFrame(()=>buttons.get(active).cell.scrollIntoView({block:'nearest'}))
  }
}
function stopQueue(){
  if(queue&&!recovery)$('badge').textContent=titles[active];
  queue=null;press($('sequence'),false);$('sequence').textContent='Lire la liste'
}
function preview(id){
  stopQueue();select(id)
}
function playList(){
  if(queue){stopQueue();pause();return}
  if(!selection.size)return;
  queue=namesFor(selection);press($('sequence'),true);$('sequence').textContent='Arrêter';
  select(queue.shift())
}
function previewStyle(id,n,p=project){
 const clip=styled(p,id,n);
 const tracks=clip.tracks.map(t=>{
   const name=p.bindings.get(t.bone+'/'+t.path)??p.joints[t.bone].uuid+(t.path==='rotation'?'.quaternion':'.position');
   const Track=t.path==='rotation'?T.QuaternionKeyframeTrack:T.VectorKeyframeTrack;
   return new Track(name,t.times,t.values)
 });
 pause();mixer.stopAllAction();mixer.uncacheClip(p.clips.get(id));
 p.clips.set(id,new T.AnimationClip(id,-1,tracks));preview(id);
 $('badge').textContent=titles[id]+' · '+choices(p.profile,id)[n]
}
function dismissStyle(){if(!$('styleTray').hidden)$('cancelStyle').click()}
function projectForList(project){
  sections.length=0;buttons.clear();
  const face=project.profile==='face',group=$('faceGroup');
  $('total').hidden=face;group.hidden=!face;
  group.replaceChildren();
  if(face)group.append(new Option((ids.length-1)+' gestes + poses',''),...Object.keys(groups).map(name=>new Option(name,name)));
  group.onchange=()=>search(false);
  $('selection').replaceChildren();$('presets').replaceChildren();
  for(const [name,items] of Object.entries(groups)){
    const root=document.createElement('div'),label=document.createElement('span'),toggle=document.createElement('button');
    root.className='section';root.append(label,toggle);$('selection').append(root);
    const keys=Object.keys(items);
    sections.push({root,label,toggle,name,ids:keys});
    toggle.onclick=()=>{
      const next=new Set(selection),remove=keys.every(id=>next.has(id));
      for(const id of keys)if(remove)next.delete(id);else next.add(id);
      change(next);
    };
    for(const [id,title] of Object.entries(items)){
      const cell=document.createElement('div'),item=document.createElement('label');
      const box=document.createElement('input'),playButton=document.createElement('button');
      cell.className='pick';box.type='checkbox';box.value=id;
      box.onchange=()=>{
        if(box.checked)selection.add(id);else selection.delete(id);
        change(selection);
        if(box.checked)preview(id)
      };
      playButton.dataset.id=id;playButton.innerHTML='<i aria-hidden="true"><svg viewBox="0 0 16 16" width="15" height="15"><path fill="currentColor" d="M4 2.6Q4 1.6 5 2l9 5.3q1 .7 0 1.4L5 14q-1 .4-1-.6Z"/></svg></i>';
      playButton.onclick=()=>preview(id);
      box.setAttribute('aria-label','Exporter '+title);
      const variant=document.createElement('button'),sub=document.createElement('small');
      variant.className='variant';variant.dataset.action=id;variant.setAttribute('aria-label',labelFor(title));
      variant.append(document.createTextNode(title),sub);
      const update=()=>sub.textContent=choices(project.profile,id)[project.styles[id]??0]+' ▾';
      update();
      variant.onclick=()=>openStyle(project,id,title,n=>previewStyle(id,n),(n,pins)=>{
        project.styles[id]=n;project.pins[id]=pins;selection.add(id);update();change(selection)
      });
      item.append(box);cell.append(item,variant,playButton);$('selection').append(cell);
      buttons.set(id,{box,cell,preview:playButton})
    }
  }
  for(const [label,set] of Object.entries(packs)){
    const b=document.createElement('button'),description=document.createElement('span'),subtitle=document.createElement('small');
    b.className='soft';const keys=set.split(' ');
    description.textContent=label;subtitle.textContent=keys.slice(0,5).map(k=>titles[k]).join(' · ')+'…';
    description.append(subtitle);b.append(description,document.createTextNode(String(keys.length)));
    b.onclick=()=>{closeSheet();$('faceGroup').value='';search(false);$('keep').checked=false;change(keys);playList()};
    $('presets').append(b)
  }
  count()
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
  loop=!queue&&cyclic.has(id);setLoop();
  const speed=project.speed[id];action.timeScale=speed;
  $('badge').textContent=titles[id]+(queue?' · '+(selection.size-queue.length)+'/'+selection.size:'');
  $('speed').value=Math.round(100*speed);$('rate').textContent='× '+num(speed);
  camera.fov=hasWings(project.profile)&&['fly','flap','takeoff','touchdown','hover','talon_dive','air_strike'].includes(id)?46:project.profile==='ape'&&treeClips.includes(id)?50:id==='jump_forward'?53:id==='jump'&&project.lift?44:36;camera.updateProjectionMatrix();
  action.play();mixer.update(0);resume();
  for(const [k,item] of buttons)item.cell.classList.toggle('chosen',k===id);
  draw()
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
  const size=box.getSize(new T.Vector3());
  const scale=!isBiped(p.profile)
    ? Math.min(1.7/Math.max(size.y,1e-12),2.64/Math.max(1e-12,size.x,size.z))
    : 1.8/Math.max(.00001,size.y);
  p.height=size.y*scale;p.size=size.multiplyScalar(scale);
  pivot.add(model);pivot.scale.setScalar(scale);pivot.position.set(-center.x*scale,-box.min.y*scale,-center.z*scale);
  model.traverse(o=>{if(o.isSkinnedMesh)o.frustumCulled=false});
  if(p.profile==='face')p.portrait=portraitFrame(p);
  mixer=new T.AnimationMixer(model);mixer.addEventListener('finished',()=>{
    play=false;last=0;
    if(queue){
      const batch=queue;
      if(batch.length)queueMicrotask(()=>{if(queue===batch)select(batch.shift())});
      else stopQueue()
    }
  });
  helper=new T.SkeletonHelper(model);
  helper.material.depthTest=false;helper.material.transparent=true;helper.renderOrder=10;
  helper.setColors(new T.Color(0xffc258),new T.Color(0x75ffd0));helper.visible=p.show;scene.add(helper);press($('bones'),p.show);
  showProfile(p.profile);
  $('fileName').textContent=p.name+' · '+p.bones.length+' articulations';
  $('meta').textContent=num(p.m.index.length/3)+' triangles · '+(p.demo?'Modèle d’essai':p.rig?'Squelette estimé':'Squelette importé');
  $('park').disabled=$('combat').disabled=$('consoleStart').disabled=false;count();
  select(active);rotate(side)
}
function closeRecovery(){
  if(!recovery)return;
  const r=recovery;recovery=null;scene.remove(r.root);release(r.root);
  $('work').classList.remove('recover');$('panel').hidden=false;$('recovery').hidden=true;resize();
  pivot.visible=true;
  if(project){
    showProfile(project.profile);
    if(helper)helper.visible=project.show;
    $('fileName').textContent=project.name+' · '+project.bones.length+' articulations';
    $('badge').textContent=titles[active]
  }
  rotate(false)
}
function placeRaw(){
  const r=recovery;if(!r)return;
  r.root.rotation.set(r.x*Math.PI/2,r.y*Math.PI/2,r.z*Math.PI/2,'YZX');
  r.root.position.set(0,0,0);r.root.scale.setScalar(1);
  const b=new T.Box3().setFromObject(r.root),size=b.getSize(new T.Vector3());
  const s=Math.min(1.86/Math.max(size.y,1e-12),2.02*camera.aspect/Math.max(size.x,1e-12),
    3.65/Math.max(size.z,1e-12));
  r.root.scale.setScalar(s);
  const c=b.getCenter(new T.Vector3());r.root.position.set(-c.x*s,-b.min.y*s,-c.z*s);
  camera.fov=36;camera.updateProjectionMatrix();
  const focus=size.y*s*.51;
  camera.position.set(0,focus+.18,4.2+size.z*s*.34);
  orbit.target.set(0,focus,0);orbit.update();draw()
}
function showProfile(profile){
  const title=profiles[profile].title;
  $('profileName').textContent=title;
  $('profile').setAttribute('aria-label','Sync Morphologie · '+title);
  const portrait=profile==='face'&&!recovery;
  $('work').classList.toggle('portrait',portrait);
  $('faceSettings').hidden=$('portraitZoom').hidden=!portrait;
  $('consoleStart').hidden=portrait;
  grid.visible=ring.visible=shadow.visible=!portrait;
  $('combat').hidden=!isBiped(profile)||!!recovery;$('park').hidden=!!recovery;
  if(recovery){
    mapPanel(recovery.source,profile,m=>prepare(()=>null,recovery.name,null,{r:{...recovery,m},mapped:true},profile));
    $('fitProfile').textContent=title;
    $('why').textContent=orientationHint(profile,recovery.replace)
      +(recovery.m.faceBase?' La copie utilise la forme de base, sans les déformations d’origine.':'');
    $('retry').textContent=recovery.replace?'Créer une copie et animer':'Animer ce modèle';
    $('assisted').hidden=true
  }
}
let demoPicker=false;
function openProfiles(demos=false){
  dismissStyle();demoPicker=demos;$('profileFilter').value='';$('profileFilter').oninput();
  const profile=recovery?.profile??project?.profile??'human';
  for(const b of $('families').querySelectorAll('button'))press(b,b.dataset.profile===profile);
  $('profileHint').textContent=demos?'Choisis un modèle d’essai. Tu pourras ensuite importer ton propre GLB.':
    recovery?'Choisis le corps du modèle que tu viens d’ouvrir.':'Choisis le corps pour adapter la liste, les articulations et la manette.';
  $('newDemo').hidden=demos||!!recovery;
  openSheet('profile')
}
function chooseProfile(profile){
  closeSheet();
  if(demoPicker){prepare(null,profiles[profile].demo,null,null,profile);return}
  if(recovery){
    recovery.profile=profile;showProfile(profile);return
  }
  if(!project)return;
  if(profile===project.profile){resume();return}
  // Keep the imported source. Only demo models can switch mesh automatically.
  prepare(()=>null,project.name,null,null,profile,true)
}
async function recover(m,name,profile,key,replace=false,source=null){
  const asset=await new GLTFLoader().parseAsync(m.bin.buffer,'');
  if(key!==pending){release(asset.scene);return}
  closeRecovery();const root=new T.Group();root.add(asset.scene);scene.add(root);
  recovery={root,m,name,profile,replace,source,x:0,y:0,z:0};
  $('work').classList.add('recover');$('panel').hidden=true;$('recovery').hidden=false;
  const pieces=m.doc.meshes.reduce((n,x)=>n+x.primitives.length,0);
  $('fileName').textContent=name+' · '+(pieces>1?pieces+' pièces':'GLB ouvert');$('badge').textContent='Orientation';
  showProfile(profile);
  pivot.visible=false;if(helper)helper.visible=false;
  $('recovery').scrollTop=0;resize();placeRaw()
}
function retry(assisted){
  const r=recovery;
  if(r)prepare(()=>null,r.name,null,{r,assisted},r.profile)
}
async function prepare(input,name,opts=null,retryPose=null,preferred=null,changeBody=false){
  closeEditor?.();dismissStyle();const key=++pending,demo=!input,redo=!!opts;
  stopQueue();pause();notice();busy(redo?'Ajustement des articulations…':'Lecture du modèle…',redo?'Sync Squelette':'Sync Import');
  try{
    await nextPaint();if(key!==pending)return;
    const r=retryPose?.r;
    let profile=preferred??project?.profile??'human';
    const fixture=demo?sampleBody(profile):null;
    let m;
    if(r)m=retryPose.mapped?r.m:orient(r.m,r.x,r.y,r.z);
    else if(redo||changeBody)m=project.m;
    else if(demo)m=inspect(fixture.buffer);
    else{
      const data=(await expandGlb(await input(),MOTION_GLB_LIMIT)).buffer;
      if(profile==='face'&&hasFaceTargets(data)){
        busy('Préparation de la forme de base…','Visage');
        const base=inspect(await faceCopy(data));
        m=staticCopy(base);m.faceBase=true;m.originalBuffer=data
      }else{
        try{m=inspect(data)}
        catch(e){
          if(hasFaceTargets(data))throw new Error('Choisis Visage avant d’importer ce GLB pour animer une copie de sa forme de base.');
          throw e
        }
      }
    }
    if(r?.m.originalBuffer)m.originalBuffer=r.m.originalBuffer;
    if(r?.m.faceBase)m.faceBase=true;
    if(key!==pending)return;
    if(!redo&&!demo&&!r){
      // A tagged GLB restores its actual body type. A static mesh always
      // gets an orientation preview before any vertex weights are assigned.
      const inferred=importedProfile(m);
      const hint=suggestProfile(name,profile);
      if(!preferred&&!changeBody&&(!inferred||inferred==='quad')&&wild(hint))profile=hint;
      else if(!changeBody&&!inferred&&profile==='human')profile=hint;
      if(!changeBody&&inferred&&profile!=='face'){
        profile=(wild(profile)&&inferred==='quad'||!m.doc.asset.extras?.sync30Profile)&&fitsProfile(m.bones,profile)?profile:inferred
      }
      const replace=!!m.bones.length&&!fitsProfile(m.bones,profile);
      if(replace||(!m.bones.length&&!changeBody)){
        await recover(replace?staticCopy(m):m,name,profile,key,replace||!!m.sourceAnimations?.length||!!m.faceBase,replace?m:null);
        return
      }
    }

    busy('Préparation des articulations…','Sync Squelette');await nextPaint();if(key!==pending)return;
    const adjust=opts?.adjust||{...initial};
    if(retryPose?.assisted||(redo&&project.rig?.assisted))adjust.assisted=true;
    let rig;
    try{
      rig=redo&&project.demo&&(isBiped(profile)||profile==='face')?project.rig:attach(m,profile,adjust,fixture)
    }catch(e){
      if(e.name!=='RigPoseError'||redo)throw e;
      if(!r)await recover(m,name,profile,key);
      if(key===pending){$('why').textContent=e.message;$('assisted').hidden=!e.assisted}
      return
    }
    const bones=rig?.bones??m.bones;
    const cat=studioCatalogue(profile,bones);
    const support=measureSupport(m,rig,profile);
    const similar=changeBody&&profile===project.profile&&ids.join(' ')===cat.ids.join(' ');
    const p={m,rig,bones,support,profile,adjust,styles:redo?project.styles:{},pins:redo?project.pins:{},combat:redo||similar?project.combat:readSeries(m.doc.animations),
      name,demo:redo?project.demo:demo,lift:opts?.lift??(similar?project.lift:true),
      show:!!(rig?.assisted||redo&&project.show),
      speed:redo||similar?project.speed:Object.fromEntries(cat.ids.map(k=>[k,1]))};
    if(profile==='face'){
      const stored=m.doc.asset.extras?.sync30Face;
      p.face=faceOptions(opts?.face??stored);
      if(!redo&&stored?.speed)for(const id of cat.ids){
        const rate=stored.speed[id];
        if(m.animations.includes(id)&&Number.isFinite(rate)&&rate>=.5&&rate<=1.75)p.speed[id]=rate
      }
    }
    busy('Préparation des '+cat.ids.length+' animations…');await nextPaint();if(key!==pending)return;
    if(!redo&&!changeBody&&!demo&&m.doc.asset.extras?.sync30Styles){
      // Studio metadata is optional. Only restore known actions and bounded indices.
      for(const id of cat.ids){
        const n=m.doc.asset.extras.sync30Styles[id];
        if(m.animations.includes(id)&&Number.isInteger(n)&&n>=0&&n<choices(profile,id).length)p.styles[id]=n
      }
    }
    initStyles(p);const all=[];
    let slice=performance.now();
    for(const id of cat.ids){
      all.push(styled(p,id,p.styles[id]??0));
      if(performance.now()-slice>80){
        busy('Mouvements · '+all.length+' / '+cat.ids.length);await nextPaint();
        if(key!==pending)return;
        slice=performance.now()
      }
    }
    const buffer=writeGLB(m,rig,all,false,profile);
    const instance=await new GLTFLoader().parseAsync(buffer,'');
    if(key!==pending){release(instance.scene);return}
    p.clips=new Map(instance.animations.map(c=>[c.name,c]));
    if(cat.ids.some(id=>!p.clips.get(id)?.tracks?.length)){release(instance.scene);throw new Error('Un aperçu est incomplet.')}
    p.bindings=new Map();
    for(const src of all){
      const loaded=p.clips.get(src.name);
      src.tracks.forEach((tr,i)=>p.bindings.set(tr.bone+'/'+tr.path,loaded.tracks[i].name))
    }
    p.model=instance.scene;
    p.model.traverse(o=>{if(o.skeleton&&!p.joints)p.joints=o.skeleton.bones});
    closeRecovery();
    if(redo){
      selection=new Set([...selection].filter(k=>cat.ids.includes(k)));
      if(!cat.ids.includes(active))active=groundDemo(profile);
      ({groups,ids,titles,cyclic,packs,matches}=cat);
      projectForList(p);filter()
    }else{
      ({groups,ids,titles,cyclic,packs,matches}=cat);
      if(!similar){
        active=groundDemo(profile);side=false;closePortrait=false;
        selection=new Set(ids);$('keep').checked=!!m.animations.length;
      }
      projectForList(p);search(false);switchTab(!!rig?.assisted)
    }
    forgetURL();frameModel(p);
    if(cat.missing.length)notice(cat.missing.join(' '),true);
    else if(profile==='face'&&!p.demo&&!redo&&rig)notice('Visage estimé. Vérifie les yeux et les lèvres dans Régler → Repères.',true);
    else if(profile!=='face'&&rig?.warning)notice(rig.warning,true);
    else if(rig?.assisted)notice('Squelette assisté. Vérifie la pose dans Sync Manuel, puis Ajuster.',true)
  }catch(e){if(key===pending)error(e)}
  finally{if(key===pending)busy()}
}
function consoleClip(clip){
  const c=clip.clone(),rate=project.speed[c.name];
  // The controller drives altitude itself. Keep vertical movement in the
  // exported flight when requested, but never stack both trajectories.
  const air=(hasWings(project.profile)||isMechanical(project.profile))&&['fly','hover','flap','glide','takeoff','touchdown','air_strike','talon_dive'].includes(c.name);
  const physics=air||project.profile==='heli'||c.name==='jump'||c.name==='vault';
  if(physics&&project.lift||!project.lift&&['jump_forward','attack_melee','ground_slam'].includes(c.name)){
    const src=styled(project,c.name,project.styles[c.name]??0,1,!physics);
    for(const tr of src.tracks.filter(t=>t.path==='translation')){
      const dst=c.tracks.find(t=>t.name===project.bindings.get(tr.bone+'/'+tr.path));
      if(dst)dst.values=tr.values.slice()
    }
  }
  if(rate!==1){for(const tr of c.tracks)tr.scale(1/rate);c.resetDuration()}
  return c
}
function seriesClips(p,config){
  // Reuse the exact binding names resolved by GLTFLoader, including duplicate names.
  // The key combines the skin joint and glTF path, independent of track ordering.
  return ['combo','kick_combo'].map(id=>{
    const clip=styled(p,id,p.styles[id]??0,1,p.lift,config);
    const tracks=clip.tracks.map(t=>{
      const name=p.bindings.get(t.bone+'/'+t.path)??p.joints[t.bone].uuid+(t.path==='rotation'?'.quaternion':'.position');
      if(!name)throw new Error('Articulation inconnue.');
      const Type=t.path==='translation'?T.VectorKeyframeTrack:T.QuaternionKeyframeTrack;
      return new Type(name,t.times,t.values)
    });
    return new T.AnimationClip(id,-1,tracks)
  })
}
let cancelSeries=null;
function tuneCombat(done){
  if(cancelSeries||!project||recovery||!$('busy').hidden)return done?.([]);
  const p=project;
  const wasPlaying=play;
  stopQueue();pause();
  cancelSeries=editSeries({
    combat:p.combat,start:active==='kick_combo'||active==='kick'||active==='kick_left'?'kick':'punch',
    apply:draft=>{
      const next=seriesClips(p,draft);
      const scaled=next.map(consoleClip);
      mixer.stopAllAction();
      for(const c of next){
        mixer.uncacheClip(p.clips.get(c.name));
        p.clips.set(c.name,c)
      }
      Object.assign(p.combat,draft);
      forgetURL();count();
      return scaled
    },
    finish:(clips,kind)=>{
      cancelSeries=null;
      if(done)done(clips);
      else if(clips.length)preview(kind==='kick'?'kick_combo':'combo');
      else if(wasPlaying)resume()
    }
  })
}
function stopConsole(){
  if(!controller)return;
  const old=controller;controller=null;old.destroy();
  $('console').hidden=true;$('work').hidden=false;document.body.classList.remove('locked');
  resize();select(active)
}
async function launch(){
  if(!project||controller)return;
  dismissStyle();stopQueue();pause();notice();busy('Ouverture du terrain…','Sync Terrain');await nextPaint();
  try{
    // Build the control rig from the original bind pose, not from a frozen frame.
    mixer.stopAllAction();project.model.updateMatrixWorld(true);
    const model=clone(project.model);
    const clips=[...project.clips.values()].map(consoleClip);
    if(wild(project.profile)){
      const first=clips.find(c=>c.name===groundDemo(project.profile));
      for(const id of ['walk','run','sprint','jump','swim','swim_idle','swim_dive','crouch']){
        if(!clips.some(c=>c.name===id)){
          const copy=(id==='swim_idle'||id==='crouch'?project.clips.get('idle'):first).clone();
          copy.name=id;clips.push(copy)
        }
      }
    }
    $('console').hidden=false;document.body.classList.add('locked');
    const load=async kind=>{
      if(isMechanical(project.profile)&&kind===project.profile)
        return {model:clone(project.model),clips,bones:project.bones,custom:!project.demo};
      return parkInstance(kind,slots.get(kind))
    };
    controller=openConsole({load,host:$('console'),model,clips,profile:wild(project.profile)&&!specialBody(project.profile)?'quad':project.profile,labels:titles,loops:cyclic,bones:project.bones,onExit:stopConsole,combat:project.combat,onCombat:tuneCombat});
    $('work').hidden=true
  }catch(e){
    $('console').hidden=true;document.body.classList.remove('locked');select(active);error(e)
  }finally{busy()}
}
function closeSheet(){
  mode='';$('sheet').hidden=true;document.body.classList.remove('locked');count()
}
function openSheet(type){
  if(!project&&type!=='help'&&type!=='profile')return;
  dismissStyle();stopQueue();pause();mode=type;
  $('profilePanel').hidden=type!=='profile';$('parkPanel').hidden=type!=='park';
  if(type==='park')parkMenu(project,entry=>{
    closeSheet();prepare(()=>entry.buffer,entry.name,null,null,entry.profile)
  });
  $('helpPanel').hidden=type!=='help';$('adjustments').hidden=type!=='adjust';
  $('packsPanel').hidden=type!=='packs';$('accept').parentNode.hidden=type!=='adjust';
  const [label,path]={
    park:['Sync Parc','M3 5l6-3 7 3 5-3v17l-5 3-7-3-6 3zM9 2v17M16 5v17'],
    profile:demoPicker?['Sync Démo','M3 3h18v18H3zM10 8l6 4-6 4z']:
      ['Sync Morphologie','M9 5a3 3 0 1 0 6 0 3 3 0 1 0-6 0M3 10h18m-9 0v5l-5 7m5-7 5 7'],
    help:['Sync Aide','M3 12a9 9 0 1 0 18 0 9 9 0 1 0-18 0M9 9a3 3 0 1 1 4 3l-1 1v1m0 3h.1'],
    adjust:['Sync Squelette','M7 17l10-10M4 19a2 2 0 1 0 4 0 2 2 0 1 0-4 0M16 5a2 2 0 1 0 4 0 2 2 0 1 0-4 0M5 8l4 4m3 3 4 4'],
    packs:['Sync Packs','M3 6h7l3 3h8v11H3zM6 3h6l3 3h5']
  }[type];
  const mark=document.createElementNS('http://www.w3.org/2000/svg','svg');
  mark.setAttribute('viewBox','0 0 24 24');mark.setAttribute('aria-hidden','true');
  mark.setAttribute('class','syncIcon');
  const line=document.createElementNS(mark.namespaceURI,'path');
  line.setAttribute('d',path);mark.append(line);
  $('sheetTitle').replaceChildren(mark,label);
  $('sheet').hidden=false;document.body.classList.add('locked');$('sheet').firstElementChild.scrollTop=0;
  if(type==='adjust'){
    const manual=!!project.rig&&(!project.demo||!isBiped(project.profile));
    $('reorient').hidden=project.demo||!!project.m.bones.length;
    $('defaultRig').hidden=!manual;
    $('rigHelp').textContent=manual?'Décale les articulations selon la hauteur du modèle. La largeur règle l’écartement entre les deux épaules.':'Les articulations de ce modèle sont déjà définies. Importe un GLB statique pour ajuster ses repères.';
    if(manual&&isAnimal(project.profile))$('rigHelp').textContent='Ajuste les pattes et le corps, puis vérifie la pose avec le bouton Squelette.';
    if(manual&&isMarine(project.profile))$('rigHelp').textContent='Ajuste les nageoires, le corps et la queue selon la silhouette. Pour la pieuvre, contrôle les huit bras.';
    if(manual&&isMechanical(project.profile))$('rigHelp').textContent='Vérifie le siège et les pièces mobiles. Un modèle à roues séparées de la carrosserie donne de meilleurs résultats.';
    const labels=isMarine(project.profile)?['Nageoires ou bras','Axe du corps','Queue ou extrémités','Envergure']:
      isMechanical(project.profile)?['Hauteur des commandes','Hauteur du siège','Avance du siège','Largeur de voie']:Object.values(sliders).map(a=>a[0]);
    Object.keys(sliders).forEach((key,i)=>$(key).parentElement.querySelector('label').firstChild.textContent=labels[i]);
    $('mapRig').hidden=!project.m.bones.length;
    $('rerig').hidden=!project.m.bones.length;
    $('sliders').hidden=!manual;
    for(const k of Object.keys(sliders)){$(k).value=Math.round(project.adjust[k]*100);$(k).oninput()}
    $('lift').checked=project.lift;$('accept').disabled=false;$('accept').textContent='Appliquer et revoir en 3D'
  }
}
function exportBuffer(p){
  if(totalClips()>128)throw new Error('Maximum 128 clips par GLB. Réduis la sélection ou décoche les animations d’origine.');
  const clips=namesFor(selection).flatMap(id=>stylesFor(p,id).map((n,i)=>{
    const clip=styled(p,id,n,p.speed[id]);
    if(i)clip.name=id+'_'+(n+1)+'_'+choices(p.profile,id)[n];
    return clip
  }));
  const meta=JSON.parse(p.m.json);
  meta.asset.extras={...meta.asset.extras,sync30Styles:Object.fromEntries(namesFor(selection).map(id=>[id,p.styles[id]??0]))};
  if(p.profile==='face')meta.asset.extras.sync30Face={...p.face,speed:Object.fromEntries(namesFor(selection).map(k=>[k,p.speed[k]]))};
  else delete meta.asset.extras.sync30Face;
  const buffer=writeGLB({...p.m,json:JSON.stringify(meta)},p.rig,clips,$('keep').checked,p.profile);
  const check=inspect(buffer);
  if(!check.bones.length||clips.some(({name})=>!check.animations.includes(name))||check.index.length!==p.m.index.length||check.pos.length!==p.m.pos.length||
     check.doc.meshes.length!==p.m.doc.meshes.length||check.doc.meshes.some((mesh,i)=>mesh.primitives.length!==p.m.doc.meshes[i].primitives.length))
    throw new Error('Fichier incomplet. Export annulé.');
  return buffer
}
let compressionSummary='';
async function generate(){
  if(!project||!selection.size||recovery)return;dismissStyle();
  stopQueue();pause();notice();busy('Génération des mouvements…','Sync Export');await nextPaint();
  try{
    let bytes=exportBuffer(project);
    busy('Relecture 3D des clips et textures…','Sync Export');await nextPaint();
    const reviewed=await verifyExport(bytes,project.m);release(reviewed.asset.scene);
    let file=project.name.replace(/[^a-zA-Z0-9._ -]/g,'-').slice(0,64)+'-anime.glb';
    compressionSummary='';
    if($('lossless').checked){
      busy('Compression sans perte et vérification…','Sync Compression');await nextPaint();
      const result=await compressGlb(bytes,undefined,{},MOTION_GLB_LIMIT);
      if(result.bytes){
        bytes=result.bytes;
        file=file.replace(/\.glb$/i,'-compresse.glb');
        compressionSummary=' · '+num(result.originalBytes/1e6)+' → '+num(result.compressedBytes/1e6)+' Mo, données vérifiées';
      }else compressionSummary=' · '+result.reason+' GLB standard conservé.';
    }
    forgetURL();
    if(native){
      busy('Préparation de la copie…','Sync Export');await nextPaint();
      if(!native.begin(file,bytes.byteLength))throw new Error('Impossible de préparer la copie.');
      const src=new Uint8Array(bytes),size=131072;
      for(let i=0;i<src.length;i+=size){
        const end=Math.min(i+size,src.length);
        let chunk='';
        for(let k=i;k<end;k+=8192)chunk+=String.fromCharCode(...src.subarray(k,Math.min(end,k+8192)));
        if(!native.chunk(btoa(chunk)))throw new Error('Copie interrompue. Vérifie l’espace disponible.');
        if(i%(size*16)===0){busy('Copie · '+Math.round(end*100/src.length)+' %','Sync Export');await nextPaint()}
      }
      busy('Choisis un dossier…','Sync Export');native.finish()
    }else{
      const a=$('download');url=URL.createObjectURL(new Blob([bytes],{type:'model/gltf-binary'}));
      a.href=url;a.download=file;a.hidden=false;a.click();busy();
      notice('Copie prête · '+file+' · '+num(bytes.byteLength/1e6)+' Mo'+compressionSummary,true)
    }
  }catch(e){native?.cancel();busy();error(e)}
}
function tuneFace(){
  if(!project?.portrait||recovery||closeEditor)return;
  dismissStyle();stopQueue();notice();
  const p=project,original=active,savedPlay=play;
  const saved=new Map(p.clips);
  const cancel=()=>{
    pause();mixer.stopAllAction();
    for(const [key,clip] of p.clips)if(saved.get(key)!==clip)mixer.uncacheClip(clip);
    p.clips=saved;closeEditor=null;editCamera=null;
    orbit.enabled=true;helper.visible=p.show;select(original);rotate(side);if(!savedPlay)pause()
  };
  helper.visible=false;
  try{
    closeEditor=openFaceEditor(p,original,titles,{
      render:view=>{editCamera=view;orbit.enabled=!view;draw()},
      rest:()=>{pause();mixer.stopAllAction()},
      preview:(id,face)=>previewStyle(id,p.styles[id]??0,{...p,face}),
      finish:opts=>{cancel();if(opts)prepare(()=>null,p.name,opts)}
    })
  }catch(e){cancel();error(e)}
}
function startUI(){
  buildPicker($('families'),chooseProfile);
  $('profileFilter').oninput=()=>{
    const q=plain($('profileFilter').value);
    let heading;
    for(const node of $('families').children){
      if(node.tagName==='H3'){heading=node;heading.hidden=true;continue}
      node.hidden=!plain(node.textContent+' '+node.dataset.profile+' '+heading.textContent).includes(q);
      if(!node.hidden)heading.hidden=false
    }
  };
  $('profile').onclick=()=>openProfiles(!recovery&&!!project?.demo);
  $('fitProfile').onclick=()=>openProfiles();
  $('newDemo').onclick=()=>openProfiles(true);
  $('openLiving').onclick=()=>{
    dismissStyle();stopQueue();pause();
    try{
      const host=$('living');
      living??=startLiving(host,()=>{resize();draw();if(!recovery)resume()});
      const loaded=recovery??(project&&!project.demo?project:null);
      const input=loaded?{name:loaded.name,buffer:loaded.m.originalBuffer??loaded.m.bin.buffer}:null;
      living.enter(input)
    }catch(e){$('living').hidden=true;error(e)}
  };
  $('park').onclick=()=>openSheet('park');
  $('parkDemo').onclick=()=>{closeSheet();openProfiles(true)};
  $('parkImport').onclick=()=>{closeSheet();$('open').click()};
  $('mapRig').onclick=async()=>{
    closeSheet();const p=project;
    try{await recover(staticCopy(p.m),p.name,p.profile,++pending,true,p.m);$('jointMap').open=true}
    catch(e){error(e)}
  };
  $('rerig').onclick=()=>{
    const p=project;
    closeSheet();
    try{
      const m=staticCopy(p.m);
      recover(m,p.name+'-copie',p.profile,++pending,true).catch(error)
    }catch(e){error(e)}
  };
  $('reorient').onclick=()=>{
    closeSheet();
    if(project.portrait&&project.rig&&!project.demo){
      const p=project;pause();stopQueue();notice();
      recover(p.m,p.name,'face',++pending,!!(p.m.faceBase||p.m.sourceAnimations?.length)).catch(error)
    }else prepare(()=>project.m.bin.buffer,project.name)
  };
  $('portraitZoom').onclick=()=>{closePortrait=!closePortrait;rotate(false)};
  $('faceSettings').onclick=tuneFace;
  $('faceReorient').onclick=()=>{closeEditor?.();$('reorient').click()};
  $('faceRebind').onclick=()=>{closeEditor?.();$('rerig').click()};
  $('auto').onclick=()=>switchTab(false);
  $('manual').onclick=()=>switchTab(true);
  $('searchButton').onclick=()=>search($('search').hidden);
  $('search').oninput=filter;
  $('sequence').onclick=playList;
  $('combat').onclick=()=>tuneCombat();
  $('help').onclick=()=>openSheet('help');$('packs').onclick=()=>openSheet('packs');
  $('creations').hidden=!native?.creations;
  if(!native)$('open').lastChild.textContent='Importer un GLB';
  $('creations').onclick=()=>native.creations();
  $('browse').hidden=!native?.browse;
  $('browse').onclick=()=>{closeSheet();native.browse()};
  $('cancelRig').onclick=closeRecovery;
  $('retry').onclick=()=>retry(false);$('assisted').onclick=()=>retry(true);
  for(const [id,axis] of [['face','y'],['upright','x'],['flip','z']]){
    $(id).onclick=()=>{if(recovery){recovery[axis]=(recovery[axis]+1)%4;placeRaw()}}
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
    if(f.size>MOTION_GLB_LIMIT){notice('Fichier supérieur à 96 Mio.');return}
    prepare(()=>f.arrayBuffer(),f.name.replace(/\.glb$/i,''))
  };
  $('play').onclick=()=>{stopQueue();if(play)pause();else resume()};
  $('loop').onclick=()=>{if(!action)return;stopQueue();loop=!loop;setLoop();if(loop&&!play)resume()};
  $('bones').onclick=()=>{if(helper){project.show=helper.visible=!helper.visible;press($('bones'),helper.visible);draw()}};
  $('angle').onclick=()=>rotate(!side);
  $('time').oninput=e=>{
    if(!action)return;
    stopQueue();const v=Number(e.target.value)/1000;pause();action.reset().play();
    action.time=Math.min(v,1-1e-8)*action.getClip().duration;mixer.update(0);clock();draw()
  };
  $('speed').oninput=e=>{
    if(!action)return;
    project.speed[active]=Number(e.target.value)/100;action.timeScale=project.speed[active];
    $('rate').textContent='× '+num(project.speed[active]);clock();forgetURL()
  };
  $('consoleStart').onclick=launch;
  $('choose').onclick=generate;$('adjust').onclick=()=>project?.portrait?tuneFace():openSheet('adjust');
  $('close').onclick=closeSheet;
  $('current').onclick=()=>{$('keep').checked=false;change([active])};
  $('none').onclick=()=>{$('keep').checked=false;change([])};
  $('all').onclick=()=>change(ids);
  $('keep').onchange=()=>{forgetURL();count()};
  $('defaultRig').onclick=()=>{for(const k of Object.keys(sliders)){$(k).value=initial[k]*100;$(k).oninput()}$('lift').checked=true};
  $('accept').onclick=()=>{
    const adjust=Object.fromEntries(Object.keys(initial).map(k=>[k,Number($(k).value)/100]));
    closeSheet();prepare(()=>null,project.name,{adjust,lift:$('lift').checked})
  };
  $('demo').onclick=()=>{closeSheet();prepare(null,'Robot',null,null,'human')};
  $('back').hidden=!native;
  $('back').onclick=()=>{if(!window.studioBack())native?.back()};
  document.addEventListener('visibilitychange',()=>document.hidden?window.studioPause():window.studioResume());
  document.addEventListener('keydown',e=>{if(e.key==='Escape'){e.stopPropagation();window.studioBack()}})
}
window.studioPause=()=>{living?.pause();frozen=true;stopQueue();pause();controller?.pause()};
window.studioResume=()=>{frozen=false;living?.resume();controller?.resume();draw()};
window.studioSaved=(ok,text)=>{if(living?.visible){living.saved(ok,text);return}busy();notice(text+(ok?compressionSummary:''),ok);compressionSummary=''};
window.studioMessage=message=>{busy();notice(message)};
window.studioBack=()=>{
  if(closeEditor){closeEditor();return true}
  if(living?.visible){living.leave();return true}
  if(!$('styleTray').hidden){dismissStyle();return true}
  if(cancelSeries){cancelSeries();return true}
  if(controller){if(!controller.dismiss())stopConsole();return true}
  if(mode){closeSheet();return true}
  if(!$('busy').hidden)return true;
  if(recovery){closeRecovery();return true}
  if(!$('search').hidden){search(false);return true}
  return false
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
