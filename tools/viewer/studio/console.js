import * as T from 'three';

import {beatWindow} from './motions.js';
const TAU=Math.PI*2;
const {clamp,damp}=T.MathUtils;
const angled=(a,b,k,dt)=>a+Math.atan2(Math.sin(b-a),Math.cos(b-a))*(1-Math.exp(-k*dt));
import {titles as LABELS,cyclic} from './catalog.js';
const PATHS={
  back:'M20 12H4m7-7-7 7 7 7',close:'M5 5l14 14M19 5 5 19',
  orbit:'M4 13a8 8 0 1 1 2 5M4 6v7h6M10 12a2 2 0 1 0 4 0 2 2 0 1 0-4 0',
  more:'M3 9h6V3H3zM15 9h6V3h-6zM3 21h6v-6H3zM15 21h6v-6h-6z',
  foot:'M12 4a2 2 0 1 0 4 0 2 2 0 1 0-4 0M5 12l4-4 4 1 3 4h4M13 9l-3 6-4 6m4-6 6 1 2 5',
  car:'M3 18h18v-6L18 5H6l-3 7v6M3 11h18M6 14h2m8 0h2M6 18v2m12-2v2',
  fly:'M12 2l9 19-9-5-9 5zM12 16V9',
  swim:'M2 17q2 3 5 0t5 0 5 0 5 0M4 13l8-5-3-4H5m7 4 4 5m0-7a2 2 0 1 0 4 0 2 2 0 0 0-4 0',
  jump:'M12 17V3m-6 6 6-6 6 6M4 21h16',
  punch:'M5 17 3 12V8a2 2 0 0 1 4 0V6a2 2 0 0 1 4 0V5a2 2 0 0 1 4 0v1a2 2 0 0 1 4 0v4M7 8v3m4-5v4m4-4v4M5 17h12l4-6q0-2-2-1h-7q-2 2 1 3h2M6 17v4h11v-4',
  kick:'M3 4h7v5l5 4 5 1q2 1 1 5H3zM3 16h18m-11-3 2-2m1 4 2-2',
  combat:'M3 6h4m4 0h10M3 12h10m4 0h4M3 18h4m4 0h10M7 6a2 2 0 1 0 4 0 2 2 0 1 0-4 0m6 6a2 2 0 1 0 4 0 2 2 0 1 0-4 0m-6 6a2 2 0 1 0 4 0 2 2 0 1 0-4 0',
  crouch:'M12 3v12m-5-5 5 5 5-5M4 20h16',
  dodge:'M4 7h15m-4-4 4 4-4 4m5 6H5m4-4-4 4 4 4',
  gas:'M6 18l6-6 6 6M6 10l6-6 6 6',
  brake:'M8 6v12M16 6v12M2 12a10 10 0 1 0 20 0 10 10 0 1 0-20 0',
  down:'M12 3v17m-6-6 6 6 6-6',
  up:'M12 21V4m-6 6 6-6 6 6',
  speed:'M6 6l6 6-6 6M13 6l6 6-6 6'
};
const icon=key=>'<svg aria-hidden="true" viewBox="0 0 24 24"><path d="'+PATHS[key]+'"/></svg>';
const modes=[
  ['foot','À pied','Maintiens Poing ou Pied pour enchaîner. Règle la série dans Coups.'],
  ['car','Conduite','Dirige au joystick · Maintiens Accélérer pour avancer'],
  ['fly','Vol','Déplace-toi au joystick et ajuste la hauteur'],
  ['swim','Nage','Pousse le joystick pour nager · Maintiens Plonger']
];
const pads={
  foot:[['jump','Saut'],['combat','Coups'],['punch','Poing'],['kick','Pied'],['crouch','Accroupi'],['dodge','Esquive']],
  car:[['gas','Accélérer'],['brake','Frein'],['down','Reculer'],['speed','Turbo']],
  fly:[['up','Monter'],['down','Descendre'],['speed','Turbo'],['foot','Atterrir']],
  swim:[['speed','Sprint'],['down','Plonger'],['up','Remonter'],['foot','Au sol']]
};
const KEYMAP={
  KeyW:'forward',KeyZ:'forward',ArrowUp:'forward',KeyS:'back',ArrowDown:'back',
  KeyA:'left',KeyQ:'left',ArrowLeft:'left',KeyD:'right',ArrowRight:'right',
  ShiftLeft:'speed',ShiftRight:'speed',KeyE:'up',KeyC:'down',KeyR:'gas',KeyF:'brake'
};

