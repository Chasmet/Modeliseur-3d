// Portrait motion in the model's rest frame. +Y up, +Z forward and +X
// the subject's left. All linear displacements use the eye separation.
import {Euler,Quaternion,Vector3} from 'three';
import {faceCatalogue,faceNuances,facePoses} from './face-catalog.js';

const {PI,abs,min,max,sin,cos}=Math, TAU=2*PI;
const clamp=(v,lo=0,hi=1)=>max(lo,min(hi,v));
const ease=t=>t<=0?0:t>=1?1:t*t*(3-2*t);
const pulse=(t,a,b,c,d)=>ease((t-a)/(b-a))-ease((t-c)/(d-c));
const seconds={
  idle:5.2,breath:4.6,sigh:3.75,listen:3.95,shrug:2.25,
  blink:2.55,wink_left:1.75,wink_right:1.75,glance_left:2.25,glance_right:2.25,scan:3.85,look_up:2.5,look_down:2.5,
  smile:2.9,laugh:3.45,surprise:2.2,anger:3.1,sadness:3.85,fear:2.65,skeptical:2.65,disgust:2.6,sniff:2.5,sneer:2.35,
  talk:3.9,whisper:3.3,rap:4,sing:4.65,vowels:5,
  nod:2.05,shake_head:2.15,tilt:2.85,turn:3.1,breeze:5.25,gust:3.55,hair_flip:2.4
};

// Jaw opening, spread at the corners, lip protrusion and upper lip lift.
// Intentional diction examples, not recognition or playback of a recording.
const vowels={
  A:[.95,.3,.03,.77],E:[.48,.29,.12,.43],I:[.21,.95,0,.54],
  O:[.67,-.59,.77,.62],U:[.24,-.85,1,.22],M:[0,0,.04,0],
  F:[.1,.24,0,.45],T:[.17,.08,.07,.15],_: [0,0,0,0]
};
// In-between frames ease into the next vowel. Repeated consonants insert
// real closures, e.g. the silences between the bars of the rap.
const phrases={
  vowels:'__AA__EE__II__OO__UU__',
  talk:'_MATEIFAOMMOUIT__TEFAMMUIAETO__',
  whisper:'_TOMMIFEA__FUIMMAEOT__',
  rap:'_MATEITAMMOUFATEMMIATOMMIEFAOTT__TAMMUIFEATTOMMA__',
  sing:'_MAAAAEIIIMOUUUUMMAAAAAFOOOOEEIIIAAAAA__'
};
function voice(id,t){
  const text=phrases[id],u=t*(text.length-1),k=Math.floor(u);
  const a=vowels[text[k]],b=vowels[text[min(k+1,text.length-1)]];
  const f=ease(u-k);
  return a.map((v,i)=>v+(b[i]-v)*f)
}

