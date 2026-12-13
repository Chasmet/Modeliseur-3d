// Secondary deformations on a fresh +Y up, +Z forward bind pose. Keep every
// original joint index and the IK chains intact. In particular, bends of a
// paw or wing must never move its contact point on the ground.
export {refineClip,primaryBones} from './anatomy-motion.js';
import {segmented} from './anatomy-parts.js';
const {min,max,abs}=Math;
const bipeds=['human','humanoid','ape'];
const animals=['quad','beast','bird','dragon','horse'];
const sideTags=['_R','_L'];
const clamp=x=>max(0,min(1,x));
const point=(box,a,b,c)=>[box.x+a*box.w,box.y+b*box.h,box.z+c*box.d];

// Use skin regions, not model proportions, for each detail. This localizes
// the face to the existing head and makes inserts invariant to scale, root
// translation and the animal's tail length. Ignore tiny boundary weights.
function frame(rig,pos,index){
  const {bones,joints,weights}=rig,used=new Uint8Array(pos.length/3);
  for(let i=0;i<index.length;i++)used[index[i]]=1;
  const origins=[],byName=new Map();
  const boxes=bones.map(({name,parent,translation},i)=>{
    byName.set(name,i);
    origins.push(translation.map((v,k)=>v+(parent<0?0:origins[parent][k])));
    return {x:Infinity,y:Infinity,z:Infinity,X:-Infinity,Y:-Infinity,Z:-Infinity,count:0,fields:[]}
  });
  let bottom=Infinity,top=-Infinity;
  for(let i=0;i<used.length;i++){
    if(!used[i])continue;
    const x=pos[3*i],y=pos[3*i+1],z=pos[3*i+2];
    bottom=min(bottom,y);top=max(top,y);
    for(let k=i*4;k<i*4+4;k++){
      if(weights[k]<.16)continue;
      const b=boxes[joints[k]];
      b.x=min(b.x,x);b.X=max(b.X,x);
      b.y=min(b.y,y);b.Y=max(b.Y,y);
      b.z=min(b.z,z);b.Z=max(b.Z,z);b.count++
    }
  }
  const floor=(top-bottom)*.008;
  for(const b of boxes){
    b.w=max(floor,b.X-b.x);b.h=max(floor,b.Y-b.y);b.d=max(floor,b.Z-b.z)
  }
  return {origins,byName,boxes,used}
}