// Static scenery is batched per shape, not per tree, stone or road marking.
function buildWorld(scene) {
  const land=new T.Group(),sea=new T.Group(),air=new T.Group(),ocean=new T.Group();
  scene.add(land,sea,air,ocean);
  let seed=127;
  const rand=()=>((seed=(seed*1664525+1013904223)>>>0)/4294967296);
  const geos={
    box:new T.BoxGeometry(1,1,1),cyl:new T.CylinderGeometry(1,1,1,12),
    taper:new T.CylinderGeometry(.6,1,1,10),peak:new T.ConeGeometry(1,1,7),
    rock:new T.DodecahedronGeometry(1),hoop:new T.TorusGeometry(1,.038,6,40),
    disc:new T.CylinderGeometry(1,1,1,80)
  };
  const batches=new Map(),tmp=new T.Object3D();
  function place(parent,kind,color,x,y,z,sx,sy,sz,yaw=0) {
    const key=parent.id+'-'+kind;
    if(!batches.has(key))batches.set(key,{parent,kind,items:[]});
    tmp.position.set(x,y,z);tmp.rotation.set(0,yaw,0);tmp.scale.set(sx,sy,sz);tmp.updateMatrix();
    batches.get(key).items.push([tmp.matrix.clone(),new T.Color(color)]);
  }
  scene.background=new T.Color(0xbde6f6);
  scene.fog=new T.FogExp2(0xc3ebee,.012);
  scene.add(new T.HemisphereLight(0xfffaf0,0xb7d2ea,1.92));
  const sun=new T.DirectionalLight(0xfff0d7,2.1);sun.position.set(-30,47,24);scene.add(sun);
  const sky=new T.Mesh(new T.SphereGeometry(226,24,16),new T.ShaderMaterial({
    side:T.BackSide,depthWrite:false,
    vertexShader:'varying vec3 ray; void main(){ray=position;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
    fragmentShader:'varying vec3 ray;void main(){float h=clamp(normalize(ray).y*2.7,0.,1.);gl_FragColor=vec4(mix(vec3(.82,.962,.97),vec3(.18,.61,.90),pow(h,.68)),1.);}'
  }));
  scene.add(sky);
  // A road along the shore, with a large infield and a fixed visible start line.
  place(land,'disc',0xe8c390,0,-.8,0,63,1.4,63);
  place(land,'disc',0x66ac7a,0,-.19,0,58,.28,58);
  place(land,'box',0x455b68,0,-.057,0,10,.1,112);
  for(const s of [-1,1]){
    place(land,'box',0xfcf1da,s*4.76,-.003,0,.09,.009,111);
    for(let i=-27;i<=27;i++){
      place(land,'box',i%2===0?0xf08b4d:0xf5ebd8,s*4.96,.008,i*2,.24,.055,2);
      if(i%2===0)place(land,'box',0xb7cfca,s*2.28,0,i*2,.075,.012,1.7);
    }
    for(let i=-5;i<=5;i++){
      const x=s*5.7,z=i*10+4;
      place(land,'taper',0x243b4b,x,.66,z,.105,1.42,.105);
      place(land,'cyl',0xffdc90,x,1.38,z,.088,.26,.088);
      place(land,'cyl',0x304656,x,1.55,z,.11,.08,.11);
    }
    for(let i=-8;i<=8;i++){
      const x=s*(9+rand()*2.5),z=i*5.7,h=2.8+rand()*4.6;
      place(land,'cyl',0x775541,x,h*.26,z,.18,h*.52,.18);
      place(land,'peak',0x226f5b,x,h*.54,z,h*.215,h*.68,h*.215);
      place(land,'peak',0x329174,x,h*.78,z,h*.166,h*.57,h*.166);
      place(land,'cyl',0x518d69,x+.18,-.045,z-.18,1.45,.02,1.2);
    }
    for(let i=0;i<60;i++){
      const x=s*(12+rand()*37),z=rand()*84-42,r=rand()*1.8+.6;
      if(x*x+z*z<3200)place(land,'rock',i%4?0x78b766:0xa5aaa0,x,.2,z,r,r*.75,r*.87,rand()*TAU);
    }
  }
  for(const z of [-32,32]){
    for(const s of [-1,1]) {
      place(land,'box',0x254556,5.6*s,3,z,.63,6,.69);
      place(land,'box',0x75edcf,5.6*s,4.1,z,.66,1.1,.72);
    }
    place(land,'box',0x234352,0,6,z,11.85,.9,.72);
    for(let i=-5;i<=5;i++)place(land,'box',i%2?0xa9efdc:0xfbb17b,i,6,z,.5,.5,.75);
    for(let i=-9;i<=9;i++)place(land,'box',0xf3f2d9,i*.48,.001,z+(i%2===0?.24:-.24),.476,.016,.476);
  }
  for(let i=0;i<54;i++){
    const a=TAU*i/54,h=rand()*22+6,r=87+rand()*18,x=Math.cos(a)*r,z=Math.sin(a)*r;
    place(scene,'peak',i%3?0x537989:0x588f99,x,h*.34-1,z,13,h,15,a);
    if(i%3===0)place(scene,'peak',0xf1ffff,x,h*.68-.95,z,4.36,h*.32,5.08,a);
    if(i%2===0)place(scene,'rock',0xffffff,x*.75,20+rand()*21,z*.75,9,1.7,5,a);
  }
  // Waypoints in the air and floating lane buoys in the swimming zone.
  for(let i=0;i<9;i++){
    const z=12-i*7.5,y=5+Math.sin(.72*i)*1.8;
    place(air,'hoop',i%2?0xeb893d:0x43cbb7,0,y,z,2.15,2.15,2.15);
  }
  for(let i=-13;i<=13;i++)for(const s of [-1,1]){
    place(sea,'taper',i%2?0xffab5b:0xec6254,s*3,.83,i*4,.34,.8,.34);
    place(sea,'cyl',0xfdf6e6,s*3,1.04,i*4,.28,.14,.28);
  }
  place(sea,'disc',0x6bb8ad,0,-2.62,0,66,.2,66);
  for(let i=0;i<640;i++){
    const x=rand()*124-62,z=rand()*124-62;
    place(ocean,'box',i%3?0x78d5d4:0xd9fbf5,x,0,z,rand()*1.5+.22,.013,.032,rand()*.45);
  }
  const water=new T.Mesh(new T.PlaneGeometry(360,360),new T.MeshPhongMaterial({
    color:0x138da2,transparent:true,opacity:.66,shininess:27,depthWrite:false,side:T.DoubleSide
  }));
  water.rotation.x=-Math.PI*.5;ocean.add(water);
  const surface=new T.MeshLambertMaterial({flatShading:true});
  for(const {parent,kind,items} of batches.values()){
    const batch=new T.InstancedMesh(geos[kind],surface,items.length);
    items.forEach(([matrix,color],i)=>{batch.setMatrixAt(i,matrix);batch.setColorAt(i,color)});
    parent.add(batch);
  }
  return (mode,t)=>{
    land.visible=mode!=='swim';sea.visible=mode==='swim';air.visible=mode==='fly';
    ocean.position.y=sea.visible?.92+.019*Math.cos(3*t):-1.08;
    ocean.position.x=.31*Math.sin(t*.8);ocean.position.z=.29*Math.cos(t*.56);
  };
}

