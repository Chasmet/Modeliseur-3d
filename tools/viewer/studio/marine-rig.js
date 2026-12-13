// Canonical stance: head +Z, back +Y, flippers extended. An octopus
// faces +Z, with the web under the mantle and eight arms spread radially.
// Fit in dimensionless horizontal and vertical coordinates so that scales
// and off-origin imports use the same bend and blend distances.
const {abs,min,max,sin,cos,PI}=Math;
const clamp=(t,a=0,b=1)=>max(a,min(b,t));
const mix=(a,b,t)=>a+(b-a)*t;
const smooth=(a,b,t)=>{const u=clamp((t-a)/(b-a));return u*u*(3-2*u)};
const side=s=>s>0?'_L':'_R';
const mammal=p=>p==='dolphin'||p==='whale';
const pool=['fish','shark','whale','dolphin','leviath','turtle','octopus'];
const poseError=s=>Object.assign(new Error(s),{name:'RigPoseError',assisted:false});

function analyse(pos,index,profile){
  if(!(pos instanceof Float32Array)||pos.length%3||pos.length<12||!index||index.length<3||index.length%3)
    throw new Error('Maillage triangulé incomplet.');
  const n=pos.length/3,lo=[Infinity,Infinity,Infinity],hi=[-Infinity,-Infinity,-Infinity];
  if(n>600000||index.length>3300000)throw new Error('Modèle marin trop dense.');
  const parts=new Int32Array(n).fill(-1),mass=new Float32Array(n);
  function root(i){
    while(parts[i]>=0){
      if(parts[parts[i]]>=0)parts[i]=parts[parts[i]];
      i=parts[i]
    }
    return i
  }
  function join(a,b){
    a=root(a);b=root(b);if(a===b)return;
    if(parts[a]>parts[b]){const k=a;a=b;b=k}
    parts[a]+=parts[b];parts[b]=a
  }
  for(const i of index){
    if(!Number.isInteger(i)||i<0||i>=n)throw new Error('Triangle invalide.');
    if(mass[i])continue;
    mass[i]=1;
    for(let k=0;k<3;k++){
      const v=pos[3*i+k];if(!Number.isFinite(v))throw new Error('Sommet illisible.');
      lo[k]=min(lo[k],v);hi[k]=max(hi[k],v)
    }
  }
  const span=hi.map((v,k)=>v-lo[k]);
  if(min(...span)<max(...span)*.003||min(...span)<1e-8)throw poseError('Vérifie le volume du modèle marin.');
  if(!['octopus','turtle'].includes(profile)&&span[2]<max(span[0],span[1])*.77)
    throw poseError('Tourne l’animal pour placer la tête vers toi et la queue vers le fond.');
  const x=new Float32Array(n),y=new Float32Array(n),z=new Float32Array(n);
  for(let i=0;i<n;i++)if(mass[i]){
    x[i]=2*(pos[3*i]-lo[0])/span[0]-1;
    y[i]=(pos[3*i+1]-lo[1])/span[1];
    z[i]=(pos[3*i+2]-lo[2])/span[2]
  }
  mass.fill(0);
  for(let k=0;k<index.length;k+=3){
    const i=index[k],j=index[k+1],l=index[k+2];
    join(i,j);join(i,l);
    const a=x[j]-x[i],b=y[j]-y[i],c=z[j]-z[i],u=x[l]-x[i],v=y[l]-y[i],w=z[l]-z[i];
    const m=Math.sqrt((b*w-c*v)**2+(c*u-a*w)**2+(a*v-b*u)**2);
    mass[i]+=m;mass[j]+=m;mass[l]+=m
  }
  let count=0,total=0;
  for(let i=0;i<n;i++)if(parts[i]<0)parts[i]=-(++count);
  // Disconnected fins and shell plates are common in GLBs exported by
  // modelling tools. Use the connected piece's bounds as extra evidence.
  const part=new Int32Array(n),bounds=new Float32Array(count*6);
  for(let k=0;k<bounds.length;k+=6){
    bounds[k]=bounds[k+2]=bounds[k+4]=Infinity;
    bounds[k+1]=bounds[k+3]=bounds[k+5]=-Infinity
  }
  for(let i=0;i<n;i++){
    const k=part[i]=6*(-parts[root(i)]-1);
    bounds[k]=min(bounds[k],x[i]);bounds[k+1]=max(bounds[k+1],x[i]);
    bounds[k+2]=min(bounds[k+2],y[i]);bounds[k+3]=max(bounds[k+3],y[i]);
    bounds[k+4]=min(bounds[k+4],z[i]);bounds[k+5]=max(bounds[k+5],z[i]);total+=mass[i]
  }
  if(!(total>0))throw new Error('Le maillage ne contient aucune surface.');
  return {x,y,z,mass,n,part,bounds,span,lo}
}

