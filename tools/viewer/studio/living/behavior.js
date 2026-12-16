// Fixed substeps, local decisions and independent random streams. All state
// is serializable; meshes, mixers and environment callbacks live elsewhere.
const {sin,cos,hypot,atan2,abs,min,max,PI}=Math;
const clamp=(v,l,h)=>max(l,min(h,v));
const finite=(v,f=0)=>Number.isFinite(v)?v:f;
const words=text=>text.split(' ');
const own=(o,k)=>Object.prototype.hasOwnProperty.call(o,k);

export const ACTION_LABELS={
  idle:'Au repos',look:'Observer',rest:'Se reposer',walk:'Marcher',run:'Courir',sprint:'Filer',
  sniff:'Renifler',graze:'Brouter',drink:'Boire',hop:'Bondir',alert:'Oreilles en alerte',
  slide:'Glisser sur le ventre',dive:'Plonger',swim:'Nager',emerge:'Rejoindre la berge',
  slither:'Onduler',turn:'Virage en courbe',crawl:'Ramper',climb:'Grimper',trot:'Trotter',
  gallop:'Galoper',sidestep:'Marcher de côté',jet:'Se propulser',takeoff:'Décoller',
  fly:'Voler',glide:'Planer',land:'Se poser',jump:'Sauter',crouch:'S’accroupir',
  sit:'S’asseoir',pickup:'Ramasser',carry:'Porter',drop:'Déposer',
  flee:'Fuir le danger',regroup:'Rejoindre le groupe',shelter:'S’abriter de la pluie'
};
export const MOVING=new Set(words('walk run sprint hop slide dive swim emerge slither turn crawl trot gallop sidestep jet takeoff fly glide land jump carry'));
const profiles={
  land:'walk run sprint sniff graze drink hop alert trot gallop climb',
  crawl:'slither turn crawl climb',water:'swim dive jet sidestep emerge walk',
  air:'takeoff fly glide land walk',human:'walk run jump crouch sit pickup carry drop',
  custom:'walk run jump swim fly'
};
const speciesActions={
  rabbit:'hop alert sniff sprint',otter:'trot slide dive swim emerge',snake:'slither turn',
  lizard:'crawl climb',giraffe:'walk drink graze run',horse:'walk trot gallop graze drink',
  turtle:'walk swim dive emerge',fish:'swim',shark:'swim dive turn',crab:'sidestep',
  octopus:'jet swim',bird:profiles.air,frog:'hop swim dive emerge',squirrel:'climb hop run sniff',
  human:profiles.human,quad:'walk run sniff graze drink',custom:profiles.custom
};
const amphibious=new Set(words('otter frog turtle crab'));
const still=words('idle look rest'),intent=words('flee regroup shelter');
export function profileFor(species){
  if(['lizard','snake'].includes(species))return 'crawl';
  if(['turtle','fish','shark','crab','octopus'].includes(species))return 'water';
  if(species==='bird')return 'air';
  if(species==='human'||species==='custom')return species;
  return 'land'
}
export function motionsFor(species,profile=profileFor(species)){
  const keys=own(speciesActions,species)&&profile===profileFor(species)?speciesActions[species]:
    own(profiles,profile)?profiles[profile]:profiles.custom;
  return [...still,...words(keys)]
}
export function actionsFor(species,profile=profileFor(species)){
  return [...motionsFor(species,profile),...intent]
}
export const DEFAULT_ACTIONS=Object.fromEntries(Object.keys(profiles).map(p=>[p,actionsFor(null,p)]));

export const DEMO_AGENTS=[
  {id:'lapin',name:'Lapin',species:'rabbit',x:-2.8,z:1.55,yaw:1.14,speed:.88,radius:.24},
  {id:'loutre',name:'Loutre',species:'otter',x:-.65,z:2.55,yaw:3.03,speed:1.08,radius:.31},
  {id:'tortue',name:'Tortue',species:'turtle',x:1.35,z:-1.64,yaw:.22,speed:.46,radius:.3},
  {id:'oiseau-1',name:'Oiseau 1',species:'bird',x:3.7,z:.64,yaw:-.89,speed:1.05,radius:.22},
  {id:'oiseau-2',name:'Oiseau 2',species:'bird',x:-3.8,z:.45,yaw:.53,speed:.86,radius:.22}
].map(a=>({...a,demo:true,zone:{x:0,z:.6,r:5},autonomy:'active'}));

