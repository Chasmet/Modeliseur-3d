import * as T from 'three';
import {OrbitControls} from 'three/addons/controls/OrbitControls.js';
import {exportGame} from './game.js';
import {createWorld,defaultWeather} from './weather.js';
import {saveProject,readProject,MAX_ACTORS} from './project.js';
import {DEMO_AGENTS,actionsFor,stepAgents,resetAgent,profileFor} from './behavior.js';
import {SPECIES} from './species.js';
import {createUI} from './ui.js';
import {actor,sizes,setup,pose,disposeActor,disposeObject,restart,recognize} from './actor.js';
import {verifyExport,withTrajectory} from './export.js';
import {openFiles,saveCopy} from './io.js';
import {expandGlb,MOTION_GLB_LIMIT} from '../../lossless-glb.js';
import {loadEnvironment} from './environment.js';
import {inspect} from '../codec.js';

const waitPaint=()=>new Promise(resolve=>setTimeout(resolve,24));
const MiB=1024**2;
let serial=0;
function id(){return 'modele-'+Date.now().toString(36)+'-'+(++serial)}
function poseAt(a,t){
  const action=a.runtime.active;
  return {t,x:a.x,y:a.y,z:a.z,yaw:a.yaw,action:a.action,clipName:action?.getClip().name,localTime:action?.time??0}
}
function nameFor(file){
  return file.replace(/\.glb$/i,'').replace(/[\x00-\x1f]/g,'').trim().slice(0,120)||'Modèle'
}

