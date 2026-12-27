// Static, indexed +Y-up meshes facing +Z, left on +X. The subject stands
// alone with its feet near the floor and, if present, wings spread to the
// sides. A crouched pose, a curled tail or folded wings can hide landmarks.
// Skinning is continuous in bind space, including across splits at UV seams.
const {abs,min,max}=Math;
const clamp=(v,l,h)=>max(l,min(h,v));
const mix=(a,b,t)=>a+(b-a)*t;
function smooth(a,b,v){
  const t=clamp((v-a)/(b-a),0,1);
  return t*t*(3-2*t)
}
function poseError(message){
  const e=new Error(message);
  e.name='RigPoseError';e.reason='axes';e.assisted=false;
  return e
}

// Normalise in units of height. Use area-weighted quantiles, so adding
// detail to a muzzle or individual feathers does not move the shoulder.
function analyseMesh(pos,index){
  if(!(pos instanceof Float32Array)||pos.length%3||pos.length<12||
     !index||index.length<3||index.length%3)throw new Error('Maillage triangulé incomplet.');
  const n=pos.length/3;
  if(n>800000||index.length>3300000)throw new Error('Modèle trop dense. Réduis le nombre de triangles.');
  const lo=[Infinity,Infinity,Infinity],hi=[-Infinity,-Infinity,-Infinity];
  const area=new Float64Array(n);
  for(let k=0;k<index.length;k++){
    const i=index[k];
    if(!Number.isInteger(i)||i<0||i>=n)throw new Error('Triangle hors du maillage.');
    if(area[i])continue;
    area[i]=1;
    for(let d=0;d<3;d++){
      const v=pos[3*i+d];
      if(!Number.isFinite(v))throw new Error('Sommet illisible.');
      lo[d]=min(lo[d],v);hi[d]=max(hi[d],v)
    }
  }
  const h=hi[1]-lo[1],w=(hi[0]-lo[0])/h,d=(hi[2]-lo[2])/h;
  if(!(h>1e-12&&w>.012&&d>.012&&max(w,d)<25))throw poseError('Vérifie le volume du modèle et place ses pattes au sol.');
  const origin=[(hi[0]+lo[0])*.5,lo[1],(hi[2]+lo[2])*.5];
  const x=new Float32Array(n),y=new Float32Array(n),z=new Float32Array(n);
  for(let i=0;i<n;i++){
    if(!area[i])continue;
    x[i]=(pos[3*i]-origin[0])/h;y[i]=(pos[3*i+1]-origin[1])/h;z[i]=(pos[3*i+2]-origin[2])/h
  }
  area.fill(0);
  let total=0;
  for(let k=0;k<index.length;k+=3){
    const a=index[k],b=index[k+1],c=index[k+2];
    const u=x[b]-x[a],v=y[b]-y[a],w=z[b]-z[a];
    const r=x[c]-x[a],s=y[c]-y[a],t=z[c]-z[a];
    const f=Math.sqrt((v*t-w*s)**2+(w*r-u*t)**2+(u*s-v*r)**2);
    area[a]+=f;area[b]+=f;area[c]+=f;total+=f*3
  }
  if(!(total>0))throw new Error('Le maillage ne contient aucune surface.');
  // A bounded histogram avoids sorting large temporary arrays on phones.
  function band(accept){
    const bins=512,ax=new Float64Array(bins),ay=new Float64Array(bins),az=new Float64Array(bins);
    let sum=0;
    for(let i=0;i<n;i++){
      if(!area[i]||!accept(x[i],y[i],z[i]))continue;
      const weight=area[i];
      ax[clamp(Math.round((x[i]/w+.5)*(bins-1)),0,bins-1)]+=weight;
      ay[Math.round(y[i]*(bins-1))]+=weight;
      az[clamp(Math.round((z[i]/d+.5)*(bins-1)),0,bins-1)]+=weight;
      sum+=weight
    }
    function q(data,p){
      let threshold=p*sum;
      for(let j=0;j<bins;j++)if((threshold-=data[j])<=0)return j/(bins-1);
      return 1
    }
    return sum?{x:p=>(q(ax,p)-.5)*w,y:p=>q(ay,p),z:p=>(q(az,p)-.5)*d}:null
  }
  return {x,y,z,n,w,d,origin,h,band}
}