let nextId=0;
function seed(id){
  let n=2166136261;
  for(let i=0;i<id.length;i++)n=Math.imul(n^id.charCodeAt(i),16777619);
  return n>>>0
}
function random(a){
  a.rng=(Math.imul(a.rng,1664525)+1013904223)>>>0;
  return a.rng/4294967296
}
const dist=(a,b)=>hypot(a.x-b.x,a.z-b.z);
const point=(x,z)=>({x,z});
const wet=(env,x,z)=>!!env.water?.(x,z);
const floor=(env,a)=>finite(env.height?.(a.x,a.z));
const amphibian=a=>amphibious.has(a.species)&&a.profile===profileFor(a.species);
const marine=a=>a.profile==='water'&&!amphibian(a);
const permit=(a,k)=>a.allowed.includes(k);
const airborne=k=>['takeoff','glide','fly','land'].includes(k);

export function createAgent(c={}){
  const species=own(speciesActions,c.species)?c.species:'quad';
  const profile=own(profiles,c.profile)?c.profile:profileFor(species);
  const x=finite(c.x),z=finite(c.z),y=finite(c.y),yaw=finite(c.yaw);
  const id=String(c.id??'acteur-'+(++nextId));
  const options=actionsFor(species,profile);
  const a={id,name:String(c.name??id),species,profile,origin:{x,y,z,yaw},demo:!!c.demo,
    zone:{x:finite(c.zone?.x,x),z:finite(c.zone?.z,z),r:clamp(finite(c.zone?.r,4),.5,12)},
    radius:clamp(finite(c.radius,.3),.05,3),speed:clamp(finite(c.speed,1),0,5),
    frequency:clamp(finite(c.frequency,12),1,30),autonomy:c.autonomy??'active',
    group:c.group??'solo',leader:c.leader??'',clip:c.clip??'',paused:!!c.paused,
    allowed:Array.isArray(c.allowed)?c.allowed.filter(k=>options.includes(k)):options};
  return resetAgent(a)
}

export function resetAgent(a){
  Object.assign(a,a.origin,{rng:seed(a.id),phase:0,elapsed:0,actionTime:0,action:'idle',
    moving:false,velocity:0,distance:0,reason:'',inWater:false,carrying:false,
    target:null,remaining:0,plan:'',altitude:0,grounded:true,started:false,
    branch:null,cadence:a.frequency,wetTime:0,lastClip:'',blocked:false,branchHeight:0,turnRate:0});
  a.phase=random(a)*3.12;
  a.tempo=.9+.2*random(a);
  a.side=random(a)>.5?1:-1;
  if(a.demo&&a.profile==='air'){
    a.altitude=1.6+random(a)*.5;a.y=a.altitude;a.grounded=false;a.action='glide'
  }
  return a
}

