import {Vector3,Quaternion,Euler} from 'three';
import {marineFits} from './marine-rig.js';

const {sin,cos,PI,max,min,abs}=Math,tau=2*PI;
const duration={idle:3.98,swim_idle:2.55,swim:1.04,sprint:.64,swim_dive:1.12,rise:1.12,turn_left:1.15,
  turn_right:1.15,dodge_left:.84,dodge_right:.84,attack_melee:1.24,hit:.72,look:3.64,
  prowl:1.94,fan:2.62,sound:3.07,tuck:2.76,jet:1.62,coil:2.04,spin:1.52};
const traits={
  fish:{tempo:.75,thrust:.81,wave:4.34},
  shark:{tempo:1.14,thrust:.76,wave:3.85},
  dolphin:{tempo:1.01,thrust:.72,wave:3.53},
  whale:{tempo:1.68,thrust:.62,wave:3.08},
  leviath:{tempo:1.15,thrust:1.22,wave:6.12},
  turtle:{tempo:1.48},octopus:{tempo:1.25}
};
const q=()=>new Quaternion();
const ramp=(t,a,b)=>{const u=max(0,min(1,(t-a)/(b-a)));return u*u*(3-2*u)};
const pulse=(t,a,b,c,d)=>ramp(t,a,b)-ramp(t,c,d);

function skeleton(bones){
  const ids=new Map(bones.map((b,i)=>[b.name,i]));
  const origin=[],world=[],parents=[],active=new Set();
  const local=bones.map(b=>new Vector3().fromArray(b.translation));
  const rest=bones.map(b=>q().fromArray(b.rotation||[0,0,0,1]).normalize());
  function visit(i){
    if(world[i])return;
    if(active.has(i)||!bones[i])throw new Error('Hiérarchie marine incorrecte.');
    active.add(i);
    const p=bones[i].parent;
    if(p>=0)visit(p);
    parents[i]=p<0?q():world[p];
    world[i]=parents[i].clone().multiply(rest[i]);
    origin[i]=local[i].clone().applyQuaternion(parents[i]);
    if(p>=0)origin[i].add(origin[p]);
    active.delete(i)
  }
  bones.forEach((b,i)=>visit(i));
  const hips=ids.get('Hips'),head=ids.get('Head');
  const radius=max(...origin.map(v=>v.distanceTo(origin[hips])));
  if(!(radius>1e-8))throw new Error('Écarte les articulations de la nageoire et de la tête.');
  const inverse=parents.map(v=>v.clone().invert());
  return {ids,local,rest,parents,inverse,hips,head,radius}
}

