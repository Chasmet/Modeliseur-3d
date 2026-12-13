// Attacks in the rest frame (+Z forward). The torso uses units of average
// leg length; individual paw targets use their own limb length. Feet keep
// their world-space targets unless explicitly lifted or stepped here.
import {Vector3} from 'three';
import {flightLeg} from './flight.js';

const names={
  quad:{attack_melee:'Bondir',bite:'Mordre',claw:'Coup de patte'},
  beast:{attack_melee:'Bondir',claw:'Griffer',charge:'Charger',bite:'Mordre'},
  bird:{attack_melee:'Coup de bec',wing_slap:'Coup d’aile',talon_dive:'Piqué des serres'},
  dragon:{attack_melee:'Bondir',bite:'Mordre',tail_sweep:'Balayage de queue',air_strike:'Assaut aérien'}
};
export const attackNames=profile=>({...names[profile]});
export const attackSeconds={
  attack_melee:1.04,bite:.81,claw:.96,charge:1.16,tail_sweep:1.19,
  wing_slap:1.17,talon_dive:1.88,air_strike:1.51
};
const unit=t=>Math.max(0,Math.min(1,t));
const ease=t=>t*t*(3-2*t);
const rise=(t,a,b)=>ease(unit((t-a)/(b-a)));
const pulse=(t,a,b,c,d)=>rise(t,a,b)-rise(t,c,d);
const arch=(t,a,b)=>Math.sin(Math.PI*unit((t-a)/(b-a)))**2;
const mix=(x,y,t)=>x+(y-x)*t;

// Radial wing chain. On an earlier two-bone rig the wrist motion is
// distributed to the tip so that the stroke still reaches its target.
function wingAngles(rig,w,sign){
  const wrist=rig.names.has(sign>0?'WingWrist_L':'WingWrist_R');
  return {
    base:[w.twist,sign*w.sweep,sign*w.dihedral],
    wrist:[w.wristTwist,sign*w.wristSweep,sign*w.wristBend],
    tip:[w.tipTwist+(wrist?0:w.wristTwist),
      sign*(w.tip+(wrist?0:w.wristSweep)),sign*(w.lag+(wrist?0:w.wristBend))]
  }
}
function strikeWing(p,sign){
  const {rig,t,id,spread}=p;
  const w={...p};
  // Legacy flight angles already carry the wrist contribution at the tip.
  if(p.flight&&!(rig.names.has('WingWrist_L')&&rig.names.has('WingWrist_R'))){
    w.wristTwist=w.wristBend=w.wristSweep=0
  }
  if(id==='wing_slap'){
    // One wing whips forwards. Its distal feathers follow the shoulder;
    // the opposite wing braces against roll and opens only part way.
    const left=sign>0;
    const cock=pulse(t,.04,.27,.31,.52),hit=pulse(t,.31,.5,.56,.81);
    const follow=pulse(t,.41,.61,.66,.97);
    w.sweep-=left?.63*cock+1.55*hit+.42*follow:.48*spread;
    w.dihedral+=left?.86*cock+.07*hit+.18*follow:.39*spread;
    w.twist+=left?.31*cock-.38*hit:.08*spread;
    w.wristBend=left?.29*pulse(t,.10,.32,.39,.61)-.18*follow:.09*spread;
    w.wristSweep=left?-.37*pulse(t,.36,.57,.60,.82):0;
    w.tip-=left?.58*follow:.11*spread;
    w.lag+=left?.29*hit-.09*follow:0;
  }else if(p.flight){
    const {dive,catching,recover}=p;
    const brake=pulse(t,.32,.52,.56,.74);
    w.dihedral+=.09*dive+.72*brake-.49*recover;
    w.sweep+=.77*dive-.19*catching;
    w.twist+=.17*brake-.21*recover;
    w.wristSweep+=.21*dive-.14*brake;
    w.wristBend+=.15*dive-.16*brake+.29*recover;
    w.lag+=.21*pulse(t,.41,.58,.67,.86);
    w.tip+=.22*dive-.12*recover;
  }else{
    w.sweep-=.56*spread;
    w.dihedral+=.39*spread+sign*.5*p.roll;
    w.tip-=.22*spread;w.lag+=.12*spread;
    w.wristBend=.15*spread;
  }
  return wingAngles(rig,w,sign)
}