// Exact closest point along the whole step. A tiny obstacle or a stationary
// neighbour cannot be crossed between frames, even in time lapse.
function clears(a,x,z,b,r){
  const dx=x-a.x,dz=z-a.z,u=a.x-b.x,v=a.z-b.z;
  const t=clamp(-(dx*u+dz*v)/(dx*dx+dz*dz||1),0,1);
  const limit=r*r;
  const d=(u+dx*t)**2+(v+dz*t)**2;
  return d>=limit || (u*u+v*v<limit&&dx*u+dz*v>=0)
}
function domain(a,x,z,env){
  const b=finite(env.bounds,9)-a.radius;
  if((env.contains&&!env.contains(x,z))||abs(x)>b||abs(z)>b||hypot(x-a.zone.x,z-a.zone.z)>a.zone.r)return false;
  if(!env.water||amphibian(a)||a.profile==='custom'||(a.profile==='air'&&a.altitude>.2))return true;
  return wet(env,x,z)===marine(a)
}
function safe(a,x,z,others,env,spawn=false){
  if(!domain(a,x,z,env))return false;
  if(!spawn&&a.grounded&&abs(finite(env.height?.(x,z))-floor(env,a))>.22)return false;
  for(const o of env.obstacles??[]){
    const r=o.r+a.radius;
    if(spawn?hypot(x-o.x,z-o.z)<r:!clears(a,x,z,o,r))return false;
  }
  for(const b of others){
    if(a===b)continue;
    const r=a.radius+b.radius;
    if(spawn?hypot(x-b.x,z-b.z)<r:!clears(a,x,z,b,r))return false;
  }
  return true
}
function place(a,others,env){
  let x=a.x,z=a.z;
  if(!safe(a,x,z,others,env,true)){
    // Find the closest legal spot to crowded/invalid spawns, also on the
    // other side of a shoreline. Never relocate a moving actor mid-stride.
    let best=Infinity;
    for(let i=0;i<120;i++){
      const r=a.zone.r*Math.sqrt(i/120),theta=i*2.39996323;
      const X=a.zone.x+r*sin(theta),Z=a.zone.z+r*cos(theta),d=hypot(X-a.x,Z-a.z);
      if(d<best&&safe(a,X,Z,others,env,true)){x=X;z=Z;best=d}
    }
    if(!Number.isFinite(best)){a.blocked=true;return}
  }
  a.x=x;a.z=z;a.inWater=wet(env,x,z);
  if(a.inWater&&!a.altitude)a.y=max(floor(env,a),finite(env.levelAt?.(a.x,a.z)??env.level)-.09);
  else a.y=floor(env,a)+a.altitude;
  a.started=true;
}
function destination(a,env,water){
  const {x,z,r}=a.zone;
  for(let i=0;i<20;i++){
    const d=.94*r*Math.sqrt(random(a)),t=random(a)*2*PI;
    const X=x+d*sin(t),Z=z+d*cos(t);
    if(!domain(a,X,Z,env)||water!=null&&wet(env,X,Z)!==water)continue;
    if(hypot(a.x-X,a.z-Z)<min(r*.45,1.35))continue;
    if(!env.obstacles?.some(o=>hypot(X-o.x,Z-o.z)<o.r+a.radius))return point(X,Z);
  }
  return point(x,z)
}

function movement(a,fast=false){
  const order=a.inWater&&a.profile!=='air'?['swim','jet','sidestep','dive','emerge','turn']:
    a.carrying?['carry','walk']:a.altitude>.2&&a.profile==='air'?['fly','glide','land']:
    fast?['sprint','gallop','run','hop','trot','slither','crawl','walk','sidestep']:
    ['walk','hop','trot','slither','crawl','sidestep','run','gallop','sprint','fly'];
  return order.find(id=>permit(a,id))||'idle'
}

function plan(a,key,time,target=null){
  a.plan=key;a.remaining=time;a.target=target;
}
function decide(a,env){
  const duration=(.75+random(a)*.5)*60/clamp(a.frequency,1,30);
  const active=a.autonomy==='active';
  const choose=keys=>keys[Math.floor(random(a)*keys.length)];
  const walking=movement(a),sea=a.inWater;
  if(a.profile==='human'){
    if(a.plan==='pickup'&&a.carrying&&permit(a,'carry'))return plan(a,'carry',min(duration,5),destination(a,env));
    if(a.carrying&&permit(a,'drop'))return plan(a,'drop',1.25);
  }
  if(a.profile==='air'){
    if(a.altitude>.1&&a.plan!=='land'){
      const land=permit(a,'land')&&(random(a)<.43||a.plan==='glide');
      const action=land?'land':permit(a,'glide')?'glide':walking;
      return plan(a,action,land?1.8:min(5,duration),destination(a,env,false));
    }
    if(permit(a,'takeoff')&&random(a)<(active?.68:.27))
      return plan(a,'takeoff',1.5,destination(a,env,false));
  }
  if(permit(a,'climb')&&(random(a)<.5||a.allowed.length===1)){
    const tree=(env.trees??env.obstacles?.filter(o=>o.tree)??[])
      .filter(o=>dist(a.zone,o)<a.zone.r+a.radius+o.r).sort((l,r)=>dist(l,a)-dist(r,a))[0];
    if(tree){
      a.branch={x:tree.x,z:tree.z,r:tree.r,h:clamp(finite(tree.h,1.5),.5,4),time:0};
      return plan(a,'climb',min(12,5+dist(a,tree)/max(a.speed,.3)),a.branch);
    }
  }
  a.branch=null;
  const mobile=a.allowed.filter(k=>MOVING.has(k)&&
    (sea?['swim','dive','jet','sidestep','turn','emerge'].includes(k):
      !['swim','dive','jet','emerge','land','glide','takeoff','fly','carry'].includes(k)));
  const stationary=a.allowed.filter(k=>!MOVING.has(k)&&!intent.includes(k)&&k!=='climb'&&k!=='drop');
  if(stationary.length&&(!mobile.length||random(a)<(active?.27:.65))){
    const action=choose(stationary);
    return plan(a,action,action==='pickup'?1.1:duration)
  }
  const action=mobile.length?(mobile.includes(walking)&&random(a)<.6?walking:choose(mobile)):walking;
  const cross=amphibian(a)&&random(a)<.55;
  const water=action==='emerge'?false:cross?!sea:sea;
  plan(a,action,duration,destination(a,env,water))
}

