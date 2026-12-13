// Local, re-targetable movement. Targets use the body's measured rest
// frame and +Z forward. Travel through the level belongs to the controller.
import {Vector3,Quaternion,Euler,Matrix4} from 'three';
import {measureBiped} from './motions.js';
import {measureAnimal,placePaw,basePose} from './animal-motions.js';
export {horseDemo,horseSeat} from './adventure-horse.js';

export const adventureGroups={
  'Parcours':{vault:'Franchir',branch_grab:'Saisir une branche',branch_hang:'Rester suspendu',vine_grab:'Saisir une liane',vine_swing:'Balancement à la liane',
    climb_tree:'Monter au tronc',climb_rock:'Paroi',climb_ladder:'Échelle',climb_rope:'Corde',mantle:'Se hisser'},
  'Montures':{mount:'En selle',ride:'À cheval',ride_fly:'Sur le dragon',dismount:'Descendre de selle'},
  'Véhicules':{board:'Embarquer',ride_bike:'Guidon de moto',pilot:'Au volant',pilot_air:'Aux commandes',exit_vehicle:'Sortir du véhicule'}
};
export const adventureLoops=new Set(['branch_hang','vine_swing','climb_tree','climb_rock','climb_ladder','climb_rope',
  'ride','ride_fly','ride_bike','pilot','pilot_air']);
const lengths={
  vault:.84,branch_grab:.65,branch_hang:2.26,vine_grab:.65,vine_swing:2.4,
  climb_tree:1.3,climb_rock:1.3,climb_rope:1.3,climb_ladder:1.3,mantle:.94,
  mount:1.15,dismount:1.15,board:1.05,exit_vehicle:1.05,
  ride:1,ride_fly:1,ride_bike:1,pilot:1,pilot_air:1
};
const {min,max,sqrt,cos,sin,abs,PI}=Math,TAU=2*PI;
const v=(x=0,y=0,z=0)=>new Vector3(x,y,z);
const quat=()=>new Quaternion();
const rot=(x=0,y=0,z=0)=>quat().setFromEuler(new Euler(x,y,z,'YXZ'));
const inv=q=>q.clone().invert();
const clamp=(x,a=0,b=1)=>max(a,min(x,b));
function smooth(t,a,b){
  const u=clamp((t-a)/(b-a));
  return u*u*u*(10+u*(6*u-15))
}
const pulse=(t,a,b,c,d)=>smooth(t,a,b)-smooth(t,c,d);
const sides=[['_L',1],['_R',-1]];

// Bake independent translation and quaternion channels, including
// imported skeletons with non-identity initial joint orientations.
function bake(id,rig,duration,speed,pose){
  if(!(Number.isFinite(speed)&&speed>0))throw new Error('Vitesse incorrecte.');
  const frames=Math.ceil(duration*(adventureLoops.has(id)?40:64));
  const times=Float32Array.from({length:frames+1},(_,i)=>duration*i/frames/speed);
  const position=new Float32Array(3*(frames+1)),channels=new Map();
  const {hips,parent,local,rest}=rig,start=pose(0);
  for(let f=0;f<=frames;f++){
    const {shift,delta}=!f||f===frames&&adventureLoops.has(id)?start:pose(f/frames);
    shift.clone().applyQuaternion(inv(parent[hips])).add(local[hips]).toArray(position,3*f);
    for(const [bone,q] of delta){
      if(!channels.has(bone))channels.set(bone,new Float32Array(4*(frames+1)));
      const values=channels.get(bone),k=f*4;
      const out=inv(parent[bone]).multiply(q).multiply(parent[bone]).multiply(rest[bone]).normalize();
      if(f&&out.x*values[k-4]+out.y*values[k-3]+out.z*values[k-2]+out.w*values[k-1]<0)
        out.set(-out.x,-out.y,-out.z,-out.w);
      out.toArray(values,k)
    }
  }
  const tracks=[{bone:hips,path:'translation',times,values:position}];
  for(const [bone,values] of channels)tracks.push({bone,path:'rotation',times,values});
  return {name:id,tracks}
}

