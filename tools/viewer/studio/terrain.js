import {MathUtils} from 'three';
import {landscape} from './terrain-landscape.js';
const {clamp,smoothstep}=MathUtils;
const PI=Math.PI, limit=78;
const spawn=(x,z,heading=PI)=>({x,z,heading});
const within=(a,x,b)=>a<=x&&x<=b;
const gap={x:0,height:0,z:-15,depth:1.28,width:3.72};
const hurdle={x:0,z:-8,depth:.44,width:3.08,height:.56};
const ferry={x:0,z:-25,depth:8,width:3.72,length:2.55};
const trees=[
  {x:-5,z:-19.58,h:4.8,id:'tree',label:'Grimper à l’arbre'},
  {x:-43,z:29.42,h:5.35,id:'tree',label:'Grimper à l’arbre'},
  {x:12,z:21.42,h:4.55,id:'tree',label:'Grimper à l’arbre'}
];
const vine={x:-12,z:-18,h:6.95,length:4.45,id:'vine',label:'Saisir la liane'};
const climbs=[
  ...trees,vine,
  {x:-7,z:-35,h:3.55,id:'rock',label:'Escalader le mur'},
  {x:-12,z:-35,h:3.55,id:'rope',label:'Grimper à la corde'},
  {x:-2.75,z:-35,h:3.55,id:'ladder',label:'Monter à l’échelle'},
  {x:-9,z:-47,h:5.2,id:'rock',label:'Gravir la falaise'}
];
const mounts={
  horse:spawn(-3,-4),dragon:spawn(-9,-6),car:spawn(5,-5),bike:spawn(8,-3),
  boat:spawn(20,-6),plane:spawn(-22,-5),heli:spawn(-32,-5)
};
const spawns={
  start:spawn(0,0),hurdle:spawn(0,-4),gap:spawn(0,-11),platform:spawn(0,-19.5),
  tree:spawn(-5,-17.95),vine:spawn(-12,-16.55),wall:spawn(-7,-33.5),cliff:spawn(-9,-45.5),
  ladder:spawn(-2.75,-33.5),rope:spawn(-12,-33.5),bridge:spawn(0,-52),
  rocks:spawn(-44,16),water:spawn(35,5),runway:spawn(-22,8),
  horse:spawn(-1.6,-4),dragon:spawn(-7.35,-6),car:spawn(3.4,-5),bike:spawn(9.1,-3),
  boat:spawn(18.35,-6),plane:spawn(-20.6,-3.3),heli:spawn(-30.3,-4.7)
};
for(const [id,p] of Object.entries(mounts)){
  const s=spawns[id];s.heading=Math.atan2(p.x-s.x,p.z-s.z)
}
const inPit=(pit,x,z)=>Math.abs(x-pit.x)<pit.width*.5&&Math.abs(z-pit.z)<pit.depth*.5;
const lake=(x,z)=>x>18||x>-15&&within(-63,z,-55);
const onPier=(x,z)=>within(15.8,x,18.7)&&Math.abs(z+6)<=1.32;
const onBridge=(x,z)=>Math.abs(x)<1.17&&within(-64,z,-54);
const highway=(x,z)=>within(2.35,x,10.05)&&within(-63.25,z,-54.75);
const water=(x,z)=>lake(x,z)&&!onBridge(x,z)&&!highway(x,z)&&!onPier(x,z);
const bridgeY=(z,t)=>{
  const u=clamp((-z-54)/10,0,1);
  return .055+Math.sin(PI*u)*(.68+.042*Math.sin(2.5*t+6*u))
};
function hills(x,z){
  const u=(x+44)/13,v=z/21;
  if(Math.abs(u)>=1||Math.abs(v)>=1)return 0;
  const smooth=(1-u*u)**2*(1-v*v)**2*smoothstep(Math.hypot(x+32,z+5),5.5,9);
  return (1.42+.66*Math.cos(x*.71+z*.82)+.48*Math.sin(x*1.12-z*.67)+.36*Math.sin(1.7*z))*smooth
}
function bed(x,z){
  if(x>=18)return -10.7+1.15*Math.sin(.28*x)*Math.cos(.3*z);
  return -5.9+.3*Math.cos(.4*x)
}
// Keep the collision height of each triangle identical to the visible low-poly ground.
function sampleGrid(x,z,step,fn){
  const x0=Math.floor(x/step)*step,z0=Math.floor(z/step)*step;
  const u=(x-x0)/step,v=(z-z0)/step;
  return u+v<=1?fn(x0,z0)*(1-u-v)+fn(x0+step,z0)*u+fn(x0,z0+step)*v:
    fn(x0+step,z0+step)*(u+v-1)+fn(x0+step,z0)*(1-v)+fn(x0,z0+step)*(1-u)
}
const endPad=.6;
const front=(a)=>a.id==='vine'?a.z+.1:a.z+.36;
const holdHeight=2.06;
const reach=.1;
const move=(p,x,y,z)=>{p.x=x;p.y=y;p.z=z};
const step=(u,a,b)=>a+(b-a)*u;
const circle=(x,z,cx,cz,r)=>(x-cx)**2+(z-cz)**2<r*r;

