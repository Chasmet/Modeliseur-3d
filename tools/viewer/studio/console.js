import * as T from 'three';
import {t,localizeTree} from './i18n.js';

import {treeClips,isBiped,isMarine,isMechanical,profiles,baseProfile} from './profiles.js';
import {createTerrain} from './terrain.js';
import {createMounts,mountPads} from './mounts.js';
import {travelMenu} from './destinations.js';
import {guests,slots} from './park.js';
import {setupControls} from './controls.js';
import {canopy} from './canopy.js';
import {beatWindow,primateMetrics} from './motions.js';
import {animalStride} from './animal-motions.js';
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
  dodge_left:'M21 12H3m8-8-8 8 8 8',
  dodge_right:'M3 12h18m-8-8 8 8-8 8',
  attack_melee:'m13 2-9 12h7l-1 8 10-12h-8z',
  look:'M2 12Q12-4 22 12Q12 28 2 12M9 12a3 3 0 1 1 6 0 3 3 0 1 1-6 0',
  flap:'M2 5l6 2 4 8 4-8 6-2-2 7-8 7-8-7Z',
  glide:'M2 8l7 2 3 4 3-4 7-2M12 14v4',
  dodge:'M4 7h15m-4-4 4 4-4 4m5 6H5m4-4-4 4 4 4',
  gas:'M6 18l6-6 6 6M6 10l6-6 6 6',
  brake:'M8 6v12M16 6v12M2 12a10 10 0 1 0 20 0 10 10 0 1 0-20 0',
  down:'M12 3v17m-6-6 6 6 6-6',
  up:'M12 21V4m-6 6 6-6 6 6',
  tree:'M12 22V5M5 10l7-7 7 7h-3l5 6H3l5-6Z',
  bite:'M3 6l9 2 9-2-4 8-2-4-3 2-3-2-2 4zM5 16l7 3 7-3',
  claw:'M3 21Q5 10 13 3M9 21q2-9 9-16M15 21l6-11',
  tail_sweep:'M4 16q17 7 16-6Q19 3 13 6q-5 4 0 6M4 16l2-4m-2 4 4 4',
  swing:'M2 4h20M6 4l-2 12h10l4-12M3 20q10 3 18-5',
  hang:'M3 4h18M6 4v7l6 3 6-3V4m-6 10v7m-3-1 3-3 3 3',
  controls:'M3 5h18v14H3zM7 9h1m3 0h1m3 0h1M7 14h10',
  map:'M2 5l6-3 8 3 6-3v17l-6 3-8-3-6 3zm6-3v17m8-14v17',
  leave:'M10 4H4v16h6m-2-8h13m-5-5 5 5-5 5',
  touch:'M4 13l4 4 9-10m1 6v7H4V4h9',
  speed:'M6 6l6 6-6 6M13 6l6 6-6 6'
};
const iconAlias={takeoff:'fly',touchdown:'down',rear:'up',horse_kick:'kick',climb:'up',grab:'hang',drop:'down',brachiate:'swing',ground_slam:'punch',chest_beat:'punch',wing_slap:'flap',charge:'speed',air_strike:'attack_melee',talon_dive:'attack_melee'};
const icon=key=>'<svg aria-hidden="true" viewBox="0 0 24 24"><path d="'+(PATHS[key]||PATHS[iconAlias[key]]||PATHS.more)+'"/></svg>';
const allModes=[
  ['foot','À pied','Avance vers la barrière ou ouvre le plan des ateliers.'],
  ['tree','Arbres','Avance au joystick pour changer de prise. Grimper rejoint le tronc.'],
  ['car','Conduite','Dirige au joystick · Maintiens Accélérer pour avancer'],
  ['fly','Vol','Déplace-toi au joystick et ajuste la hauteur'],
  ['swim','Nage','Dirige la nage au joystick. Maintiens Plonger ou Remonter pour régler la profondeur.']
];
const layouts={
  foot:[['jump','Saut'],['speed','Sprint'],['punch','Poing'],['kick','Pied'],['crouch','Accroupi'],['combat','Coups']],
  tree:[['climb','Grimper'],['down','Descendre'],['swing','Balancer'],['hang','Suspendu'],['brachiate','Avancer'],['drop','Lâcher']],
  car:[['gas','Accélérer'],['brake','Frein'],['down','Reculer'],['speed','Turbo']],
  fly:[['up','Monter'],['down','Descendre'],['speed','Turbo'],['foot','Atterrir']],
  swim:[['speed','Sprint'],['down','Plonger'],['up','Remonter'],['foot','Au sol']]
};
const KEYMAP={
  KeyW:'forward',KeyZ:'forward',ArrowUp:'forward',KeyS:'back',ArrowDown:'back',
  KeyA:'left',KeyQ:'left',ArrowLeft:'left',KeyD:'right',ArrowRight:'right',
  ShiftLeft:'speed',ShiftRight:'speed',KeyE:'up',KeyC:'down',KeyR:'gas',KeyF:'brake'
};