function vehicle(){
  const car=new T.Group(),wheels=[],axles=[];
  const cube=new T.BoxGeometry(),cylinder=new T.CylinderGeometry(1,1,1,20);
  const materials=new Map();
  function part(parent,col,x,y,z,w,h,d,geo=cube){
    if(!materials.has(col))materials.set(col,new T.MeshStandardMaterial({color:col,roughness:.7,metalness:.1}));
    const m=new T.Mesh(geo,materials.get(col));
    m.position.set(x,y,z);m.scale.set(w,h,d);parent.add(m);return m
  }
  const ink=0x172b37,orange=0xe87032,cream=0xffdb9c;
  part(car,ink,0,.30,.15,1.19,.17,2.16);
  part(car,orange,0,.51,1.02,1.24,.33,.72).rotation.x=.095;
  part(car,cream,0,.687,.997,.27,.02,.72).rotation.x=.095;
  part(car,ink,0,.28,1.4,1.52,.14,.16);
  part(car,orange,0,.54,-.58,1.3,.44,.47);
  part(car,ink,0,.83,-.257,.78,.85,.155).rotation.x=-.14;
  part(car,ink,0,.509,-.086,.81,.192,.54);
  part(car,ink,0,.70,.48,.066,.52,.06).rotation.x=-.37;
  part(car,ink,0,.91,.39,1,1,1,new T.TorusGeometry(.205,.028,8,24)).rotation.x=-.32;
  part(car,orange,0,.91,.39,.39,.055,.04);
  part(car,ink,0,1.04,-.77,1.6,.094,.36).rotation.x=-.13;
  for(const s of [-1,1]){
    part(car,orange,s*.57,.53,.172,.18,.4,1.1);
    part(car,cream,s*.57,.67,.172,.19,.055,1.1);
    part(car,0xfffcdd,s*.44,.49,1.384,.22,.123,.036);
    part(car,0xfe484c,s*.428,.58,-.822,.29,.07,.03);
    part(car,ink,s*.48,.84,-.74,.061,.4,.1);
    for(const z of [-.51,1]){
      const axle=new T.Group(),hub=new T.Group();
      axle.position.set(.752*s,.32,z);axle.add(hub);car.add(axle);
      if(z>0)axles.push(axle);
      part(hub,0x151f2c,0,0,0,.322,.265,.322,cylinder).rotation.z=Math.PI/2;
      part(hub,0xe5e2c8,0,0,0,.196,.275,.196,cylinder).rotation.z=Math.PI/2;
      for(let j=0;j<3;j++)part(hub,ink,s*.139,0,0,.014,.32,.045).rotation.x=Math.PI*j/3;
      wheels.push(hub);
    }
  }
  return {car,roll:(distance,steer)=>{
    wheels.forEach(w=>w.rotation.x+=distance/.322);
    axles.forEach(w=>w.rotation.y=steer)
  }};
}

