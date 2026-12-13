// The primate uses the original biped skin. Targets are expressed in the
// measured bind frame (+Y up, +Z forward). The controller supplies travel.
import {Vector3,Quaternion,Euler} from 'three';
const {sin,cos,min,max,sqrt,PI}=Math,TAU=2*PI;
const v=(x=0,y=0,z=0)=>new Vector3(x,y,z);
const quat=()=>new Quaternion();
const rot=(x=0,y=0,z=0)=>quat().setFromEuler(new Euler(x,y,z,'YXZ'));
const clamp=(x,a=0,b=1)=>max(a,min(x,b));
const smooth=x=>{x=clamp(x);return x*x*x*(10+x*(6*x-15))};
const ramp=(t,a,b)=>smooth((t-a)/(b-a));
const pulse=(t,a,b,c,d)=>ramp(t,a,b)-ramp(t,c,d);
const sides=[['_R',-1],['_L',1]];

export const primateDurations=Object.freeze({
  idle:2.91,walk:1.04,run:.71,sprint:.6,jump:1.05,
  crouch:1.49,crouch_walk:1.33,walk_back:1.31,land:.67,look:3.24,hit:.72,
  dodge_left:.68,dodge_right:.68,dodge:.81,
  grab:.99,hang:2.36,swing:2.14,brachiate:1.36,climb:1.62,drop:.88,
  attack_melee:.89,ground_slam:1.29,chest_beat:2.19
});
export const primateLoops=new Set(['idle','walk','run','sprint','crouch_walk','walk_back','look','hang','swing','brachiate','climb']);

// Measure the hand below the wrist, including long fingers. Use the same
// support samples as the roll clip, once per clip rather than once per pose.
export function measurePrimate(rig){
  const {arms,legs,hips,positions:rest,names,L,support}=rig;
  const center=rest[hips],A=min(arms._R.reach,arms._L.reach),unit=min(A,L);
  const mid=(rest[arms._L.first].y+rest[arms._R.first].y)*.5;
  const width=Math.abs(rest[arms._L.first].x-rest[arms._R.first].x)*.5;
  const ankle=min(rest[legs._R.third].y,rest[legs._L.third].y);
  const base=rest[names.get('Root')]?.y;
  const floor=support?.floor??(base<ankle&&base>ankle-.4*L?base:ankle-.16*L);
  const hand={};
  for(const [side] of sides){
    const j=arms[side].third;
    let low=Infinity;
    if(support){
      const {indices,points,influences}=support;
      for(let k=0;k<indices.length;k++){
        if(indices[k]===4*j&&influences[k]>.46)low=min(low,points[3*(k>>2)+1]);
      }
    }
    hand[side]=Number.isFinite(low)?clamp(rest[j].y-low,.08*L,.36*L):.21*L;
  }
  const metrics={
    walk:1.18*unit,run:2.08*unit,sprint:3.04*unit,crouch_walk:.91*unit,walk_back:-.94*unit,
    brachiate:1.29*A,climb:1.08*unit,
    centerX:center.x,branchX:width+.234*A,branchY:mid+.955*A+.33*L,branchZ:center.z+.082*L,
    trunkZ:center.z+.688*unit
  };
  return {A,width,center,floor,hand,metrics};
}

// Fixed stance at constant ground speed. During recovery the smooth
// displacement catches up one stride with matching first and second derivatives.
function step(t,start,duty,distance){
  const phase=(1+t-start)%1,u=clamp((phase-duty)/(1-duty));
  return {travel:distance*(duty*.5-phase+smooth(u)),free:sin(PI*u)**2,u};
}

// Aim both links independently through a lateral reference. Rotating a
// hanging bind arm directly to overhead would flip near the antipodal axis.
function place(limb,target,pole,parent,tip,s,arm,set){
  const {u,w,reach,first,second,third}=limb;
  // Ease the last few degrees of extension instead of snapping an elbow
  // straight the instant a swing target moves beyond full reach.
  const length=target.length()/reach;
  const near=length>.957?.957+.042*Math.tanh((length-.957)/.042):length;
  const d=max(near*reach,Math.abs(u.length()-w.length())+1e-6*reach);
  const axis=target.lengthSq()?target.normalize():v(0,-1);
  const x=(u.lengthSq()-w.lengthSq()+d*d)/(2*d);
  const bend=pole.addScaledVector(axis,-pole.dot(axis));
  if(bend.lengthSq()<1e-12)bend.crossVectors(axis,v(0,1));
  bend.normalize();
  const elbow=axis.clone().multiplyScalar(x).addScaledVector(bend,sqrt(max(0,u.lengthSq()-x*x)));
  const via=arm?v(s*.65,0,.76).normalize():v(0,-1);
  const aim=(from,to)=>quat().setFromUnitVectors(via,to.normalize())
    .multiply(quat().setFromUnitVectors(from.clone().normalize(),via));
  const lower=aim(w,axis.multiplyScalar(d).sub(elbow)),upper=aim(u,elbow);
  set(first,parent.clone().invert().multiply(upper));
  set(second,upper.invert().multiply(lower));
  set(third,lower.invert().multiply(tip));
}