// Reproducible staging of the example, with normal steering, contact,
// collision and action filters. Actors then resume the same rules as imports.
function intro(a){
  if(!a.demo||a.autonomy==='off')return;
  const t=a.elapsed*a.tempo;
  switch(a.species){
    case 'rabbit':
      if(t<2.4)return ['hop',point(-1.35,2.7)];
      if(t<3.6)return ['alert'];
      if(t<5.8)return ['hop',point(-3.65,2.4)];
      if(t<7)return ['sniff'];
      break;
    case 'otter':
      if(t<6.6)return [a.inWater?(a.z>-.85?'dive':'swim'):a.z<.95?'slide':'trot',point(-.3,-3.3)];
      if(t<11.2)return [a.inWater?'emerge':'trot',point(.25,1.25)];
      break;
    case 'turtle':
      if(t<8)return [a.inWater?'swim':'walk',point(2.2,1.4)];
      break;
    case 'bird':{
      const k=a.origin.x<0,until=k?2.45:1.55;
      if(t<until+1.65)return [t<until?'glide':'land',k?point(-2.2,3.8):point(2.8,2.7)];
      if(t<7)return [k?'look':'rest'];
    }
  }
}

// Boids-like local cohesion, heading alignment and separation. Followers
// use the chosen leader even across species, never a shared clip clock.
function groupTarget(a,others){
  if(a.group==='solo'||!permit(a,'regroup'))return null;
  let x=0,z=0,n=0,dx=0,dz=0;
  for(const b of others){
    if(b===a)continue;
    if(a.group==='follow'&&a.leader){
      if(a.leader===b.id)return point(b.x-.9*sin(b.yaw),b.z-.9*cos(b.yaw));
      continue
    }
    if(b.species!==a.species)continue;
    const d=max(.001,dist(a,b));
    if(a.group==='scatter'){
      if(d<3){x+=(a.x-b.x)/d;z+=(a.z-b.z)/d;n++}
    }else{
      x+=b.x;z+=b.z;dx+=sin(b.yaw);dz+=cos(b.yaw);n++;
      if(a.group==='follow')return b;
    }
  }
  if(!n)return null;
  if(a.group==='scatter')return point(a.x+2*x,a.z+2*z);
  const forward=a.group==='school'?1.8:a.group==='herd'?1:0;
  if(!forward&&hypot(a.x-x/n,a.z-z/n)<1.55)return null;
  return point((x+forward*dx)/n,(z+forward*dz)/n)
}