// A chain follows the centroids of the surface at successive cross
// sections. Linear B-spline weights share the bend between neighbours.
// Fall back to the anatomical landmark when a section is occluded.
function follow(mesh,select,axis,start,end,k,fallback,trust=.82){
  const {n,x,y,z,mass}=mesh,acc=new Float64Array(4*k);
  for(let i=0;i<n;i++){
    if(!mass[i]||!select(i))continue;
    const t=(axis(i)-start)/(end-start)*(k-1);
    if(t<-.98||t>k-.02)continue;
    for(let j=Math.floor(t);j<=t+1;j++){
      if(j<0||j>=k)continue;
      const weight=(1-abs(t-j))*mass[i];if(weight<=0)continue;
      acc[j*4]+=weight*x[i];acc[j*4+1]+=weight*y[i];acc[j*4+2]+=weight*z[i];acc[j*4+3]+=weight
    }
  }
  return Array.from({length:k},(_,j)=>{
    const p=fallback(mix(start,end,j/(k-1))),w=acc[j*4+3];
    return p.map((a,b)=>w?mix(a,acc[j*4+b]/w,trust):a)
  })
}

function chassis(m){
  const {span,lo,n}=m,bones=[],world=[];
  const joints=new Uint16Array(n*4),weights=new Float32Array(n*4);
  function add(name,parent,[x,y,z]){
    const p=[lo[0]+(x+1)*span[0]*.5,lo[1]+y*span[1],lo[2]+z*span[2]];
    const translation=parent===-1?p:p.map((v,k)=>v-world[parent][k]);
    world.push(p);bones.push({name,parent,translation});
    return bones.length-1
  }
  function chain(label,parent,points,suffix=''){
    const ids=[];
    for(const [j,point] of points.entries()){
      parent=add(typeof label==='function'?label(j):label+(j+1)+suffix,parent,point);
      ids.push(parent)
    }
    return ids
  }
  function weight(i,a,t,v=1,slot=0){
    if(v<=0)return;
    const u=clamp(t)*(a.length-1),k=Math.floor(u),r=u-k,o=4*i+slot;
    joints[o]=a[k];weights[o]=(1-r)*v;
    if(r>0){joints[o+1]=a[k+1];weights[o+1]=r*v}
  }
  function finish(){
    const mass=new Float64Array(bones.length);
    for(let k=0;k<weights.length;k++)mass[joints[k]]+=weights[k];
    const supported=mass.filter(w=>w>.01).length;
    const warning=supported<50?'Le maillage ne distingue que '+supported+' articulations pondérées. Vérifie la pose, les nageoires ou les bras écartés.':'';
    return {bones,joints,weights,warning}
  }
  return {add,chain,weight,finish}
}