export function attackPose(id,t,rig,lift,flight=null){
  if(!Object.prototype.hasOwnProperty.call(attackSeconds,id))return null;
  const {bird,profile}=rig,heavy=profile==='beast';
  if(!Object.prototype.hasOwnProperty.call(names[profile],id))throw new Error('Attaque incompatible avec ce profil.');
  const p={id,t,rig,shift:new Vector3(),pitch:0,yaw:0,roll:0,spine:0,sway:0,neck:0,
    head:0,look:0,tilt:0,tailLift:0,tailYaw:0,tailLag:0,hop:0,spread:0,
    sweep:bird?1.13:.88,dihedral:bird?.09:.27,tip:.41,lag:-.16,twist:.03,
    tipTwist:-.0177,wristTwist:0,wristSweep:0,wristBend:0};
  p.wing=sign=>strikeWing(p,sign);
  const load=pulse(t,0,.235,.25,.435),hit=pulse(t,.25,.445,.495,.73);
  const follow=pulse(t,.47,.63,.66,1);
  if(id==='talon_dive'||id==='air_strike'){
    // Start and finish in the exact gliding pose. Pull out of the dive
    // before contact to send the feet forward, then sweep back into lift.
    const dive=pulse(t,.01,.23,.27,.47);
    const catching=pulse(t,.29,.49,.58,.77);
    const recover=pulse(t,.57,.74,.77,.99);
    Object.assign(p,flight,{flight,dive,catching,recover});
    p.shift=flight.shift.clone();
    p.shift.y+=-.11*catching+.06*recover;
    p.pitch+=(bird?.56:.4)*dive-(bird?.39:.18)*catching-.11*recover;
    p.roll+=.15*dive-.12*recover;
    p.spine+=.1*dive+.096*catching;
    p.neck+=-.16*dive+(bird?.17:.32)*catching;
    p.head+=-.1*dive-.07*catching;p.tilt-=.08*dive;
    p.tailLift+=.12*catching-.17*recover;
    p.tailYaw+=.14*dive-.14*recover;
  }else if(id==='attack_melee'&&bird){
    // A swift jab about the hips. Keep the beak aligned at impact,
    // flex the legs under the body and lift the tail as a counterweight.
    const jab=pulse(t,.275,.427,.466,.65);
    p.shift.set(0,-.106*load-.125*jab-.034*follow,-.14*load+.28*jab-.04*follow);
    p.pitch=-.18*load+.34*jab;
    p.spine=.11*jab;p.neck=-.25*load+.46*jab-.11*follow;
    p.head=.19*load-.29*jab+.08*follow;p.look=.09*load-.08*follow;
    p.tailLift=.14*load+.11*hit;p.spread=.51*jab;
  }else if(id==='attack_melee'){
    // Compress onto the hindquarters, reach, land on the forepaws first.
    const coil=pulse(t,0,.175,.19,.31),spring=pulse(t,.18,.34,.39,.55);
    const impact=pulse(t,.55,.686,.701,.96);
    const u=unit((t-.276)/.363);
    p.hop=lift?(heavy?.31:.41)*4*u*(1-u):0;
    p.shift.set(.041*impact,-.295*coil-.21*impact,-.195*coil+.31*pulse(t,.21,.53,.645,.94));
    p.pitch=.063*coil-.207*spring+.135*pulse(t,.415,.59,.63,.846);
    p.spine=-.058*spring+.086*impact;
    p.neck=-.09*coil+.19*spring-.148*impact;p.head=.115*hit;
    p.tailLift=.226*coil+.13*hit-.052*impact;p.tailYaw=-.14*impact;
    p.tailLag=.19*hit-.21*follow;p.spread=.93*pulse(t,.18,.4,.6,.95);
  }else if(id==='claw'){
    // Shift onto the other shoulder, draw the left forepaw out, swipe
    // across the midline, and set it back down only after the trunk turns.
    p.shift.set(-.133*load-.058*hit,-.155*load-.114*hit-.07*follow,-.14*load+.19*hit);
    p.pitch=-.109*load+.043*hit;p.roll=.146*load-.113*hit;
    p.yaw=.09*load-.086*hit;p.sway=.19*load-.227*hit;
    p.neck=.09*load+.045*hit;p.look=-.23*load+.27*hit;p.tilt=-.083*load;
    p.tailYaw=-.42*load+.51*hit;p.tailLag=-.4*hit+.435*follow;p.tailLift=.16*load;
  }else if(id==='bite'){
    // Slight lateral grip and pull-back. A standard animal skeleton has
    // no jaw joint, so use the neck and head without deforming the snout.
    const snap=pulse(t,.266,.432,.475,.64),pull=pulse(t,.448,.62,.655,.96);
    p.shift.set(.043*hit,-.135*load-.127*hit-.11*pull,-.168*load+.33*hit-.13*pull);
    p.pitch=-.065*load+.072*hit-.049*pull;p.roll=.052*hit-.093*pull;
    p.spine=.056*hit;p.neck=-.259*load+.43*snap-.13*pull;
    p.head=.156*load-.24*snap+.165*pull;p.look=.123*load-.26*pull;
    p.tilt=.16*snap-.27*pull;p.tailLift=.158*hit;
    p.tailYaw=.17*load-.16*pull;p.tailLag=.19*hit;p.spread=.42*hit;
  }else if(id==='charge'){
    const drive=pulse(t,.24,.498,.547,.92);
    p.shift.set(.065*hit,-.255*load-.123*drive-.099*follow,-.23*load+.51*drive);
    p.pitch=.112*load+.075*drive;p.roll=.087*load-.11*hit+.064*follow;
    p.spine=.07*load-.089*hit;p.sway=.13*load-.16*drive;
    p.neck=.36*load+.16*drive-.26*follow;p.head=-.235*load-.21*drive;
    p.look=-.125*load+.16*drive;p.tailLift=.19*load+.114*drive;
    p.tailYaw=-.17*load+.23*hit;p.tailLag=-.14*hit+.23*follow;
  }else if(id==='tail_sweep'){
    // The spine counters the pelvis to keep the shoulders over the feet.
    const wind=pulse(t,0,.282,.312,.503),whip=pulse(t,.324,.535,.57,.884);
    const lagged=pulse(t,.128,.344,.415,.609),lash=pulse(t,.427,.61,.664,.97);
    p.shift.set(-.138*wind+.165*whip,-.182*wind-.185*whip,-.088*wind+.043*whip);
    p.yaw=.214*wind-.232*whip;p.roll=-.108*wind+.139*whip;
    p.sway=-1.85*p.yaw;p.neck=.092*wind-.107*whip;
    p.look=.29*wind-.412*whip;p.tilt=-.74*p.roll;
    p.tailYaw=.824*wind-1.159*whip+.155*follow;
    p.tailLag=.62*lagged-.77*lash;
    p.tailLift=.163*wind+.237*whip;p.spread=.66*pulse(t,.08,.28,.59,.915);
  }else if(id==='wing_slap'){
    p.shift.set(-.133*load+.108*hit,-.127*load-.098*hit-.05*follow,-.081*load+.147*hit);
    p.roll=.157*load-.139*hit;p.yaw=.282*load-.316*hit;
    p.sway=.229*load-.24*hit;p.neck=.07*hit;
    p.look=-.408*load+.432*hit;p.tilt=-.75*p.roll;
    p.tailYaw=-.26*load+.37*hit;p.tailLag=-.24*hit+.308*follow;
    p.spread=pulse(t,.06,.33,.653,.951);
  }
  return p
}

