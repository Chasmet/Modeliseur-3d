import {Matrix4,Quaternion,Vector3} from 'three';

// Estimate ground contact from the skinned surface, not the height of a
// joint. In particular long muzzles and paddle tips can be lower than paws.
// The grid costs a single scan; playback needs no CPU skinning or ray casts.
export function contactSolver(m,skin,bones){
  const {min,max}=m.box,{pos,index}=m,{weights,joints}=skin;
  const bins=new Int32Array(14*28+6*bones.length).fill(-1);
  const sx=13.99/(max[0]-min[0]),sz=27.99/(max[2]-min[2]);
  for(let k=0;k<index.length;k++){
    const i=index[k],j=i*3;
    const bin=Math.floor((pos[j]-min[0])*sx)+14*Math.floor((pos[j+2]-min[2])*sz);
    if(bins[bin]<0||pos[j+1]<pos[3*bins[bin]+1])bins[bin]=i;
    // Hidden surfaces can become the new support during a crouch. Keep
    // extrema of each joint's influence, including paws under a flank.
    const start=14*28+6*joints[i*4];
    for(let d=0;d<3;d++){
      const lo=start+2*d,hi=lo+1;
      if(bins[lo]<0||pos[j+d]<pos[3*bins[lo]+d])bins[lo]=i;
      if(bins[hi]<0||pos[j+d]>pos[3*bins[hi]+d])bins[hi]=i
    }
  }
  const points=Int32Array.from(new Set(bins.filter(i=>i>=0)));
  const order=[],rest=[],world=[],matrices=[],node=[];
  const one=new Vector3(1,1,1);
  function visit(i){
    if(world[i])return;
    const b=bones[i],p=b.parent;
    if(p>=0)visit(p);
    order.push(i);
    const translation=new Vector3().fromArray(b.translation);
    const rotation=new Quaternion().fromArray(b.rotation??[0,0,0,1]).normalize();
    node[i]={translation,rotation};
    world[i]=new Matrix4().compose(translation,rotation,one);
    if(p>=0)world[i].premultiply(world[p]);
    rest[i]=world[i].clone().invert();
    matrices[i]=new Matrix4()
  }
  bones.forEach((b,i)=>visit(i));
  const q=new Quaternion(),v=new Vector3();
  return (clip,plant=false)=>{
    const translation=[],rotation=[];
    for(const tr of clip.tracks)(tr.path==='rotation'?rotation:translation)[tr.bone]=tr;
    const n=Math.max(16,Math.min(96,clip.tracks[0].times.length-1)),offsets=new Float32Array(n+1);
    // All generated tracks have uniform spacing but two sampling rates.
    // Evaluate both at the same normalized time before measuring the sole.
    for(let k=0;k<=n;k++){
      for(const i of order){
        const r=rotation[i],t=translation[i],p=bones[i].parent;
        if(t){const j=Math.round(k/n*(t.times.length-1));v.fromArray(t.values,3*j)}
        if(r){const j=Math.round(k/n*(r.times.length-1));q.fromArray(r.values,4*j)}
        world[i].compose(t?v:node[i].translation,r?q:node[i].rotation,one);
        if(p>=0)world[i].premultiply(world[p]);
        matrices[i].multiplyMatrices(world[i],rest[i])
      }
      let low=plant?Infinity:min[1];
      for(const i of points){
        const j=3*i;
        let y=0;
        for(let l=4*i;l<4*i+4;l++){
          if(!weights[l])continue;
          const e=matrices[joints[l]].elements;
          y+=weights[l]*(pos[j]*e[1]+pos[j+1]*e[5]+pos[j+2]*e[9]+e[13])
        }
        low=Math.min(low,y)
      }
      offsets[k]=min[1]-low
    }
    // Preserve all ungrounded portions of a stride. Avoid shifting the
    // actor for tiny floating-point errors around a planted foot.
    if(Math.max(...offsets.map(Math.abs))<(max[1]-min[1])*.001)return null;
    return t=>{
      const k=Math.min(n-1,Math.floor(t*n)),f=t*n-k;
      return [0,(1-f)*offsets[k]+f*offsets[k+1],0]
    }
  }
}