// One coordinated performance drives every body region. The eyes lead
// turns, the shoulders follow the neck and blinks take a fixed time in
// seconds rather than expanding into a slow wink on a longer recording.
function act(id,t,options,nuance){
  const [,strength,bias,bend,view,slant,warmth,browLift,narrow]=nuance;
  t+=bias*sin(TAU*t)/TAU;
  const a=t*TAU,accent=pulse(t,.055,.32,.61,.955),hold=pulse(t,.12,.31,.64,.91);
  const blinkAt=center=>pulse((t-center)*seconds[id],-.084,-.014,.028,.157);
  const side=id.endsWith('_left')?1:-1;
  let pitch=0,yaw=0,roll=0,gx=0,gy=0,blink=0,wink=0,squint=0,wide=0;
  let brow=0,browSlope=0,browSplit=0,smile=0,smirk=0,jaw=0,round=0,lip=0;
  let nose=0,wrinkle=0,flare=0,wind=0,lean=0,twist=0,lift=0,asymmetry=0;
  let inhale=.36*pulse(t,0,.395,.435,1);
  switch(id){
    case 'idle':
      gx=.13*pulse(t,.107,.131,.28,.303)-.18*pulse(t,.52,.545,.697,.72);
      gy=-.055*pulse(t,.24,.263,.406,.43);
      yaw=.078*pulse(t,.137,.24,.28,.42)-.11*pulse(t,.565,.64,.73,.85);
      roll=.067*accent;pitch=.04*pulse(t,.44,.535,.55,.72);
      blink=blinkAt(.36)+blinkAt(.804);
      smile=.49*pulse(t,.28,.48,.66,.89);brow=.44*pulse(t,.14,.24,.305,.44);
      break;
    case 'breath':
      inhale=pulse(t,.027,.421,.49,.96);pitch=-.135*inhale;
      blink=blinkAt(.68);flare=.77*inhale;jaw=.26*pulse(t,.5,.61,.77,.94);
      break;
    case 'sigh':{
      const out=pulse(t,.35,.55,.67,.95);
      inhale=pulse(t,.035,.275,.324,.65);lean=.094*out;pitch=-.19*inhale+.18*out;
      blink=pulse(t,.24,.311,.49,.59);gy=-.23*out;smile=-.24*out;
      jaw=.49*out;round=.54*out;brow=-.31*out;flare=.5*inhale;
      break
    }
    case 'listen':
      gx=.27*pulse(t,.096,.125,.64,.67);yaw=.28*accent;roll=-.20*hold;
      lean=.069*hold;pitch=.11*pulse(t,.56,.64,.66,.77);
      brow=.46*hold;browSplit=.32*hold;blink=blinkAt(.777);
      break;
    case 'shrug':
      lift=pulse(t,.105,.305,.45,.753);asymmetry=.26*pulse(t,.12,.27,.54,.73);
      roll=.13*accent;pitch=.11*hold;brow=.95*accent;smile=-.45*hold;
      gy=.24*pulse(t,.164,.225,.47,.54);blink=blinkAt(.64);
      break;
    case 'blink':
      blink=blinkAt(.35)+blinkAt(.714)+blinkAt(.822);
      break;
    case 'wink_left':case 'wink_right':
      wink=pulse(t,.215,.32,.463,.69);
      roll=-side*.106*hold;smirk=side*.51*accent;smile=.4*accent;
      browSplit=-side*.61*hold;brow=.21*hold;
      break;
    case 'glance_left':case 'glance_right':
      gx=side*(.45*pulse(t,.132,.179,.62,.676)-.1*pulse(t,.26,.338,.49,.555));
      yaw=side*.145*pulse(t,.202,.361,.59,.79);browSplit=side*.4*accent;
      break;
    case 'scan':
      gx=.409*pulse(t,.065,.096,.292,.336)-.405*pulse(t,.294,.335,.688,.725)
        +.155*pulse(t,.731,.76,.85,.882);
      yaw=.21*pulse(t,.105,.221,.275,.423)-.315*pulse(t,.348,.47,.65,.82);
      gy=.107*pulse(t,.21,.23,.58,.619);blink=blinkAt(.32);brow=.39*accent;
      break;
    case 'look_up':case 'look_down':{
      const d=id==='look_up'?1:-1;
      gy=d*.296*pulse(t,.115,.16,.658,.71);
      pitch=-d*.205*pulse(t,.206,.385,.658,.86);brow=d*.55*accent;
      blink=blinkAt(.756);break
    }
    case 'smile':
      smile=.99*accent;smirk=.11*pulse(t,.05,.22,.33,.655);
      jaw=.175*hold;lip=.54*hold;squint=.25*hold;brow=.315*accent;roll=-.08*hold;
      blink=blinkAt(.798);break;
    case 'laugh':{
      const bursts=(.5-.5*cos(5*a+.5))*hold;
      smile=accent;lip=.9*accent;squint=.63*hold;blink=pulse(t,.32,.39,.44,.534);
      pitch=-.235*accent+.1*bursts;jaw=.48*accent+.49*bursts;
      lift=.37*bursts;lean=.059*bursts;roll=.073*hold;brow=.29*accent;
      break
    }
    case 'surprise':{
      const jolt=pulse(t,.09,.181,.364,.79);
      lean=-.102*jolt;pitch=-.083*jolt;wide=jolt;brow=jolt;
      jaw=.93*pulse(t,.134,.267,.43,.81);round=.73*jaw;lift=.54*jolt;
      blink=blinkAt(.742);break
    }
    case 'anger':
      brow=-.87*accent;browSlope=.97*accent;squint=.36*accent;smile=-.37*hold;
      flare=.94*hold;wrinkle=.46*hold;pitch=.189*accent;lean=.079*hold;
      gy=.15*hold;lift=.27*accent;break;
    case 'sadness':
      browSlope=-.97*accent;brow=.15*hold;smile=-.85*hold;pitch=.25*accent;
      roll=.134*hold;blink=pulse(t,.406,.46,.526,.634);gy=-.207*accent;
      lean=.074*hold;lift=-.26*hold;break;
    case 'fear':
      wide=accent;brow=.76*accent;browSlope=-.74*hold;jaw=.48*hold;smile=-.65*hold;
      lean=-.096*accent;pitch=.089*hold;lift=.67*hold;
      gx=.3*pulse(t,.18,.23,.31,.356)-.34*pulse(t,.35,.389,.56,.59);
      blink=blinkAt(.71);break;
    case 'skeptical':
      browSplit=.939*hold;brow=.069*accent;smirk=-.499*accent;
      pitch=.051*hold;roll=-.154*accent;yaw=-.179*hold;gx=.21*hold;
      squint=.185*hold;blink=blinkAt(.776);break;
    case 'disgust':
      wrinkle=.92*accent;flare=.7*accent;nose=-.36*hold;lip=.74*hold;
      brow=-.65*hold;squint=.54*accent;smile=-.64*hold;smirk=-.21*hold;
      yaw=.319*hold;roll=.113*accent;lean=-.081*accent;break;
    case 'sniff':{
      const sniff=pulse(t,.125,.201,.232,.349)+.91*pulse(t,.39,.495,.537,.689);
      flare=sniff;wrinkle=.635*sniff;lift=.21*sniff;pitch=-.116*sniff;
      brow=.31*accent;squint=.27*sniff;break
    }
    case 'sneer':
      wrinkle=.76*hold;flare=.601*accent;nose=.675*hold;smirk=.61*hold;
      lip=.51*hold;browSplit=-.51*hold;squint=.23*hold;roll=-.085*accent;break;
    case 'talk':case 'whisper':case 'rap':case 'sing':case 'vowels':{
      [jaw,smile,round,lip]=voice(id,t);
      if(id==='talk'){
        yaw=.13*accent*sin(a);pitch=.1*accent*sin(3*a);
        blink=blinkAt(.532);brow=.58*pulse(t,.11,.185,.29,.41);
        browSplit=.365*pulse(t,.46,.57,.655,.84);lift=.17*hold
      }else if(id==='whisper'){
        jaw*=.34;lip*=.63;round=.42*round+.3*accent;lean=.104*accent;
        yaw=.265*hold;roll=-.157*hold;brow=.51*accent;squint=.19*hold
      }else if(id==='rap'){
        const beat=sin(6*a)*accent;
        pitch=.145*beat;roll=.118*accent*sin(3*a);lean=.06*accent+.037*beat;
        asymmetry=.55*accent*sin(3*a);brow=-.44*accent+.276*beat;blink=blinkAt(.655)
      }else if(id==='sing'){
        pitch=-.228*accent;roll=.127*accent*sin(a);brow=.71*accent;
        blink=pulse(t,.54,.606,.736,.853);jaw*=1+.044*sin(24*a);lift=.27*accent
      }
      break
    }
    case 'nod':
      pitch=.285*pulse(t,.097,.256,.269,.432)-.109*pulse(t,.332,.44,.455,.54)
        +.237*pulse(t,.446,.575,.616,.82);blink=blinkAt(.27);smile=.29*hold;gy=.45*pitch;break;
    case 'shake_head':
      yaw=.41*accent*sin(2*a);gx=-.42*yaw;pitch=.055*hold;
      smile=-.27*hold;brow=-.37*hold;blink=blinkAt(.68);break;
    case 'tilt':
      roll=.341*accent;pitch=.06*hold;gx=.11*hold;browSplit=.54*hold;smile=.24*hold;break;
    case 'turn':
      gx=.263*pulse(t,.041,.09,.211,.341)-.192*pulse(t,.646,.688,.79,.92);
      yaw=.701*pulse(t,.115,.355,.591,.862);twist=.224*pulse(t,.21,.439,.609,.95);
      pitch=-.053*hold;blink=blinkAt(.686);break;
    case 'breeze':
      wind=(.435+.171*sin(2*a)+.135*sin(5*a))*pulse(t,0,.162,.824,1);
      pitch=-.13*accent;blink=blinkAt(.37);smile=.32*hold;break;
    case 'gust':
      wind=pulse(t,.067,.219,.46,.617)+.61*pulse(t,.557,.62,.7,.802);
      roll=-.151*wind;twist=-.086*hold;squint=.57*wind;blink=blinkAt(.283);brow=-.32*hold;break;
    case 'hair_flip':
      pitch=.29*pulse(t,.035,.213,.249,.416)-.426*pulse(t,.261,.429,.484,.805);
      yaw=-.236*pulse(t,.054,.21,.23,.398)+.483*pulse(t,.272,.475,.55,.819);
      roll=.293*pulse(t,.205,.368,.405,.662);lift=.26*hold;blink=blinkAt(.35);break;
  }
  const f=options.intensity,effort=f*strength;
  inhale*=options.breath;
  // Neck and chest move more slowly and through a smaller arc than the head.
  return {
    lean:lean*effort-.022*inhale,twist:twist*effort,lift:lift*effort,asymmetry:asymmetry*effort,inhale,
    pitch:(pitch*strength+bend*accent)*f-.034*inhale,
    yaw:clamp((yaw*strength+view*accent)*f,-1.03,1.03),
    roll:(roll*strength+slant*accent)*f,wind:wind*effort,
    gx:clamp(gx*effort*options.gaze,-.47,.47),gy:clamp(gy*effort*options.gaze,-.33,.33),
    blink:clamp(blink*f),wink:clamp(wink*f)*side,squint:clamp((squint*strength+narrow*accent)*f),wide:clamp(wide*effort),
    brow:(brow*strength+browLift*accent)*f,browSlope:browSlope*effort,browSplit:browSplit*effort,
    smile:(smile*strength+warmth*accent)*f,smirk:smirk*effort,jaw:clamp(jaw*effort*options.mouth),
    round:clamp(round*effort*options.mouth),lip:clamp(lip*effort*options.mouth),
    nose:nose*effort,wrinkle:wrinkle*effort,flare:flare*effort+.17*inhale}
}