// The branch ends are outside the trunk radius. The usual swept collision
// check is also applied aloft. A failed transfer ends in a controlled descent.
function onTree(a,env,dt){
  const tree=a.branch;
  if(!tree.time&&dist(a,tree)>a.radius+tree.r+.085)return [movement(a),tree];
  if(!tree.time)a.remaining=4.5;
  tree.time+=dt;
  a.branchHeight=tree.h*min(1,tree.time/1.5,a.remaining/1.5);
  if(a.species==='squirrel'&&permit(a,'hop')&&tree.time>1.5&&a.remaining>1.5){
    if(!tree.checked){
      tree.checked=true;
      const next=(env.trees??[]).filter(o=>dist(o,tree)>.2&&dist(o,tree)<3.8)
        .sort((l,r)=>dist(l,a)-dist(r,a))[0];
      if(next){
        const d=dist(a,next),f=1-(next.r+a.radius+.12)/d;
        const aim=point(a.x+(next.x-a.x)*f,a.z+(next.z-a.z)*f);
        if(f>0&&domain(a,aim.x,aim.z,env)){
          tree.aim=aim;tree.endHeight=finite(next.h,tree.h);
          a.remaining=clamp(d/max(.15,a.speed)+2.4,3.8,9)
        }
      }
    }
    if(tree.aim){
      if(dist(a,tree.aim)>.14)return ['hop',tree.aim];
      tree.h=tree.endHeight;tree.aim=null;a.remaining=1.5;
    }
  }
  return ['climb']
}

function chooseAction(a,others,env,dt){
  a.reason='';
  a.branchHeight=0;
  if(a.clip){
    // Imported tracks are previewed in place. Their name need not match
    // any generated species action.
    if(a.lastClip!==a.clip){a.actionTime=0;a.lastClip=a.clip}
    return [a.clip,MOVING.has(a.clip)?point(a.x+sin(a.yaw),a.z+cos(a.yaw)):null];
  }
  a.lastClip='';
  if(a.autonomy==='off'||!a.allowed.length)return ['idle'];
  if(env.danger&&permit(a,'flee')&&dist(a,env.danger)<finite(env.danger.r,3)){
    a.reason='flee';
    const x=a.x-env.danger.x,z=a.z-env.danger.z,d=hypot(x,z);
    return [movement(a,true),d>.001?point(a.x+3*x/d,a.z+3*z/d):point(a.x+2*a.side,a.z)]
  }
  if(env.shelter&&permit(a,'shelter')&&!marine(a)&&env.rain?.(a.x,a.z)>.26){
    a.reason='shelter';
    const near=dist(a,env.shelter)<a.radius+.44;
    return near?[a.altitude>.02&&permit(a,'land')?'land':'idle']:[movement(a),env.shelter]
  }
  const group=groupTarget(a,others);
  if(group&&dist(a,group)>a.radius+.15){
    a.reason='regroup';return [movement(a),group]
  }
  const scene=intro(a);
  if(scene&&permit(a,scene[0]))return scene;
  // Frequency controls *decisions*, not waypoint density. Reaching the
  // edge of a small zone should not turn a single walk into many gestures.
  if(a.cadence!==a.frequency){
    a.remaining*=a.cadence/clamp(a.frequency,1,30);
    a.cadence=a.frequency;
  }
  a.remaining-=dt;
  if(a.remaining<=0||!permit(a,a.plan))decide(a,env);
  if(a.plan==='climb'&&a.branch)return onTree(a,env,dt);
  if(a.target&&dist(a,a.target)<.15&&MOVING.has(a.plan)&&!airborne(a.plan))
    a.target=destination(a,env,a.inWater);

  let id=a.plan;
  if(amphibian(a)&&a.species!=='crab'&&MOVING.has(id)){
    if(a.inWater&&!['dive','emerge','swim'].includes(id))id=permit(a,'dive')&&a.wetTime<.55?'dive':'swim';
    if(!a.inWater&&['dive','emerge','swim'].includes(id))id=movement(a);
  }
  return [permit(a,id)?id:'idle',a.target]
}