// Step out, plant at the offset, then unweight the same foot to step back.
// The horizontal speed and vertical speed are zero at every contact.
function step(offset,leg,t,begin,land,lift,end,distance,height){
  const weight=pulse(t,begin,land,lift,end);
  const arc=arch(t,begin,land)+arch(t,lift,end);
  offset.z+=leg.reach*distance*weight;
  offset.y+=leg.reach*height*arc;
  return -.172*arc
}
export function attackLeg(p,leg,offset){
  const {id,t,rig}=p,{fore,sign,reach}=leg;
  if(p.flight){
    const rest=flightLeg(p.flight,leg,offset);
    const grab=pulse(t,.308,.494,.565,.749);
    const f=rig.bird||fore;
    const target=new Vector3(sign*(f?.179:.08),f?-.644:-.52,f?.706:.15).multiplyScalar(reach);
    offset.lerp(target,grab);
    return mix(rest,f?-.46:.196,grab)
  }
  if(id==='claw'&&fore&&sign>0){
    // Leave the ground in world space, then draw and extend relative
    // to the moving shoulder. Keep the elbow below its IK singularity.
    const free=pulse(t,.063,.272,.659,.864);
    const reachOut=rise(t,.292,.478),cross=rise(t,.453,.669);
    const x=.362-.154*reachOut-.496*cross;
    const y=-.387+.072*reachOut-.264*cross;
    const z=.264+.603*reachOut-.396*cross;
    offset.lerp(new Vector3(x,y,z).multiplyScalar(reach),free);
    return free*(-.41+.196*reachOut+.481*cross)
  }
  if(id==='attack_melee'&&!rig.bird){
    const u=t-(sign>0?0:.029);
    if(fore){
      const reachOut=pulse(u,.168,.342,.457,.622);
      const paw=step(offset,leg,u,.196,.592,.695,.9,.345,.102);
      offset.y+=.49*reach*reachOut;
      offset.z+=.579*reach*reachOut;
      offset.x+=.056*sign*reach*reachOut;
      return paw-.279*reachOut
    }
    const tuck=pulse(u,.238,.42,.513,.698);
    offset.y+=.39*reach*tuck;
    offset.z+=reach*(-.247*pulse(u,.23,.363,.41,.528)+.26*pulse(u,.433,.562,.582,.701));
    return .371*tuck
  }
  if(id==='charge'){
    // Two diagonal steps, with a brief overlap of the supports.
    if(fore)return sign>0?step(offset,leg,t,.164,.361,.584,.769,.58,.251):
      step(offset,leg,t,.392,.558,.813,.978,.564,.224);
    return sign<0?step(offset,leg,t,.209,.382,.612,.798,.285,.184):
      step(offset,leg,t,.406,.599,.809,.993,.334,.171)
  }
  if(id==='bite'&&fore&&sign===1)return step(offset,leg,t,.183,.407,.558,.82,.328,.144);
  return 0
}