// A damped angular spring follows the acceleration of the head and the
// wind pressure. Short bangs respond first. Longer locks and their ends
// retain momentum during a reversal. Warm-up makes the solution periodic.
function hairDynamics(poses,seconds){
  const n=poses.length,dt=seconds/n;
  let sx=0,sz=0,vx=0,vz=0,tx=0,tz=0,ux=0,uz=0;
  for(let i=0;i<2*n;i++){
    const p=poses[i%n],prev=poses[(i+n-1)%n],a=TAU*(i%n)/n;
    const dx=(p.pitch-prev.pitch+p.lean-prev.lean)/dt;
    const dy=(p.yaw-prev.yaw+p.twist-prev.twist)/dt;
    const dz=(p.roll-prev.roll)/dt;
    const targetX=-.45*p.pitch-.072*dx+.102*p.wind;
    const targetZ=-.44*p.roll-.087*dz-.039*dy+(.32+.057*sin(5*a))*p.wind;
    for(let sub=0;sub<2;sub++){
      const h=.5*dt;
      vx+=(247*(targetX-sx)-17*vx)*h;vz+=(247*(targetZ-sz)-17*vz)*h;
      sx+=vx*h;sz+=vz*h;
      ux+=(104*(sx-tx)-11*ux)*h;uz+=(104*(sz-tz)-11*uz)*h;
      tx+=ux*h;tz+=uz*h
    }
    p.hair={sx,sz,tx,tz,dy}
  }
}

