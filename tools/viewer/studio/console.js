import * as T from 'three';

import {treeClips} from './profiles.js';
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
  speed:'M6 6l6 6-6 6M13 6l6 6-6 6'
};
const iconAlias={climb:'up',grab:'hang',drop:'down',brachiate:'swing',ground_slam:'punch',chest_beat:'punch',wing_slap:'flap',charge:'speed',air_strike:'attack_melee',talon_dive:'attack_melee'};
const icon=key=>'<svg aria-hidden="true" viewBox="0 0 24 24"><path d="'+(PATHS[key]||PATHS[iconAlias[key]]||PATHS.more)+'"/></svg>';
const allModes=[
  ['foot','À pied','Esquive avec ← ou →, ou dirige le joystick et touche Esquive.'],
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

// An animated sheet with vertex normals. Shade in the vertex stage to keep
// the cost bounded even on a high-density phone. A clear patch around the
// swimmer keeps the submerged limbs visible from above.
function waterSurface(){
  const uniforms={time:{value:0},focus:{value:new T.Vector2()},clear:{value:0}};
  const water=new T.Mesh(new T.PlaneGeometry(230,230,174,174),new T.ShaderMaterial({
    transparent:true,depthWrite:false,side:T.DoubleSide,uniforms,
    vertexShader:`
      uniform float time,clear;
      uniform vec2 focus;
      varying vec2 xz;
      varying vec4 tint;
      void main(){
        vec3 p=(modelMatrix*vec4(position,1.)).xyz;
        xz=p.xz;
        vec3 phase=vec3(dot(p.xz,vec2(1.48,.61))+time*1.95,
                        dot(p.xz,vec2(-.52,1.15))-time*1.26,
                        dot(p.xz,vec2(.65,-.44))+time*.88);
        vec3 amp=vec3(.014,.019,.016);
        p.y+=dot(sin(phase),amp);
        vec3 slope=cos(phase)*amp;
        vec3 n=normalize(vec3(-dot(slope,vec3(1.48,-.52,.65)),1.,-dot(slope,vec3(.61,1.15,-.44))));
        vec3 v=normalize(cameraPosition-p);
        float horizon=1.-clamp(abs(dot(n,v)),0.,1.);
        float foam=smoothstep(.02,.057,n.x-n.z*.85);
        float gloss=pow(max(dot(n,normalize(v+normalize(vec3(-.25,.84,-1.)))),0.),270.);
        vec3 blue=mix(vec3(.015,.39,.55),vec3(.055,.7,.74),clamp(.42+7.*n.z+.38*foam,0.,1.));
        blue=mix(blue,vec3(.64,.89,.97),pow(horizon,3.8))+vec3(.82,.93,.97)*gloss;
        float nearBody=1.-smoothstep(.75,3.2,distance(focus,p.xz));
        tint=vec4(blue,mix(.72+.2*horizon,.31,nearBody*clear));
        gl_Position=projectionMatrix*viewMatrix*vec4(p,1.);
      }`,
    fragmentShader:`
      uniform float time;
      varying vec2 xz;
      varying vec4 tint;
      void main(){
        float phase=xz.y*17.+sin(xz.x*3.1+time)+time*2.7;
        float crest=sin(phase)+sin(xz.x*5.-xz.y*10.-time*1.3);
        float flash=smoothstep(1.58,2.,crest)*(1.-smoothstep(.55,1.9,fwidth(phase)));
        gl_FragColor=vec4(tint.rgb+flash*vec3(.11,.12,.1),tint.a);
      }`
  }));
  water.rotation.x=-Math.PI*.5;water.frustumCulled=false;
  water.renderOrder=1;
  return water
}

const waterY=t=>.92+.016*Math.cos(t*2.15);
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
  place(sea,'disc',0x488892,0,-3.65,0,72,.2,72);
  for(let i=0;i<240;i++){
    const x=rand()*112-56,z=rand()*112-56,r=.13+rand()*.78;
    place(sea,'rock',i%3?0x286878:0x709a91,x,-3.52,z,r,r*.79,r*1.35,rand()*TAU);
  }
  for(let i=0;i<640;i++){
    const x=rand()*124-62,z=rand()*124-62;
    place(ocean,'box',i%3?0x78d5d4:0xd9fbf5,x,0,z,rand()*1.5+.22,.013,.032,rand()*.45);
  }
  const water=waterSurface(),trail=waterTrail(sea);
  ocean.add(water);
  const seaFog=new T.FogExp2(0x207688,.14),airFog=scene.fog;
  const surface=new T.MeshLambertMaterial({flatShading:true});
  for(const {parent,kind,items} of batches.values()){
    const batch=new T.InstancedMesh(geos[kind],surface,items.length);
    items.forEach(([matrix,color],i)=>{batch.setMatrixAt(i,matrix);batch.setColorAt(i,color)});
    parent.add(batch);
  }
  let residue=false;
  return (mode,t,dt,p,yaw,speed,depth,contacts,immersed)=>{
    land.visible=mode!=='swim';sea.visible=mode==='swim';air.visible=mode==='fly';
    ocean.position.y=sea.visible?waterY(t):-1.08;
    ocean.position.x=.31*Math.sin(t*.8);ocean.position.z=.29*Math.cos(t*.56);
    const u=water.material.uniforms;
    u.time.value=t;u.focus.value.set(p.x,p.z);u.clear.value=sea.visible?1:0;
    scene.fog=immersed?seaFog:airFog;
    sky.visible=!immersed;
    scene.background.setHex(immersed?0x207688:0xbde6f6);
    if(sea.visible||residue)trail(dt,t,sea.visible?p:null,yaw,speed,depth,contacts);
    residue=sea.visible;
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
export function openConsole({host,model,clips,onExit,combat={punch:'GDGD',kick:'GDGD'},onCombat,profile='human',labels=LABELS,loops=cyclic,bones=[]}){
  const animal=['quad','beast','bird','dragon'].includes(profile);
  const winged=animal&&['bird','dragon'].includes(profile);
  const ape=profile==='ape';
  const airAttack=profile==='bird'?'talon_dive':'air_strike';
  const modes=allModes.filter(([id])=>id==='tree'?ape:!animal||(id!=='car'&&(id!=='fly'||winged)))
    .map(([id,title,help])=>[id,animal&&id==='foot'?'Au sol':title,help]);
  const pads={...layouts};
  const common=[['jump','Saut'],['speed','Sprint']];
  if(animal){
    const hits={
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
    '<button data-camera aria-label="Changer de vue">'+icon('orbit')+'</button>'+
    '<button data-gestures>'+icon('more')+'Gestes</button></div>'+
    '<div class="vc-nav" aria-label="Situation">'+modes.map(([id,text])=>'<button data-mode="'+id+'">'+icon(id)+text+'</button>').join('')+'</div>'+
    '<div class="vc-hint" hidden></div><div class="vc-foot">'+
    '<div data-pad role="group" aria-label="Joystick de déplacement">'+
    '<svg viewBox="0 0 100 100"><path d="M44 11l6-6 6 6m33 33 6 6-6 6M44 89l6 6 6-6M11 44l-6 6 6 6"/></svg><div data-puck></div></div>'+
    '<div class="vc-actions"></div></div></div>'+
    '<div hidden class="vc-sheet"><div class="vc-sheet-body" role="dialog" aria-modal="true" aria-label="Tester un geste">'+
    '<div class="vc-sheet-top"><strong>Tester un geste</strong><button data-close aria-label="Fermer">'+icon('close')+'</button></div>'+
    '<div class="vc-tabs"><button data-moves>Gestes</button><button data-keys>Touches</button></div>'+
    '<div data-custom hidden></div><div data-list>'+
    '<p>Choisis un geste. Les commandes changent selon ton personnage.</p>'+
    '<div class="vc-grid"></div><button data-reset>Revenir au départ</button>'+
    (animal?'':'<p>Maintiens Poing ou Pied pour enchaîner. La lettre surlignée indique le prochain côté du personnage.</p>')+
    '<p>← et → esquivent à gauche et à droite de l’écran. Avec le clavier, combine V et une flèche.</p>'+
    '<p>Clavier · '+(animal?'X attaque':'X poing, B pied')+', C pour se baisser, flèches ou ZQSD pour bouger, Maj pour accélérer, espace pour sauter, E et C pour la hauteur.</p></div></div></div>';
  host.prepend(renderer.domElement);
  const $=s=>host.querySelector(s),all=s=>[...host.querySelectorAll(s)];
  $('.vc-nav').style.setProperty('--modes',modes.length);
  const pad=$('[data-pad]'),puck=$('[data-puck]'),sheet=$('.vc-sheet'),hint=$('.vc-hint');
  const controls=setupControls(host,profile,pads,renderPad);
  const scene=new T.Scene(),camera=new T.PerspectiveCamera(47,1,.05,320),world=buildWorld(scene);
  const {car,roll}=vehicle(),base=new T.Group(),pose=new T.Group(),anchor=new T.Group();
  scene.add(base);base.add(pose,car);pose.add(anchor);anchor.add(model);
  model.updateWorldMatrix(true,true);
  const box=new T.Box3().setFromObject(model),center=box.getCenter(new T.Vector3());
  const size=box.getSize(new T.Vector3()),span=Math.max(size.z,size.x,.00001);
  const scale=animal?Math.min(1.64/Math.max(.00001,size.y),2.62/span):1.8/Math.max(.00001,size.y);
  const height=size.y*scale;
  const strides={};
  if(animal&&bones.length)for(const id of ['walk','run','sprint'])strides[id]=animalStride(id,bones,profile)*scale;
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
  let mode='foot',name='',action=null,special=null,crouching=false,landing=false;
  let heading=0,orbit=0,pitch=.185,speed=0,altitude=0,steer=0,cameraLock=0;
  let depth=0,stroke='swim',bankAngle=0,waterOffset=0,range=0,lastDodge=1;
  let dodgeHint=0,immersed=false,fast=false,airMove=null,airChoice='';
  const ease=(t,a,b)=>T.MathUtils.smoothstep(t,a,b);
  const followLag=new T.Vector3();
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
    if(previous&&previous!==next){
      const match=strides[name]&&strides[id];
      if(match)next.time=previous.time/previous.getClip().duration*c.duration;
      const blend=mode==='swim'?.31:mode==='tree'?.22:winged&&mode==='fly'?.18:match?.155:.105;
      previous.fadeOut(blend);next.fadeIn(blend)
    }
    name=c.name;action=next;$('[data-state]').textContent=labels[name]||name;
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
      $('[data-state]').textContent=labels[id];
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
    $('[data-state]').textContent=dir<0?'← Esquive':'Esquive →';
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
    b.setAttribute('aria-label',brasse?'Passer au crawl':'Passer à la brasse');
    b.innerHTML='<span class="'+(brasse?'':'vc-active')+'">Crawl</span><span class="'+(brasse?'vc-active':'')+'">Brasse</span>';
  }
  function tap(id){
    hint.hidden=true;
    if(mode==='foot'&&id==='speed'){
      if(controls.opts.latch){
        fast=!fast;$('[data-op=speed]').setAttribute('aria-pressed',String(fast))
      }
      return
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
  function switchMode(next,quiet=false){
    if(!modes.some(([id])=>id===next))return;
    const takeOff=mode==='foot'&&winged&&next==='fly',oldHeading=heading,oldOrbit=orbit;
    resetInput();mode=next;special=null;speed=0;steer=0;crouching=false;
    followLag.set(0,0,0);dodgeHint=0;depth=0;bankAngle=0;range=0;immersed=false;
    waterOffset=waterY(elapsed)-height*(animal?.6:.78);
    contacts.forEach(c=>{c.last=0;c.ready=0});
    trees?.hide();landing=false;airMove=null;airChoice='';cameraLock=0;
    altitude=mode==='fly'&&!winged?3.5:0;
    heading=mode==='foot'?0:Math.PI;pitch=mode==='car'?.34:mode==='swim'?.57:animal?.26:.18;
    orbit=mode==='tree'?-2.37:animal&&mode==='foot'?.64:0;
    if(takeOff){heading=oldHeading;orbit=oldOrbit}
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
    $('.vc-sheet-top strong').textContent='Manette · '+modes.find(([id])=>id===mode)[1];
    actions.dataset.mode=mode;
    actions.innerHTML=controls.get(mode).map(([id,title])=>'<button data-op="'+id+'">'+
      (id==='stroke'?'':strikeClips[id]?'<span>'+icon(id)+title+'</span><small aria-hidden="true"></small>':icon(id)+title)+'</button>').join('')+
      (footMode?'<div class="vc-dodge"><button data-op="dodge_left" aria-label="Esquiver à gauche">'+icon('dodge_left')+'</button>'+
        '<button data-op="dodge" aria-label="Esquiver selon le joystick">Esquive</button>'+
        '<button data-op="dodge_right" aria-label="Esquiver à droite">'+icon('dodge_right')+'</button></div>':'');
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
        if(mode==='foot'||mode==='tree'||op==='foot'||op===airAttack)tap(op);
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
  function drawer(open){
    resetInput();sheet.hidden=!open;last=0;
    if(open){tab(false);$('[data-close]').focus()}else{$('[data-gestures]').focus();schedule()}
  }
  $('.vc-grid').innerHTML=Object.keys(labels).filter(k=>bank.has(k)&&!['drive','fly','hover','swim','swim_idle','swim_dive','breaststroke'].includes(k))
    .map(k=>'<button data-clip="'+k+'">'+labels[k]+'</button>').join('');
  for(const b of all('[data-clip]'))b.onclick=()=>{
    drawer(false);
    const id=b.dataset.clip;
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
    else perform(id);
    notify('Bouge pour reprendre la main.',1.8);
  };
  for(const b of all('[data-mode]'))b.onclick=()=>{
    const next=b.dataset.mode;
    if(next==='foot'&&mode==='fly'&&winged)tap('foot');
    else if(next==='foot'&&mode==='tree')tap('drop');
    else if(next!==mode)switchMode(next)
  };
  $('[data-gestures]').onclick=()=>drawer(true);
  $('[data-close]').onclick=()=>drawer(false);
  sheet.onclick=e=>{if(e.target===sheet)drawer(false)};
  $('[data-reset]').onclick=()=>{drawer(false);base.position.set(0,0,0);switchMode('foot')};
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
    if(e.code==='Escape'){
      e.preventDefault();if(!sheet.hidden)drawer(false);else onExit();return
    }
    if(!sheet.hidden)return;
    if(!e.repeat&&/^Digit[1-5]$/.test(e.code)){const key=modes[+e.code.slice(-1)-1];if(key)$('[data-mode="'+key[0]+'"]').click();return}
    if(e.code==='Space'||KEYMAP[e.code]||['KeyX','KeyB','KeyV'].includes(e.code)){
      e.preventDefault();if(e.repeat)return;hint.hidden=true;
      keys.add(e.code);
      if(mode==='fly'&&winged&&e.code==='KeyX')tap(airAttack);
      if(mode==='tree'&&e.code==='Space')tap('drop');
      if(['KeyE','KeyC','Space'].includes(e.code))landing=false;
      if(mode==='foot'){
        const id={Space:'jump',KeyC:'crouch',KeyX:animal||ape?'attack_melee':'punch',KeyB:ape?'ground_slam':animal?null:'kick',KeyV:'dodge'}[e.code];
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
    const immersion=animal?(profile==='bird'?-.095:.035)*height:.041;
    const goal=waterY(elapsed)-center-immersion;
    waterOffset=dt?damp(waterOffset,goal,23,dt):goal;
    p.y=waterOffset-depth;
    for(const contact of contacts)contact.joint.getWorldPosition(contact.pos)
  }
  function update(dt){
    elapsed+=dt;cameraLock=Math.max(0,cameraLock-dt);
    if(elapsed>hintEnd)hint.hidden=true;
    const x=sideways();
    const y=clamp(my+Number(pressed('forward'))-Number(pressed('back')),-1,1);
    let intensity=Math.min(1,Math.hypot(x,y));
    if(intensity<.13)intensity=0;
    const sprint=fast||pressed('speed');
    let vx=0,vz=0,slide=false;
    const p=base.position;
    if(mode==='tree'){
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
      if(mode==='foot'){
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
        depth=clamp(depth+dy*dt*1.52,0,1.98);
        if(dy===0&&depth<.19)depth=damp(depth,0,9,dt);
        const below=depth>(name==='swim_dive'?.20:.29);
        const targetSpeed=intensity*(sprint?3.15:stroke==='breaststroke'&&!below?1.28:1.75);
        speed=damp(speed,targetSpeed,moving?5.8:4.7,dt);
        use(below?'swim_dive':moving||speed>.35?stroke:'swim_idle');
        action.timeScale=name==='swim_idle'?1:clamp(.65+.226*speed+Math.abs(dy)*.19,.7,1.47);
        const pitchGoal=depth>.055&&depth<1.91?dy*.29:0;
        bankAngle=damp(bankAngle,pitchGoal,6,dt);
        pose.rotation.x=bankAngle;
      }
      if(!slide){
        if(moving&&!(mode==='foot'&&special&&special.id!=='jump')&&airMove?.id!=='touchdown')
          heading=angled(heading,orbit+Math.atan2(x,-y),mode==='swim'?6.4:mode==='fly'&&winged?4.4:animal||ape?10:16,dt);
        vx=Math.sin(heading)*speed;vz=Math.cos(heading)*speed;
      }
    }
    p.x+=vx*dt;p.z+=vz*dt;
    const r=Math.hypot(p.x,p.z);
    if(r>56){
      p.x*=55.9/r;p.z*=55.9/r;
      if(mode==='car')speed*=.2;
      if(hint.hidden)notify('Limite de la zone · Fais demi-tour.',1.7);
    }
    if(mode!=='swim')p.y=altitude;
    base.rotation.y=heading;pose.position.y=mode==='car'?-.025:0;
    // Never let a slow frame start a second strike after the finger is lifted.
    if(special?.until&&action.time+dt>=special.until){
      action.time=special.until;action.paused=true
    }
    mixer.update(dt);
    if(mode==='swim')floatBody(dt,p);
    shade.position.set(p.x,.025,p.z);shade.visible=mode!=='swim';
    shade.scale.set(mode==='car'?2.9:1,mode==='car'?2.4:.75,1);
    shade.material.opacity=.33/(1+Math.max(0,altitude)*.27);
    const isPortrait=camera.aspect<1,inWater=mode==='swim';
    const coverage=2*Math.tan(camera.fov*Math.PI/360)*camera.aspect;
    const angle=Math.abs(Math.sin(heading-orbit));
    const fit=mode==='tree'?Math.max(5.2,2.77/coverage):animal?span*scale*1.14/coverage:inWater?(1.25+1.35*angle)/coverage:0;
    const desired=mode==='car'?Math.max(4.7,3.26/camera.aspect):Math.max(fit,
      (mode==='fly'?4.8:inWater?3.49:mode==='foot'&&!animal?4.4:3.93)*(isPortrait?1.22:1.04));
    range=range?damp(range,desired,desired>range?14:4,dt):desired;
    const focusY=mode==='car'?.84:mode==='tree'?1.19:ape&&mode==='foot'?.58:animal?height*.47:mode==='fly'?1.1:isPortrait?.79:1;
    followLag.multiplyScalar(Math.exp(-dt*5.2));
    target.set(p.x,inWater?waterY(elapsed)-depth-(isPortrait?.115:0):p.y+focusY,p.z).sub(followLag);
    const tilt=inWater?Math.min(pitch,Math.atan2(1.44,range)+(1-clamp(depth/1.62,0,1))*pitch):pitch;
    cardDir.set(Math.sin(orbit)*Math.cos(tilt),Math.sin(tilt),Math.cos(orbit)*Math.cos(tilt));
    camera.position.copy(target).addScaledVector(cardDir,range);
    if(inWater)camera.position.y=Math.max(-2.48,camera.position.y);
    camera.lookAt(target);
    immersed=inWater&&camera.position.y<waterY(elapsed);
    world(mode,elapsed,dt,p,heading,speed,depth,contacts,immersed);
    const velocity=mode==='tree'?altitude.toFixed(1).replace('.',',')+' m · ':mode==='fly'?Math.round(altitude)+' m · ':
      inWater&&depth>.08?'−'+depth.toFixed(1).replace('.',',')+' m · ':'';
    const stats=velocity+Math.round(Math.abs(speed)*3.6)+' km/h';
    if($('[data-speed]').textContent!==stats)$('[data-speed]').textContent=stats;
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
  return {destroy,dismiss(){if(sheet.hidden)return false;drawer(false);return true},pause(){if(!disposed){manualPause=true;visibility()}},resume(){if(!disposed){manualPause=false;visibility()}}}
}
