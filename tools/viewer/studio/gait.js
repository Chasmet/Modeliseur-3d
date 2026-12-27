// One cycle starts at left hind touchdown. Coordinates are expressed in
// the rig's +Z forward rest frame. Distances use the model's real units.
const {PI, sin, cos, min, max, abs, sqrt}=Math;
const TAU=2*PI;
const phase=t=>t-Math.floor(t);
const clamp=(x,lo,hi)=>max(lo,min(hi,x));

// Duty = fraction of a cycle in contact, span = half the paw's travel
// while planted, in leg lengths. Fore timings refer to the same side as
// the first hind step. A heavier body stays supported for longer.
const rhythms={
  quad:  [[.618,.294,.206],[.405,.349,.509],[.271,.351,.547,.103,.112]],
  beast: [[.647,.306,.224],[.429,.364,.515],[.292,.368,.555,.108,.107]],
  dragon:[[.675,.294,.232],[.441,.351,.521],[.308,.355,.561,.112,.105]],
  bird:  [[.608,.243,0],[.419,.302,0],[.335,.33,0]]
};

export function gait(id,rig){
  const n=['walk','run','sprint'].indexOf(id);
  if(n<0)return null;
  const {bird,legs,L,points,profile}=rig;
  const [duty,span,fore,hindLag=.5,foreLag=.5]=rhythms[profile][n];
  const length=min(L,...legs.map(leg=>leg.reach*1.08));
  const hind=legs.find(leg=>!leg.fore),front=legs.find(leg=>leg.fore);
  const back=bird?L:abs(points[front.a].z-points[hind.a].z);
  // On short-backed rigs, leave enough room for both paws on each side.
  const room=!bird&&id==='sprint'?.76:.93;
  const amplitude=span*min(length,max(.53*length,room*back));
  return {duty,fore,hindLag,foreLag,back,distance:2*amplitude/duty}
}

export function stride(id,t,leg,rig){
  const {fore,sign,reach}=leg,{gait:g,bird,points}=rig;
  const walk=id==='walk',gallop=id==='sprint'&&!bird;
  // Walk hind -> fore on the same side. Trot by diagonal pairs. Rotary
  // gallop changes lead between the hind and fore pairs.
  const delay=fore?g.fore+(sign===1?0:gallop?-g.foreLag:g.foreLag):sign===1?0:g.hindLag;
  const u=phase(t-delay),s=max(0,(u-g.duty)/(1-g.duty));
  // Uniform backward motion in stance cancels controller translation.
  // The eased swing joins that line at both ends with matching velocity.
  const bias=clamp(.65*(points[leg.a].z-points[leg.c].z),-.085*reach,.085*reach);
  let z=bias+g.distance*(g.duty*.5-u+s*s*(3-2*s));
  // Lift the forepaw just before mid-swing and trail a hind paw slightly.
  // A rounded sine lets toes clear the ground quickly without a velocity
  // discontinuity at landing or toe-off.
  const wave=sin(PI*s),arc=wave*wave*sqrt(1.04/(wave*wave+.04));
  // In the gathered phase, keep the hind claws behind the forepaw
  // as it folds away. This adjustment is zero throughout support.
  if(gallop){
    const gather=max(0,(fore?1:-1)*cos(PI*s));
    z+=(fore?1:-1)*.112*reach*arc*gather*gather
  }
  const skew=(fore?.19:bird?.13:-.11)*cos(PI*s);
  const height=bird?(walk?.133:id==='run'?.194:.245):walk?.131:gallop?.321:.227;
  const y=reach*height*arc*(1+skew)*(g.clearance??1);
  const x=sign*reach*arc*(bird?.022:fore?.038:.026);
  // Toes trail after push-off, level out, then reach for the ground.
  const pitch=arc*(walk?.324:gallop?.74:.535)*(cos(PI*s)+(fore?.25:.12));
  return {x,y,z,pitch}
}