function horsePose(id,t,rig){
  const {L,names,points,bones,hips,order,legs}=rig;
  const {delta,shift}=basePose('idle',0,rig,false);
  const rear=id==='rear',load=pulse(t,.001,.137,.154,.32),land=pulse(t,.667,.799,.825,1);
  const lift=rear?pulse(t,.137,.423,.534,.786):pulse(t,.143,.353,.474,.777);
  const strike=rear?0:pulse(t,.31,.466,.504,.685);
  const weight=pulse(t,.025,.296,.604,.965);
  const turn=(key,x,y=0)=>{if(names.has(key))delta[names.get(key)].multiply(rot(x,y))};
  // A rear pivots above the haunches, a kick about the withers.
  const pitch=(rear?-.87:.405)*lift;
  turn('Hips',pitch);
  turn('Neck',-.55*pitch+(rear?-.06:.22)*lift+.127*(load+land));
  turn('Head',-.18*pitch+.08*lift*sin(6*PI*t));
  turn('Tail',-pitch+.24*lift,.24*weight*sin(TAU*t));
  turn('TailTip',.22*lift,.38*weight*sin(TAU*t-.75));
  if(!rear){
    const chord=points[names.get('Chest')].clone().sub(points[hips]);
    shift.add(chord.clone().sub(chord.applyQuaternion(delta[hips])))
  }
  shift.add(v(0,-.116*load-.117*land-.038*weight,(rear?-.162:.087)*weight).multiplyScalar(L));
  const turns=[],moved=[];
  for(const i of order){
    const p=bones[i].parent;
    turns[i]=p<0?delta[i]:turns[p].clone().multiply(delta[i]);
    moved[i]=p<0?points[i].clone():points[i].clone().sub(points[p]).applyQuaternion(turns[p]).add(moved[p]);
    if(i===hips)moved[i].add(shift)
  }
  for(const leg of legs){
    const offset=points[leg.c].clone().sub(moved[leg.a]);
    let toe=0;
    if(leg.fore===rear){
      const beat=sin(5*PI*t)*leg.sign;
      const bend=rear?v(.05*leg.sign,-.49-.094*beat,.075+.19*beat)
        :v(.085*leg.sign,-.426+.463*strike,-.216-.739*strike);
      offset.lerp(bend.multiplyScalar(leg.reach),pulse(t,.114,.321,.64,.79));
      toe=rear?(.81+.175*beat)*lift:-.71*strike
    }
    placePaw(leg,offset,turns[bones[leg.a].parent],delta,rot(toe))
  }
  const active=new Map();
  for(let i=0;i<delta.length;i++)if(i!==names.get('Root'))active.set(i,delta[i]);
  return {shift,delta:active}
}
export function horseClip(id,bones,{speed=1}={}){
  if(id!=='rear'&&id!=='horse_kick')return null;
  const rig=measureAnimal(bones,'quad');rig.parent=rig.parents;
  return bake(id,rig,id==='rear'?1.91:1.18,speed,t=>horsePose(id,t,rig))
}

// Solve elbow/knee position from the two measured segment lengths. An
// explicit hinge basis keeps the forearm stable in overhead poses.
function link(chain,target,pole,parent,tip,s,arm,delta){
  const {u,w,reach,first,second,third}=chain;
  const fraction=target.length()/reach;
  const d=max(abs(u.length()-w.length())+1e-6*reach,
    (fraction>.963?.963+.036*Math.tanh((fraction-.963)/.036):fraction)*reach);
  const axis=target.lengthSq()?target.normalize():v(0,-1);
  const x=(u.lengthSq()-w.lengthSq()+d*d)/(2*d);
  const bend=pole.addScaledVector(axis,-pole.dot(axis));
  if(bend.lengthSq()<1e-11)bend.crossVectors(axis,v(1,0,0));
  const elbow=axis.clone().multiplyScalar(x).addScaledVector(bend.normalize(),sqrt(max(0,u.lengthSq()-x*x)));
  const hinge=v().crossVectors(axis,bend).normalize();
  const basis=(axis,y)=>{
    const x=axis.clone().addScaledVector(y,-axis.dot(y));
    if(x.lengthSq()<1e-10)x.crossVectors(y,v(0,0,1));
    x.normalize();
    return quat().setFromRotationMatrix(new Matrix4().makeBasis(x,y,v().crossVectors(x,y)))
  };
  const aim=(from,to)=>{
    const line=from.clone().normalize(),reference=abs(line.x)>.86?v(0,-s,0):v(arm?1:-1);
    return basis(hinge,to.normalize()).multiply(inv(basis(reference,line)))
  };
  const lower=aim(w,axis.multiplyScalar(d).sub(elbow)),upper=aim(u,elbow);
  delta.set(first,inv(parent).multiply(upper));
  delta.set(second,inv(upper).multiply(lower));
  delta.set(third,inv(lower).multiply(tip))
}