function swimmer(m,a,profile,adj){
  const {x,y,z,n,part,bounds:b}=m,{add,chain,weight}=a;
  const flat=mammal(profile);
  const piece=new Uint8Array(b.length/6);
  for(let j=0;j<b.length;j+=6){
    const left=b[j],right=b[j+1],base=b[j+2],back=b[j+4],front=b[j+5];
    if(front<.263&&back<.115)piece[j/6]=1;
    else if(left*right>0&&max(abs(left),abs(right))>.64&&front<.84&&back>.22)piece[j/6]=2;
    else if(base>.48&&back>.22&&front<.85&&left<.07&&right>-.07)piece[j/6]=3;
    else if(front-back>.53)piece[j/6]=4;
    else if(back>.714&&left*right>0)piece[j/6]=5
  }
  const fusedFin=!piece.includes(2),fusedCrest=!piece.includes(3);
  const keel=follow(m,i=>piece[part[i]/6]===4||!piece[part[i]/6]&&abs(x[i])<.46,i=>z[i],.14,.86,31,t=>[0,.45,t],.88);
  for(let k=0;k<keel.length;k++){
    const p=keel[k];
    p[0]=clamp(p[0],-.12,.12);
    p[1]+=adj.hip+adj.knee*max(0,1-k/17);
    p[2]=mix(.14,.86,k/30)
  }
  const hips=add('Hips',-1,keel[20]);
  // The travelling wave needs many vertebrae behind the stiff gill cage.
  const tail=[hips,...chain('Vertebra',hips,keel.slice(0,20).reverse())];
  const front=[hips,...chain(j=>j===2?'Chest':j===9?'Head':'Thoracic'+(j+1),hips,keel.slice(21))];
  const cy=keel[0][1],cx=keel[0][0],sy=keel[20][1],hy=keel[30][1];
  let chin=null;
  for(let j=0;j<b.length;j+=6){
    if(b[j]<0&&b[j+1]>0&&b[j+4]>.722&&b[j+5]>.922&&b[j+2]<hy-.034&&b[j+3]<hy+.09&&(b[j+2]+b[j+3])*.5<hy){
      piece[j/6]=6;chin=[keel[30][0],b[j+3],b[j+4]+.026]
    }
  }
  const jaw=[front[10],add('Jaw',front[10],chin??[keel[30][0],hy-.035,.84])];
  // Estimate the width of the body itself without including extended fins.
  let trunk=0;
  for(let i=0;i<n;i++)if(z[i]>.48&&z[i]<.8&&piece[part[i]/6]===4)trunk=max(trunk,abs(x[i]));
  if(fusedFin&&trunk>.67){
    // For a continuous surface use the front of the ribs as a girth
    // sample, before the pectoral fins flare out from the body.
    let girth=.23;
    for(let i=0;i<n;i++)if(z[i]>.73&&z[i]<.84&&abs(y[i]-sy)<.14)
      girth=max(girth,abs(x[i]));
    trunk=min(girth,.64)
  }
  trunk=clamp((trunk||.32)*adj.width,.13,.69);
  const start=trunk*.83;
  const flippers=[],caudal=[],lobeSpan=[];
  for(const s of [-1,1]){
    const sideFin=i=>x[i]*s>start&&z[i]>.23&&z[i]<.79&&(fusedFin||piece[part[i]/6]!==4)&&
      (piece[part[i]/6]===2||abs(x[i])>trunk*1.03);
    const points=follow(m,sideFin,i=>x[i]*s,start,.955,8,r=>[s*r,sy-.04-.14*r,.697-.168*r]);
    for(const p of points)p[1]+=adj.shoulder;
    flippers.push(chain('Pectoral',front[2],points,side(s)));
    let half=.07;
    for(let i=0;i<n;i++)if(z[i]<.178)half=max(half,s*(flat?x[i]-cx:y[i]-cy));
    lobeSpan.push(half);
    const axis=i=>s*(flat?x[i]-cx:y[i]-cy)/half;
    const flukes=follow(m,i=>z[i]<.21&&axis(i)>.025,i=>axis(i),.06,.92,6,r=>
      [cx+(flat?s*r*half:0),cy+(flat?0:s*r*half),.133-.118*r],.84);
    caudal.push(chain(flat?'Fluke':'Caudal',tail[20],flukes,flat?side(s):s>0?'_Top':'_Bottom'))
  }
  const crest=follow(m,i=>z[i]>.34&&z[i]<.73&&abs(x[i])<.19&&(fusedCrest||piece[part[i]/6]!==4),i=>y[i],
    sy+.17,.96,4,h=>[0,h,.563-.117*(h-sy)]);
  const dorsal=chain('Dorsal',tail[3],crest);
  for(let i=0;i<n;i++){
    const k=piece[part[i]/6],u=z[i],d=abs(x[i]),s=x[i]>0?1:0;
    const v=flat?x[i]-cx:y[i]-cy,reach=abs(v)/lobeSpan[v>0?1:0];
    let used=0;
    if(u<.23){
      used=(k===1?1:1-smooth(.132,.215,u))*smooth(.082,.274,reach);
      weight(i,caudal[v>0?1:0],(reach-.06)/.86,used)
    }else if(k===2||u<.812&&d>start&&(!k||k===4&&fusedFin)){
      used=k===2?smooth(start*.86,trunk*1.16,d):smooth(trunk*.99,trunk*1.36,d)*smooth(.23,.36,u)*(1-smooth(.72,.812,u));
      weight(i,flippers[s],(d-start)/(.955-start),used);
    }else if(k===3||(!k||k===4&&fusedCrest)&&u>.328&&u<.728&&d<.16){
      used=smooth(sy+.167,sy+(k===3?.27:.419),y[i]);
      weight(i,dorsal,(y[i]-sy-.17)/max(.09,.79-sy),used)
    }else if(k===6||!chin&&u>.812&&k!==5){
      used=k===6?1:smooth(.817,.933,u)*(1-smooth(hy-.092,hy-.008,y[i]));
      weight(i,jaw,1,used)
    }
    if(k===5)weight(i,front,1,1-used,2);
    else if(u<.62)weight(i,tail,(.62-u)/.48,1-used,2);
    else weight(i,front,(u-.62)/.24,1-used,2)
  }
}