const strikeClips={punch:{G:'punch_left',D:'punch_right'},kick:{G:'kick_left',D:'kick'}};
/** A local playground. No scene object supplied by the editor is disposed here. */
export function openConsole({host,model,clips,onExit,combat={punch:'GDGD',kick:'GDGD'},onCombat}){
  const renderer=new T.WebGLRenderer({antialias:true,powerPreference:'low-power'});
  host.innerHTML='<div class="vc-over"><div class="vc-top">'+
    '<button data-back aria-label="Retour au studio">'+icon('back')+'</button>'+
    '<div class="vc-status"><span data-state>Repos</span><span data-speed>0 km/h</span></div>'+
    '<button data-camera aria-label="Changer de vue">'+icon('orbit')+'</button>'+
    '<button data-gestures>'+icon('more')+'Gestes</button></div>'+
    '<div class="vc-nav" aria-label="Situation">'+modes.map(([id,text])=>'<button data-mode="'+id+'">'+icon(id)+text+'</button>').join('')+'</div>'+
    '<div class="vc-hint" hidden></div><div class="vc-foot">'+
    '<div data-pad role="group" aria-label="Joystick de déplacement">'+
    '<svg viewBox="0 0 100 100"><path d="M44 11l6-6 6 6m33 33 6 6-6 6M44 89l6 6 6-6M11 44l-6 6 6 6"/></svg><div data-puck></div></div>'+
    '<div class="vc-actions"></div></div></div>'+
    '<div hidden class="vc-sheet"><div class="vc-sheet-body" role="dialog" aria-modal="true" aria-label="Tester un geste">'+
    '<div class="vc-sheet-top"><strong>Tester un geste</strong><button data-close aria-label="Fermer">'+icon('close')+'</button></div>'+
    '<p>Choisis un mouvement à jouer à pied. Déplace-toi pour reprendre le contrôle.</p>'+
    '<div class="vc-grid"></div><button data-reset>Revenir au départ</button>'+
    '<p>Une pression joue un coup. Maintiens pour enchaîner. La lettre surlignée indique le prochain côté (G gauche, D droit).</p>'+
    '<p>Clavier · X poing, B pied, C accroupi, V esquive, flèches ou ZQSD pour bouger, Maj pour accélérer, espace pour sauter ou freiner, E et C pour la hauteur.</p></div></div>';
  host.prepend(renderer.domElement);
  const $=s=>host.querySelector(s),all=s=>[...host.querySelectorAll(s)];
  const pad=$('[data-pad]'),puck=$('[data-puck]'),sheet=$('.vc-sheet'),hint=$('.vc-hint');
  const scene=new T.Scene(),camera=new T.PerspectiveCamera(47,1,.05,320),world=buildWorld(scene);
  const {car,roll}=vehicle(),base=new T.Group(),pose=new T.Group(),anchor=new T.Group();
  scene.add(base);base.add(pose,car);pose.add(anchor);anchor.add(model);
  model.updateWorldMatrix(true,true);
  const box=new T.Box3().setFromObject(model),center=box.getCenter(new T.Vector3());
  const scale=1.8/Math.max(.00001,box.max.y-box.min.y);
  anchor.scale.setScalar(scale);anchor.position.set(-center.x*scale,-box.min.y*scale,-center.z*scale);
  const shade=new T.Mesh(new T.CircleGeometry(.5,24),new T.MeshBasicMaterial({color:0x142331,transparent:true,opacity:.34,depthWrite:false}));
  shade.rotation.x=-Math.PI/2;scene.add(shade);
  model.traverse(o=>{if(o.isSkinnedMesh)o.frustumCulled=false});
  const mixer=new T.AnimationMixer(model),bank=new Map(clips.map(c=>[c.name,c]));
  const keys=new Set(),holds=new Map(),unlisten=[];
  const on=(obj,name,fn,opts)=>{obj.addEventListener(name,fn,opts);unlisten.push(()=>obj.removeEventListener(name,fn,opts))};
  let raf=0,last=0,elapsed=0,disposed=false,suspended=false,manualPause=false,configuring=false;
  let mode='foot',name='',action=null,special=null,crouching=false,landing=false;
  let heading=0,orbit=0,pitch=.185,speed=0,altitude=0,steer=0,cameraLock=0;
  let stickId=null,lookId=null,mx=0,my=0,px=0,py=0,hintEnd=0;
  function notify(s,seconds=2.8){hint.hidden=false;hint.textContent=s;hintEnd=elapsed+seconds}
  function resize(){
    const w=host.clientWidth,h=host.clientHeight;
    if(!w||!h||disposed)return;
    renderer.setPixelRatio(Math.min(window.devicePixelRatio||1,1.65,Math.sqrt(1000000/(w*h))));
    renderer.setSize(w,h,false);camera.aspect=w/h;
    camera.fov=w<h?48:44;camera.updateProjectionMatrix()
  }
  const observer=typeof ResizeObserver==='function'?new ResizeObserver(resize):null;
  if(observer)observer.observe(host);on(window,'resize',resize);resize();
  function use(id,once=false,restart=false){
    if(id===name&&!restart)return;
    const c=bank.get(id)||bank.get('idle')||clips[0];
    if(!c)return;
    const next=mixer.clipAction(c),previous=action;
    next.reset().setLoop(once?T.LoopOnce:T.LoopRepeat,once?1:Infinity);
    next.clampWhenFinished=once;next.setEffectiveTimeScale(1).setEffectiveWeight(1).play();
    if(previous&&previous!==next){previous.fadeOut(.105);next.fadeIn(.105)}
    name=c.name;action=next;$('[data-state]').textContent=LABELS[name]||name;
  }
  function perform(id){
    if(!bank.has(id)){notify('Ce mouvement n’est pas disponible.');return}
    const loop=cyclic.has(id);
    crouching=false;
    const hold=loop||['sit','kneel','defeat'].includes(id);
    special={id,left:hold?Infinity:bank.get(id).duration,rest:hold};
    use(id,!loop,true);
  }
  const cursor={punch:0,kick:0},queue=[];
  function sequence(kind){
    return /^[GD]{2,8}$/.test(combat[kind])?combat[kind]:'GDGD';
  }
  function showNext(kind){
    const b=$('[data-op="'+kind+'"]');
    if(!b)return;
    const series=sequence(kind),next=cursor[kind],line=b.querySelector('small');
    b.disabled=[...series].some(side=>!bank.has(strikeClips[kind][side]));
    b.setAttribute('aria-label',(kind==='punch'?'Poing':'Pied')+(series[next]==='G'?' gauche':' droit'));
    line.toggleAttribute('data-long',series.length>6);
    line.innerHTML=[...series].map((s,i)=>i===next?'<b>'+s+'</b>':s).join(' ');
  }
  function strike(kind){
    const series=sequence(kind),side=series[cursor[kind]],id=strikeClips[kind][side];
    if(!bank.has(id))return;
    const seriesId=kind==='punch'?'combo':'kick_combo',clip=bank.get(seriesId);
    if(clip){
      const beat=beatWindow(seriesId,series,cursor[kind],clip.duration);
      crouching=false;
      use(seriesId,true,true);
      action.time=beat.start;
      special={id,kind,left:beat.end-beat.start,until:beat.end};
      $('[data-state]').textContent=LABELS[id];
    }else{
      perform(id);special.kind=kind
    }
    cursor[kind]=(cursor[kind]+1)%series.length;
    showNext(kind);
  }
  function nextStrike(previous){
    if(queue.length)return queue.shift();
    const punch=down('punch')||keys.has('KeyX'),kick=down('kick')||keys.has('KeyB');
    if(punch&&kick)return previous==='punch'?'kick':'punch';
    return punch?'punch':kick?'kick':null;
  }
  function settings(){
    if(suspended||!onCombat)return;
    configuring=true;hint.hidden=true;visibility();
    const done=(changed=[])=>{
      if(disposed||!configuring)return;
      if(changed.length){
        special=null;cursor.punch=cursor.kick=0;
        name='';action=null;mixer.stopAllAction();
        for(const clip of changed){
          const old=bank.get(clip.name);
          if(old&&old!==clip)mixer.uncacheClip(old);
          bank.set(clip.name,clip);
        }
        showNext('punch');showNext('kick');
      }
      configuring=false;visibility();
    };
    try{onCombat(done)}catch(e){done();throw e}
  }
  function resetInput(){
    queue.length=0;
    keys.clear();holds.clear();mx=0;my=0;stickId=null;lookId=null;puck.style.transform='';
    all('.vc-pressed').forEach(el=>el.classList.remove('vc-pressed'));
  }
  function down(key){return keys.has(key)||[...holds.values()].includes(key)}
  function tap(id){
    hint.hidden=true;
    if(id==='foot'){
      if(mode==='fly'&&altitude>.1){landing=true;notify('Atterrissage…');return}
      switchMode('foot');return
    }
    if(mode!=='foot')return;
    if(strikeClips[id]){
      if(special?.kind||special?.id==='jump'){
        if(queue.length<4)queue.push(id);
      }else strike(id);
      return;
    }
    queue.length=0;
    if(id==='crouch'){
      if(!bank.has('crouch'))return;
      special=null;crouching=!crouching;
      if(crouching)use('crouch',true,true);
      return;
    }
    if(special?.id==='jump'&&special.left>.18)return;
    perform(id)
  }
  function switchMode(next,quiet=false){
    resetInput();mode=next;special=null;speed=0;steer=0;crouching=false;
    landing=false;cameraLock=0;altitude=mode==='fly'?3.5:0;
    heading=mode==='foot'?0:Math.PI;pitch=mode==='car'?.34:.18;orbit=0;
    car.visible=mode==='car';pose.position.set(0,0,0);pose.rotation.set(0,0,0);
    pose.scale.setScalar(mode==='car'?.96:1);
    all('[data-mode]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.mode===mode)));
    $('.vc-actions').innerHTML=pads[mode].map(([id,title])=>'<button data-op="'+id+'">'+
      (strikeClips[id]?'<span>'+icon(id)+title+'</span><small aria-hidden="true"></small>':icon(id)+title)+'</button>').join('');
    for(const b of all('[data-op]')){
      const op=b.dataset.op;
      if(op==='combat'){b.disabled=!onCombat;b.onclick=settings;continue}
      if(strikeClips[op])showNext(op);
      else if(mode==='foot'&&!bank.has(op))b.disabled=true;
      b.oncontextmenu=e=>e.preventDefault();
      b.onpointerdown=e=>{
        if(suspended||e.button!==0)return;
        e.preventDefault();b.setPointerCapture(e.pointerId);
        b.classList.add('vc-pressed');holds.set(e.pointerId,op);
        if(mode==='foot'||op==='foot')tap(op);
        else{hint.hidden=true;if(op==='up'||op==='down')landing=false}
      };
      b.onlostpointercapture=b.onpointercancel=b.onpointerup=e=>{
        holds.delete(e.pointerId);if(!down(op))b.classList.remove('vc-pressed')
      };
      b.onclick=e=>{if(e.detail===0)tap(op)}
    }
    use(({foot:'idle',car:'drive',fly:'hover',swim:'swim'})[mode],false,true);
    if(!quiet)notify(modes.find(([id])=>id===mode)[2]);
  }
  function drawer(open){
    resetInput();sheet.hidden=!open;last=0;
    if(open)$('[data-close]').focus();else{$('[data-gestures]').focus();schedule()}
  }
  $('.vc-grid').innerHTML=Object.keys(LABELS).filter(k=>bank.has(k)&&!['drive','fly','hover','swim'].includes(k))
    .map(k=>'<button data-clip="'+k+'">'+LABELS[k]+'</button>').join('');
  for(const b of all('[data-clip]'))b.onclick=()=>{
    drawer(false);switchMode('foot',true);heading=orbit;perform(b.dataset.clip);
    notify('Bouge pour reprendre la main.',1.8);
  };
  for(const b of all('[data-mode]'))b.onclick=()=>switchMode(b.dataset.mode);
  $('[data-gestures]').onclick=()=>drawer(true);
  $('[data-close]').onclick=()=>drawer(false);
  sheet.onclick=e=>{if(e.target===sheet)drawer(false)};
  $('[data-reset]').onclick=()=>{drawer(false);base.position.set(0,0,0);switchMode('foot')};
  $('[data-back]').onclick=()=>onExit();
  $('[data-camera]').onclick=()=>{
    orbit+=Math.PI;
    pitch=.19;cameraLock=mode==='car'?3:1.75;
  };
  function movePad(e){
    const r=pad.getBoundingClientRect(),radius=r.width*.31;
    const x=e.clientX-r.left-r.width/2,y=r.top+r.height/2-e.clientY;
    const len=Math.max(radius,Math.hypot(x,y));
    mx=x/len;my=y/len;
    puck.style.transform='translate('+(mx*radius)+'px,'+(-my*radius)+'px)'
  }
  pad.onpointerdown=e=>{
    if(stickId!==null||e.button!==0)return;
    hint.hidden=true;stickId=e.pointerId;pad.setPointerCapture(stickId);movePad(e)
  };
  pad.onpointermove=e=>{if(e.pointerId===stickId)movePad(e)};
  pad.onpointerup=pad.onpointercancel=pad.onlostpointercapture=e=>{
    if(e.pointerId===stickId){mx=my=0;stickId=null;puck.style.transform=''}
  };
  const surface=renderer.domElement;
  surface.onpointerdown=e=>{
    if(lookId!==null||e.button!==0)return;
    lookId=e.pointerId;surface.setPointerCapture(lookId);px=e.clientX;py=e.clientY;hint.hidden=true
  };
  surface.onpointermove=e=>{
    if(e.pointerId!==lookId)return;
    orbit-=(e.clientX-px)*.011;pitch=clamp(pitch+(e.clientY-py)*.007,.03,1.08);
    px=e.clientX;py=e.clientY;cameraLock=2.5
  };
  surface.onpointerup=surface.onpointercancel=surface.onlostpointercapture=e=>{if(e.pointerId===lookId)lookId=null};
  on(window,'keydown',e=>{
    if(disposed||suspended||e.altKey||e.ctrlKey||e.metaKey)return;
    if(e.code==='Escape'){
      e.preventDefault();if(!sheet.hidden)drawer(false);else onExit();return
    }
    if(!sheet.hidden)return;
    if(!e.repeat&&/^Digit[1-4]$/.test(e.code)){switchMode(modes[+e.code.slice(-1)-1][0]);return}
    if(e.code==='Space'||KEYMAP[e.code]||['KeyX','KeyB','KeyV'].includes(e.code)){
      e.preventDefault();if(e.repeat)return;hint.hidden=true;
      keys.add(e.code);landing=false;
      if(mode==='foot'){
        const id={Space:'jump',KeyC:'crouch',KeyX:'punch',KeyB:'kick',KeyV:'dodge'}[e.code];
        if(id)tap(id)
      }
    }
  });
  on(window,'keyup',e=>keys.delete(e.code));
  on(window,'blur',resetInput);
  const cardDir=new T.Vector3(),target=new T.Vector3();
  function update(dt){
    elapsed+=dt;cameraLock=Math.max(0,cameraLock-dt);
    if(elapsed>hintEnd)hint.hidden=true;
    const pressed=k=>down(k)||[...keys].some(c=>KEYMAP[c]===k);
    const x=clamp(mx+Number(pressed('right'))-Number(pressed('left')),-1,1);
    const y=clamp(my+Number(pressed('forward'))-Number(pressed('back')),-1,1);
    let intensity=Math.min(1,Math.hypot(x,y));
    if(intensity<.13)intensity=0;
    const sprint=pressed('speed');
    let vx=0,vz=0;
    if(mode==='car'){
      const throttle=pressed('down')?-1:pressed('gas')?1:y;
      const braking=pressed('brake')||keys.has('Space');
      const desired=braking?0:throttle*(throttle<0?6:sprint?19:12);
      speed=damp(speed,desired,braking?8:Math.abs(desired)<.05?1.7:2.4,dt);
      steer=damp(steer,-x*.49,9,dt);
      heading+=steer*clamp(speed,-5,5)*dt;
      vx=Math.sin(heading)*speed;vz=Math.cos(heading)*speed;
      roll(speed*dt,steer);
      if(cameraLock<=0&&lookId===null)orbit=angled(orbit,heading+Math.PI,4,dt);
    }else{
      const moving=intensity>0;
      const run=moving&&(sprint||intensity>.72);
      if(mode==='foot'){
        if(special){
          if(special.kind&&special.until)special.left=special.until-action.time;
          else special.left-=dt;
          if(special.left<=0||special.rest&&moving){
            if(special.until){action.time=special.until;action.paused=true}
            const kind=nextStrike(special.kind);special=null;
            if(kind)strike(kind);
          }
        }
        if(!special){
          const id=crouching?(moving?'crouch_walk':'crouch'):moving?(run?'run':'walk'):'idle';
          use(id,crouching&&!moving);
          if(crouching&&!moving&&action&&action.time>=action.getClip().duration*.47)action.paused=true;
        }
        const btn=$('[data-op=crouch]');
        if(btn)btn.setAttribute('aria-pressed',String(crouching));
        speed=intensity*(crouching?1.35:run?4.7:2.35);
        if(special){
          if(special.id==='dodge'||special.id==='roll')speed=3.0;
          else if(special.id!=='jump')speed=0
        }
      }else if(mode==='fly'){
        const dy=landing?-1.35:Number(pressed('up')||keys.has('Space'))-Number(pressed('down'));
        altitude=clamp(altitude+dy*dt*4.9,0,30);
        speed=intensity*(sprint?15:7.7);
        use(moving?'fly':'hover');
        if(altitude<=.02&&dy<0){switchMode('foot',true);perform('land');speed=0}
      }else{
        altitude=damp(altitude,pressed('up')?.24:pressed('down')?-.46:-.06,5,dt);
        speed=intensity*(sprint?3.9:1.98);
        if(action)action.timeScale=(!moving?.37:sprint?1.7:1)
      }
      if(moving)heading=angled(heading,orbit+Math.atan2(x,-y),16,dt);
      vx=Math.sin(heading)*speed;vz=Math.cos(heading)*speed;
    }
    const p=base.position;
    p.x+=vx*dt;p.z+=vz*dt;
    const r=Math.hypot(p.x,p.z);
    if(r>56){
      p.x*=55.9/r;p.z*=55.9/r;
      if(mode==='car')speed*=.2;
      if(hint.hidden)notify('Limite de la zone · Fais demi-tour.',1.7);
    }
    p.y=altitude;base.rotation.y=heading;pose.position.y=mode==='car'?-.025:0;
    shade.position.set(p.x,.025,p.z);shade.visible=mode!=='swim';
    shade.scale.set(mode==='car'?2.9:1,mode==='car'?2.4:.75,1);
    shade.material.opacity=.33/(1+Math.max(0,altitude)*.27);
    world(mode,elapsed);
    const isPortrait=camera.aspect<1;
    const range=mode==='car'?Math.max(4.7,3.26/camera.aspect):
      (mode==='fly'?4.8:mode==='swim'?3.55:3.85)*(isPortrait?1.1:1.04);
    const focusY=mode==='car'?.84:mode==='swim'?.82:mode==='fly'?1.1:1.0;
    target.set(p.x,(mode==='swim'?0:p.y)+focusY,p.z);
    cardDir.set(Math.sin(orbit)*Math.cos(pitch),Math.sin(pitch),Math.cos(orbit)*Math.cos(pitch));
    camera.position.copy(target).addScaledVector(cardDir,range);camera.lookAt(target);
    if(mode==='swim'&&camera.position.y<1.22)camera.position.y=1.22;
    const velocity=mode==='fly'?Math.round(altitude)+' m · ':'';
    const stats=velocity+Math.round(Math.abs(speed)*3.6)+' km/h';
    if($('[data-speed]').textContent!==stats)$('[data-speed]').textContent=stats;
    // Never let a slow frame start a second strike after the finger is lifted.
    if(special?.until&&action.time+dt>=special.until){
      action.time=special.until;action.paused=true
    }
    mixer.update(dt);
    renderer.render(scene,camera)
  }
  function frame(t){
    raf=0;
    if(disposed||suspended||!sheet.hidden)return;
    if(last&&t-last<31){schedule();return}
    const dt=last?Math.min(.085,(t-last)/1000):0;last=t;
    update(dt);schedule()
  }
  function schedule(){if(!disposed&&!suspended&&sheet.hidden&&!raf)raf=requestAnimationFrame(frame)}
  function visibility(){
    suspended=manualPause||configuring||document.hidden;
    if(suspended){cancelAnimationFrame(raf);raf=0;resetInput()}
    else{last=0;resize();schedule()}
  }
  on(document,'visibilitychange',visibility);
  function destroy(){
    if(disposed)return;
    disposed=true;cancelAnimationFrame(raf);
    if(observer)observer.disconnect();
    for(const off of unlisten)off();
    resetInput();mixer.stopAllAction();mixer.uncacheRoot(model);
    model.removeFromParent();
    const geometry=new Set(),materials=new Set();
    scene.traverse(o=>{
      if(o.isInstancedMesh)o.dispose();
      if(o.geometry)geometry.add(o.geometry);
      if(o.material)materials.add(o.material)
    });
    geometry.forEach(g=>g.dispose());materials.forEach(m=>m.dispose());
    renderer.dispose();renderer.forceContextLoss();host.replaceChildren()
  }
  try{switchMode('foot');update(0);visibility()}
  catch(e){destroy();throw e}
  return {destroy,pause(){if(!disposed){manualPause=true;visibility()}},resume(){if(!disposed){manualPause=false;visibility()}}}
}
