// Axis-based bindings for two body plans with no mammalian leg chain.
// The snake is straight in the rest pose, head +Z. Crab pincers face +Z.
const {min,max,abs,round}=Math;
const clamp=t=>max(0,min(1,t));
export const snakeKeys=['Head','Body_1','Body_2','Body_3','Body_4','Tail'];
export const crabKeys=['Hips',...['_L','_R'].flatMap(s=>['Pincer',...Array.from({length:4},(_,j)=>'Leg'+(j+1))].map(n=>n+s))];

export function crawlRig(m,snake){
  const {pos,box}=m,lo=box.min,span=box.max.map((n,k)=>n-lo[k]);
  if(min(...span)<=max(...span)*.001||snake&&span[2]<span[0]*1.7)
    throw new Error('Oriente le modèle de face, le corps déplié et les appuis vers le bas.');
  const world=[],bones=[],joints=new Uint16Array(pos.length/3*4),weights=new Float32Array(joints.length);
  function add(name,parent,x,y,z){
    const p=[x,y,z].map((n,k)=>lo[k]+n*span[k]);
    const translation=parent===-1?p:p.map((n,k)=>n-world[parent][k]);
    world.push(p);bones.push({name,parent,translation});
    return bones.length-1
  }
  function bind(i,a,b,t){
    const k=4*i;
    weights[k]=1-t;weights[k+1]=t;
    if(t<1)joints[k]=a;
    if(t>0)joints[k+1]=b
  }
  const normalized=(i,k)=>(pos[3*i+k]-lo[k])/span[k];
  if(snake){
    // Share each bend across neighbours; no stretching of the segments.
    const n=51;
    for(let i=0;i<n;i++)add(i%10?'Link_'+i:snakeKeys[i/10],i-1,.5,.34,.91-.91*i/(n-1));
    for(let i=0;i<pos.length/3;i++){
      const u=clamp(1-normalized(i,2)/.91)*(n-1),k=Math.floor(u);
      bind(i,k,min(k+1,n-1),u-k)
    }
  }else{
    const root=add('Hips',-1,.5,.46,.337);
    const limbs=[];
    for(const s of [-1,1]){
      const tag=s===1?'_L':'_R',side=[];
      for(let j=0;j<5;j++){
        const key=j===4?'Pincer':'Leg'+(j+1),z=j===4?.76:.127+.176*j;
        const upper=add(key+tag,root,.5+.19*s,.46,z);
        const lower=add(key+'End'+tag,upper,.5+.37*s,j===4?.62:.427,z);
        side.push([upper,lower])
      }
      limbs.push(side)
    }
    for(let i=0;i<pos.length/3;i++){
      const x=normalized(i,0)-.5,w=abs(x),z=normalized(i,2);
      const n=z>.69?4:max(0,min(3,round((z-.127)/.176)));
      const [a,b]=limbs[x>0?1:0][n];
      const blend=clamp((w-.18)/.095);
      if(blend<1)bind(i,root,a,blend);
      else bind(i,a,b,clamp((w-.334)/.064))
    }
  }
  return {bones,joints,weights}
}