export function createTerrain(scene){
  let time=0,deck=ferry.z,lastDeck=deck,action=null,near=null,pressed=false,cooldown=0;
  let theta=0,omega=0;
  const walls=[
    {x:-7.9,z:-37.2,w:12.4,d:4.4,h:3.55},
    {x:-8.5,z:-49.7,w:13,d:5.4,h:5.2}
  ];
  const solids=[];
  function obstacle(x,z,r,h){solids.push({x,z,r,h})}
  for(const a of trees)obstacle(a.x,a.z-.42,.42,a.h+1);
  const graphics=landscape(scene,{mounts,walls,trees,vine,climbs,gap,hurdle,ferry,obstacle,
    bridgeY,hills,bed,limit});
  function onDeck(x,z){
    return Math.abs(x)<ferry.width*.5&&Math.abs(z-deck)<ferry.length*.5
  }
  function platformY(){return .03+.023*Math.sin(time*2.7)}
  function ground(x,z){
    if(onBridge(x,z))return bridgeY(z,time);
    if(onPier(x,z))return .12;
    if(water(x,z))return bed(x,z);
    if(inPit(hurdle,x,z))return hurdle.height;
    if(inPit(gap,x,z))return -1.32;
    if(inPit(ferry,x,z))return onDeck(x,z)?platformY():-1.6;
    for(const a of walls)if(Math.abs(x-a.x)<=a.w*.5&&Math.abs(z-a.z)<=a.d*.5)return a.h;
    return x<-31&&x>-57&&Math.abs(z)<21?sampleGrid(x,z,1,hills):0
  }
  // Returns an obstruction at the supplied world height. Terrain, water and
  // world bounds are sampled separately for ground, marine and air vehicles.
  function blocked(x,z,y=0,r=.32,vault=false){
    for(const a of walls)if(y<a.h-.03&&Math.abs(x-a.x)<a.w*.5+r&&Math.abs(z-a.z)<a.d*.5+r)return true;
    if(!vault&&y<hurdle.height-.03&&Math.abs(x)<hurdle.width*.5+r&&Math.abs(z-hurdle.z)<hurdle.depth*.5+r)return true;
    if(within(-63,z,-55)){
      if(y<1.6&&Math.abs(Math.abs(x)-1.12)<r+.03)return true;
      if(y<.65&&Math.abs(Math.abs(x-6.2)-3.79)<r+.055)return true
    }
    for(const c of solids)if(y<c.h&&Math.abs(c.x-x)<r+c.r&&circle(x,z,c.x,c.z,c.r+r))return true;
    return false
  }
  function update(dt,t=time+dt,immersed=false,focus){
    time=t;lastDeck=deck;
    const amplitude=(ferry.depth-ferry.length)*.5;
    // A flat portion of the sine gives a short, predictable boarding window.
    deck=ferry.z+clamp(Math.sin(t*.92)*1.24,-1,1)*amplitude;
    if(!action||action.type!=='vine')theta*=Math.exp(-dt*3);
    graphics?.update(time,deck,platformY(),theta,immersed,focus)
  }
  function reset(){
    action=near=null;pressed=false;cooldown=omega=theta=0;lastDeck=deck
  }
  function interact(){
    if(!near&&!action)return false;
    pressed=true;
    return true
  }
  function nearest(p){
    if(p.y>.42)return null;
    let choice=null,dmin=Infinity;
    for(const a of climbs){
      const dz=p.z-front(a),dx=p.x-a.x,d=dx*dx+dz*dz;
      if(d<dmin&&d<2.1**2&&Math.abs(dx)<1.3&&dz>(a===vine?-2:-.23)){
        choice=a;dmin=d
      }
    }
    return choice
  }
  function advance(p,dx,dz,airborne=false,vault=false){
    let x=clamp(p.x+dx,-limit,limit),z=clamp(p.z+dz,-limit,limit);
    const y=p.y;
    const pass=(u,v)=>{
      const level=ground(u,v);
      if(blocked(u,v,y+.09,.26,vault))return false;
      if(vault&&inPit(hurdle,u,v))return true;
      if(!airborne&&((inPit(ferry,u,v)&&!onDeck(u,v))||inPit(gap,u,v)))return false;
      return level-y<.43
    };
    if(pass(x,z)) {p.x=x;p.z=z}
    else if(dx&&pass(x,p.z))p.x=x;
    else if(dz&&pass(p.x,z))p.z=z;
  }
  function leap(p,heading,dx,dz,auto,canClimb){
    const type=auto===hurdle&&canClimb?'vault':'jump';
    const H=auto===hurdle?.79:auto===gap?.64:.7;
    // Unassisted jumps cannot land in a pit or pull the actor up a cliff.
    if(!auto){
      for(let f=1;f>=0;f-=.05){
        const x=p.x+dx*f,z=p.z+dz*f;
        if(!inPit(ferry,x,z)&&!inPit(gap,x,z)&&!blocked(x,z,p.y,.28)){
          dx*=f;dz*=f;break
        }
        if(f<.06)dx=dz=0
      }
    }
    const floor=ground(p.x+dx,p.z+dz);
    action={type,t:0,heading,dx,dz,height:H,start:p.y,length:type==='vault'?.84:1.05,
      to:Math.abs(floor-p.y)>.43?p.y:floor,vault:auto===hurdle}
  }
  function autoJump(p,dx,dz,canClimb,manual){
    const length=Math.hypot(dx,dz);
    if(p.y>.15||length<1e-6||Math.abs(p.x)>4||p.z<-18||p.z>-5)return false;
    const vx=dx/length,vz=dz/length;
    // Clip the heading ray against both slabs; this works from either side
    // and when a joystick approaches the corner at an oblique angle.
    for(const a of [hurdle,gap]){
      let enter=-Infinity,exit=Infinity;
      for(const [delta,half,dir] of [[a.x-p.x,a.width*.5,vx],[a.z-p.z,a.depth*.5,vz]]){
        if(Math.abs(dir)<1e-8){
          if(Math.abs(delta)>half){enter=Infinity;break}
        }else{
          const lo=(delta-half)/dir,hi=(delta+half)/dir;
          enter=Math.max(enter,Math.min(lo,hi));exit=Math.min(exit,Math.max(lo,hi))
        }
      }
      if(exit<=0||enter>exit||enter>(manual?1.26:endPad)+length)continue;
      leap(p,Math.atan2(vx,vz),vx*(exit+endPad),vz*(exit+endPad),a,canClimb);
      return true
    }
    return false
  }
  function release(p,vz=0,vy=0){
    action={type:'fall',t:0,vz,vy,start:p.y}
  }
  function startClimb(p,a){
    const distance=Math.hypot(p.x-a.x,p.z-front(a));
    action={type:'approach',a,t:0,x:p.x,z:p.z,length:Math.max(.09,distance/2.5)}
  }
  function tick(delta,p,heading,opts={}){
    const dt=clamp(delta,0,.1);
    const {dx=0,dz=0,axis=0,side=0,jump=false,canClimb=true}=opts;
    const trigger=pressed;pressed=false;
    const result=(clip=null,phase=null,context='',locked=!!action)=>({
      clip,phase,context,locked,wet:!locked&&water(p.x,p.z),heading
    });
    cooldown=Math.max(0,cooldown-dt);
    if(!action){
      if(canClimb&&trigger&&near)startClimb(p,near);
      else if(jump&&!autoJump(p,dx,dz,canClimb,true)){
        const len=Math.hypot(dx,dz),travel=Math.min(3.8,.59*len/Math.max(.001,dt));
        const f=len?travel/len:0;
        leap(p,heading,dx*f,dz*f,null,canClimb)
      }else if(!action&&!autoJump(p,dx,dz,canClimb,false)){
        // Carry only a passenger who was standing on the moving deck.
        if(Math.abs(p.x)<ferry.width*.5&&Math.abs(p.z-lastDeck)<ferry.length*.5&&inPit(ferry,p.x,p.z)){
          p.z+=deck-lastDeck
        }
        advance(p,dx,dz);
        const floor=ground(p.x,p.z);
        if(!water(p.x,p.z)&&p.y-floor>.43){
          release(p)
        }else{
          p.y=Math.max(0,floor);near=canClimb&&cooldown<=0?nearest(p):null;
          return result(null,null,near?.label||'')
        }
      }
      near=null
    }
    const s=action,a=s.a;s.t+=dt;
    const f=s.length?clamp(s.t/s.length,0,1):0;
    switch(s.type){
      case 'vault':
      case 'jump':{
        heading=s.heading;
        const u=s.type==='vault'?clamp((f-.155)/.68,0,1):clamp((f-.235)/.515,0,1);
        p.y=step(u,s.start,s.to)+4*u*(1-u)*s.height;
        const delta=u-(s.u||0);s.u=u;
        advance(p,s.dx*delta,s.dz*delta,true,s.vault);
        // Hurdles are passable only in the aerial part of the vault.
        if(f===1){
          const y=ground(p.x,p.z);
          if(!water(p.x,p.z)&&p.y>y+.42)release(p);
          else{p.y=Math.max(0,y);action=null}
        }
        return result(s.type,f,'',true)
      }
      case 'approach':{
        heading=PI;
        move(p,step(f,s.x,a.x),0,step(f,s.z,front(a)));
        if(f===1)action={type:a===vine?'grab':'climb',a,t:0};
        return result('walk')
      }
      case 'climb':{
        heading=PI;
        const trunk=a.id==='tree',target=trunk?a.h-holdHeight:a.h-1.05;
        const dir=axis<-.18?axis:1+.45*Math.max(0,axis);
        if(trigger||jump){release(p,1.3,.8);return result('fall')}
        const dy=dir*dt*.58/1.3*1.72;
        p.y=clamp(p.y+dy,0,target);
        if(p.y>=target){
          if(trunk)action={type:'hang',t:0,a};
          else action={type:'mantle',t:0,length:.94,a}
        }else if(p.y===0&&dir<0){action=null;cooldown=.5}
        const phase=(p.y/.58)%1;
        return result('climb_'+a.id,phase,'Lâcher',true)
      }
      case 'hang':{
        heading=PI;
        p.x=clamp(p.x+side*dt*.92,a.x-1.22,a.x+1.22);
        if(trigger||jump||axis<-.7){release(p,1.15,.85);return result('fall')}
        return result('branch_hang',null,'Lâcher')
      }
      case 'mantle':{
        heading=PI;
        p.z=a.z+.36-.72*smoothstep(f,.34,.96);
        p.y=a.h-1.05+1.05*smoothstep(f,.04,.78);
        if(f===1){action=null;cooldown=.4}
        return result('mantle',f,'',true)
      }
      case 'grab':{
        heading=PI;
        const u=Math.min(1,s.t/.65);
        p.y=(vine.h-vine.length-holdHeight)*smoothstep(u,.13,.8);
        if(u===1){action={type:'vine',t:0,a};omega=1.28;theta=0}
        return result('vine_grab',u)
      }
      case 'vine':{
        heading=PI;
        const L=vine.length,sub=Math.max(1,Math.ceil(dt*120)),h=dt/sub;
        // A damped pendulum with a limited pump near the bottom of its arc.
        for(let i=0;i<sub;i++){
          const pump=(.07+.45*Math.abs(axis))*Math.max(0,1-Math.abs(theta))*Math.sign(omega);
          omega=clamp(omega+h*(-9.81/L*Math.sin(theta)-.045*omega+pump),-1.69,1.69);
          theta+=h*omega
        }
        // The hands and the rope use the very same angle even at low frame rates.
        if(graphics)graphics.swing.rotation.x=theta;
        move(p,a.x,a.h-L*Math.cos(theta)-holdHeight,a.z-L*Math.sin(theta)+reach);
        if(trigger||jump){
          release(p,-omega*L*Math.cos(theta),1.6+omega*L*Math.sin(theta));
          return result('fall')
        }
        return result('vine_swing',null,'Se propulser')
      }
      case 'fall':{
        s.vy-=9.81*dt;
        p.y+=dt*(s.vy+4.905*dt);
        advance(p,dx*.32,s.vz*dt+dz*.32,true);
        const floor=water(p.x,p.z)?0:ground(p.x,p.z);
        if(p.y<=floor){
          p.y=floor;action={type:'land',t:0,length:.5};cooldown=.5
        }
        return result(canClimb?'fall':'jump',canClimb?null:.59)
      }
      case 'land':{
        if(f===1)action=null;
        return result('land',f,'',true)
      }
    }
    return result()
  }
  update(0,0);
  return {mounts,spawns,obstacles:{hurdle,gap,ferry},ground,water,blocked,tick,interact,reset,update,limit}
}