// Directional bends are solved in the original (+Y dorsal, +Z rostral)
// frame, then conjugated into each imported node's local bind frame.
export function marineClip(id,bones,profile,{speed=1,lift=true}={}){
  if(!marineFits(bones,profile)||!Object.prototype.hasOwnProperty.call(duration,id))throw new Error('Mouvement marin indisponible.');
  if(!(speed>0&&Number.isFinite(speed)))throw new Error('Vitesse incorrecte.');
  const {tempo,thrust,wave}=traits[profile],seconds=duration[id]*tempo;
  const {ids,rest,local,parents,inverse,hips,radius}=skeleton(bones);
  const frames=max(32,Math.ceil(seconds*30)),size=frames+1;
  const times=Float32Array.from({length:size},(_,i)=>seconds*i/frames/speed);
  const pos=new Float32Array(3*size),rot=bones.map(()=>new Float32Array(4*size));
  const tracks=[{bone:hips,path:'translation',times,values:pos}];
  const retract=[];
  if(id==='tuck')for(let j=1;j<=5;j++){
    const bone=ids.get('Cervical'+j);
    if(bone!==undefined){
      const tr={bone,path:'translation',times,values:new Float32Array(3*size)};
      tracks.push(tr);retract.push(tr)
    }
  }
  const mammal=profile==='dolphin'||profile==='whale',attack=id==='attack_melee';
  const restMode=id==='idle',low=restMode||id==='swim_idle'||id==='look'||id==='fan'||id==='tuck';
  const force=restMode?.18:low?.36:id==='sprint'?1.26:id==='prowl'?.69:id==='coil'?1.08:1;
  const down=id==='swim_dive'?1:id==='rise'?-1:0;
  const turn=id==='turn_left'?1:id==='turn_right'?-1:0;
  const dodge=id==='dodge_left'?1:id==='dodge_right'?-1:0;
  const delta=bones.map(q),e=new Euler(),vec=new Vector3(),out=q();
  function set(key,x=0,y=0,z=0){
    const i=ids.get(key);if(i!==undefined)delta[i].setFromEuler(e.set(x,y,z,'YXZ'))
  }
  for(let f=0;f<=frames;f++){
    const t=f/frames,phase=t*tau;
    const wind=attack?pulse(t,.02,.22,.25,.48):0;
    const snap=attack?pulse(t,.23,.49,.59,.94):0;
    const evade=dodge?dodge*pulse(t,.04,.32,.49,.97):0;
    const hit=id==='hit'?pulse(t,0,.165,.22,.96):0;
    const inspect=id==='look'?sin(phase)*sin(phase*.5)**2:0;
    const sound=id==='sound'?pulse(t,.03,.43,.58,.98):0;
    const jet=id==='jet'?pulse(t,.17,.41,.58,.98):0;
    const tuck=id==='tuck'?pulse(t,.08,.33,.7,.98):0;
    const beat=phase+snap*.7-wind*.32;
    const sway=force*sin(beat),heave=force*cos(beat);
    const shot=attack?snap-wind*.39:0;
    const spin=id==='spin'?tau*ramp(t,.08,.95):0;
    const pitch=.432*down+.73*sound+.038*heave+.095*wind-.067*snap-.168*hit;
    const yaw=.17*turn+.325*evade-.17*hit+.15*inspect;
    const roll=.061*sway-.27*turn-.54*evade+.28*hit+spin;
    // Buoyancy is a small periodic offset. The controller handles depth
    // and horizontal progress; the GLB never teleports one stroke's length.
    const surge=.014*heave+.193*shot-.109*hit;
    const bob=.025*sin(phase)+.014*heave+.16*jet+.049*snap;
    vec.set(.039*sway+.065*evade,lift?bob:0,surge).multiplyScalar(radius)
       .applyQuaternion(inverse[hips]).add(local[hips]).toArray(pos,3*f);
    for(const tr of retract)vec.copy(local[tr.bone]).multiplyScalar(1-.56*tuck).toArray(tr.values,3*f);
    if(profile==='octopus'){
      const squeeze=.46*force*(.5+.5*cos(beat))+.44*jet;
      set('Hips',pitch-.105*sway+.25*jet,yaw+.064*heave,roll);
      set('Head',.055*sway,.16*inspect+.035*heave,.029*heave);
      set('Chest',.11*heave-.103*jet,.05*sway,.025*sway);
      for(let j=1;j<=4;j++)set('Mantle'+j,.026*force*cos(beat-.46*j)-.033*jet,.011*sin(phase-.58*j),.014*heave);
      for(let j=0;j<8;j++){
        const key='Arm'+(j+1)+'Link',base=ids.get(key+'1');
        // Tangential hinge for this individual arm. Offset the phases so
        // the manipulators curl in a travelling sequence, not in unison.
        if(base===undefined)continue;
        vec.copy(local[base]).applyQuaternion(parents[base]);
        const theta=Math.atan2(vec.x,vec.z),ux=sin(theta),uz=cos(theta);
        const grab=max(0,uz)*snap;
        for(let k=1;k<=8;k++){
          const u=k/8,w=beat-.655*k+.925*j;
          const curl=(.03+.132*force)*sin(w)+.04*sin(phase+.19*k+j)+.064*squeeze;
          const hinge=k===1?squeeze*.82+.132*sin(w)-.65*grab+.14*wind:curl+.176*u*grab;
          set(key+k,uz*hinge-.059*grab,.069*cos(w)-ux*grab*(k<4?.27:-.12),-ux*hinge)
        }
      }
    }else if(profile==='turtle'){
      // Fore flippers are hydrofoils: change incidence on the return
      // stroke. The shorter rear paddles steer and correct roll.
      set('Hips',pitch+.094*sway,yaw,roll*.66);
      set('Chest',.004*heave,.006*sway,.003*heave);
      for(let k=1;k<=5;k++)set('Cervical'+k,-.034*heave-.089*tuck-.058*wind+.047*snap,.114*inspect+.021*sway-.029*turn);
      set('Head',-.092*sway+.17*tuck+.132*shot,.093*inspect+.045*heave);
      set('Jaw',.062+.039*sin(phase)+.33*wind-.061*snap);
      for(let k=1;k<=4;k++)set('Tail'+k,.02*heave,.065*force*sin(beat-.58*k)+.036*turn);
      for(const s of [-1,1])for(const fore of [true,false]){
        const key=fore?'ForePaddle':'RearPaddle',suffix=s>0?'_L':'_R';
        for(let k=1;k<=12;k++){
          const u=k/12,w=beat-1.42*u+(fore?0:PI)+s*(fore?.04:.61);
          const twist=(fore?.27:.16)*force*cos(w+.21);
          const sweep=(fore?.307:.19)*force*sin(w-.98)+.24*tuck+.21*s*turn;
          const stroke=(fore?.697:.346)*force*sin(w)+.126*s*turn+.17*down;
          const share=k===1?.59:.041;
          set(key+k+suffix,twist*share,s*share*sweep,s*share*(stroke-.17*force*u*cos(w)))
        }
      }
    }else{
      // Fish and sharks flex the body laterally. Cetaceans instead drive
      // horizontal flukes with a dorsoventral stroke. Use differences of
      // absolute bend angles so the amplitude cannot grow with joint count.
      const lash=attack&&(profile==='fish'||profile==='whale')?.57*wind-.896*snap:0;
      const snake=id==='coil';
      set('Hips',pitch+(mammal?.105*sway:0),yaw+(mammal?0:.092*sway)+.24*lash,roll);
      let prev=0;
      for(let j=1;j<=20;j++){
        const u=j/20;
        const amp=(snake?1.57:thrust)*force*u**1.29;
        const angle=amp*sin(beat-(snake?7.53:wave)*u)+u*(lash+.44*turn+.406*evade-.145*hit);
        const bend=angle-prev;prev=angle;
        set('Vertebra'+j,mammal?bend:.009*heave*u,mammal?.006*sway+.025*turn:bend,
          profile==='leviath'?.024*force*sin(beat-5*u):.003*heave)
      }
      for(let j=1;j<=10;j++){
        const u=j/10,key=j===3?'Chest':j===10?'Head':'Thoracic'+j;
        set(key,-.008*heave-(mammal?.012*sway:0)-.014*wind+.011*snap,
          .018*inspect-.009*sway-.031*turn+.003*force*cos(beat+u),.003*heave)
      }
      const open=attack?pulse(t,.079,.296,.351,.563):0;
      set('Jaw',.025+.021*sin(phase-.4)+(mammal?.13:.405)*open);
      for(let j=1;j<=4;j++)set('Dorsal'+j,-.014*heave+.036*wind,.017*sway,.035*force*sin(beat-.405*j));
      for(const s of [-1,1]){
        const suffix=s>0?'_L':'_R';
        const fan=id==='fan'?1-cos(phase):0;
        for(let j=1;j<=8;j++){
          const u=j/8,w=beat-u*1.35+s*.33;
          const share=j===1?.58:.072;
          const scull=profile==='fish'?.415:profile==='whale'?.308:profile==='shark'?.092:.222;
          const wag=(low?1:force)*scull*sin(w);
          set('Pectoral'+j+suffix,share*(.112*cos(w)-.22*down+.136*s*turn),
            s*share*(.097*sin(w+.74)+.215*shot-.229*fan+.117*evade*s),
            s*share*(wag+.278*s*turn+.342*s*evade+.216*fan-.137*hit))
        }
        for(let j=1;j<=6;j++){
          const u=j/6,lag=beat-wave-.53-1.21*u;
          const sweep=force*(.112-.056*u)*sin(lag)-lash*.118;
          if(mammal)set('Fluke'+j+suffix,sweep,s*.016*heave,s*.061*force*sin(lag-.61));
          else set('Caudal'+j+(s>0?'_Top':'_Bottom'),s*.019*heave,sweep,-s*.057*force*sin(lag-.61))
        }
      }
    }
    for(let i=0;i<bones.length;i++){
      const values=rot[i],k=4*f;
      out.copy(inverse[i]).multiply(delta[i]).multiply(parents[i]).multiply(rest[i]).normalize();
      if(f&&out.x*values[k-4]+out.y*values[k-3]+out.z*values[k-2]+out.w*values[k-1]<0)
        out.set(-out.x,-out.y,-out.z,-out.w);
      out.toArray(values,k)
    }
  }
  rot.forEach((values,bone)=>tracks.push({bone,path:'rotation',times,values}));
  return {name:id,tracks}
}