function skeleton(bones){
  const names=new Map(bones.map((b,i)=>[b.name,i]));
  const basis=[],position=[],seen=new Set(),identity=new Quaternion();
  const rest=bones.map(b=>new Quaternion().fromArray(b.rotation??[0,0,0,1]).normalize());
  function visit(i){
    if(basis[i])return;
    if(!bones[i]||seen.has(i))throw new Error('Vérifie la hiérarchie du visage.');
    seen.add(i);
    const {parent,translation}=bones[i];
    if(parent>=0)visit(parent);
    basis[i]=rest[i].clone();
    position[i]=new Vector3().fromArray(translation);
    if(parent>=0){
      basis[i].premultiply(basis[parent]);
      position[i].applyQuaternion(basis[parent]).add(position[parent])
    }
  }
  bones.forEach((_,i)=>visit(i));
  const l=position[names.get('Eye_L')],r=position[names.get('Eye_R')];
  const span=l&&r?l.distanceTo(r):0;
  if(!names.has('Head')||!(Number.isFinite(span)&&span>1e-8))throw new Error('Vérifie la tête et l’écart entre les yeux.');
  const inverse=bones.map(b=>(basis[b.parent]??identity).clone().invert());
  return {bones,names,span,inverse,basis}
}

function channels(p,options,turn,move){
  const {inhale,lift,yaw,roll,pitch,gx,gy,blink,wide,squint,jaw,round,lip}=p;
  const {hair,mouth}=options,{sx,sz,tx,tz,dy}=p.hair;
  const sway=p.wind*hair;
  turn('Chest',p.lean,p.twist,.081*roll);
  move('Chest',0,.044*inhale,.032*inhale);
  turn('Neck',.36*pitch,.36*yaw,.315*roll);
  turn('Head',.64*pitch,.64*yaw,.604*roll);
  turn('Jaw',.245*jaw);
  move('LipTop',0,.04*lip,.048*round);
  move('LipBottom',0,-.028*jaw+.02*round,.042*round);
  turn('HairBack',clamp(hair*(.29*tx+.17*sx),-.19,.19),clamp(-.032*dy*hair,-.2,.2),clamp(tz*hair,-.27,.27));
  for(const s of [-1,1]){
    const tag=s===1?'_L':'_R',wink=max(0,p.wink*s);
    const shrug=clamp(lift+s*p.asymmetry,-.45,1.25);
    move('Shoulder'+tag,0,.068*inhale+.155*shrug,.057*shrug);
    turn('Shoulder'+tag,-.041*shrug,0,s*(.092*shrug+.038*inhale));
    turn('Eye'+tag,-gy,gx);
    const closed=max(blink,wink);
    // The upper lid tracks a downward gaze, then covers the iris during a
    // blink. Both edges meet independently of the current gaze direction.
    const top=clamp(-.47*gy+.29*squint-.13*wide,-.145,.43);
    const bottom=clamp(.19*gy+.22*squint-.049*wide,-.065,.205);
    turn('LidTop'+tag,top*(1-closed)+.57*closed);
    turn('LidBottom'+tag,-bottom*(1-closed)-.28*closed);
    const brow=clamp(p.brow+s*p.browSplit-.2*wink,-1,1);
    move('Brow'+tag,-s*.032*max(0,-brow),.09*brow,0);
    turn('Brow'+tag,0,0,s*clamp(.239*p.browSlope+.123*s*p.browSplit,-.25,.25));
    const wr=clamp(p.wrinkle+s*p.nose);
    move('Nose'+tag,s*.028*clamp(p.flare),.03*wr,.013*wr);
    const smile=clamp((p.smile+s*p.smirk)*mouth,-1,1);
    move('LipCorner'+tag,s*.055*smile,.09*smile-.041*jaw,.024*round-.017*max(0,smile));
    // Keep the side locks outside the cheeks as they settle.
    const swing=hair*(.63*sz+.21*tz)+.075*s*sway;
    turn('HairFront'+tag,clamp(min(0,-.024*sway)+sx*hair*.37,-.165,.068),0,clamp(.43*sz*hair,-.19,.19));
    turn('HairSide'+tag,clamp(hair*(.27*sx+.15*tx+.017*s*dy),-.14,.22),0,s*clamp(s*swing,-.084,.352));
    turn('HairTip'+tag,clamp(hair*(.61*tx-.351*sx),-.257,.257),0,clamp(hair*(.82*tz-.38*sz),-.3,.3))
  }
}