const waterY=t=>.016*Math.cos(t*2.15);
function waterTrail(parent){
  // Droplets and ripples are emitted in world space, so turning leaves the
  // earlier part of the wake behind. Two reusable buffers, two draw calls.
  const rings=new T.InstancedMesh(new T.RingGeometry(.935,1,18,1,.46,2.1),
    new T.MeshBasicMaterial({color:0xbceeed,transparent:true,opacity:.37,depthWrite:false,side:T.DoubleSide}),42);
  const spray=new T.InstancedMesh(new T.SphereGeometry(1,6,4),
    new T.MeshBasicMaterial({color:0xe4fdff,transparent:true,opacity:.8,depthWrite:false}),68);
  for(const batch of [rings,spray]){
    batch.instanceMatrix.setUsage(T.DynamicDrawUsage);
    batch.frustumCulled=false;batch.renderOrder=2;batch.count=0;parent.add(batch);
  }
  const particles=[],tmp=new T.Object3D();
  let next=0,phase=0;
  function emit(x,y,z,angle,v,side,burst,bubble=false){
    const age=0;
    if(!bubble){
      const offset=Math.sin(phase*1.9+side);
      particles.push({x,y,z,age,angle,side,v,offset,ring:true});
      if(v>.12)for(let i=0;i<3;i++){
        const a=i*1.97+phase+side;
        particles.push({x:x+.05*Math.sin(a),z:z+.06*Math.cos(a),age,
          dx:.24*Math.cos(angle)*side+.12*Math.sin(a),
          dz:-.24*Math.sin(angle)*side+.12*Math.cos(a),life:.42+.22*Math.sin(2*a)});
      }
    }
    const n=burst?5:1;
    for(let i=0;i<n;i++){
      const a=i*2.4+phase;
      particles.push({x,y,z,age,dx:Math.sin(a)*.35,dz:Math.cos(a)*.35,
        vy:burst?1.1+.65*Math.cos(a*3):.76,bubble,ring:false})
    }
  }
  return (dt,time,p,heading,speed,depth,points)=>{
    if(!p){particles.length=0;next=0;rings.count=spray.count=0;return}
    const h=waterY(time),vx=Math.sin(heading),vz=Math.cos(heading);
    const underwater=depth>.31;
    next-=dt;
    if(next<=0){
      const v=Math.min(1,speed*.47);
      phase++;next=speed<.15?.63:.22-.085*v+.041*Math.cos(phase*1.7);
      for(const side of [-1,1]){
        const gap=.18+v*.11+.042*Math.sin(phase*2+side);
        const x=p.x-vx*.22+vz*gap*side,z=p.z-vz*.22-vx*gap*side;
        emit(x,h-depth,z,heading,v,side,false,underwater);
      }
    }
    for(const point of points){
      if(!underwater&&point.last>0&&point.pos.y<h&&speed>.25&&time>point.ready){
        emit(point.pos.x,h,point.pos.z,heading,.55,point.side,true);
        point.ready=time+.26;
      }
      point.last=point.pos.y-h;
    }
    let nr=0,ns=0,live=0;
    for(const b of particles){
      const a=b.age+=dt;
      if(b.ring){
        const u=a/(.91+.24*b.offset);
        if(u>1||nr>=42)continue;
        const lateral=b.side*a*b.v*.48;
        tmp.position.set(b.x+Math.cos(b.angle)*lateral,h+.047,b.z-Math.sin(b.angle)*lateral);
        tmp.rotation.set(-Math.PI/2,b.angle-b.side*1.18+b.offset*.41,0,'YXZ');
        const s=(.044+u*(.65+.13*b.offset))*(1-u*u);
        tmp.scale.set(s*.62,s,1);tmp.updateMatrix();
        rings.setMatrixAt(nr++,tmp.matrix);
      }else if(b.life){
        if(a>=b.life||ns>=68)continue;
        tmp.position.set(b.x+b.dx*a,h+.032,b.z+b.dz*a);
        tmp.scale.setScalar(.021*(1-a/b.life));tmp.updateMatrix();
        spray.setMatrixAt(ns++,tmp.matrix);
      }else{
        const y=b.y+a*(b.vy-(b.bubble?0:4.9*a));
        if((b.bubble?y>=h||a>2.6:y<h-.034)||ns>=68)continue;
        tmp.position.set(b.x+b.dx*a,y,b.z+b.dz*a);tmp.scale.setScalar(b.bubble?.024:.014);
        tmp.updateMatrix();spray.setMatrixAt(ns++,tmp.matrix);
      }
      particles[live++]=b;
    }
    particles.length=live;
    rings.count=nr;spray.count=ns;
    rings.instanceMatrix.needsUpdate=spray.instanceMatrix.needsUpdate=true
  }
}