function regions(rig,profile,frame){
  const {origins,byName,boxes}=frame;
  const extra=[],upright=bipeds.includes(profile),bird=profile==='bird',ape=profile==='ape';
  function field(source,name,pivot,focus,span,strength=.65,parent=source){
    const donor=byName.get(source),b=boxes[donor];
    if(!b||b.count<4)return;
    const id=rig.bones.length+extra.length;
    const axis=point(b,...pivot),[x,y,z]=point(b,...focus);
    const [u,v,w]=span;
    extra.push({name,axis,parent:byName.get(parent)??donor});
    byName.set(name,id);
    b.fields.push({id,x,y,z,rx:1/(u*b.w),ry:1/(v*b.h),rz:1/(w*b.d),strength});
  }
  function arm(tag){
    const name='Hand'+tag,b=boxes[byName.get(name)];
    if(!b||b.count<4)return;
    const left=tag==='_L',mid=x=>left?x:1-x;
    // Fingers run down from the palm in the studio's relaxed bind pose.
    // On a thin hand seen edge-on, spread them along the depth axis.
    const edge=b.d>1.22*b.w;
    const hand=(x,y,z)=>edge?[mid(z),y,x]:[mid(x),y,z];
    const radius=(x,y,z)=>edge?[z,y,x]:[x,y,z];
    field(name,'Thumb'+tag,hand(.34,.56,.58),hand(.147,.504,.777),radius(.29,.326,.398),1.22);
    const digits=['Index','Middle','Ring','Little'];
    for(let k=0;k<digits.length;k++){
      const finger=digits[k],x=.235+k*.19,y=k===3?.065:0;
      const a=finger+'Base'+tag;
      field(name,a,hand(x,.479,.548),hand(x,.275+y,.59),radius(.224,.29,.62),.97);
      field(name,finger+'Tip'+tag,hand(x,.214+y,.59),hand(x,.047+y,.596),radius(.228,.239,.61),1.34,a)
    }
    field('UpperArm'+tag,'Deltoid'+tag,[.5,.65,.5],[mid(.69),.76,.50],[.66,.47,.74],.48);
    field('UpperArm'+tag,'Biceps'+tag,[.5,.71,.5],[.5,.358,.79],[.62,.45,.53],.54);
    field('ForeArm'+tag,'WristTwist'+tag,[.5,.545,.5],[.5,.212,.50],[.78,.53,.77],.66);
    field('UpperLeg'+tag,'Quadriceps'+tag,[.5,.71,.46],[.5,.472,.76],[.71,.58,.58],.54);
    field('LowerLeg'+tag,'Soleus'+tag,[.5,.72,.56],[.5,.511,.24],[.72,.46,.54],.62);
  }
  function paw(tag,limb){
    const key=limb+'Paw'+tag;
    const x=v=>tag==='_L'?v:1-v;
    if(profile==='horse'){
      field(key,limb+'Hoof'+tag,[.5,.52,.45],[.5,.34,.82],[.8,.72,.63],1);
      field(key,limb+'Heel'+tag,[.5,.77,.44],[.5,.49,.09],[.86,.68,.46],.71);
    }else{
      for(let k=0;k<3;k++){
        const s=x(.218+k*.282);
        field(key,limb+'Digit'+(k+1)+tag,[s,.456,.483],[s,.38,.844],[.32,.68,.46],1.18)
      }
    }
    const a=limb+'Upper'+tag,l=limb+'Lower'+tag;
    field(a,limb+'Flexor'+tag,[.5,.81,.53],[.5,.416,limb==='Hind'?.76:.27],[.84,.77,.56],.68);
    field(a,limb+'Socket'+tag,[.5,.74,.5],[x(.77),.79,.49],[.68,.54,.73],.52);
    field(l,limb+'Tendon'+tag,[.5,.78,.46],[.5,.26,.45],[.8,.67,.91],.61)
  }
  function wing(tag){
    const x=v=>tag==='_L'?v:1-v;
    // Feather groups and membrane rays bend from their leading edge.
    const roots=['Wing','WingWrist','WingTip'];
    for(let n=0;n<3;n++)for(let i=0;i<2;i++){
      const u=.28+.436*i;
      field(roots[n]+tag,(bird?'Feather':'WingRay')+(2*n+i+1)+tag,
        [x(u-.137),.49,.738],[x(u),.477,.19],[.48,.93,.545],1.19)
    }
  }
  function tail(){
    if(!byName.has('Tail'))return;
    if(bird){
      for(let k=0;k<5;k++){
        const x=.105+.1975*k;
        field('TailTip','Fan'+(k+1),[.5+(x-.5)*.51,.49,.892],[x,.5,.241],[.227,.85,.67],1.21)
      }
    }else{
      field('Tail','TailBend',[.5,.5,.88],[.5,.45,.26],[.84,.86,.784],.72);
      field('TailTip','TailCurve',[.5,.5,.92],[.5,.36,.606],[.86,.96,.59],.91);
      field('TailTip','TailEnd',[.5,.61,.45],[.5,.716,.11],[.89,.92,.565],1.27,'TailCurve')
    }
  }
  const skull=boxes[byName.get('Head')];
  if(skull?.count){
    // Position animal landmarks relative to the head joint, since the mesh
    // can include the lower neck and the very long horns of a dragon.
    const [,hy,hz]=origins[byName.get('Head')];
    const base=clamp((hy-skull.y)/skull.h),front=clamp((hz-skull.z)/skull.d);
    const eyeY=upright?(ape?.535:.493):base+(1-base)*(bird?.306:profile==='beast'?.34:.209);
    const eyeZ=upright?(ape?.826:.935):front+(1-front)*(bird?.232:profile==='beast'?.695:profile==='dragon'?.435:.54);
    const eyeSep=bird?.368:profile==='dragon'?.18:ape?.125:upright?.17:.224;
    const height=bird?.112:upright?.13:.084;
    const jawY=upright?(ape?.244:.133):bird?eyeY-.13:eyeY-.184;
    field('Head','Jaw',[.5,jawY+.041,front+.18*(1-front)],[.5,jawY,.944],
      [bird?.328:.431,upright?.196:bird?.119:.136,bird?.31:.328],1.34);
    for(const tag of sideTags){
      const side=tag==='_L'?1:-1,x=.5+eyeSep*side;
      field('Head','Eye'+tag,[x,eyeY,eyeZ-.077],[x,eyeY,eyeZ],[.15,height*1.243,.125],.83);
      field('Head','LidUpper'+tag,[x,eyeY+.005,eyeZ-.032],[x,eyeY+.563*height,eyeZ],[.14,.873*height,.116],1.03);
      field('Head','Brow'+tag,[x,eyeY+.89*height,eyeZ-.155],[x,eyeY+height*1.33,eyeZ-.052],[.19,height,.194],.82);
      field('Head','CheekPad'+tag,[x,eyeY-height,eyeZ-.136],[x,eyeY-height*1.432,eyeZ],[.197,height*1.317,.221],.66);
      if(!bird)field('Head','Ear'+tag,
        [.5+side*.30, upright?.48:.711,.45],[.5+side*(upright?.433:.365),upright?.495:.894,.459],
        [.19,upright?.26:.258,.32],.97)
    }
  }
  for(const tag of sideTags){
    const s=tag==='_L'?1:-1;
    const x=.5+.321*s;
    // Two pairs of rib and abdominal inserts let breathing expand the body
    // without disturbing the arms or the attachment frame of a rider.
    field('Chest','RibCage'+tag,[.5,.46,.467],[x,.52,upright?.715:.47],[.473,.697,.795],.69);
    field('Spine','LumbarSide'+tag,[.5,.5,.5],[x,.36,.447],[.444,.777,.733],.56);
    field('Hips','Gluteus'+tag,[.5,.56,.5],[x,.47,.26],[.473,.686,.59],.56);
    if(upright)arm(tag);
    else{
      paw(tag,'Hind');if(!bird)paw(tag,'Fore');
      if(bird||profile==='dragon')wing(tag)
    }
  }
  tail();
  return extra
}