export function samplePrimate(id,t,rig,lift){
  const {names,bones,positions,legs,arms,hips,L}=rig;
  const {A,width,hand,center,floor,metrics:m}=rig.primate;
  const a=TAU*t,delta=new Map(),hip=v();
  const set=(i,q)=>{if(i!==undefined)delta.set(i,q)};
  const turn=(name,...angles)=>set(names.get(name),rot(...angles));
  const root=(x,y,z)=>hip.set(x*L,y*L+floor-center.y,z*L);
  // Calculate the actual moving shoulder (or hip socket), including offsets
  // introduced by extra spine bones in a compatible imported skeleton.
  function socket(i){
    if(i===hips)return {p:center.clone().add(hip),q:delta.get(i).clone()};
    const parent=bones[i].parent;
    if(parent<0)return {p:positions[i].clone(),q:quat()};
    const {p,q}=socket(parent);
    p.add(positions[i].clone().sub(positions[parent]).applyQuaternion(q));
    return {p,q:q.multiply(delta.get(i)||quat())};
  }
  function limb(side,s,arm,goal,pitch,out=0,twist=0){
    const chain=arm?arms[side]:legs[side];
    const {p,q}=socket(chain.first);
    const pole=arm?v(s*(.55+out),-.1-(id==='chest_beat'?.38*out:0),-1+out*.7):v(s*(.36+out),.08,1);
    place(chain,goal.sub(p),pole,q,rot(pitch,twist*s),s,arm,set);
  }
  function sole(side,s,dy=0,dz=0){
    const foot=positions[legs[side].third];
    return v(center.x+s*.344*L,foot.y+dy,center.z-.19*L+dz);
  }
  function knuckle(side,s,dy=0,dz=0){
    return v(center.x+s*(width+.093*L),floor+hand[side]+dy,center.z+.849*L+dz);
  }
  function grip(s){
    return v(center.x+s*m.branchX,m.branchY-.089*A,m.branchZ);
  }
  function torso(tilt,yaw,roll,straight=0,look=0){
    turn('Hips',tilt,yaw,roll);
    turn('Spine',.168*(1-straight),-yaw*1.52,-roll*.56);
    turn('Chest',.07*(1-straight),-yaw*.83,-roll*.62);
    turn('Neck',-.44*(tilt+.238*(1-straight))-.4*look);
    turn('Head',-.46*(tilt+.238*(1-straight))-.6*look,yaw);
  }
  // Start and finish every ground gesture in the same four-point stance.
  const baseY=clamp(.88*A/L+.5*(hand._L+hand._R)/L-.276,.59,.873);
  if(['idle','walk','run','sprint','crouch_walk','walk_back'].includes(id)){
    const low=id==='crouch_walk',still=id==='idle',walk=id==='walk'||low||id==='walk_back',bound=id==='sprint';
    const duty=low?.705:walk?.642:bound?.276:.407;
    const stride=m[id]||0,beat=cos(a-PI*duty),osc=sin(a-PI*duty);
    // Opposite hands follow the hind feet at walking pace. In a bound
    // both hind feet load before the forelimbs catch the descending body.
    const load=bound?.112*cos(a-.98):walk?.031*cos(2*a-1.11):.083*cos(2*a-2.53);
    const tilt=still?1.09+.011*sin(a):low?1.261+.017*sin(2*a):bound?1.23-.13*sin(a):1.21+.047*sin(2*a);
    root(still?.015*sin(a):bound?.024*beat:.057*beat,
      baseY+(still?.011*sin(a):low?-.189-load*.5:-.043-load),still?0:low?-.073:-.018);
    torso(tilt,still?.021*sin(a):.076*osc,still?0:.048*beat,0,still?.046*sin(a):.052);
    for(const [side,s] of sides){
      const hind=s>0?(bound?.115:.5):0;
      const front=bound?.421+hind:hind+(walk?.636:.548);
      const f=step(t,hind,duty,stride),h=step(t,front%1,duty,stride);
      const foot=still?0:f.free,palm=still?0:h.free;
      const dy=foot*L*(low?.096:walk?.16:bound?.386:.30);
      limb(side,s,false,sole(side,s,dy,f.travel),(low?.32:.54)*foot*cos(PI*f.u));
      const target=knuckle(side,s,palm*A*(low?.112:walk?.173:.256),h.travel);
      target.x+=s*.064*A*palm;
      limb(side,s,true,target,-.33*palm);
    }
  }else if(id.startsWith('dodge')){
    // The local weight shift is transient. Lateral travel is controlled by
    // the game so chaining two dodges cannot accumulate a root offset.
    const dir=id==='dodge_left'?1:-1,stepOut=id!=='dodge';
    const brace=pulse(t,0,.146,.169,.38),dash=pulse(t,.111,.39,.521,.899);
    const catchWeight=pulse(t,.553,.719,.745,1);
    root(dir*(.164*dash-.069*brace),baseY-.113*(brace+catchWeight)-.069*dash,-.086*dash);
    torso(1.09+.123*(brace+dash+catchWeight),-.088*dir*dash,-.172*dir*dash);
    for(const [side,s] of sides){
      const lead=s===dir;
      const push=stepOut?(lead?pulse(t,.085,.276,.324,.532):pulse(t,.39,.553,.637,.841)):0;
      const reach=stepOut?(lead?pulse(t,.124,.345,.479,.744):pulse(t,.4,.619,.682,.929)):0;
      const foot=sole(side,s,.19*L*push),palm=knuckle(side,s,.224*A*push);
      foot.x+=dir*L*(lead?.296:.177)*reach;
      palm.x+=dir*A*(lead?.341:.209)*reach;
      limb(side,s,false,foot,.23*push);
      limb(side,s,true,palm,-.409*push,.294*push);
    }
  }else if(['crouch','land','hit','look'].includes(id)){
    const glance=id==='look'?pulse(t,0,.171,.256,.458)-pulse(t,.375,.561,.76,1):0;
    const recoil=id==='hit'?pulse(t,0,.194,.243,.781):0;
    const duck=id==='crouch'?pulse(t,0,.336,.637,1):0;
    const impact=id==='land'?pulse(t,0,.232,.298,.86):id==='hit'?pulse(t,.22,.441,.546,1):0;
    root(.052*glance-.068*recoil,baseY-.193*duck-.183*impact-.037*recoil,
      -.076*duck-.044*impact-.184*recoil);
    torso(1.09+.183*duck+.141*impact-.207*recoil,-.082*glance-.139*recoil,.071*recoil);
    turn('Head',-.46*(1.328+.183*duck+.141*impact)-.156*glance-.157*recoil,.638*glance-.311*recoil,-.129*glance);
    for(const [side,s] of sides){
      limb(side,s,false,sole(side,s),0);
      limb(side,s,true,knuckle(side,s,(.246+.116*s)*recoil*A,-.153*recoil*A),-.47*recoil);
    }
  }else if(id==='climb'){
    // Hands and opposite soles grip the trunk for more than half a cycle.
    // The controller translates upward by metrics.climb per cycle.
    hip.set(.07*L*cos(a),L*(.072+.035*sin(2*a)),.03*L*cos(2*a));
    torso(.128+.06*sin(2*a),.098*sin(a),.04*cos(a),1,.338);
    for(const [side,s] of sides){
      const start=s>0?.5:0;
      const h=step(t,start,.622,m.climb),f=step(t,(start+.423)%1,.641,m.climb);
      const shoulder=positions[arms[side].first];
      const palm=v(center.x+s*.28*L,shoulder.y+.256*A+h.travel,m.trunkZ+(.049-.22*h.free)*A);
      palm.x+=s*.119*A*h.free;
      limb(side,s,true,palm,-2.61+.62*h.free,.884,-.26);
      const ankle=v(center.x+s*.255*L,center.y-.326*L+f.travel,m.trunkZ-(.276+.17*f.free)*L);
      limb(side,s,false,ankle,-.311-.34*f.free,.974);
    }
  }else if(['grab','drop','hang','swing','brachiate'].includes(id)){
    const catchUp=id==='grab',release=id==='drop',transfer=catchUp||release;
    const cross=id==='brachiate',swing=id==='swing';
    const reach=catchUp?ramp(t,.145,.643):release?1-ramp(t,.191,.679):1;
    const compress=catchUp?pulse(t,0,.147,.162,.338):release?pulse(t,.55,.72,.74,1):0;
    const pull=catchUp?-.047*pulse(t,.57,.694,.703,1):release?.069*pulse(t,0,.141,.15,.38):0;
    // Rotate pelvis and shoulders around the fixed handhold as one pendulum.
    // The lower limbs pump through the bottom of the arc, slightly delayed.
    const theta=transfer?0:swing?.603*sin(a):cross?.064*sin(2*a):.053*sin(a);
    const pump=transfer?0:swing?.5-.5*cos(a-.12*(1-cos(a))):.058*(1-cos(a));
    const pivot=grip(0);
    const high=center.clone().add(v(cross?.068*L*cos(a-1.75):0,
      (.33+pull+(cross?.091+.034*cos(2*a):.013*pump))*L,0));
    high.sub(pivot).applyAxisAngle(v(1),-theta).add(pivot);
    root(0,baseY-.157*compress,-.113*compress);
    hip.lerp(high.sub(center),reach);
    torso((1.09+.115*compress)*(1-reach)-theta,cross?.09*sin(a):0,cross?.051*cos(a):0,reach,.179*reach);
    for(const [side,s] of sides){
      const contact=step(t,s>0?.5:0,.571,m.brachiate);
      const hold=grip(s);
      if(cross){
        hold.z+=contact.travel;hold.y-=.231*A*contact.free;hold.x+=s*.145*A*contact.free;
      }
      const k=catchUp?ramp(t,.136+.029*s,.54+.027*s):release?1-ramp(t,.124-.024*s,.633-.023*s):1;
      const palm=knuckle(side,s).lerp(hold,k);
      palm.z+=.734*A*sin(PI*k);palm.x+=s*.258*A*sin(PI*k);
      limb(side,s,true,palm,-2.935*k+(cross?.499*contact.free:0),1.11*k,-.243*k);
      const kick=cross?s*.278*sin(a-.39):.26*pump;
      const ankle=v(s*.287,-.728+.242*pump+.072*s*reach,.059+.36*pump+kick)
        .multiplyScalar(L).applyAxisAngle(v(1),-theta).add(center).add(hip);
      const tuck=catchUp?ramp(t,.27,.54):release?1-ramp(t,.164,.576):1;
      limb(side,s,false,sole(side,s).lerp(ankle,tuck),tuck*(.361-.481*pump));
    }
  }else{
    const hit=id==='attack_melee',slam=id==='ground_slam',beat=id==='chest_beat',jump=id==='jump';
    const up=beat?pulse(t,.022,.207,.769,.995):slam?pulse(t,.032,.388,.445,.611):0;
    const sweep=hit?pulse(t,.065,.337,.568,.917):0;
    const wind=hit?pulse(t,.042,.267,.269,.452):0;
    const strike=hit?pulse(t,.256,.478,.508,.821):0;
    const thump=slam?pulse(t,.547,.647,.662,.93):0;
    const load=jump?pulse(t,0,.131,.142,.25)+pulse(t,.72,.831,.84,1):0;
    const air=jump?clamp((t-.231)/.511):0,fold=sin(PI*air)**2;
    const drum=beat?sin(TAU*4*(t-.205))*up:0;
    root(.15*sweep+.048*drum,baseY+.213*up-.151*(thump+load)+.135*fold-.077*wind-.061*sweep-.048*strike,
      -.13*up-.093*wind+.125*strike-.047*(load+thump));
    const yaw=.216*wind-.262*strike+.093*drum;
    torso(1.09-.991*up+.15*(load+thump)-.29*fold-.151*sweep,yaw,-.168*sweep,up,.162*up);
    for(const [side,s] of sides){
      limb(side,s,false,sole(side,s,L*.364*fold,L*(.149+.122*s)*fold),.516*fold);
      const palm=knuckle(side,s);
      if(hit&&s<0){
        palm.x+=A*(-.299*wind+.57*strike);
        palm.y+=A*(.704*sweep+.167*wind+.137*strike);
        palm.z+=A*(-.12*wind+.805*strike);
      }else if(beat){
        const beatAmount=.5+.5*s*drum;
        const frame=socket(arms[side].first);
        const chest=frame.p.add(v(-s*(width-(.48-.283*beatAmount)*L),(-.109-.142*beatAmount)*L,(.855-.37*beatAmount)*A));
        palm.lerp(chest,up);
      }else if(slam){
        palm.y+=A*(2.06*up+.124*pulse(t,.658,.724,.729,.897));
        palm.z+=A*(.251*sin(PI*up)-.398*up);
        palm.x+=s*.19*A*up;
      }else if(jump){
        palm.y+=A*.421*fold;
        palm.z+=A*.366*fold;
      }
      const swipe=hit&&s<0?sweep:0;
      limb(side,s,true,palm,(slam?-2.301:1.214)*up-.601*fold-.785*swipe,1.27*up+1.278*swipe);
    }
    if(jump&&lift)hip.y+=2.38*L*air*(1-air);
  }
  return {hip,delta};
}