function estimate(mesh,profile,opts){
  const {w,d,band}=mesh;
  const bird=profile==='bird',winged=bird||profile==='dragon';
  if(!winged&&w>d*1.35)throw poseError('Tourne le modèle pour que sa tête regarde vers toi et que ses pattes touchent le sol.');
  if(winged&&w<.38)throw poseError('Place les ailes déployées à gauche et à droite du corps.');
  const adjust=(k,r,base=0)=>Number.isFinite(opts[k])?clamp(opts[k],base-r,base+r):base;
  const ground=band((x,y)=>y<.156&&(!winged||abs(x)<w*.36))||band((x,y)=>y<.245);
  if(!ground)throw poseError('Les appuis ne sont pas visibles. Place les pattes au sol.');
  const cx=clamp((ground.x(.05)+ground.x(.95))*.5,-w*.22,w*.22);
  const reach=clamp((ground.x(.95)-ground.x(.05))*.5,.035,min(w*.48,.6));
  const stance=clamp((ground.x(.77)-ground.x(.23))*.5,reach*.45,reach*.98);
  // Exclude the centre of a drooping tail and low wing tips from the two
  // foot clusters. Z is inferred from contacts, not the overall tail span.
  const feet=band((x,y)=>y<.158&&abs(x-cx)>.26*stance&&abs(x-cx)<reach*1.28)||ground;
  const front=feet.z(.78),back=feet.z(.22),gap=front-back;
  const pair=!bird&&gap>max(.13,d*.105);
  const middle=bird?feet.z(.5):pair?(front+back)*.5:d*.056;
  const length=bird?clamp(d*.163,.11,.44):pair?gap:clamp(d*.4,.26,1.3);
  const rearZ=bird?middle:middle-length*.5;
  const chestZ=bird?middle+length:middle+length*.5;
  const width=clamp(max(reach*1.14,stance*1.5),min(.18,w*.42),min(w*.5,.62));
  const centre=(rearZ+chestZ)/2;
  const trunk=band((x,y,z)=>abs(x-cx)<width*1.35&&abs(z-centre)<length*.325&&y>.115)||
      band((x,y,z)=>abs(x-cx)<width*1.6&&abs(z-centre)<length*.65&&y>.24);
  const bodyY=trunk?clamp((trunk.y(.055)+trunk.y(.92))*.5,.245,.78):.53;
  const belly=trunk?clamp(trunk.y(.04),.12,bodyY*.86):bodyY*.58;
  const hip=clamp(bodyY+adjust('hip',.065),.21,.84);
  const shoulder=clamp(bodyY+.022+adjust('shoulder',.07),.21,.86);
  const shoulderWidth=adjust('width',.2,1);
  const face=band((x,y,z)=>abs(x-cx)<width*1.22&&y>belly&&z>chestZ+.037);
  const faceZ=face?face.z(.5):d*.44,faceY=face?(face.y(.22)+face.y(.86))*.5:.8;
  const headZ=max(chestZ+.035,faceZ);
  const headY=clamp(faceY,shoulder-.19,.94);
  const tailZ=min(rearZ-.04,max(-d*.5,rearZ-min(.16,d*.087)));
  const tail=band((x,y,z)=>abs(x-cx)<width&&z<mix(tailZ,-d*.5,.35)&&z>mix(tailZ,-d*.5,.78));
  const tailTipY=tail?tail.y(.5):hip;
  const legs=[];
  for(const name of bird?['Hind']:['Hind','Fore']){
    const fore=name==='Fore',y=fore?shoulder:hip,z=fore?chestZ:rearZ;
    const knee=clamp(y*.53+adjust('knee',.06),y*.33,y*.72);
    for(const sign of [1,-1]){
      const foot=band((a,b,c)=>b<min(y*.31,.155)&&
        (a-cx)*sign>stance*.18&&(a-cx)*sign<reach*1.38&&abs(c-z)<length*(bird?.69:.36));
      const pawY=clamp((foot?foot.y(.03):0)+y*.105,.018,y*.25);
      const pawZ=foot?foot.z(.33):z;
      const pawX=foot?foot.x(.5):cx+sign*stance;
      const jointX=cx+sign*stance*(fore?shoulderWidth:1)*.92;
      // The visible joint on the bird's leg is its rear-facing hock.
      const bend=(bird||fore?-1:1)*(y-pawY)*.097;
      const t=(knee-pawY)/(y-pawY);
      legs.push({name,sign,x:jointX,y,z,pawX,pawY,pawZ,knee,kneeX:mix(pawX,jointX,t),kneeZ:mix(pawZ,z,t)+bend});
    }
  }
  const wings=[];
  if(winged)for(const sign of [1,-1]){
    const span=w*.5-sign*cx;
    const root=min(span*.47,width*.69)*shoulderWidth;
    // Measure both bends from the wing surface. A dragon's membrane
    // often drops towards its tip while the bird's primaries rise.
    const wrist=mix(root,span,bird?.39:.35),hinge=mix(root,span,bird?.65:.62);
    const section=x0=>band((x,y)=>abs((x-cx)*sign-x0)<span*.11&&y>belly);
    const mid=section(wrist),outer=section(hinge);
    const base=band((x,y)=>abs((x-cx)*sign-mix(root,hinge,.25))<span*.077&&y>bodyY);
    const rootZ=bird?mix(rearZ,chestZ,.12):clamp(base?base.z(.6):centre,centre-length*.15,chestZ);
    const rootY=clamp(base?base.y(.43):shoulder+.08,shoulder,shoulder+.17);
    const wristY=mid?mid.y(.52):rootY,wristZ=mid?mid.z(.61):rootZ;
    wings.push({root,sign,wrist,hinge,rootY,rootZ,wristY,wristZ,
      tipY:outer?outer.y(.52):wristY,tipZ:outer?outer.z(.6):wristZ})
  }
  return {bird,cx,stance,hip,shoulder,rearZ,chestZ,belly,headZ,headY,tailZ,tailTipY,wings,legs,
    warning:!bird&&!pair?'Pattes difficiles à séparer. Vérifie le squelette en mode Manuel.':''}
}