export function startLiving(host,exit){
  const ui=createUI(host,{on:dispatch}),{canvas,status}=ui;
  const renderer=new T.WebGLRenderer({canvas,antialias:true,powerPreference:'low-power'});
  const scene=new T.Scene(),camera=new T.PerspectiveCamera(42,1,.04,110);
  const orbit=new OrbitControls(camera,canvas);
  orbit.minDistance=1.6;orbit.maxDistance=27;orbit.maxPolarAngle=1.51;
  const shore=createWorld(scene,renderer);
  let world=shore,terrain=null;
  const state={actors:[],selected:null,weather:defaultWeather(),playing:true,rate:1,recording:false,light:false};
  const current=()=>state.actors.find(a=>a.id===state.selected);
  const refresh=()=>ui.refresh(state);
  let active=false,loading=false,placing=false,frame=0,last=0,refreshAt=0,danger=0,sourceRef;
  let preview=null,capture=null,startPointer;
  const circle=new T.Mesh(new T.RingGeometry(.96,1,56),new T.MeshBasicMaterial({side:T.DoubleSide,color:0xffe6a1,transparent:true,opacity:.94}));
  circle.rotation.x=-Math.PI/2;scene.add(circle);
  const ray=new T.Raycaster(),plane=new T.Plane(new T.Vector3(0,1,0),0);
  function frameCamera(){
    if(terrain){
      const size=terrain.extent,angle=T.MathUtils.degToRad(camera.fov/2);
      const d=Math.min(65,.56*size.length()/Math.sin(Math.atan(Math.tan(angle)*Math.min(camera.aspect,1))));
      orbit.target.set(0,size.y*.40,0);
      camera.position.set(0,d*.46,d*.89).add(orbit.target);orbit.update();return
    }
    const d=Math.max(9.8,12.5/camera.aspect);
    camera.position.set(0,.52*d,.89*d+.4);orbit.target.set(0,.45,.5);orbit.update()
  }
  function resize(){
    const w=canvas.clientWidth,h=canvas.clientHeight;if(!w||!h)return;
    renderer.setPixelRatio(state.light?Math.min(1,640/w):Math.min(window.devicePixelRatio||1,1.65,1280/w));
    renderer.setSize(w,h,false);camera.aspect=w/h;camera.updateProjectionMatrix()
  }
  new ResizeObserver(resize).observe(canvas);
  const open=openFiles(host,receive,status);
  function attach(a){
    scene.add(a.runtime.root);
    if(a.runtime.box)scene.add(a.runtime.box);
    pose(a,0,world)
  }
  function stopCapture(silent=false){
    if(!capture)return;
    const a=capture.actor;
    if(a.frames.length<2)a.frames=[];
    state.recording=false;capture=null;
    if(!silent)status(a.frames.length?'Trajet de '+a.name+' prêt pour l’export individuel.':'Enregistrement trop court. Relance la lecture puis enregistre.');
    refresh()
  }
  function captureFrame(dt){
    if(!capture||!dt||capture.actor.paused)return;
    const a=capture.actor,t=capture.time+=dt;
    if(t>=120||a.frames.length>=3601){stopCapture();return}
    if(t-a.frames[a.frames.length-1].t>=1/30-1e-6)a.frames.push(poseAt(a,t))
  }
  function draw(now){
    if(!active)return;
    frame=requestAnimationFrame(draw);
    if(document.hidden||now-last<(state.light?46:30))return;
    const seconds=last?Math.min((now-last)/1000,.16):0;
    last=now;
    const dt=state.playing?seconds*state.rate:0;
    if(danger>0&&(danger-=dt)<=0)delete world.danger;
    if(dt)stepAgents(state.actors,dt,world);
    for(const a of state.actors)if(!a.paused||!a.runtime.active)pose(a,dt,world);
    captureFrame(dt);
    world.update(dt,state.actors,state.weather,state.light);
    const a=current();circle.visible=!!a;
    if(a){
      circle.position.set(a.x,Math.max(world.height(a.x,a.z),world.levelAt?.(a.x,a.z)??0)+.03,a.z);
      circle.scale.setScalar(Math.max(a.radius*1.25,.39))
    }
    if(preview)preview.update(seconds);else renderer.render(scene,camera);
    if(now-refreshAt>360){refreshAt=now;refresh()}
  }
  function checkBudget(list,ground=terrain,env=state.environment,apply=true){
    if(list.length>MAX_ACTORS)throw new Error('16 modèles maximum par scène.');
    let memory=env?.source.byteLength??0,faces=ground?.faces??0;
    for(const a of list){
      memory+=a.source?.byteLength??0;
      faces+=(a.runtime?.m.index.length??0)/3
    }
    if(memory>228*MiB||faces>1900000)throw new Error('Charge cumulée trop élevée. Retire une copie ou allège un modèle.');
    if(apply&&(list.length>6||faces>250000||memory>48*MiB)){state.light=true;resize()}
  }
  async function replace(next,confirm=false){
    const list=next.actors;
    let incoming=null;
    next.environment??=null;
    const check=()=>checkBudget(list,incoming,next.environment,false);
    try{
      check();
      if(next.environment)incoming=await loadEnvironment(next.environment);
      check();
      for(const a of list){await setup(a);check();await waitPaint()}
    }catch(error){list.forEach(disposeActor);if(incoming)disposeObject(incoming.root);throw error}
    if(confirm&&(terrain||state.actors.length)&&!await ui.confirmTerrain(next.environment.name)){
      disposeObject(incoming.root);status('Scène conservée.');return false
    }
    stopCapture(true);state.actors.forEach(disposeActor);shore.reset();
    placing=false;danger=0;delete shore.danger;
    if(terrain)disposeObject(terrain.root);
    terrain=incoming;
    world=terrain?{...shore,...terrain}:shore;
    shore.showShore(!terrain);
    orbit.maxDistance=terrain?65:27;
    if(terrain)scene.add(terrain.root);
    Object.assign(state,next,{recording:false});
    checkBudget(state.actors);state.actors.forEach(attach);resize();
    if(next.camera){
      camera.position.fromArray(next.camera.position);orbit.target.fromArray(next.camera.target);orbit.update()
    }else frameCamera();
    refresh();return true
  }
  async function demo(){
    status('Préparation de la berge…');
    await replace({actors:DEMO_AGENTS.map(c=>actor(c)),selected:DEMO_AGENTS[0].id,
      weather:defaultWeather(),playing:true,light:state.light,rate:1});
    status('La berge · 5 animaux. Touche un modèle pour le régler.')
  }
  async function add(a,m){
    const list=[...state.actors,a];
    checkBudget(list);
    try{await setup(a,m);checkBudget(list)}catch(error){disposeActor(a);throw error}
    if(terrain)a.y=world.height(a.x,a.z);
    state.actors.push(a);attach(a);state.selected=a.id;
    if(a.missing.length)status('Certains gestes demandent une association. Ouvre Gestes pour vérifier les os.',true);
    else if(a.originalClips.length)status('Gestes contient les animations d’origine. Pour les exporter telles quelles, sélectionne une piste du GLB.');
    else status(a.name+' ajouté · '+a.gestures.length+' gestes et '+a.clips.length+' animations importées.');
    refresh()
  }
  async function importGLB(buffer,filename){
    const raw=(await expandGlb(buffer,MOTION_GLB_LIMIT)).buffer;
    const m=inspect(raw),name=nameFor(filename),species=recognize(name,m);
    const x=(state.actors.length%5-2)*.75,z=profileFor(species)==='water'?-1.5:1.55;
    const a=actor({name,id:id(),species,x,z,zone:{x:0,z,r:5},speed:.85},raw);
    if(species==='custom'&&(m.animations.length||m.sourceAnimations?.length))a.clip=(m.animations[0]??m.sourceAnimations[0]);
    await add(a,m)
  }
  async function run(task){
    if(loading){status('Préparation en cours…');return}
    loading=true;
    try{await task()}
    catch(e){console.warn(e);status(e.message?.slice(0,210)||'Impossible de terminer cette opération.',true)}
    finally{loading=false;refresh()}
  }
  async function receive(buffer,filename,project,asTerrain=false){
    while(loading)await waitPaint();
    await run(async()=>{
      if(asTerrain){
        status('Vérification du décor…');await waitPaint();
        const source=(await expandGlb(buffer,MOTION_GLB_LIMIT)).buffer;
        if(!await replace({actors:[],selected:null,environment:{name:nameFor(filename),source},
          weather:defaultWeather(),playing:true,light:state.light,rate:1},true))return;
        status('Décor ouvert seul. Utilise Ajouter un modèle pour le peupler.')
      }else if(project){
        status('Vérification de la scène…');await waitPaint();
        await replace(readProject(buffer));status('Scène restaurée · '+state.actors.length+' modèles.')
      }else await importGLB(buffer,filename)
    })
  }
  async function edit(a,patch){
    if('species' in patch||'mapping' in patch||'profile' in patch){
      const species=patch.species??a.species,change=!!patch.species;
      const profile=patch.profile??(change?profileFor(species):a.profile);
      const replacement={...a,...patch,species,profile,runtime:null,frames:[],clip:'',demo:false,started:false,
        mapping:change?{}:patch.mapping??a.mapping,allowed:patch.mapping?a.allowed:actionsFor(species,profile)};
      if(a.stock&&change)replacement.name=SPECIES[species].label;
      const before=a.runtime;status('Ajustement des gestes…');await waitPaint();
      await setup(replacement);
      if(capture?.actor===a)stopCapture(true);
      disposeActor({runtime:before});
      Object.assign(a,replacement,{x:a.x,y:a.y,z:a.z,yaw:a.yaw,action:'idle',actionTime:0,remaining:0,target:null});
      attach(a);
      status(a.missing.length?'Certains gestes ne sont pas compatibles. Vérifie les os dans Gestes.':a.name+' · '+a.gestures.length+' gestes disponibles.',!!a.missing.length)
    }else{
      Object.assign(a,patch);
      if('clip' in patch){
        a.action=a.clip||'idle';a.actionTime=0;a.lastClip='';restart(a);pose(a,0,world)
      }
      if(patch.zone)a.started=false;
      if('mount' in patch)pose(a,0,world);
      if(!('paused' in patch||'mount' in patch)){a.demo=false;a.remaining=0;a.target=null}
    }
    refresh()
  }
  function closePreview(){
    if(!preview)return;
    preview.dispose();preview=null;orbit.enabled=true;refresh()
  }
  async function exportActor(a){
    if(capture?.actor===a)stopCapture(true);
    const r=a.runtime,manual=r.original&&a.nativeClip!==false&&a.clips.includes(a.clip);
    const original=manual||(!r.generated.size&&r.original);
    let bytes=original?a.source:r.bytes;
    if(a.frames.length>1){
      if(r.original&&a.frames.some(f=>a.clips.includes(f.clipName))&&a.frames.some(f=>!a.clips.includes(f.clipName)))
        throw new Error('Ce trajet mélange deux squelettes. Enregistre une seule famille de gestes pour ce modèle.');
      if(r.original)bytes=a.frames.some(f=>a.clips.includes(f.clipName))?a.source:r.bytes;
      bytes=withTrajectory(bytes,a.frames,r.scale,r.center.position.toArray())
    }
    status('Relecture des mouvements, des surfaces et des textures…');await waitPaint();
    const {asset,report}=await verifyExport(bytes,r.m);
    // Inspect the exact re-opened GLB, independently of the live scene.
    const view=new T.Scene(),eye=new T.PerspectiveCamera(42,1,.005,200);
    view.background=new T.Color(0x163746);
    const fill=new T.HemisphereLight(0xfff9ea,0xc0e2ff,2);
    const sun=new T.DirectionalLight(0xfff6df,2.1);sun.position.set(3,5,4);
    view.add(fill,sun);
    const model=new T.Group();model.add(asset.scene);view.add(model);
    asset.scene.traverse(o=>{if(o.isMesh)o.frustumCulled=false});
    model.scale.setScalar(r.scale);asset.scene.position.copy(r.center.position);
    const mixer=new T.AnimationMixer(asset.scene);
    const panel=document.createElement('div'),select=document.createElement('select'),line=document.createElement('div');
    panel.className='lv-review';line.textContent=report;
    select.setAttribute('aria-label','Relecture du GLB');
    for(const c of asset.animations)select.add(new Option(c.name,select.length));
    function playClip(){mixer.stopAllAction();mixer.clipAction(asset.animations[select.selectedIndex]).reset().play()}
    select.selectedIndex=a.frames.length>1?select.length-1:Math.max(0,asset.animations.findIndex(c=>c.name===r.active?.getClip().name));
    select.onchange=playClip;playClip();
    const save=document.createElement('button'),cancel=document.createElement('button');
    save.className='lv-main';save.textContent='Enregistrer le GLB';cancel.textContent='Retour';
    const filename=a.name.replace(/[^\p{L}\p{N}._ -]/gu,'-').slice(0,64)+'-anime.glb';
    save.onclick=async()=>{
      if(save.disabled)return;
      save.disabled=true;
      try{await saveCopy(bytes,filename,false);closePreview();status(report)}
      catch(e){save.disabled=false;line.textContent=e.message}
    };
    cancel.onclick=closePreview;panel.append(line,select,cancel,save);host.append(panel);
    orbit.enabled=false;status('');
    const pivot=new T.Vector3(),box=new T.Box3(),direction=new T.Vector3(.82,.34,1).normalize();

    const distance=Math.max(2.4,1.9*(sizes[a.species]??1.48));
    preview={
      reset(){mixer.setTime(0)},
      update(dt){
        if(state.playing)mixer.update(dt*state.rate);
        eye.aspect=camera.aspect;eye.updateProjectionMatrix();
        if(a.frames.length>1&&select.selectedIndex===select.length-1){
          const t=mixer.clipAction(asset.animations[select.selectedIndex]).time,frames=a.frames;
          let i=0;while(i+1<frames.length&&frames[i+1].t<=t)i++;
          pivot.set(frames[i].x-frames[0].x,frames[i].y-frames[0].y+.42,frames[i].z-frames[0].z)
        }else box.setFromObject(model).getCenter(pivot);
        eye.position.copy(pivot).addScaledVector(direction,distance/Math.min(1,camera.aspect));eye.lookAt(pivot);
        renderer.render(view,eye)
      },
      dispose(){mixer.stopAllAction();disposeObject(model);panel.remove()}
    }
  }
  function dispatch(key,value){
    const a=current();
    if(preview){
      if(key==='exit'){closePreview();return}
      if(!['play','rate','reset'].includes(key))return
    }
    if(key==='exit'){leave();return}
    if(loading&&key!=='play'&&key!=='rate'&&key!=='light')return;
    if(key==='play')state.playing=!state.playing;
    else if(key==='rate')state.rate=value;
    else if(key==='light'){state.light=value;resize()}
    else if(key==='weather'){const {id,...settings}=value;state.weather[id]=settings}
    else if(key==='select'){state.selected=value;placing=false}
    else if(key==='reset'){
      if(preview){preview.reset();return}
      stopCapture(true);world.reset();delete world.danger;danger=0;
      for(const b of state.actors){resetAgent(b);restart(b);if(b.clip)b.action=b.clip;pose(b,0,world)}
      frameCamera()
    }else if(key==='menu')ui.showMenu();
    else if(key==='add'||key==='load'||key==='terrain'){if(!loading)open(key==='load',key==='terrain')}
    else if(key==='demo')run(demo);
    else if(key==='sample'){
      const species=value,water=profileFor(species)==='water';
      run(()=>add(actor({id:id(),name:SPECIES[species].label,species,x:0,z:water?-1.5:1.55,
        zone:{x:0,z:water?-1:1,r:5},speed:.85})))
    }
    else if(key==='game')ui.gameMenu();
    else if(key==='godot'||key==='gameGlb')run(async()=>{
      const zip=key==='godot';
      status('Préparation du décor et des modèles…');
      const bytes=await exportGame(state,terrain,shore.coast,zip);
      await saveCopy(bytes,zip?'Sync3D-Godot.zip':'Sync3D-Scene.glb',false,key);
      status(zip?'ZIP prêt · décompresse-le dans ton projet Godot.':'Scène GLB prête pour ton moteur.')
    });
    else if(key==='save')run(async()=>{
      state.camera={position:camera.position.toArray(),target:orbit.target.toArray()};
      const bytes=saveProject(state);
      await saveCopy(bytes,'Decor-vivant.syncscene',true);
      status('Projet préparé · '+state.actors.length+' modèles.')
    });
    else if(!a)return;
    else if(key==='edit'){
      if(!('mapping' in value||'species' in value||'profile' in value))edit(a,value);
      else run(()=>edit(a,value))
    }else if(key==='place'){
      placing=!placing;status(placing?'Touche la scène pour choisir le point de départ.':'')
    }else if(key==='danger'){world.danger={x:a.x+.34,z:a.z+.15,r:3.3};danger=3}
    else if(key==='duplicate')run(()=>add(actor({...a,id:id(),name:a.name.slice(0,108)+' · copie',demo:false,frames:[],
      x:a.x+.86,z:a.z,zone:{...a.zone},mount:{...a.mount},mapping:{...a.mapping}},a.source)));
    else if(key==='remove'&&!loading){
      if(capture?.actor===a)stopCapture(true);
      disposeActor(a);state.actors=state.actors.filter(b=>b!==a);
      for(const b of state.actors)if(b.leader===a.id)b.leader='';
      state.selected=state.actors[0]?.id??null
    }else if(key==='record'){
      if(capture)stopCapture();
      else{
        capture={time:0,actor:a};a.frames=[poseAt(a,0)];a.paused=false;
        state.playing=true;state.recording=true;status('Enregistrement · '+a.name+' · 2 minutes maximum')
      }
    }else if(key==='clearTrack'){if(capture?.actor===a)stopCapture(true);a.frames=[];status('Trajet retiré.')}
    else if(key==='export')run(()=>exportActor(a));
    refresh()
  }
  canvas.addEventListener('pointerdown',e=>{startPointer={x:e.clientX,y:e.clientY}});
  canvas.addEventListener('pointerup',e=>{
    if(!startPointer||preview||Math.hypot(e.clientX-startPointer.x,e.clientY-startPointer.y)>8)return;
    const rect=canvas.getBoundingClientRect();
    ray.setFromCamera(new T.Vector2((e.clientX-rect.left)*2/rect.width-1,1-(e.clientY-rect.top)*2/rect.height),camera);
    const a=current();
    if(placing&&a){
      const p=terrain?ray.intersectObjects(terrain.ground,false)[0]?.point:ray.ray.intersectPlane(plane,new T.Vector3());
      if(!p||Math.max(Math.abs(p.x),Math.abs(p.z))>world.bounds-a.radius){status('Choisis un point dans le décor.',true);return}
      if(world.obstacles.some(o=>Math.hypot(o.x-p.x,o.z-p.z)<o.r+a.radius)||
        state.actors.some(b=>b!==a&&Math.hypot(b.x-p.x,b.z-p.z)<b.radius+a.radius)){
        status('Cet emplacement est occupé.',true);return
      }
      a.demo=false;a.origin={x:p.x,y:Math.max(world.levelAt?.(p.x,p.z)??0,world.height(p.x,p.z)),z:p.z,yaw:a.yaw};
      a.zone={x:p.x,z:p.z,r:a.zone.r};resetAgent(a);restart(a);pose(a,0,world);
      placing=false;status('Point de départ mis à jour.');refresh();return
    }
    let distance=Infinity,hit=null;
    for(const b of state.actors){
      const r=b.runtime;
      const target=r.original?.model.visible?r.original.model:r.model;
      const point=ray.intersectObject(target,true)[0];
      if(point&&point.distance<distance){hit=b;distance=point.distance}
    }
    if(hit)dispatch('select',hit.id)
  });
  function pause(){cancelAnimationFrame(frame);frame=0;last=0}
  function resume(){if(active&&!frame){last=0;frame=requestAnimationFrame(draw)}}
  function leave(){
    if(ui.closeMenu())return;
    if(preview){closePreview();return}
    if(loading){status('Fin de la préparation en cours…');return}
    stopCapture(true);pause();active=false;host.hidden=true;exit()
  }
  function enter(input){
    active=true;host.hidden=false;resize();refresh();resume();
    if(!state.actors.length&&!terrain)frameCamera();
    if(input&&sourceRef!==input.buffer){
      run(async()=>{await importGLB(input.buffer,input.name);sourceRef=input.buffer})
    }else if(!state.actors.length&&!terrain)run(demo)
  }
  return {enter,leave,pause,resume,get visible(){return active},saved:(ok,msg)=>status(msg,!ok)}
}