const speeds={run:1.55,sprint:2.1,slide:1.2,gallop:1.88,crawl:.68,glide:1.25,carry:.7,land:.62};
const steering=[0,.28,-.28,.6,-.6,.94,-.94,1.34,-1.34,1.64,-1.64,2,-2,2.52,-2.52,PI];
function walk(a,others,env,dt,target){
  const k=a.action,crab=k==='sidestep';
  const gait=own(speeds,k)?speeds[k]:1;
  const pace=a.autonomy==='light'?.66:1;
  const speed=clamp(a.speed,0,5)*gait*pace*(a.reason==='flee'?1.3:1);
  a.velocity=0;a.moving=false;a.blocked=false;a.turnRate=0;
  if(!target||!MOVING.has(k)||a.autonomy==='off'||speed===0)return;
  const d=dist(a,target);
  if(d<.08)return;
  let theta=atan2(target.x-a.x,target.z-a.z);
  if(k==='turn')theta+=sin(a.actionTime*1.6)*1.13;
  if(k==='slither')theta+=sin(a.phase*2.7)*.29;
  const step=min(d,speed*dt),r=a.radius;
  // Look ahead at full body radius. Keep a passing side to avoid two
  // neighbours alternating left and right when they approach head-on.
  const look=min(d,a.plan==='climb'?max(step,.05):max(.22,step,r*.92,speed*.3));
  let aim=null;
  for(const delta of steering){
    const t=theta+delta*a.side;
    if(safe(a,a.x+sin(t)*look,a.z+cos(t)*look,others,env)){aim=t;break}
  }
  if(aim===null){a.blocked=true;a.remaining=0;return}
  const angle=a.yaw+(crab?PI*.5:0),diff=atan2(sin(aim-angle),cos(aim-angle));
  const rate=k==='slither'||k==='turn'?2.4:4.7;
  a.turnRate=clamp(diff/dt,-rate,rate);
  a.yaw+=a.turnRate*dt;
  const direction=a.yaw+(crab?PI*.5:0);
  const stride=step*max(0,cos(diff))*(k==='jet'?1+.75*sin(a.phase*5):1);
  if(stride<1e-8)return;
  const x=a.x+sin(direction)*stride,z=a.z+cos(direction)*stride;
  if(!safe(a,x,z,others,env)){a.blocked=true;return}
  a.x=x;a.z=z;a.distance+=stride;a.velocity=stride/dt;a.moving=true;
}
function elevation(a,env,dt){
  const ground=floor(env,a),level=finite(env.levelAt?.(a.x,a.z)??env.level);
  const water=wet(env,a.x,a.z);
  let desired=0;
  if(a.branchHeight>0)desired=a.branchHeight;else if(airborne(a.action)&&a.action!=='land'){
    desired=1.92+.19*sin(a.phase*1.4);
  }
  a.altitude+=clamp(desired-a.altitude,-dt*1.85,dt*1.85);
  a.inWater=water&&a.altitude<.06;
  a.wetTime=a.inWater?(a.wetTime??0)+dt:0;
  a.grounded=!a.inWater&&a.altitude<.001;
  if(a.inWater){
    const depth=a.action==='dive'?1.08:a.action==='emerge'?.052:
      marine(a)?.45+.25*sin(a.phase*.84):a.species==='turtle'?.05:.1;
    const goal=max(ground,level-depth);
    a.y=max(ground,a.y+clamp(goal-a.y,-dt*.92,dt*.92))
  }else a.y=(water?level:ground)+a.altitude
}

function advance(a,agents,dt,env){
  if(a.paused)return;
  if(dist(a,a.zone)>a.zone.r+1e-6)a.started=false;
  if(!a.started){
    place(a,agents,env);
    if(!a.started)return
  }
  a.phase+=dt*a.tempo;a.elapsed+=dt;
  const [action,target]=chooseAction(a,agents,env,dt);
  if(action!==a.action){a.action=action;a.actionTime=0}
  a.actionTime+=dt;
  if((action==='pickup'&&a.actionTime>.55)||action==='carry')a.carrying=true;
  if(action==='drop'&&a.actionTime>.52)a.carrying=false;
  walk(a,agents,env,dt,target);
  elevation(a,env,dt);
}
export function stepAgents(agents,dt,env={}){
  if(!Number.isFinite(dt)||dt<=0)return agents;
  // Ignore stale wall time after Android resumes in the foreground.
  let left=min(dt,10);
  while(left>1e-9){
    const step=min(1/60,left);
    for(const a of agents)advance(a,agents,step,env);
    left-=step;
  }
  return agents
}