function skeleton(mesh,fit){
  const {origin,h,d}=mesh,{cx,hip,shoulder,rearZ,chestZ,headY,headZ,tailZ,tailTipY}=fit;
  const bones=[],world=[];
  function append(name,parent,x,y,z){
    const p=[origin[0]+x*h,origin[1]+y*h,origin[2]+z*h];
    const translation=parent===-1?p:p.map((v,k)=>v-world[parent][k]);
    world.push(p);bones.push({name,parent,translation});
    return bones.length-1
  }
  const root=append('Root',-1,cx,0,fit.bird?rearZ:(rearZ+chestZ)/2);
  const hips=append('Hips',root,cx,hip,rearZ);
  const spine=append('Spine',hips,cx,(hip+shoulder)*.5,mix(rearZ,chestZ,.44));
  const chest=append('Chest',spine,cx,shoulder,chestZ);
  const neck=append('Neck',chest,cx,mix(shoulder,headY,.29),mix(chestZ,headZ,.28));
  append('Head',neck,cx,headY,headZ);
  const tail=append('Tail',hips,cx,hip,tailZ);
  append('TailTip',tail,cx,tailTipY,min(tailZ-.02,mix(tailZ,-d*.5,.5)));
  for(const leg of fit.legs){
    const suffix=leg.sign>0?'_L':'_R',name=leg.name;
    leg.id=append(name+'Upper'+suffix,name==='Fore'?chest:hips,leg.x,leg.y,leg.z);
    const lower=append(name+'Lower'+suffix,leg.id,leg.kneeX,leg.knee,leg.kneeZ);
    append(name+'Paw'+suffix,lower,leg.pawX,leg.pawY,leg.pawZ)
  }
  for(const wing of fit.wings){
    const suffix=wing.sign>0?'_L':'_R';
    wing.id=append('Wing'+suffix,chest,cx+wing.sign*wing.root,wing.rootY,wing.rootZ);
    const wrist=append('WingWrist'+suffix,wing.id,cx+wing.sign*wing.wrist,wing.wristY,wing.wristZ);
    append('WingTip'+suffix,wrist,cx+wing.sign*wing.hinge,wing.tipY,wing.tipZ)
  }
  return bones
}

const BODY=1, WING=2, HEAD=3, PAW=4, LEG=5;