// Body translations are in mean leg lengths. Hip and shoulder heights
// follow their own contacts. The spine and neck counter-rotate so the
// eyes stay relatively stable and the tail follows with inertia.
export function gaitBody(id,t,rig){
  const {gait:g,bird,tail,L,profile}=rig;
  const walk=id==='walk',gallop=id==='sprint'&&!bird;
  const a=TAU*t,mid=g.duty*.5,load=a-TAU*mid;
  const weight=profile==='dragon'?1.17:profile==='beast'?1.1:1;
  let x,y,z,pitch,yaw,roll,spine,sway,neck,head,tailLift;
  let sweep=0,dihedral=0;
  if(bird){
    const rush=id==='sprint';
    const bounce=(walk?1:-1)*cos(2*load);
    x=(walk?.066:.035)*cos(load);
    y=-(walk?.063:.086)+(walk?.04:.073)*bounce;
    z=-.019*sin(2*load);
    pitch=(walk?.052:rush?.212:.139)+.039*sin(2*load);
    roll=-(walk?.074:.039)*cos(load-.29);
    yaw=(walk?.062:.047)*sin(load);
    spine=.023*sin(2*load-.72);
    sway=-.63*yaw;
    // A quick forward head thrust alternates with a longer stabilisation.
    const nod=.121*sin(2*load-.36)+.037*sin(4*load-.72);
    neck=nod-.68*(pitch+spine);
    head=-.92*nod-.31*(pitch+spine);
    tailLift=-.094*bounce;
    sweep=rush?-.48:walk?-.03:-.15;
    dihedral=(rush?.23:walk?.032:.081)*sin(2*load-.95);
  }else{
    const backswing=sin(load),transfer=cos(load-.16);
    const lever=clamp(L/max(g.back,L*.5),.38,1.3);
    if(walk){
      const rear=cos(2*load);
      const front=cos(2*(load-TAU*g.fore));
      x=.051*transfer;
      y=-.076+.047*rear;
      z=-.012*sin(2*load);
      yaw=.073*backswing;
      roll=-.055*transfer;
      sway=-1.42*yaw-.034*cos(load);
      spine=.039*sin(2*load-.52);
      pitch=.047*(rear-front)*lever-.34*spine;
      tailLift=.061*cos(2*load-.87);
      dihedral=.035*cos(2*load-.85);
    }else if(gallop){
      const thrust=a-TAU*(mid+g.hindLag*.5);
      const flex=sin(thrust-.23);
      x=.026*sin(a+.42);
      y=-.099-.078*cos(2*thrust)-.078*cos(thrust);
      z=.051*flex;
      yaw=.043*sin(a+.13);
      roll=-.052*cos(a-.41);
      sway=-1.15*yaw;
      spine=.162*flex;
      pitch=-.156*lever*cos(thrust)-.35*spine;
      tailLift=-.184*sin(thrust-.9);
      sweep=-.155;
      dihedral=-.119*cos(2*thrust-.98);
    }else{
      const spring=-cos(2*load);
      x=.025*transfer;
      y=-.093+.074*spring;
      z=-.021*sin(2*load);
      yaw=.062*backswing;
      roll=-.036*transfer;
      sway=-1.82*yaw;
      spine=.057*sin(2*load-.9);
      pitch=.027*sin(2*load)-.36*spine;
      tailLift=-.089*cos(2*load-.93);
      sweep=-.092;
      dihedral=-.072*cos(2*load-1.09);
    }
    neck=-.87*(pitch+spine)+(walk?.043:.064)*sin(2*load-.64);
    head=-(pitch+spine+neck)*.73-.022*weight*cos(2*load);
  }
  const look=-.81*(yaw+sway),tilt=-.66*roll;
  const tailYaw=-tail*(walk?.28:gallop?.12:.17)*sin(load-.69);
  const tailLag=-tail*(walk?.202:.142)*sin(load-1.47);
  return {x,y,z,pitch,yaw,roll,spine,sway,neck,head,look,tilt,tailLift,tailYaw,tailLag,dihedral,sweep}
}