function chelonian(m,a,adj){
  const {x,y,z,n,part,bounds:b}=m,{add,chain,weight}=a;
  const base=.422+adj.hip;
  const hips=add('Hips',-1,[0,base,.324]),chest=add('Chest',hips,[0,base,.608]);
  const shell=[hips,chest];
  const neck=[chest,...chain(j=>j===5?'Head':'Cervical'+(j+1),chest,
    follow(m,i=>abs(x[i])<.18,i=>z[i],.726,.884,6,t=>[0,base+.076,t],.65))];
  const jaw=[neck[6],add('Jaw',neck[6],[0,base+.045,.895])];
  const tail=[hips,...chain('Tail',hips,follow(m,i=>abs(x[i])<.116,i=>z[i],.133,.018,4,t=>[0,base+adj.knee,t]))];
  const limbs=[];
  for(const front of [false,true])for(const s of [-1,1]){
    const start=(front?.328:.206)*adj.width;
    const select=i=>x[i]*s>start&&(front?z[i]>.39:z[i]<.404)&&y[i]<base+.14&&b[part[i]]*b[part[i]+1]>0;
    let end=start;
    for(let i=0;i<n;i++)if(select(i))end=max(end,abs(x[i]));
    end=max(end,front?.81:.52);
    const pts=follow(m,select,i=>x[i]*s,start,end*.96,12,t=>
      [s*t,base-(front?.312*t:.091),front?.744-.217*t:.265-.282*t]);
    pts.forEach((v,j)=>v[1]+=mix(adj.shoulder,adj.knee,j/11));
    const ids=chain(front?'ForePaddle':'RearPaddle',front?chest:hips,pts,side(s));
    limbs.push({start,end,ids})
  }
  for(let i=0;i<n;i++){
    const u=z[i],d=abs(x[i]),j=part[i],detached=b[j]*b[j+1]>0&&b[j+3]<base+.2;
    const fore=detached?b[j+4]+b[j+5]>.81:u>.425;
    const {start,end,ids}=limbs[(fore?2:0)+(x[i]>0?1:0)];
    let used=0;
    if(u>.676&&d<.234){
      used=smooth(.89,.97,u)*(1-smooth(base+.01,base+.075,y[i]));
      weight(i,jaw,1,used);weight(i,neck,(u-.689)/.195,1-used,2)
    }else if(u<.16&&d<.143)weight(i,tail,(.146-u)/.13);
    else{
      const threshold=fore?.46:.358;
      used=detached?smooth(start*.85,start*1.19,d):smooth(threshold*.76,threshold*1.27,d)*(1-smooth(base-.01,base+.16,y[i]));
      weight(i,ids,(d-start)/(end*.96-start),used);
      weight(i,shell,(u-.324)/.284,1-used,2)
    }
  }
}