// Some GLBs contain a shell for each eye, horn, feather or plate. A wing
// should not pull a nearby facial shell along with it. Join equal vertices
// on UV seams, then use the extent of each connected piece as evidence.
// A continuous surface still uses the smooth anatomical masks below.
function pieces(mesh,index,fit){
  const {x,y,z,n,w}=mesh,{cx,hip,shoulder,headY,chestZ,rearZ,wings}=fit;
  const parent=new Int32Array(n).fill(-1);
  function root(i){
    while(parent[i]>=0){
      if(parent[parent[i]]>=0)parent[i]=parent[parent[i]];
      i=parent[i]
    }
    return i
  }
  function join(a,b){
    a=root(a);b=root(b);if(a===b)return;
    if(parent[a]>parent[b]){const k=a;a=b;b=k}
    parent[a]+=parent[b];parent[b]=a
  }
  for(let i=0;i<index.length;i+=3){
    join(index[i],index[i+1]);join(index[i],index[i+2])
  }
  const cap=1<<Math.ceil(Math.log2(n*2)),keys=new Uint32Array(cap);
  const X=new Int32Array(x.buffer),Y=new Int32Array(y.buffer),Z=new Int32Array(z.buffer);
  for(let i=0;i<n;i++){
    let h=Math.imul(x[i]?X[i]:0,73856093)^Math.imul(y[i]?Y[i]:0,19349663)^Math.imul(z[i]?Z[i]:0,83492791);
    h=(h^(h>>>16))&(cap-1);
    for(let k=0;k<64;k++,h=(h+1)&(cap-1)){
      if(!keys[h]){keys[h]=i+1;break}
      const j=keys[h]-1;
      if(x[j]===x[i]&&y[j]===y[i]&&z[j]===z[i]){join(i,j);break}
    }
  }
  let count=0;
  for(let i=0;i<n;i++)if(parent[i]<0)parent[i]=-(++count);
  const bounds=new Float32Array(count*6);
  for(let i=0;i<bounds.length;i+=6){
    bounds[i]=bounds[i+2]=bounds[i+4]=Infinity;
    bounds[i+1]=bounds[i+3]=bounds[i+5]=-Infinity
  }
  for(let i=0;i<n;i++){
    const k=6*(-parent[root(i)]-1);
    bounds[k]=min(bounds[k],x[i]-cx);bounds[k+1]=max(bounds[k+1],x[i]-cx);
    bounds[k+2]=min(bounds[k+2],y[i]);bounds[k+3]=max(bounds[k+3],y[i]);
    bounds[k+4]=min(bounds[k+4],z[i]);bounds[k+5]=max(bounds[k+5],z[i])
  }
  const kind=new Uint8Array(count),result=new Uint8Array(n);
  for(let k=0;k<count;k++){
    const a=6*k,l=bounds[a],r=bounds[a+1],bottom=bounds[a+2],top=bounds[a+3],back=bounds[a+4],front=bounds[a+5];
    const wide=wings.length&&max(abs(l),abs(r))>w*.16;
    if(wide&&min(abs(l),abs(r))>.02&&l*r>0&&bottom>hip*.35)kind[k]=WING;
    else if(!wide&&bottom>min(shoulder,headY)*.85&&back>rearZ-(chestZ-rearZ)*.25&&
      (back+front>2*chestZ&&top>mix(shoulder,headY,.5)||bottom>headY&&front>chestZ-.04))kind[k]=HEAD;
    // A disconnected paw or claw should rotate as a rigid unit. Separate
    // leg shells below the belly also stay with the limb, not the trunk.
    else if(!wide&&l*r>0&&min(abs(l),abs(r))>.085*fit.stance&&bottom<hip*.46&&top<hip*.96&&
      back>rearZ-.46*(chestZ-rearZ)&&front<chestZ+.46*(chestZ-rearZ))
      kind[k]=top<hip*.235&&bottom<hip*.16?PAW:LEG;
    else if(!wide)kind[k]=BODY
  }
  for(let i=0;i<n;i++)result[i]=kind[-parent[root(i)]-1];
  return result
}