function animate(id,bones,options,nuance,at){
  if(!faceCatalogue.ids.includes(id))throw new Error('Expression indisponible.');
  const {speed=1}=options;
  if(!Number.isFinite(speed)||speed<=0)throw new Error('Vitesse incorrecte.');
  const settings={};
  for(const [key,limit] of Object.entries({intensity:1.4,hair:2,breath:2,gaze:1.3,mouth:1.3})){
    settings[key]=Number.isFinite(options[key])?clamp(options[key],0,limit):1
  }
  const rig=skeleton(bones),duration=seconds[id],frames=Math.ceil(duration*36);
  const poses=Array.from({length:frames},(_,i)=>act(id,i/frames,settings,nuance));
  hairDynamics(poses,duration);
  const still=at!==undefined,steps=still?1:frames;
  const times=Float32Array.from({length:steps+1},(_,i)=>i/steps*(still?1:duration)/speed);
  const tracks=[],rotations=[],translations=[];
  const euler=new Euler(0,0,0,'YXZ'),spin=new Quaternion(),offset=new Vector3();
  let f=0;
  function channel(bank,bone,path,width){
    const values=bank[bone]=new Float32Array(times.length*width);
    tracks.push({bone,path,times,values});
    return values
  }
  function turn(name,x=0,y=0,z=0){
    const i=rig.names.get(name);
    if(i===undefined)return;
    const values=rotations[i]??channel(rotations,i,'rotation',4);
    // Convert a delta expressed in rest-world axes back to local glTF.
    spin.setFromEuler(euler.set(x,y,z,'YXZ')).premultiply(rig.inverse[i]).multiply(rig.basis[i]).normalize();
    const k=4*f;
    if(f&&spin.x*values[k-4]+spin.y*values[k-3]+spin.z*values[k-2]+spin.w*values[k-1]<0)
      spin.set(-spin.x,-spin.y,-spin.z,-spin.w);
    spin.toArray(values,k)
  }
  function move(name,x,y,z){
    const i=rig.names.get(name);
    if(i===undefined)return;
    const values=translations[i]??channel(translations,i,'translation',3);
    const t=bones[i].translation;
    offset.set(x,y,z).multiplyScalar(rig.span).applyQuaternion(rig.inverse[i]);
    values[3*f]=t[0]+offset.x;values[3*f+1]=t[1]+offset.y;values[3*f+2]=t[2]+offset.z
  }
  for(;f<steps;f++){
    const pose=poses[still?Math.round(at*frames):f];
    channels(pose,settings,turn,move)
  }
  // Seamless loops, including the secondary motion. Store unchanging
  // channels as two keys to avoid spending the export budget on rests.
  const ends=new Float32Array([0,times[steps]]);
  for(const tr of tracks){
    const w=tr.path==='rotation'?4:3,v=tr.values;
    v.set(v.subarray(0,w),steps*w);
    if(steps>1&&v.every((x,k)=>x===v[k%w])){
      tr.times=ends;tr.values=v.slice(0,2*w)
    }
  }
  return {name:still?'pose':id,tracks}
}

export function faceClip(id,bones,options={}){
  return animate(id,bones,options,faceNuances[0])
}
export function faceStyled(p,action,n=0,speed=1){
  const pose=action==='pose'?(facePoses[n]??facePoses[0]):null;
  const settings={...p.face,speed};
  if(pose&&pose[2]===0)Object.assign(settings,{intensity:0,hair:0,breath:0});
  return animate(pose?pose[1]:action,p.bones,settings,pose?faceNuances[0]:faceNuances[n]??faceNuances[0],pose?.[2])
}