// The original free-driving kart remains available alongside the parked fleet.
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
export function openConsole({host,model,clips,onExit,load,combat={punch:'GDGD',kick:'GDGD'},onCombat,profile='human',labels=LABELS,loops=cyclic,bones=[]}){
  const marine=isMarine(profile),pilot=isMechanical(profile),biped=isBiped(profile);
  const animal=!biped;
  const winged=animal&&['bird','dragon'].includes(profile);
  const ape=profile==='ape';
  const airAttack=profile==='bird'?'talon_dive':'air_strike';
  const modes=pilot?[]:marine?[['swim','En immersion','Explore le lac. Plonge ou remonte avec les deux flèches.']]:allModes.filter(([id])=>id==='tree'?ape:!animal||(id!=='car'&&(id!=='fly'||winged)))
    .map(([id,title,help])=>[id,animal&&id==='foot'?'Au sol':title,help]);
  const pads={...layouts};
  const common=[['jump','Saut'],['speed','Sprint']];
  for(const [kind,pad] of Object.entries(mountPads))pads['r-'+kind]=pilot?pad.filter(([k])=>k!=='leave'):pad;
  if(marine){
    const unique=['fan','prowl','spin','sound','jet','tuck','coil'].find(id=>labels[id]);
    pads.swim=[['up','Remonter'],['down','Plonger'],['speed','Sprint'],['attack_melee',labels.attack_melee],
      ['dodge_left','Esquive G'],['dodge_right','Esquive D']];
    if(unique)pads.swim.push([unique,labels[unique]])
  }else if(animal&&!pilot){
    const hits={
      horse:[['rear','Cabrer'],['horse_kick','Ruade'],['eat','Brouter']],
      quad:[['attack_melee','Bondir'],['bite','Mordre'],['claw','Patte']],
      beast:[['claw','Griffer'],['charge','Charger'],['bite','Mordre']],
      bird:[['attack_melee','Bec'],['wing_slap','Coup d’aile'],['look','Observer']],
      dragon:[['attack_melee','Bondir'],['bite','Mordre'],['tail_sweep','Queue']]
    };
    pads.foot=[...common,...hits[profile],['crouch','Baisser']]
  }
  if(ape)pads.foot=[...common,['attack_melee','Gifle'],['ground_slam','Frapper le sol'],['chest_beat','Torse'],['grab','Accrocher']];
  if(winged)pads.fly=[...layouts.fly,['glide','Planer'],['flap','Battre'],[airAttack,profile==='bird'?'Piqué des serres':'Assaut aérien']];
  if(!animal)pads.swim=[...layouts.swim,['stroke','Nage']];
  const renderer=new T.WebGLRenderer({antialias:true,powerPreference:'low-power'});
  host.innerHTML='<div class="vc-over"><div class="vc-top">'+
    '<button data-back aria-label="Retour au studio">'+icon('back')+'</button>'+
    '<div class="vc-status"><span data-state>Repos</span><span data-speed>0 km/h</span></div>'+
    '<button data-map aria-label="Sync Plan · Accès rapide">'+icon('map')+'</button>'+
    '<button data-camera aria-label="Changer de vue">'+icon('orbit')+'</button>'+
    '<button data-gestures>'+icon('more')+'Gestes</button></div>'+
    '<div class="vc-nav" aria-label="Situation">'+modes.map(([id,text])=>'<button data-mode="'+id+'">'+icon(id)+text+'</button>').join('')+'</div>'+
    '<div class="vc-hint" hidden></div><button hidden data-interact>'+icon('touch')+'<span></span></button><div class="vc-foot">'+
    '<div data-pad role="group" aria-label="Joystick de déplacement">'+
    '<svg viewBox="0 0 100 100"><path d="M44 11l6-6 6 6m33 33 6 6-6 6M44 89l6 6 6-6M11 44l-6 6 6 6"/></svg><div data-puck></div></div>'+
    '<div class="vc-actions"></div></div></div>'+
    '<div hidden class="vc-sheet"><div class="vc-sheet-body" role="dialog" aria-modal="true" aria-label="Tester un geste">'+
    '<div class="vc-sheet-top"><strong>Tester un geste</strong><button data-close aria-label="Fermer">'+icon('close')+'</button></div>'+
    '<div class="vc-tabs"><button data-moves>'+icon('more')+'Gestes</button><button data-keys>'+icon('controls')+'Touches</button></div>'+
    '<div data-destinations hidden></div>'+
    '<div data-custom hidden></div><div data-list>'+
    '<p>Choisis un geste. Les commandes changent selon ton personnage.</p>'+
    '<div class="vc-grid"></div><button data-reset>Revenir au départ</button>'+
    (animal?'':'<p>Maintiens Poing ou Pied pour enchaîner. La lettre surlignée indique le prochain côté du personnage.</p>')+
    '<p>← et → esquivent à gauche et à droite de l’écran. Avec le clavier, combine V et une flèche.</p>'+
    '<p>Clavier · '+(animal?'X attaque':'X poing, B pied')+', C pour se baisser, flèches ou ZQSD pour bouger, Maj pour accélérer, espace pour sauter, E et C pour la hauteur.</p></div></div></div>';
  localizeTree(host);
  host.prepend(renderer.domElement);
  const $=s=>host.querySelector(s),all=s=>[...host.querySelectorAll(s)];
  $('.vc-nav').style.setProperty('--modes',modes.length);
  const pad=$('[data-pad]'),puck=$('[data-puck]'),sheet=$('.vc-sheet'),hint=$('.vc-hint');
  const controls=setupControls(host,profile,pads,renderPad);
  const scene=new T.Scene(),camera=new T.PerspectiveCamera(47,1,.05,320);
  const terrain=createTerrain(scene),trail=waterTrail(scene);
  let fleet,visitors,terrainAction=null,manualJump=false,prompt='',nearRide='',ready=false;
  const interact=$('[data-interact]'),destinations=$('[data-destinations]');
  const stateLabel=$('[data-state]'),statusLabel=$('[data-speed]');
  const riding=()=>mode.startsWith('r-');
  const map=$('[data-map]');
  map.title=t('Sync Plan · Accès rapide');
  const currentTitle=()=>t(riding()?profiles[mode.slice(2)].title:modes.find(([id])=>id===mode)?.[1]||'Manette');
  const {car,roll}=vehicle(),base=new T.Group(),pose=new T.Group(),anchor=new T.Group();
  scene.add(base);base.add(pose,car);pose.add(anchor);anchor.add(model);
  model.updateWorldMatrix(true,true);
  const box=new T.Box3().setFromObject(model),center=box.getCenter(new T.Vector3());
  const size=box.getSize(new T.Vector3()),span=Math.max(size.z,size.x,.00001);
  const scale=animal?Math.min(1.64/Math.max(.00001,size.y),2.62/span):1.8/Math.max(.00001,size.y);
  const height=size.y*scale;
  const strides={};
  if(animal&&!marine&&!pilot&&bones.length)for(const id of ['walk','run','sprint'])strides[id]=animalStride(id,bones,baseProfile(profile))*scale;
  anchor.scale.setScalar(scale);anchor.position.set(-center.x*scale,-box.min.y*scale,-center.z*scale);
  const metrics=ape?primateMetrics(bones):null;
  const trees=ape?canopy(scene,metrics,scale,anchor):null;
  if(ape)for(const id of ['walk','run','sprint','crouch_walk'])strides[id]=metrics[id]*scale;
  const shade=new T.Mesh(new T.CircleGeometry(.5,24),new T.MeshBasicMaterial({color:0x142331,transparent:true,opacity:.34,depthWrite:false}));
  shade.rotation.x=-Math.PI/2;scene.add(shade);
  const joints=new Map();
  model.traverse(o=>{
    if(!o.isSkinnedMesh)return;
    o.frustumCulled=false;
    o.skeleton.bones.forEach((b,i)=>joints.set(bones[i]?.name||b.name,b))
  });
  const shoulderPair=['UpperArm_L','UpperArm_R'].map(key=>joints.get(key)).filter(Boolean);
  const waterAnchors=animal?[joints.get('Chest')].filter(Boolean):shoulderPair;
  const contacts=[];
  for(const name of animal?['ForePaw','HindPaw']:['Hand','Foot']){
    for(const side of [-1,1]){
      const joint=joints.get(name+(side===1?'_L':'_R'));
      if(joint)contacts.push({joint,side,pos:new T.Vector3(),last:0,ready:0})
    }
  }
  const mixer=new T.AnimationMixer(model),bank=new Map(clips.map(c=>[c.name,c]));
  const keys=new Set(),holds=new Map(),unlisten=[];
  const on=(obj,name,fn,opts)=>{obj.addEventListener(name,fn,opts);unlisten.push(()=>obj.removeEventListener(name,fn,opts))};
  let raf=0,last=0,elapsed=0,disposed=false,suspended=false,manualPause=false,configuring=false;
  let mode=pilot?'r-'+profile:marine?'swim':'foot',name='',action=null,special=null,crouching=false,landing=false;
  let heading=0,orbit=0,pitch=.185,speed=0,altitude=0,steer=0,cameraLock=0;
  let depth=0,stroke='swim',bankAngle=0,waterOffset=0,range=0,lastDodge=1;
  let dodgeHint=0,immersed=false,fast=false,airMove=null,airChoice='';
  const ease=(t,a,b)=>T.MathUtils.smoothstep(t,a,b);
  const followLag=new T.Vector3();
  let stickId=null,lookId=null,mx=0,my=0,px=0,py=0,hintEnd=0;
  function notify(s,seconds=2.8){hint.hidden=false;hint.textContent=t(s);hintEnd=elapsed+seconds}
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
    if(previous&&previous!==next){
      const match=strides[name]&&strides[id];
      if(match)next.time=previous.time/previous.getClip().duration*c.duration;
      const blend=mode==='swim'?.31:mode==='tree'?.22:winged&&mode==='fly'?.18:match?.155:.105;
      previous.fadeOut(blend);next.fadeIn(blend)
    }
    name=c.name;action=next;$('[data-state]').textContent=t(labels[name]||name);
  }
  function perform(id){
    if(!bank.has(id)){notify('Ce mouvement n’est pas disponible.');return}
    const loop=loops.has(id);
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
    b.setAttribute('aria-label',t(kind==='punch'?(series[next]==='G'?'Poing gauche':'Poing droit'):(series[next]==='G'?'Pied gauche':'Pied droit')));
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
      $('[data-state]').textContent=t(labels[id]);
    }else{
      perform(id);special.kind=kind
    }
    cursor[kind]=(cursor[kind]+1)%series.length;
    showNext(kind);
  }
  function nextStrike(previous){
    if(animal)return null;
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
    queue.length=0;fast=false;
    $('[data-op=speed]')?.setAttribute('aria-pressed','false');
    keys.clear();holds.clear();mx=0;my=0;stickId=null;lookId=null;puck.style.transform='';
    all('.vc-pressed').forEach(el=>el.classList.remove('vc-pressed'));
  }
  function down(key){return keys.has(key)||[...holds.values()].includes(key)}
  function pressed(key){
    if(down(key))return true;
    for(const code of keys)if(KEYMAP[code]===key)return true;
    return false
  }
  const sideways=()=>clamp(mx+Number(pressed('right'))-Number(pressed('left')),-1,1);
  function evade(dir){
    if(special?.dodge||special?.id==='jump'&&special.left>.18)return;
    // The local +X axis denotes the character's left. The controls instead
    // use screen left/right, including after a camera reversal.
    const facing=Math.cos(heading-orbit);
    const left=dir*facing>0;
    const id=left?'dodge_left':'dodge_right';
    if(!bank.has(id))return;
    queue.length=0;lastDodge=dir;
    perform(id);
    special.dodge={duration:special.left,distance:0,dir,angle:orbit};
    $('[data-state]').textContent=dir<0?t('← Esquive'):t('Esquive →');
  }
  function showDodge(dir){
    if(dodgeHint===dir)return;
    dodgeHint=dir;
    for(const b of all('.vc-dodge button'))b.classList.toggle('vc-dir',
      dir!==0&&b.dataset.op===(dir<0?'dodge_left':'dodge_right'));
  }
  function showStroke(){
    const b=$('[data-op=stroke]');if(!b)return;
    const brasse=stroke==='breaststroke';
    b.setAttribute('aria-label',brasse?t('Passer au crawl'):t('Passer à la brasse'));
    b.innerHTML='<span class="'+(brasse?'':'vc-active')+'">'+t('Crawl')+'</span><span class="'+(brasse?'vc-active':'')+'">'+t('Brasse')+'</span>';
  }
  function context(label='',kind=''){
    if(prompt===label&&nearRide===kind)return;
    prompt=label;nearRide=kind;interact.hidden=!label;
    interact.querySelector('span').textContent=t(label);
    if(label)hint.hidden=true
  }
  interact.onclick=()=>{
    if(suspended||mode!=='foot')return;
    if(nearRide){fleet?.enter(nearRide);return}
    if(terrain.interact()){special=null;queue.length=0;crouching=false;hint.hidden=true}
  };
  function tap(id){
    hint.hidden=true;
    if((mode==='foot'||marine||riding()&&mode==='r-horse')&&id==='speed'){
      if(controls.opts.latch){
        fast=!fast;$('[data-op=speed]').setAttribute('aria-pressed',String(fast))
      }
      return
    }
    if(riding()){fleet?.tap(id);return}
    if(marine){
      if(!['up','down','speed'].includes(id)&&bank.has(id))perform(id);
      return
    }
    if(mode==='foot'&&terrainAction?.locked){
      if(id==='jump'&&terrainAction.context)terrain.interact();
      return
    }
    if(mode==='foot'&&id==='jump'){
      manualJump=true;special=null;queue.length=0;crouching=false;return
    }
    if(ape&&mode==='foot'&&id==='grab'){switchMode('tree');return}
    if(mode==='tree'){trees.choose(id);return}
    if(mode==='fly'&&winged&&id===airAttack){
      if(!airMove&&!landing)beginAir(airAttack);
      else if(airMove?.id==='takeoff'&&!landing)airChoice=airAttack;
      return
    }
    if(id==='foot'){
      if(mode==='fly'&&(winged||altitude>.1)){landing=true;airChoice='';notify('Atterrissage…');return}
      switchMode('foot');return
    }
    if(mode==='swim'&&id==='stroke'){
      stroke=stroke==='swim'?'breaststroke':'swim';showStroke();
      notify(stroke==='swim'?'Crawl · avance pour nager':'Brasse · avance pour nager',1.45);
      return
    }
    if(mode!=='foot')return;
    if(id==='dodge'||id==='dodge_left'||id==='dodge_right'){
      const x=sideways();
      evade(id==='dodge_left'?-1:id==='dodge_right'?1:Math.abs(x)>.17?Math.sign(x):lastDodge);
      return
    }
    if(animal&&special&&!special.rest&&!special.dodge&&special.id!=='jump'&&id!=='crouch'){
      if(queue.length<2)queue.push(id);
      return
    }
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
  function beginAir(id){
    use(id,true,true);
    airMove={id,start:altitude,duration:action.getClip().duration};
  }
  function setSpawn(key){
    const spot=terrain.spawns[key]||terrain.spawns.start;
    base.position.set(spot.x,Math.max(0,terrain.ground(spot.x,spot.z)),spot.z);
    heading=spot.heading;orbit=heading+Math.PI;range=0;
    base.rotation.y=heading;followLag.set(0,0,0)
  }
  function ridingChanged(kind){
    if(disposed)return;
    terrain.reset();context();manualJump=false;terrainAction=null;
    resetInput();special=null;speed=altitude=0;crouching=false;cameraLock=0;
    mode=kind?'r-'+kind:'foot';trees?.hide();car.visible=false;
    heading=base.rotation.y;pitch=kind?.26:.18;
    orbit=heading+Math.PI;
    $('.vc-nav').hidden=!!kind;
    all('[data-mode]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.mode===mode)));
    renderPad();
    if(kind)notify('Dirige au joystick · '+(kind==='horse'?'Maintiens Galop':kind==='dragon'?'Décoller pour voler':'Accélère pour avancer'),2)
  }
  function switchMode(next,quiet=false){
    if(!modes.some(([id])=>id===next))return;
    context();terrain.reset();manualJump=false;terrainAction=null;
    if(fleet?.active){if(pilot)return;fleet.reset()}
    const prevMode=mode;
    const takeOff=mode==='foot'&&winged&&next==='fly',oldHeading=heading,oldOrbit=orbit;
    resetInput();mode=next;special=null;speed=0;steer=0;crouching=false;
    followLag.set(0,0,0);dodgeHint=0;depth=0;bankAngle=0;range=0;immersed=false;
    waterOffset=waterY(elapsed)-height*(animal?.6:.78);
    contacts.forEach(c=>{c.last=0;c.ready=0});
    trees?.hide();landing=false;airMove=null;airChoice='';cameraLock=0;
    altitude=mode==='fly'&&!winged?3.5:0;
    heading=Math.PI;pitch=mode==='car'?.34:mode==='swim'?.57:animal?.26:.18;
    orbit=mode==='tree'?-2.37:0;
    if(takeOff){heading=oldHeading;orbit=oldOrbit}
    if(mode==='swim'){
      if(!terrain.water(base.position.x,base.position.z))setSpawn('water');
      if(marine){depth=3.1;pitch=.12;waterOffset=-height*.5}
    }else if(mode!=='fly'&&terrain.water(base.position.x,base.position.z))setSpawn('start');
    if(mode==='car'&&prevMode!=='car')setSpawn('runway');
    if(mode==='tree')setSpawn('start');
    if(mode==='foot'&&prevMode==='tree')base.position.y=terrain.ground(base.position.x,base.position.z);
    if(mode==='tree'){
      base.position.z=clamp(base.position.z,-40,40);
      base.position.x=clamp(base.position.x,-32,32);
      trees.enter(base.position)
    }
    car.visible=mode==='car';pose.position.set(0,0,0);pose.rotation.set(0,0,0);
    pose.scale.setScalar(mode==='car'?.96:1);
    all('[data-mode]').forEach(b=>b.setAttribute('aria-pressed',String(b.dataset.mode===mode)));
    renderPad();
    if(mode==='swim'||name.startsWith('swim')||name==='breaststroke'){
      mixer.stopAllAction();action=null;name=''
    }
    if(mode==='tree')use('grab',true,true);
    else if(mode==='fly'&&winged)beginAir('takeoff');
    else use(({foot:'idle',car:'drive',fly:'hover',swim:'swim_idle'})[mode],false,true);
    if(!quiet)notify(modes.find(([id])=>id===mode)[2]);
  }
  function renderPad(){
    const footMode=mode==='foot',actions=$('.vc-actions');
    $('.vc-sheet-top strong').textContent=t('Sync Manette')+' · '+currentTitle();
    actions.dataset.mode=mode;
    actions.innerHTML=controls.get(mode).map(([id,title])=>'<button data-op="'+id+'">'+
      (id==='stroke'?'':strikeClips[id]?'<span>'+icon(id)+title+'</span><small aria-hidden="true"></small>':icon(id)+title)+'</button>').join('')+
      (footMode?'<div class="vc-dodge"><button data-op="dodge_left" aria-label="Esquiver à gauche">'+icon('dodge_left')+'</button>'+
        '<button data-op="dodge" aria-label="Esquiver selon le joystick">Esquive</button>'+
        '<button data-op="dodge_right" aria-label="Esquiver à droite">'+icon('dodge_right')+'</button></div>':'');
    localizeTree(actions);
    showStroke();
    for(const b of all('[data-op]')){
      const op=b.dataset.op;
      if(op==='stroke'){
        b.onclick=e=>{
          // Touch chooses the tapped side. A keyboard click toggles styles.
          const r=b.getBoundingClientRect();
          if(!e.detail||(e.clientX>=r.left+r.width*.5)!==(stroke==='breaststroke'))tap(op);
        };
        continue
      }
      if(op==='combat'){b.disabled=!onCombat;b.onclick=settings;continue}
      if(strikeClips[op])showNext(op);
      else if(mode==='foot'&&op!=='dodge'&&op!=='speed'&&!bank.has(op))b.disabled=true;
      b.oncontextmenu=e=>e.preventDefault();
      b.onpointerdown=e=>{
        if(suspended||e.button!==0)return;
        e.preventDefault();b.setPointerCapture(e.pointerId);
        b.classList.add('vc-pressed');holds.set(e.pointerId,op);
        if(mode==='foot'||mode==='tree'||op==='foot'||op===airAttack||riding()||marine)tap(op);
        else{hint.hidden=true;if(op==='up'||op==='down')landing=false}
      };
      b.onlostpointercapture=b.onpointercancel=b.onpointerup=e=>{
        holds.delete(e.pointerId);if(!down(op))b.classList.remove('vc-pressed')
      };
      b.onclick=e=>{if(e.detail===0)tap(op)}
    }
  }
  function tab(custom){
    $('[data-custom]').hidden=!custom;$('[data-list]').hidden=custom;
    $('[data-keys]').setAttribute('aria-pressed',String(custom));
    $('[data-moves]').setAttribute('aria-pressed',String(!custom));
    if(custom)controls.open(mode);
    $('.vc-sheet-body').scrollTop=0
  }
  $('[data-keys]').onclick=()=>tab(true);
  $('[data-moves]').onclick=()=>tab(false);
  function drawer(open,plan=false){
    resetInput();sheet.hidden=!open;last=0;
    if(open){
      destinations.hidden=!plan;
      $('.vc-tabs').hidden=plan;
      $('.vc-sheet-top strong').textContent=plan?t('Sync Plan · Terrain'):t('Sync Manette')+' · '+currentTitle();
      tab(false);
      if(plan)$('[data-list]').hidden=true;
      else if(riding())tab(true);
      $('[data-moves]').disabled=riding();
      $('[data-close]').focus()
    }else{$('[data-gestures]').focus();schedule()}
  }
  $('.vc-grid').innerHTML=Object.keys(labels).filter(k=>bank.has(k)&&!['drive','fly','hover','swim','swim_idle','swim_dive','breaststroke'].includes(k))
    .map(k=>'<button data-clip="'+k+'">'+t(labels[k])+'</button>').join('');
  for(const b of all('[data-clip]'))b.onclick=()=>{
    drawer(false);
    const id=b.dataset.clip;
    if(marine){perform(id);notify('Déplace-toi pour reprendre la nage.',1.8);return}
    if(ape&&treeClips.includes(id)){
      if(mode!=='tree'||id==='grab')switchMode('tree');
      if(id!=='grab')trees.choose(id);
      return
    }
    if(winged&&['takeoff','touchdown','glide','flap',airAttack].includes(id)){
      if(mode!=='fly'||id==='takeoff')switchMode('fly');
      if(id==='touchdown')tap('foot');
      else if(id!== 'takeoff')airChoice=id;
      return
    }
    switchMode('foot',true);heading=orbit;
    if(id==='dodge_left'||id==='dodge_right')evade(id==='dodge_left'?1:-1);
    else if(id==='jump')tap(id);
    else perform(id);
    notify('Bouge pour reprendre la main.',1.8);
  };
  for(const b of all('[data-mode]'))b.onclick=()=>{
    const next=b.dataset.mode;
    if(next==='foot'&&mode==='fly'&&winged)tap('foot');
    else if(next==='foot'&&mode==='tree')tap('drop');
    else if(next!==mode)switchMode(next)
  };
  $('[data-map]').onclick=()=>drawer(true,true);
  function travel(key,help){
    drawer(false);
    if(pilot){fleet?.reset();orbit=0;range=0;notify(help);return}
    if(fleet?.active)fleet.reset();
    if(terrain.mounts[key])fleet?.park(key);
    switchMode(key==='water'?'swim':'foot',true);
    setSpawn(key);
    if(!ready&&terrain.mounts[key])notify('Sync Terrain · Préparation des montures…');
    else notify(help)
  }
  travelMenu(destinations,profile,terrain,travel);
  $('[data-gestures]').onclick=()=>drawer(true);
  $('[data-close]').onclick=()=>drawer(false);
  sheet.onclick=e=>{if(e.target===sheet)drawer(false)};
  $('[data-reset]').onclick=()=>{fleet?.reset();travel(marine?'water':'start','Retour au départ.')};
  $('[data-back]').onclick=()=>onExit();
  $('[data-camera]').onclick=()=>{
    if(special?.dodge)return;
    orbit+=Math.PI;
    pitch=mode==='swim'?.57:.19;cameraLock=mode==='car'?3:1.75;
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
    if(special?.dodge){px=e.clientX;py=e.clientY;return}
    orbit-=(e.clientX-px)*.011;pitch=clamp(pitch+(e.clientY-py)*.007,.03,1.08);
    px=e.clientX;py=e.clientY;cameraLock=2.5
  };
  surface.onpointerup=surface.onpointercancel=surface.onlostpointercapture=e=>{if(e.pointerId===lookId)lookId=null};
  on(window,'keydown',e=>{
    if(disposed||suspended||e.altKey||e.ctrlKey||e.metaKey)return;
    if(e.code==='KeyM'&&!e.repeat){drawer(sheet.hidden,true);return}
    if(e.code==='Escape'){
      e.preventDefault();if(!sheet.hidden)drawer(false);else onExit();return
    }
    if(!sheet.hidden)return;
    if(!e.repeat&&/^Digit[1-5]$/.test(e.code)){const key=modes[+e.code.slice(-1)-1];if(key)$('[data-mode="'+key[0]+'"]').click();return}
    if(e.code==='KeyT'&&!interact.hidden&&!e.repeat){interact.click();return}
    if(e.code==='Space'||KEYMAP[e.code]||['KeyX','KeyB','KeyV'].includes(e.code)){
      e.preventDefault();if(e.repeat)return;hint.hidden=true;
      keys.add(e.code);
      if(riding()&&e.code==='Space')tap(mode==='r-horse'?'jump':altitude>.1?'touchdown':'takeoff');
      if(marine&&e.code==='KeyX')tap('attack_melee');
      if(mode==='fly'&&winged&&e.code==='KeyX')tap(airAttack);
      if(mode==='tree'&&e.code==='Space')tap('drop');
      if(['KeyE','KeyC','Space'].includes(e.code))landing=false;
      if(mode==='foot'){
        const id={Space:'jump',KeyC:'crouch',KeyX:profile==='horse'?'horse_kick':animal||ape?'attack_melee':'punch',KeyB:ape?'ground_slam':animal?null:'kick',KeyV:'dodge'}[e.code];
        if(id)tap(id)
      }
    }
  });
  on(window,'keyup',e=>keys.delete(e.code));
  on(window,'blur',resetInput);
  const cardDir=new T.Vector3(),target=new T.Vector3(),sample=new T.Vector3();
  function floatBody(dt,p){
    // Use the animated shoulder line, not the height of the bind pose. The
    // torso changes height considerably from treading water to freestyle.
    let center=0;
    for(const bone of waterAnchors)center+=bone.getWorldPosition(sample).y-p.y;
    if(waterAnchors.length)center/=waterAnchors.length;
    else center=height*(animal?.6:name==='swim_idle'?.78:.49);
    const immersion=marine?0:animal?(profile==='bird'?-.095:.035)*height:.041;
    const goal=waterY(elapsed)-(marine?height*.5:center)-immersion;
    waterOffset=dt?damp(waterOffset,goal,23,dt):goal;
    p.y=waterOffset-depth;
    for(const contact of contacts)contact.joint.getWorldPosition(contact.pos)
  }
  function update(dt){
    elapsed+=dt;cameraLock=Math.max(0,cameraLock-dt);
    terrain.update(dt,elapsed,immersed,base.position);
    if(elapsed>hintEnd)hint.hidden=true;
    const x=sideways();
    const y=clamp(my+Number(pressed('forward'))-Number(pressed('back')),-1,1);
    let intensity=Math.min(1,Math.hypot(x,y));
    if(intensity<.13)intensity=0;
    const sprint=fast||pressed('speed');
    let vx=0,vz=0,slide=false;
    const p=base.position,oldX=p.x,oldZ=p.z;
    const ride=fleet?.update(dt,{x,y,sprint,pressed});
    if(ride){
      ({heading,speed,altitude}=ride);
      if(stateLabel.textContent!==t(ride.label))stateLabel.textContent=t(ride.label);
      if(cameraLock<=0&&lookId===null)orbit=angled(orbit,heading+Math.PI,4,dt)
    }else if(pilot){
      if(!ready){stateLabel.textContent=t('Préparation');return}
      stateLabel.textContent=t('Véhicule indisponible');return
    }else if(mode==='tree'){
      const state=trees.update(dt,Math.abs(y)>=Math.abs(x)?y:x,()=>action,use,p);
      if(state.done){switchMode('foot',true);heading=Math.PI;orbit=-1.14}
      else{
        altitude=state.height;speed=state.speed;
        if(!cameraLock&&lookId===null)orbit=angled(orbit,-2.37+1.02*(state.near||0),4,dt)
      }
    }else if(mode==='car'){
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
      if(mode==='foot'&&terrainAction?.locked){
        speed=intensity*2.35
      }else if(mode==='foot'){
        if(special?.dodge){
          const d=special.dodge;
          // Integrate an eased offset, not a velocity dependent on the frame
          // count. A shortened or retimed clip reaches the same destination.
          const phase=clamp(1-(special.left-dt)/d.duration,0,1);
          const f=clamp((phase-.035)/.895,0,1);
          const distance=1.48*f*f*(3-2*f),shift=d.dir*(distance-d.distance);
          const dx=Math.cos(d.angle)*shift,dz=-Math.sin(d.angle)*shift;
          d.distance=distance;p.x+=dx;p.z+=dz;slide=true;
          followLag.x+=dx*.45;followLag.z+=dz*.45;
          speed=dt?Math.abs(shift)/dt:0
        }
        showDodge(special?.dodge?.dir||(Math.abs(x)>.17?Math.sign(x):0));
        if(special){
          if(special.kind&&special.until)special.left=special.until-action.time;
          else special.left-=dt;
          if(special.left<=0||special.rest&&moving){
            if(special.until){action.time=special.until;action.paused=true}
            const kind=nextStrike(special.kind);special=null;
            if(kind)strike(kind);
            else if(animal&&queue.length)perform(queue.shift());
          }
        }
        if(!special){
          if(animal&&crouching&&moving)crouching=false;
          const id=crouching?(moving?'crouch_walk':'crouch'):moving?(sprint?'sprint':run?'run':'walk'):'idle';
          use(id,crouching&&!moving);
          if(crouching&&!moving&&action&&action.time>=action.getClip().duration*(animal?.96:.47))action.paused=true;
        }
        const btn=$('[data-op=crouch]');
        if(btn)btn.setAttribute('aria-pressed',String(crouching));
        if(!slide)speed=intensity*(crouching?1.35:sprint?7.4:run?4.7:2.35);
        if(!special&&!slide&&strides[name]>0){
          const rate=name==='walk'?.54+intensity*.89:name==='run'?.71+.48*intensity:.82+.33*intensity;
          action.timeScale=damp(action.timeScale,rate,14,dt);
          speed=strides[name]*action.timeScale/action.getClip().duration;
        }
        if(special&&!slide){
          if(special.id==='roll')speed=3.0;
          else if(special.id!=='jump')speed=0;
          if(animal&&profile!=='bird'&&special.id==='attack_melee'){
            const duration=action.getClip().duration,u=action.time/duration;
            speed=dt?strides.walk*(ease(u+dt/duration,.255,.664)-ease(u,.255,.664))/dt:0
          }
        }
      }else if(mode==='fly'&&winged){
        const vertical=Number(pressed('up')||keys.has('Space'))-Number(pressed('down'));
        if(!airMove&&landing&&altitude<=1.65)beginAir('touchdown');
        if(!airMove&&airChoice===airAttack){beginAir(airAttack);airChoice=''}
        if(airMove){
          const {id,start,duration}=airMove,u=clamp((action.time+dt)/duration,0,1);
          if(id==='takeoff'){
            altitude=3.5*ease(u,.235,1);
            speed=damp(speed,4*intensity*ease(u,.29,.88),6,dt)
          }else if(id==='touchdown'){
            altitude=start*(1-ease(u,0,.66));
            speed=damp(speed,0,6,dt)*(1-ease(u,.54,.67))
          }else{
            altitude=start-Math.max(0,Math.min(start-.53,3.8))*Math.sin(Math.PI*ease(u,0,1))**2;
            speed=damp(speed,4+6*Math.sin(Math.PI*u),9,dt)
          }
          if(u>=1){
            airMove=null;
            if(id==='touchdown'){
              const facing=heading,view=orbit;
              switchMode('foot',true);heading=facing;orbit=view
            }
          }
        }else{
          if(moving||pressed('flap')||pressed('glide')||vertical)airChoice='';
          const flap=pressed('flap')||airChoice==='flap',glide=!flap&&(pressed('glide')||airChoice==='glide');
          altitude=clamp(altitude+(landing?-5.25:vertical*4.5)*dt,1.05,30);
          if(altitude<=1.06&&vertical<0)landing=true;
          speed=damp(speed,landing?2.3:Math.max(glide?4.2:0,intensity*(sprint?15:7.7)),glide?1.95:4.7,dt);
          use(landing?'glide':flap?'flap':glide?'glide':speed>1.3?'fly':'hover');
          action.timeScale=damp(action.timeScale,glide?1:sprint?1.22:vertical>0?1.13:1,6,dt)
        }
        if(mode==='fly'){
          const turn=orbit+Math.atan2(x,-y)-heading;
          const bank=moving&&!airMove&&!landing?clamp(Math.sin(turn)*.62,-.52,.52):0;
          bankAngle=damp(bankAngle,bank,5.7,dt);pose.rotation.z=-bankAngle;
          pose.rotation.x=damp(pose.rotation.x,airMove?0:landing?.18:-.19*vertical,5,dt)
        }
      }else if(mode==='fly'){
        const dy=landing?-1.35:Number(pressed('up')||keys.has('Space'))-Number(pressed('down'));
        altitude=clamp(altitude+dy*dt*4.9,0,30);
        speed=intensity*(sprint?15:7.7);
        use(moving?'fly':'hover');
        if(altitude<=.02&&dy<0){switchMode('foot',true);perform('land');speed=0}
      }else{
        const dy=Number(pressed('down'))-Number(pressed('up')||keys.has('Space'));
        const bed=Math.max(0,-terrain.ground(p.x,p.z)-height-.28);
        depth=clamp(depth+dy*dt*(marine?2.45:1.75),marine?.16:0,bed);
        if(dy===0&&depth<.19)depth=damp(depth,0,9,dt);
        const below=depth>(name==='swim_dive'?.20:.29);
        const targetSpeed=intensity*(sprint?3.15:stroke==='breaststroke'&&!below?1.28:1.75);
        speed=damp(speed,targetSpeed,moving?5.8:4.7,dt);
        if(marine&&special){
          special.left-=dt;
          if(special.left<=0||special.rest&&(moving||dy))special=null
        }
        if(!special){
          const cruising=moving||speed>.35;
          if(marine){
            use(dy>0?'swim_dive':dy<0?'rise':cruising?(sprint?'sprint':'swim'):'swim_idle');
            if(moving&&sprint)speed=damp(speed,5.75*intensity,5,dt)
          }else use(below?'swim_dive':cruising?stroke:'swim_idle');
          action.timeScale=name==='swim_idle'?1:clamp(.65+.226*speed+Math.abs(dy)*.19,.7,1.47)
        }
        const pitchGoal=depth>.055&&depth<bed-.08?dy*(marine?.1:.29):0;
        bankAngle=damp(bankAngle,pitchGoal,6,dt);
        pose.rotation.x=bankAngle;
      }
      if(!slide){
        if(moving&&!(mode==='foot'&&special&&special.id!=='jump')&&airMove?.id!=='touchdown')
          heading=angled(heading,orbit+Math.atan2(x,-y),mode==='swim'?6.4:mode==='fly'&&winged?4.4:animal||ape?10:16,dt);
        vx=Math.sin(heading)*speed;vz=Math.cos(heading)*speed;
      }
    }
    if(mode==='foot'&&!ride){
      const dx=p.x-oldX+vx*dt,dz=p.z-oldZ+vz*dt;
      p.x=oldX;p.z=oldZ;
      const state=terrain.tick(dt,p,heading,{dx,dz,axis:y,side:x,canClimb:biped,jump:manualJump});
      manualJump=false;
      if(state.locked&&state.clip){
        special=null;crouching=false;queue.length=0;heading=state.heading;
        use(state.clip,false,terrainAction?.clip!==state.clip);
        if(Number.isFinite(state.phase)){
          action.paused=true;action.time=Math.min(.999999,state.phase)*action.getClip().duration
        }else action.paused=false;
        if(!cameraLock&&lookId===null&&['branch_hang','vine_grab','vine_swing','climb_tree','climb_rock','climb_ladder','climb_rope'].includes(state.clip)){
          orbit=angled(orbit,state.clip.startsWith('vine_')?1.90:.63,3.8,dt)
        }
      }
      if(terrainAction?.locked&&!state.locked&&action)action.paused=false;
      terrainAction=state;
      if(p.y<1.5)fleet?.collide(p);
      if(dt)speed=Math.hypot(p.x-oldX,p.z-oldZ)/dt;
      const nearby=biped&&!state.locked&&!state.context&&!special&&fleet?.nearby();
      context(state.context||nearby?.label||'',nearby?.kind||'');
      if(state.wet){
        const dir=heading,view=orbit;
        switchMode('swim',true);heading=dir;orbit=view
      }
    }else if(!ride&&mode!=='tree'){
      const limit=terrain.limit-.4;
      const nx=clamp(p.x+vx*dt,-limit,limit),nz=clamp(p.z+vz*dt,-limit,limit);
      const wet=terrain.water(nx,nz);
      if(mode==='swim'){
        if(wet){p.x=nx;p.z=nz}
        else if(!marine&&depth<.24&&terrain.ground(nx,nz)<.38&&!terrain.blocked(nx,nz)){
          p.set(nx,Math.max(0,terrain.ground(nx,nz)),nz);
          const dir=heading,view=orbit;
          switchMode('foot',true);heading=dir;orbit=view
        }else speed=0
      }else if(mode==='car'){
        const ground=terrain.ground(nx,nz);
        if(!wet&&Math.abs(ground-p.y)<.39&&!terrain.blocked(nx,nz,p.y,.85)){
          p.set(nx,ground,nz);fleet?.collide(p)
        }else speed=0
      }else{
        if(!terrain.blocked(nx,nz,altitude+.1,.33)){p.x=nx;p.z=nz}
        else speed=0;
        p.y=Math.max(0,terrain.ground(p.x,p.z))+altitude
      }
    }
    if(!ride){
      base.rotation.y=heading;pose.position.y=mode==='car'?-.025:0
    }
    // Never let a slow frame start a second strike after the finger is lifted.
    if(special?.until&&action.time+dt>=special.until){
      action.time=special.until;action.paused=true
    }
    mixer.update(dt);
    if(mode==='swim')floatBody(dt,p);
    if(ride)fleet.sync();
    visitors?.update(dt,elapsed,p);
    shade.position.set(p.x,Math.max(0,terrain.ground(p.x,p.z))+.025,p.z);shade.visible=!ride&&mode!=='swim';
    shade.scale.set(mode==='car'?2.9:1,mode==='car'?2.4:.75,1);
    shade.material.opacity=.33/(1+Math.max(0,altitude)*.27);
    const isPortrait=camera.aspect<1,inWater=mode==='swim';
    const coverage=2*Math.tan(camera.fov*Math.PI/360)*camera.aspect;
    const angle=Math.abs(Math.sin(heading-orbit));
    const fit=mode==='tree'?Math.max(5.2,2.77/coverage):animal?span*scale*1.14/coverage:inWater?(1.25+1.35*angle)/coverage:0;
    const desired=ride?Math.max(ride.range,ride.range*.76/coverage):mode==='car'?Math.max(4.7,3.26/camera.aspect):Math.max(fit,
      (mode==='fly'?4.8:inWater?3.49:mode==='foot'&&!animal?4.4:3.93)*(isPortrait?1.22:1.04));
    range=range?damp(range,desired,desired>range?14:4,dt):desired;
    const focusY=ride?ride.focusY:mode==='car'?.84:mode==='tree'?1.19:ape&&mode==='foot'?.58:animal?height*.47:mode==='fly'?1.1:isPortrait?.79:1;
    followLag.multiplyScalar(Math.exp(-dt*5.2));
    target.set(p.x,inWater?waterY(elapsed)-depth-(isPortrait?.115:0):p.y+focusY,p.z).sub(followLag);
    const tilt=inWater?Math.min(pitch,Math.atan2(1.44,range)+(1-clamp(depth/1.62,0,1))*pitch):pitch;
    cardDir.set(Math.sin(orbit)*Math.cos(tilt),Math.sin(tilt),Math.cos(orbit)*Math.cos(tilt));
    camera.position.copy(target).addScaledVector(cardDir,range);
    if(inWater)camera.position.y=Math.max(terrain.ground(p.x,p.z)+.6,camera.position.y);
    // Keep a wall or a tree from occluding the player during traversal.
    if(!ride&&!inWater&&mode!=='tree'&&p.y<7){
      for(let d=.7;d<range;d+=.3){
        sample.copy(target).addScaledVector(cardDir,d);
        if(terrain.blocked(sample.x,sample.z,sample.y,.08)||sample.y<terrain.ground(sample.x,sample.z)+.1){
          camera.position.copy(target).addScaledVector(cardDir,Math.max(.7,d-.24));
          break
        }
      }
    }
    camera.lookAt(target);
    immersed=inWater&&camera.position.y<waterY(elapsed);
    const wake=inWater||fleet?.active==='boat';
    trail(dt,elapsed,wake?p:null,heading,speed,inWater?depth:0,inWater?contacts:[]);
    const velocity=mode==='tree'?altitude.toFixed(1).replace('.',',')+' m · ':(mode==='fly'||ride&&altitude>.1)?Math.round(altitude)+' m · ':
      inWater&&depth>.08?'−'+depth.toFixed(1).replace('.',',')+' m · ':'';
    const stats=velocity+Math.round(Math.abs(speed)*3.6)+' km/h';
    if(statusLabel.textContent!==stats)statusLabel.textContent=stats;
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
    fleet?.dispose();visitors?.dispose();
    model.traverse(o=>o.skeleton?.dispose());
    // SkeletonUtils.clone shares geometry, materials and texture sources with
    // the preview. Release renderer listeners while the model is still in
    // the tree. The preview can upload them again from the same CPU buffers.
    const geometry=new Set(),materials=new Set(),textures=new Set();
    scene.traverse(o=>{
      if(o.isInstancedMesh)o.dispose();
      if(o.geometry)geometry.add(o.geometry);
      if(o.material)for(const m of [o.material].flat())materials.add(m)
    });
    model.removeFromParent();
    geometry.forEach(g=>g.dispose());
    for(const material of materials){
      for(const field of Object.values(material))if(field?.isTexture)textures.add(field);
      material.dispose()
    }
    // Never close shared ImageBitmaps here. Only the studio owns them.
    textures.forEach(texture=>texture.dispose());
    surface.onpointerdown=surface.onpointermove=surface.onpointerup=null;
    surface.onpointercancel=surface.onlostpointercapture=null;
    renderer.dispose();renderer.forceContextLoss();host.replaceChildren()
  }
  try{
    if(pilot){$('.vc-nav').hidden=true;renderPad()}
    else switchMode(marine?'swim':'foot');
    visitors=guests(scene,terrain,notify);
    if(biped||pilot||(!marine&&slots.size)){
      fleet=createMounts({scene,terrain,load,notify,base,pose,joints,use,profile,onChange:ridingChanged,read:()=>action});
      fleet.ready.then(()=>{ready=true})
    }else ready=true;
    update(0);visibility()
  }
  catch(e){destroy();throw e}
  return {destroy,dismiss(){if(sheet.hidden)return false;drawer(false);return true},pause(){if(!disposed){manualPause=true;visibility()}},resume(){if(!disposed){manualPause=false;visibility()}}}
}