// Partition the surface smoothly into wings, tail, legs and trunk. Only
// normalised joint weights are exported. No mesh coordinates are modified.
function bind(mesh,fit,bones,index){
  const kind=pieces(mesh,index,fit);
  const {x,y,z,n,d}=mesh,{bird,cx,stance,hip,shoulder,rearZ,chestZ,belly,headZ,headY,tailZ,wings,legs}=fit;
  const joints=new Uint16Array(n*4),weights=new Float32Array(n*4);
  const values=new Float64Array(bones.length);
  const length=chestZ-rearZ,mid=(chestZ+rearZ)*.5;
  const ny=headY-shoulder,nz=headZ-chestZ,norm=max(.005,ny*ny+nz*nz);
  const tailLength=max(.045,tailZ+d*.5);
  for(let i=0;i<n;i++){
    const dx=x[i]-cx,lat=abs(dx),side=dx>0?0:1,Y=y[i],Z=z[i],out=i*4;
    if(kind[i]===HEAD){joints[out]=5;weights[out]=1;continue}
    values.fill(0);
    let trunk=1;
    if(wings.length&&(!kind[i]||kind[i]===WING)){
      const w=wings[side],r=w.root;
      const far=kind[i]===WING?1:smooth(r*1.62,r*2.7,lat);
      const wing=smooth(r*.81,r*1.43,lat)*mix(
        smooth(belly*.85,w.rootY*.94,Y)*smooth(tailZ,rearZ,Z)*
        (1-smooth(chestZ+length*.22,headZ+length*.32,Z)),1,far);
      // Distribute the bend over two smooth bands, including the leading
      // edge and disconnected feathers at each spanwise station.
      const soft=(w.hinge-w.wrist)*.48;
      const wrist=smooth(w.wrist-soft,w.wrist+soft,lat);
      const tip=smooth(w.hinge-soft,w.hinge+soft,lat);
      values[w.id]=wing*(1-wrist);
      values[w.id+1]=wing*(wrist-tip);
      values[w.id+2]=wing*tip;
      trunk-=wing
    }
    const rear=1-smooth(tailZ-tailLength*.19,tailZ+min(.045,tailLength*.21),Z);
    const central=1-smooth(stance*.51,stance*1.12,lat);
    const tail=trunk*rear*mix(max(central,smooth(belly*.45,hip,Y)),1,
      1-smooth(tailZ-tailLength*.42,tailZ,Z));
    const tip=1-smooth(tailZ-tailLength*.62,tailZ-tailLength*.41,Z);
    values[6]=tail*(1-tip);values[7]=tail*tip;
    trunk-=tail;
    // The leg joins the centre of its own shoulder or hip, with a shorter
    // transition near the midline to avoid stretching the belly between feet.
    const front=bird?0:smooth(mid-length*.135,mid+length*.135,Z);
    const left=smooth(-stance*.22,stance*.22,dx);
    let limb=0;
    for(let k=0;k<legs.length;k++){
      const leg=legs[k],sideWeight=leg.sign>0?left:1-left;
      const part=(k<2?1-front:front)*sideWeight;
      if(part<=1e-8||Y>leg.y*1.05)continue;
      const near=kind[i]===LEG||kind[i]===PAW?1:smooth(stance*.14,stance*.79,lat)*(1-smooth(length*.13,length*.49,abs(Z-leg.z)));
      const height=mix(belly*1.05,leg.y*1.04,near);
      const weight=trunk*part*(1-smooth(min(belly*.7,height*.71),height,Y));
      const paw=kind[i]===PAW?1:1-smooth(leg.pawY*.69,leg.pawY+leg.y*.132,Y);
      const upper=smooth(leg.knee-leg.y*.125,leg.knee+leg.y*.125,Y);
      values[leg.id]=weight*upper;
      values[leg.id+1]=weight*(1-upper)*(1-paw);
      values[leg.id+2]=weight*(1-upper)*paw;
      limb+=weight
    }
    trunk=max(0,trunk-limb);
    const along=((Z-chestZ)*nz+(Y-shoulder)*ny)/norm;
    const neck=smooth(.02,.52,along)*smooth(chestZ-length*.44,chestZ,Z);
    const head=smooth(.42,.85,along);
    values[5]=trunk*neck*head;values[4]=trunk*neck*(1-head);
    const rib=smooth(.35,.91,(Z-rearZ)/length),lumbar=smooth(.065,.61,(Z-rearZ)/length);
    values[3]=trunk*(1-neck)*rib;
    values[2]=trunk*(1-neck)*(1-rib)*lumbar;
    values[1]=trunk*(1-neck)*(1-rib)*(1-lumbar);
    // Keep at most four influences, in decreasing order, per glTF vertex.
    for(let j=1;j<values.length;j++){
      const v=values[j];
      if(v<=1e-7||v<=weights[out+3])continue;
      let slot=out+3;
      while(slot>out&&v>weights[slot-1]){
        weights[slot]=weights[slot-1];joints[slot]=joints[slot-1];slot--
      }
      weights[slot]=v;joints[slot]=j
    }
    const sum=weights[out]+weights[out+1]+weights[out+2]+weights[out+3];
    for(let j=0;j<4;j++)weights[out+j]/=sum
  }
  return {joints,weights}
}

export function animalRig(pos,index,profile,opts={}){
  if(!['quad','beast','bird','dragon'].includes(profile))throw new Error('Choisis une morphologie animale.');
  const mesh=analyseMesh(pos,index),fit=estimate(mesh,profile,opts),bones=skeleton(mesh,fit);
  return {bones,...bind(mesh,fit,bones,index),warning:fit.warning}
}
