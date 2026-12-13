// When a static GLB consists of separate shells, a slice through an elbow
// can look like a wrist. Repair only confirmed bilateral arms and isolated
// parts. Connected skin and the authored sample rigs keep their original IK.
const {abs,min,max}=Math;
export function segmented(rig,pos,index,profile){
  if(typeof rig.assisted!=='boolean'||!rig.warning)return rig;
  const n=pos.length/3,group=new Int32Array(n).fill(-1);
  function root(i){
    while(group[i]>=0){
      if(group[group[i]]>=0)group[i]=group[group[i]];
      i=group[i]
    }
    return i
  }
  function link(a,b){
    a=root(a);b=root(b);if(a===b)return;
    if(group[a]>group[b]){const k=a;a=b;b=k}
    group[a]+=group[b];group[b]=a
  }
  for(let i=0;i<index.length;i+=3){
    link(index[i],index[i+1]);link(index[i],index[i+2])
  }
  // Join across UV and normal seams so all copies of a point receive
  // identical skin weights. Bound collision probes for arbitrary input.
  const table=new Uint32Array(1<<Math.ceil(Math.log2(2*n))),mask=table.length-1;
  const bits=new Int32Array(pos.buffer,pos.byteOffset,pos.length);
  let ymax=-Infinity,ymin=Infinity;
  for(let i=0;i<n;i++){
    const a=3*i;
    ymax=max(ymax,pos[a+1]);ymin=min(ymin,pos[a+1]);
    let h=Math.imul(pos[a]?bits[a]:0,73856093)^Math.imul(pos[a+1]?bits[a+1]:0,19349663)^Math.imul(pos[a+2]?bits[a+2]:0,83492791);
    h=(h^(h>>>16))&mask;
    for(let k=0;k<64;k++,h=(h+1)&mask){
      if(!table[h]){table[h]=i+1;break}
      const j=table[h]-1;
      if(pos[a]===pos[3*j]&&pos[a+1]===pos[3*j+1]&&pos[a+2]===pos[3*j+2]){link(i,j);break}
    }
  }
  const height=ymax-ymin,parts=[];
  for(let i=0;i<n;i++)if(group[i]<0){
    if(-group[i]>n*.42||parts.length>=1024)return rig;
    group[i]=-parts.push({x:Infinity,X:-Infinity,y:Infinity,Y:-Infinity,z:Infinity,Z:-Infinity})
  }
  if(parts.length<10)return rig;
  const bones=rig.bones.slice(),ids=new Map(),origins=[];
  bones.forEach(({name,translation,parent},i)=>{
    ids.set(name,i);origins.push(translation.map((v,k)=>v+(origins[parent]?.[k]||0)))
  });
  const center=origins[ids.get('Hips')][0];
  const getPart=i=>parts[-group[root(i)]-1];
  for(let i=0;i<n;i++){
    const b=getPart(i),x=(pos[3*i]-center)/height,y=(pos[3*i+1]-ymin)/height,z=pos[3*i+2]/height;
    b.x=min(b.x,x);b.X=max(b.X,x);b.y=min(b.y,y);b.Y=max(b.Y,y);b.z=min(b.z,z);b.Z=max(b.Z,z)
  }
  for(const p of parts){
    p.cx=(p.x+p.X)/2;p.cy=(p.y+p.Y)/2;p.cz=(p.z+p.Z)/2;
    if(p.Y-p.y>.41)return rig
  }
  function move(id,x,y,z){
    origins[id]=[x*height+center,y*height+ymin,z*height];
    const b=bones[id],translation=origins[id].map((v,k)=>v-origins[b.parent][k]);
    bones[id]={...b,translation}
  }
  const ape=profile==='ape';
  let previous;
  for(const s of [-1,1]){
    const tag=s===1?'_L':'_R',id=k=>ids.get(k+tag);
    const arm=id('UpperArm'),fore=id('ForeArm'),hand=id('Hand');
    const shoulder=(origins[arm][1]-ymin)/height;
    const footX=abs(origins[id('Foot')][0]-center)/height;
    const threshold=max(.108,min(.198,max(1.62*footX,.833*abs(origins[arm][0]-center)/height)));
    const outer=parts.filter(p=>s*p.cx>threshold&&p.x*p.X>0&&p.X-p.x<.27&&
      p.cy>(ape?.175:.247)&&p.cy<shoulder+.051&&p.y>(ape?.118:.179));
    if(outer.length<3)return rig;
    const low=min(...outer.map(p=>p.y));
    if(low>.444||previous!=null&&abs(previous-low)>.066||max(...outer.map(p=>p.Y))<shoulder-.083)return rig;
    previous=low;
    const wristY=low+(ape?.096:.074),elbowY=(wristY+shoulder)*.5;
    if(shoulder-wristY<.17)return rig;
    for(const [joint,y] of [[fore,elbowY],[hand,wristY]]){
      const samples=outer.filter(p=>p.Y>=y-.036&&p.y<=y+.036);
      if(!samples.length)return rig;
      move(joint,samples.reduce((v,p)=>v+p.cx,0)/samples.length,y,
        samples.reduce((v,p)=>v+p.cz,0)/samples.length)
    }
    for(const p of outer){
      // A hard shoe, pad or finger shell moves with the articulation it
      // belongs to. Avoid a hard split through one continuous arm.
      if(p.Y-p.y>.265)return rig;
      p.owner=p.cy<wristY+.011?hand:p.cy<elbowY+.016?fore:arm
    }
    const knee=(origins[id('LowerLeg')][1]-ymin)/height;
    const ankle=(origins[id('Foot')][1]-ymin)/height;
    for(const p of parts)if(p.owner==null&&s*p.cx>.022&&s*p.cx<threshold&&p.cy<.399&&p.x*p.X>0&&p.Y-p.y<.254){
      p.owner=p.cy<ankle-.018?id('Foot'):p.cy<knee+.022?id('LowerLeg'):id('UpperLeg')
    }
  }
  const joints=rig.joints.slice(),weights=rig.weights.slice();
  for(let i=0;i<n;i++){
    const part=getPart(i);
    if(part.owner==null)continue;
    joints.fill(0,4*i,4*i+4);weights.fill(0,4*i,4*i+4);
    joints[4*i]=part.owner;weights[4*i]=1
  }
  return {...rig,bones,joints,weights}
}