function cephalopod(m,a,adj){
  const {x,y,z,n}=m,{add,chain,weight}=a;
  const web=.279+adj.hip;
  const hips=add('Hips',-1,[0,web,.51]);
  const head=add('Head',hips,[0,.397+adj.hip,.543]);
  const mantle=[hips,head,...chain(j=>j===0?'Chest':'Mantle'+j,head,
    follow(m,()=>true,i=>y[i],.49,.926,5,h=>[0,h,.478]))];
  // Eightfold circular mean estimates the angular offset without assuming
  // an arm points directly forward. Resolve curved arms by tracing radial
  // sections, later assigning weights relative to each local tangent.
  let c=0,s=0;
  const rr=new Float32Array(n),az=new Float32Array(n);
  for(let i=0;i<n;i++){
    const depth=2*z[i]-1,r=rr[i]=Math.hypot(x[i],depth),phi=az[i]=Math.atan2(x[i],depth);
    if(r>.43&&y[i]<web+.1){c+=m.mass[i]*cos(8*phi);s+=m.mass[i]*sin(8*phi)}
  }
  const offset=Math.atan2(s,c)/8;
  const arm=new Uint8Array(n),span=new Float32Array(8);
  for(let i=0;i<n;i++){
    const j=arm[i]=(Math.round((az[i]-offset)*4/PI)+8)%8;
    if(y[i]<web+.15)span[j]=max(span[j],rr[i])
  }
  const arms=[],start=.143*adj.width;
  for(let j=0;j<8;j++){
    const theta=j*PI/4+offset;
    span[j]=max(.57,span[j]*.943);
    const path=follow(m,i=>arm[i]===j&&y[i]<web+.102,i=>rr[i],start,span[j],8,r=>
      [sin(theta)*r,.078+.174*(1-r)**2,.5+.5*cos(theta)*r],.89);
    path.forEach((v,k)=>v[1]+=mix(adj.shoulder,adj.knee,k/7));
    arms.push(chain('Arm'+(j+1)+'Link',hips,path))
  }
  for(let i=0;i<n;i++){
    const r=rr[i],j=arm[i];
    const w=smooth(start*.62,.308,r)*(1-smooth(web-.1+.222*r,web+.021+.22*r,y[i]));
    weight(i,arms[j],(r-start)/(span[j]-start),w);
    weight(i,mantle,(y[i]-web)/(.926-web),1-w,2)
  }
}

export function marineRig(pos,index,profile,opts={}){
  if(!pool.includes(profile))throw new Error('Morphologie marine inconnue.');
  const mesh=analyse(pos,index,profile),frame=chassis(mesh);
  const adjust=(k,d=0,r=.07)=>Number.isFinite(opts[k])?clamp(opts[k],d-r,d+r):d;
  const adj={hip:adjust('hip'),shoulder:adjust('shoulder'),knee:adjust('knee'),width:adjust('width',1,.2)};
  if(profile==='octopus')cephalopod(mesh,frame,adj);
  else if(profile==='turtle')chelonian(mesh,frame,adj);
  else swimmer(mesh,frame,profile,adj);
  return frame.finish()
}
export function marineFits(bones,profile){
  if(!Array.isArray(bones)||!pool.includes(profile))return false;
  const names=new Set(bones.map(b=>b.name));
  if(!['Hips','Head','Chest'].every(n=>names.has(n)))return false;
  if(profile==='octopus')return names.has('Arm1Link1')&&names.has('Arm8Link8');
  if(profile==='turtle')return names.has('ForePaddle1_L')&&names.has('RearPaddle1_R');
  return names.has('Pectoral1_L')&&names.has('Vertebra1')&&names.has(mammal(profile)?'Fluke1_L':'Caudal1_Top')
}