function landmarks(rig,support){
  const {positions:p,names,hips,arms,legs,L}=rig;
  const floor=support?.floor??p[names.get('Root')]?.y??p[legs._R.third].y-.15*L;
  let height=p[names.get('Head')]?.y-floor+.44*L;
  if(support?.points){
    height=0;
    for(let i=1;i<support.points.length;i+=3)height=max(height,support.points[i]-floor)
  }
  const unit=Number.isFinite(height)&&height>L?height/1.8:L/.41;
  const arm=min(arms._L.reach,arms._R.reach);
  const width=abs(p[arms._L.first].x-p[arms._R.first].x)*.5;
  const shoulderY=(p[arms._L.first].y+p[arms._R.first].y)/2;
  return {unit,arm,width,shoulderY,center:p[hips],floor}
}
function bipedPose(id,t,rig,lift){
  const {names,bones,positions:p,hips,arms,legs,L}=rig;
  const {unit:U,arm:A,width,shoulderY,center,floor}=rig.m;
  const delta=new Map(),shift=v(),phase=t*TAU;
  const turn=(key,...angles)=>{if(names.has(key))delta.set(names.get(key),rot(...angles))};
  // Forward kinematics to each socket, accounting for the torso motion
  // before solving arms. The ankle or wrist can stay put as the body turns.
  function socket(i){
    if(i===hips)return {x:center.clone().add(shift),q:delta.get(i).clone()};
    const p0=bones[i].parent;
    if(p0<0)return {x:p[i].clone(),q:quat()};
    const {x,q}=socket(p0);
    x.add(p[i].clone().sub(p[p0]).applyQuaternion(q));
    return {x,q:q.multiply(delta.get(i)||quat())}
  }
  function trunk(lean=0,twist=0,roll=0,gaze=0){
    turn('Hips',lean*.21,-twist*.46,roll*.25);
    turn('Spine',lean*.43,twist*.82,roll*.43);
    turn('Chest',lean*.36,twist*.64,roll*.32);
    turn('Neck',-.41*lean+gaze*.5,-twist*.28,-roll*.47);
    turn('Head',-.43*lean+gaze*.5,-twist*.53,-roll*.36)
  }
  function limb(side,s,arm,goal,pitch,out=0,yaw=0){
    const chain=arm?arms[side]:legs[side];
    const {x,q}=socket(chain.first);
    const pole=arm?(id==='climb_rope'?v(.89*s,-.87,.086):
      id.startsWith('vine_')?v(.81*s,-1.15,.67):v(s*(.87+out),-.64,-.59)):v(s*(.18+out),.08,1);
    link(chain,goal.sub(x),pole,q,rot(pitch,yaw*s),s,arm,delta)
  }
  const relative=(x,y,z)=>v(x,y,z).multiplyScalar(U).add(center);
  const startHand=(side,s)=>v(center.x+s*(width+.1*A),shoulderY-.952*A,center.z+.079*A);
  const startFoot=side=>p[legs[side].third].clone();
  if(id==='branch_grab'||id==='branch_hang'||id==='vine_swing'||id==='vine_grab'){
    const vine=id.startsWith('vine_'),take=id.endsWith('_grab'),u=take?smooth(t,.147,.791):1;
    const prep=take?pulse(t,0,.16,.17,.354):0;
    const sway=take?0:(vine?.233:.036)*sin(phase);
    // Short-armed characters hold the grip in front of their face. Shift
    // the whole torso behind the rope instead of crossing the helmet.
    const spacing=vine?.047*U:max(.23*U,width+.045*A);
    const gap=vine?min(.327*U,sqrt(max((.33*A)**2,(.842*A)**2-(width-spacing)**2))):min(.274*U,.51*A);
    const reach=sqrt(max(A*A*.12,(.91*A)**2-(width-spacing)**2-gap*gap));
    const dy=floor+(vine?2.104:2.06)*U-shoulderY-reach;
    trunk(.278*prep-.266*u+.36*sway,0,0,-.076*u);
    const socketZ=socket(arms._L.first).x.z-center.z;
    shift.set(0,dy*u-.146*L*prep+.018*U*abs(sway),-.052*L*prep+(.1*U-gap-socketZ)*u);
    for(const [side,s] of sides){
      const hold=v(center.x+s*spacing,floor+2.06*U+(vine?s*.04*U:0),center.z+.1*U);
      const hand=startHand(side,s).lerp(hold,u);
      hand.x+=s*.31*A*sin(PI*u);
      hand.z+=.88*A*sin(PI*u);
      limb(side,s,true,hand,(vine?-1.974:-2.42)*u,.45,u*.25);
      const foot=startFoot(side);
      foot.y+=u*(dy+(.17+.055*s+.28*abs(sway))*L);
      foot.z+=u*(.21*s+1.28*sway-.086)*L;
      limb(side,s,false,foot,u*(.57-.92*sway))
    }
  }else if(id.startsWith('climb_')){
    const rope=id==='climb_rope',tree=id==='climb_tree',rock=id==='climb_rock';
    const beat=cos(phase-.22),liftKnee=sin(phase*2);
    shift.set((rock?.078:.041)*U*beat,(-.072+.019*liftKnee)*U,-.032*U);
    trunk(rope?.156:tree?.216:.144,.105*sin(phase),.077*beat,-.294);
    // During support the hand travels down by exactly the distance the
    // actor moves upwards. A free hand is raised clear of the rung.
    function step(q){
      q=(q+1)%1;
      const h=smooth(q,.566,1),release=sin(PI*h);
      return {y:(.283-q+h)*.58*U,release}
    }
    for(const [side,s] of sides){
      const h=step(t+(s>0?0:.5)),f=step(t+(s<0?.035:.535));
      const x=rope?.032*U:tree?.28*U:rock?(.303+.061*h.release)*U:.219*U;
      const hand=v(center.x+s*x,shoulderY+(rope?-.033:.068)*U+h.y,center.z+(.358-(tree?.101:0)-(tree?.061:.135)*h.release)*U);
      limb(side,s,true,hand,-1.685-.33*h.release,.32,tree?.61:0);
      const foot=v(center.x+s*(rope?.05:tree?.217:rock?.237:.147)*U,
        floor+.421*U+f.y,center.z+(.211-.129*f.release)*U);
      limb(side,s,false,foot,.086+.24*f.release,tree?.67:.28)
    }
  }else if(id==='mantle'){
    // The local path compensates for the translation along the ledge.
    const vertical=smooth(t,.04,.78),forward=smooth(t,.34,.96);
    const push=pulse(t,.063,.323,.636,.963);
    shift.set(.067*L*sin(phase),-.242*L*push,-.052*L*push);
    trunk(.19*(1-forward)+.75*push,.175*sin(phase),-.096*push,-.1*(1-forward));
    for(const [side,s] of sides){
      const release=smooth(t,s>0?.48:.553,.919);
      const grip=v(center.x+s*width,floor+(1.097-1.05*vertical)*U,center.z+(.417-.72*forward)*U);
      limb(side,s,true,grip.lerp(startHand(side,s),release),-.352*(1-release),.38);
      const knee=s>0?pulse(t,.023,.34,.438,.816):pulse(t,.38,.644,.698,.99);
      const foot=startFoot(side).add(v(0,(.165*(1-forward)+.505*knee)*L,(.168*(1-forward)+.346*knee)*L));
      limb(side,s,false,foot,.385*(1-forward)+.19*knee,.17)
    }
  }else if(id==='vault'){
    const u=clamp((t-.155)/.68),arc=4*u*(1-u);
    const brace=pulse(t,0,.112,.129,.229)+pulse(t,.766,.855,.874,1);
    const fold=pulse(t,.145,.388,.54,.832),plant=pulse(t,.103,.371,.523,.792);
    shift.set(.062*fold*L,-.16*brace*L-.053*fold*L,0);
    trunk(.362*brace+.656*fold,.246*fold,-.182*fold,-.08*fold);
    for(const [side,s] of sides){
      const post=s<0;
      const hand=startHand(side,s).lerp(relative(s*(post?.314:.42),post?-.096:.318,post?.224:.376),plant);
      hand.z+=(post?.145:.118)*L*sin(phase)*plant;
      limb(side,s,true,hand,-plant*(post?.521:1.2),.42);
      const step=s>0?pulse(t,.145,.396,.464,.764):pulse(t,.254,.513,.6,.829);
      const foot=startFoot(side).add(v(s*.166*fold,.553*step,(s>0?.212:-.252)*fold+.14*step).multiplyScalar(L));
      limb(side,s,false,foot,.491*step,.53*step)
    }
    if(lift)shift.y+=.79*U*arc
  }else{
    const mounting=id==='mount'||id==='dismount',boarding=id==='board'||id==='exit_vehicle';
    const enter=id==='dismount'||id==='exit_vehicle'?1-t:t;
    const seated=mounting||boarding?smooth(enter,.145,.931):1;
    const bike=id==='ride_bike',air=id==='pilot_air',dragon=id==='ride_fly';
    const saddle=mounting||id==='ride'||dragon;
    const osc=mounting||boarding?0:sin(phase);
    const transition=mounting||boarding?pulse(enter,.066,.386,.557,.952):0;
    const lean=(bike?.566:dragon?.409:saddle?.236:air?.113:.067)*seated+
      (saddle?.068:.018)*osc+.372*transition;
    // The saddle transform supplies heave, pitch and bank. Keep the pelvis
    // exactly on the seat, absorb the residual movement in elbows and torso.
    trunk(lean,.183*transition+.018*osc,-.16*transition+.024*osc,-.032*seated);
    for(const [side,s] of sides){
      const grip=saddle?[.145,.185,.34]:bike?[.31,.172,.51]:air?[.22,.195,.402]:[.185,.238,.401];
      const hand=relative(s*grip[0],grip[1]+.011*osc,grip[2]);
      const hold=mounting||boarding?smooth(enter,.026,.594):1;
      limb(side,s,true,startHand(side,s).lerp(hand,hold),-1.294*hold,.168,.132*hold);
      const boots=saddle?[dragon?.489:.448,-.493,.114]:bike?[.274,-.434,.029]:[.177,-.403,.478];
      const foot=startFoot(side).lerp(relative(s*boots[0],boots[1],boots[2]),seated);
      const arc=mounting&&s<0?pulse(enter,.258,.499,.536,.842):0;
      foot.x+=(s*.092*transition+.178*arc)*U;
      foot.y+=(.127*transition+.606*arc)*U;
      foot.z+=(boarding?.115:-.102)*transition*U-.28*arc*U;
      limb(side,s,false,foot,(saddle?-.074:bike?.218:-.272)*seated+.476*arc,
        saddle||bike?1.357:.099,.115*seated)
    }
  }
  return {shift,delta}
}
export function adventureClip(id,bones,profile,{speed=1,lift=true,support=null}={}){
  if(!Object.prototype.hasOwnProperty.call(lengths,id)||!['human','ape','humanoid'].includes(profile))return null;
  const rig=measureBiped(bones);
  rig.m=landmarks(rig,support);
  return bake(id,rig,lengths[id],speed,t=>bipedPose(id,t,rig,lift))
}