// Preserve the parent weights where masks overlap, then project down to
// four influences. No dense vertex-by-bone matrix, no per-vertex allocation.
function bind(rig,pos,frame,extra){
  const {boxes,used,byName}=frame,{joints,weights,bones}=rig;
  const count=bones.length+extra.length;
  const out=new Uint16Array(joints.length),blend=new Float32Array(weights.length);
  const mass=new Float64Array(count);
  const ids=new Uint16Array(4),values=new Float64Array(4),strengths=new Float64Array(32);
  function put(id,value){
    if(value<=values[3]||value<1e-6)return;
    let k=3;
    while(k&&value>values[k-1]){values[k]=values[k-1];ids[k]=ids[k-1];k--}
    ids[k]=id;values[k]=value
  }
  for(const suffix of sideTags){
    // autoRig supplies a toe landmark but no initial toe weights. Keep the
    // authored rigid toes of the demo meshes when these are already present.
    const donor=boxes[byName.get('Foot'+suffix)],toe=byName.get('Toe'+suffix);
    if(donor&&toe!=null&&!boxes[toe].count)donor.toe=toe
  }
  for(let i=0;i<used.length;i++){
    const j=i*4;
    values.fill(0);ids.fill(0);
    const x=pos[3*i],y=pos[3*i+1],z=pos[3*i+2];
    for(let k=j;k<j+4;k++){
      const w=weights[k];if(w<=0)continue;
      const parent=joints[k],b=boxes[parent];
      if(!used[i]||w<.085){put(parent,w);continue}
      if(b.toe!=null){
        const dz=clamp(((z-b.z)/b.d-.546)*2.65),share=dz*dz*(3-2*dz)*.94;
        put(parent,w*(1-share));put(b.toe,w*share);continue
      }
      const fields=b.fields;
      let total=0,strongest=0;
      for(let l=0;l<fields.length;l++){
        const f=fields[l];
        const u=(x-f.x)*f.rx,v=(y-f.y)*f.ry,r=(z-f.z)*f.rz;
        const a=max(0,1-u*u-v*v-r*r);
        const value=f.strength*a*a*(3-2*a);
        strengths[l]=value;
        total+=value;strongest=max(strongest,value)
      }
      if(total<.001){put(parent,w);continue}
      const split=w*min(.92,.56*strongest+.39*total);
      put(parent,w-split);
      for(let l=0;l<fields.length;l++)put(fields[l].id,strengths[l]*split/total)
    }
    const sum=values[0]+values[1]+values[2]+values[3];
    for(let k=0;k<4;k++){
      out[j+k]=ids[k];blend[j+k]=values[k]/sum;
      if(used[i])mass[ids[k]]+=blend[j+k]
    }
  }
  return {out,blend,mass}
}

export function refineRig(rig,pos,index,profile){
  if(!rig||!bipeds.includes(profile)&&!animals.includes(profile)||
    rig.bones.some(b=>b.name==='RibCage_L'||b.name==='CheekPad_R'||b.rotation))return rig;
  if(bipeds.includes(profile))rig=segmented(rig,pos,index,profile);
  const frameData=frame(rig,pos,index);
  const extra=regions(rig,profile,frameData);
  const {out,blend,mass}=bind(rig,pos,frameData,extra);
  const bones=rig.bones.slice(),n=bones.length;
  const ids=new Uint16Array(mass.length),targets=new Uint16Array(mass.length);
  const origins=frameData.origins;
  for(let i=0;i<n;i++)ids[i]=targets[i]=i;
  // Do not export unweighted joints for missing anatomy. A distal insert
  // with no proximal surface inherits the next real parent instead.
  for(let k=0;k<extra.length;k++){
    const i=n+k,{name,axis,parent}=extra[k],p=targets[parent];
    if(mass[i]<.08){targets[i]=p;ids[i]=ids[p];continue}
    const translation=axis.map((v,k)=>v-origins[p][k]);
    targets[i]=i;ids[i]=bones.length;origins[i]=axis;
    bones.push({name,parent:ids[p],translation})
  }
  for(let i=0;i<out.length;i+=4){
    for(let j=i;j<i+4;j++){
      if(!blend[j])continue;
      const id=out[j]=ids[out[j]];
      for(let k=i;k<j;k++)if(out[k]===id&&blend[k]){
        blend[k]+=blend[j];blend[j]=0;out[j]=0;break
      }
    }
  }
  const result={...rig,bones,joints:out,weights:blend};
  if(bones.length<51)result.warning=(rig.warning?rig.warning+' ':'')+
    'Peu de relief sur ce maillage. Seules les articulations repérées sont ajoutées.';
  return result
}
