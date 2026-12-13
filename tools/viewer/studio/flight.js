// Poses in the animal's rest frame (+Y up, +Z forwards). Distances are
// measured in leg lengths, then scaled once by the shared animal solver.
import {Vector3} from 'three';

const {PI,sin,cos,min,max}=Math;
const TAU=2*PI;
const modes=new Set(['takeoff','fly','hover','flap','glide','touchdown']);
const mix=(a,b,u)=>a+(b-a)*u;
function ramp(t,a,b){
  const u=min(1,max(0,(t-a)/(b-a)));
  return u*u*(3-2*u)
}
const pulse=(t,a,b,c,d)=>ramp(t,a,b)-ramp(t,c,d);

// Estimate the free arc from the span and shoulder height. For long
// primaries and clips exported in place, shorten only the bottom of the
// stroke. The body still respects the caller's choice of vertical motion.
function arcLimit({bird,names,points,L},wrist,hop){
  const station=wrist?(bird?.65:.62):.48;
  let limit=1;
  for(const suffix of ['_L','_R']){
    const root=points[names.get('Wing'+suffix)],tip=points[names.get('WingTip'+suffix)];
    const paw=points[names.get('HindPaw'+suffix)];
    const span=max(L*.1,Math.abs(tip.x-root.x)/station);
    limit=min(limit,.83*(root.y-paw.y+hop*L)/span)
  }
  return max(.06,limit)
}

export function flightPose(id,t,rig,lift=true){
  if(!modes.has(id))return null;
  const {bird,names}=rig;
  const wrist=names.has('WingWrist_L')&&names.has('WingWrist_R');
  const take=id==='takeoff',land=id==='touchdown',glide=id==='glide',power=id==='flap';
  const hover=id==='hover'||take||land;
  // Rotate through the same overhead pose at the two joins with hover.
  // Leave the feet planted while loading and again during impact absorption.
  const open=take?ramp(t,.04,.27):land?1-ramp(t,.69,.985):1;
  const airborne=take?ramp(t,.235,.65):land?1-ramp(t,.12,.66):1;
  const hop=lift?.43*airborne:0;
  const fold=take?ramp(t,.275,.55):land?1-ramp(t,.49,.665):1;
  // The forelegs are free first at launch. On final approach the rear
  // paws take the load a moment before the front pair.
  const foreFold=take?ramp(t,.195,.46):land?1-ramp(t,.52,.692):1;
  const brake=land?pulse(t,.08,.42,.48,.665):0;
  const load=take?pulse(t,0,.165,.195,.305):land?pulse(t,.6,.744,.77,.99):0;
  const cycle=take?2.75*t-.75:land?2.85*t:glide?t:2*t;
  const beat=TAU*cycle;
  // Accelerate the extended downstroke, then recover with a bent wrist.
  // Compare absolute inclinations before converting to relative joint angles.
  const stroke=beat+.165*(1-cos(beat));
  const recovery=(1-sin(stroke))*.5;
  const pull=recovery**2;
  const effort=(bird?1:.86)*(power?1.14:hover?1.05:1);
  const amplitude=.754*effort;
  const shoulder=cos(stroke),middle=cos(stroke-(bird?.45:.36)),end=cos(stroke-(bird?.91:.79));
  const flex=(bird?.42:.31)*pull;
  const bend=amplitude*(middle-shoulder)-flex+.07*(1-recovery);
  const distal=amplitude*(end-middle)-.49*flex+.067*(1-recovery);
  const sweepBack=(bird?.38:.23)*pull;
  const feather=(bird?.38:.25)*recovery;
  const base=(hover?.26:.18)+(bird?0:-.045);
  const trim=glide?0:max(0,amplitude-base-arcLimit(rig,wrist,hop))*((1-shoulder)*.5)**2;
  const angles={
    dihedral:base+amplitude*shoulder+.18*brake+trim,
    sweep:.035+sweepBack+.055*cos(stroke+.5)-.18*brake,
    twist:-.13+.59*feather+.08*cos(stroke-.44),
    wristBend:bend,wristSweep:-.058-.66*sweepBack,wristTwist:.71*feather-.066,
    lag:distal,tip:.035+1.23*sweepBack,tipTwist:feather-.04
  };
  if(glide){
    // A broad, nearly straight span with slow corrections, no power strokes.
    Object.assign(angles,{
      dihedral:(bird?.13:.075)+.039*sin(beat),sweep:.12+.028*cos(beat),twist:-.043,
      wristBend:-.038+.037*sin(beat-.69),wristSweep:-.044,wristTwist:.042,
      lag:.073+.047*sin(beat-1.22),tip:.095,tipTwist:.047*cos(beat-.42)
    })
  }
  if(!wrist){
    // Version 6.16 and existing imports only have Wing -> WingTip. Keep
    // both phases of the stroke without adding joints to the source skin.
    angles.lag+=angles.wristBend;
    angles.tip+=angles.wristSweep;
    angles.tipTwist+=angles.wristTwist;
    angles.wristBend=angles.wristSweep=angles.wristTwist=0
  }
  // Fold against the flanks, matching the first frame of the idle clip.
  const folded={sweep:bird?1.13:.88,dihedral:(bird?.09:.27)+.041,tip:.41,lag:-.16,twist:.03,tipTwist:-.0177};
  if(open<1)for(const key of Object.keys(angles))angles[key]=mix(folded[key]||0,angles[key],open);
  // Momentum carries the body up after the push. The head stabilises while
  // the shoulders and the two tail segments follow with different delays.
  const pulseY=glide?.038*sin(beat):-(bird?.055:.085)*sin(beat+.16);
  const shift=new Vector3(0,airborne*pulseY-.24*load,-.067*load);
  const pitch=airborne*((hover?-.235:glide?.045:-.018)+(glide?.025:.051)*cos(beat-.32))
    +.091*load-.125*brake;
  const spine=airborne*(glide?.021:-.048)*cos(beat-.76);
  const roll=(glide?.096:.03)*airborne*sin(beat);
  const neck=-.62*(pitch+spine)+mix(.032*sin(-.43),.036*sin(beat-.39),airborne);
  const head=-.35*(pitch+spine)-.026*sin(beat-.45)*airborne;
  const tilt=-.7*roll;
  const tailLift=(glide?.035:.105)*sin(beat-1.47)*airborne-.215*brake-.084*load;
  const tailYaw=(glide?.085:.053)*sin(beat-.2)*airborne;
  const tailLag=mix(.14*sin(-.8)*rig.tail,.064*sin(beat-.92),airborne);
  return {...angles,shift,hop,pitch,yaw:0,roll,spine,sway:0,neck,head,look:0,tilt,
    tailLift,tailYaw,tailLag,fold,foreFold,brake:land?ramp(t,.08,.42):0,bird}
}

// Blend from the actual support point into a compact, trailing tuck.
// Releasing before touchdown brings the feet forwards for the catch.
export function flightLeg(pose,{sign,fore,reach},offset){
  const {brake,bird}=pose,fold=fore?pose.foreFold:pose.fold;
  if(!fold)return 0;
  const x=sign*((bird?.035:fore?.10:.08)+.058*brake);
  const y=mix(bird?-.28:fore?-.37:-.33,-.77,brake);
  const z=mix(bird?-.49:fore?-.255:-.54,fore||bird?.42:.18,brake);
  offset.set(mix(offset.x,x*reach,fold),mix(offset.y,y*reach,fold),mix(offset.z,z*reach,fold));
  return fold*mix(bird?1.83:fore?1.01:1.26,-.21,brake)
}
