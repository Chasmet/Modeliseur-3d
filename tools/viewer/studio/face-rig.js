// Portraits, bustes et personnages debout. Axes du studio : +Y vers le haut,
// +Z vers le spectateur. Les distances anatomiques sont en écarts pupillaires.
const {abs,min,max}=Math;
const clamp=(v,a,b)=>max(a,min(v,b));
function smooth(a,b,v){
  const u=clamp((v-a)/(b-a),0,1);
  return u*u*(3-2*u)
}
function bounds(pos){
  if(!(pos instanceof Float32Array)||pos.length%3||pos.length<12)
    throw new Error('Maillage du visage incomplet.');
  if(pos.length>2400000)throw new Error('Réduis le modèle à 800 000 sommets maximum.');
  let x=Infinity,y=Infinity,z=Infinity,x1=-Infinity,y1=-Infinity,z1=-Infinity;
  for(let i=0;i<pos.length;i+=3){
    x=min(x,pos[i]);y=min(y,pos[i+1]);z=min(z,pos[i+2]);
    x1=max(x1,pos[i]);y1=max(y1,pos[i+1]);z1=max(z1,pos[i+2])
  }
  const w=x1-x,h=y1-y,d=z1-z;
  if(!Number.isFinite(w+h+d)||h<=1e-10||min(w,d)<.008*h||max(w,d)>10*h){
    const err=new Error('Présente le visage de face, le sommet du crâne en haut. Il faut un volume en 3D.');
    err.name='RigPoseError';err.reason='axes';err.assisted=false;
    throw err
  }
  return {x,y,z,w,h,d}
}

// Carte de profondeur bornée : le coût de la recherche ne dépend pas du nombre
// de triangles. La médiane locale protège les yeux des cils et mèches isolés.
function surface(pos,{x,y,z,w,h}){
  const W=224,H=320,map=new Float32Array(W*H).fill(-1);
  const rows=96,lo=new Float64Array(rows).fill(Infinity),hi=new Float64Array(rows).fill(-Infinity);
  const near=hi.slice(),far=lo.slice();
  for(let i=0;i<pos.length;i+=3){
    const u=(pos[i]-x)/w,v=(pos[i+1]-y)/h,q=(pos[i+2]-z)/h;
    const k=Math.round(u*(W-1))+Math.round(v*(H-1))*W,j=Math.round(v*(rows-1));
    map[k]=max(map[k],q);
    lo[j]=min(lo[j],u);hi[j]=max(hi[j],u);near[j]=max(near[j],q);far[j]=min(far[j],q)
  }
  // Lisser la surface entre deux sommets proches sans remplir les grands vides.
  const data=new Float32Array(W*H).fill(NaN);
  for(let j=1;j<H-1;j++)for(let i=1;i<W-1;i++){
    const k=i+j*W;
    let sum=0,count=0;
    for(let b=k-W;b<=k+W;b+=W)for(let a=b-1;a<=b+1;a++){
      if(map[a]>=0){sum+=map[a];count++}
    }
    if(count)data[k]=sum/count
  }
  function depth(u,v){
    if(!(u>0&&u<1&&v>0&&v<1))return NaN;
    return data[Math.round(u*(W-1))+Math.round(v*(H-1))*W]
  }
  function patch(u,v,s,fallback){
    const a=clamp(Math.round((u-.14*s*h/w)*(W-1)),0,W-1),b=clamp(Math.round((u+.14*s*h/w)*(W-1)),0,W-1);
    const c=clamp(Math.round((v-.09*s)*(H-1)),0,H-1),e=clamp(Math.round((v+.09*s)*(H-1)),0,H-1);
    const samples=[];
    for(let j=c;j<=e;j++)for(let i=a;i<=b;i++){
      const n=map[i+j*W];if(n>=0)samples.push(n)
    }
    return samples.length?samples.sort((a,b)=>a-b)[samples.length>>1]:fallback
  }
  function band(eye,s){
    let l=Infinity,r=-Infinity,f=-Infinity,b=Infinity;
    for(let i=max(0,Math.round((eye-.13*s)*(rows-1)));i<=min(rows-1,Math.round((eye+.13*s)*(rows-1)));i++){
      l=min(l,lo[i]);r=max(r,hi[i]);f=max(f,near[i]);b=min(b,far[i])
    }
    return {center:(l+r)*.5,width:(r-l)*w/h,depth:f-b,front:f}
  }
  return {band,depth,patch}
}

// Essayer plusieurs tailles de tête, indépendamment du cadrage du modèle.
// Les orbites sont en retrait sous les sourcils. La pointe du nez forme un
// relief entre les deux pommettes, au-dessus du creux du philtrum.
function locate({w,h,d},{band,depth}){
  const ratio=h/w;
  let best=Infinity,match;
  for(let s=.021;s<=min(.39,.7*w/h,.85*d/h);s*=1.04){
    const span=s*ratio;
    for(let top=1.04;top<2.45;top+=.04){
      const eye=1-top*s;
      if(eye<max(.32,1.14*s))continue;
      const row=band(eye,s),rw=row.width/s,rd=row.depth/s;
      if(!(rw>1.48&&rw<5&&rd>1.05&&rd<5.5))continue;
      const shape=1.1*abs(rw-2.63)+.65*abs(rd-2.82)+.52*abs(top-1.6);
      if(shape>=best)continue;
      for(let j=-5;j<=5;j++){
        const cx=row.center+j*.05*span;
        if(cx<span*.64||cx>1-span*.64)continue;
        const prior=shape+abs(j)*.065;
        // Le relief peut manquer sur une surface peu dense. Conserver
        // alors l'estimation des proportions issue de la silhouette.
        if(prior+3.1<best){best=prior+3.1;match={cx,eye,span}}
        const l=cx-.5*span,r=cx+.5*span;
        const tip=depth(cx,eye-.53*s),base=depth(cx,eye-.745*s);
        const bridge=depth(cx,eye-.1*s),lip=depth(cx,eye-.94*s);
        const a=depth(l,eye),b=depth(r,eye);
        const arches=.5*(depth(l,eye+.2*s)+depth(r,eye+.2*s));
        const cheeks=.5*(depth(l,eye-.36*s)+depth(r,eye-.36*s));
        const wings=.5*(depth(cx-.24*span,eye-.53*s)+depth(cx+.24*span,eye-.53*s));
        const eyes=(a+b)*.5;
        const error=prior+3*abs((tip-eyes)/s-.305)+3*abs((tip-wings)/s-.21)
          +3*abs((tip-base)/s-.16)+2*abs((tip-bridge)/s-.17)
          +2*abs((tip-lip)/s-.135)+2*abs((cheeks-eyes)/s-.05)
          +3*abs((arches-eyes)/s-.095)+abs(a-b)/s;
        if(error<best){best=error;match={cx,eye,span}}
      }
    }
  }
  if(match)return match;
  const s=clamp(min(d/2.9,w/2.7)/h,.023,.32);
  return {cx:.5,eye:1-1.60*s,span:min(.6,s*ratio)}
}

function anchors(pos,adjust){
  const box=bounds(pos),{w,h,d}=box,grid=surface(pos,box),{cx,eye,span}=locate(box,grid);
  const pick=(k,base,a,b)=>clamp(Number.isFinite(adjust[k])?adjust[k]:base,a,b);
  const eyeSpan=pick('eyeSpan',span,.015,min(.75,.56*h/w));
  const centerX=pick('centerX',cx,max(.05,eyeSpan*.5),min(.95,1-eyeSpan*.5));
  const s=eyeSpan*w/h,eyeY=pick('eyeY',eye,max(.1,.425*s+.02),.99);
  const mouthY=pick('mouthY',eyeY-.94*s,max(.02,eyeY-1.76*s),eyeY-.425*s);
  const hairline=pick('hairline',eyeY+.79*s,eyeY+.005,1);
  const plane=grid.band(eyeY,s).front;
  const eyeZ=sign=>grid.patch(centerX+sign*.5*eyeSpan,eyeY,s,Number.isFinite(plane)?plane-.18*s:d*.8/h);
  const zL=eyeZ(1),zR=eyeZ(-1),avg=(zL+zR)*.5;
  const eyeDepth=pick('eyeDepth',avg*h/d,.05,1);
  const mouth=grid.patch(centerX,mouthY,s,avg+.125*s);
  const offset=clamp((zL-zR)*.5/s,-.15,.15);
  return {box,offset,mouthZ:clamp((mouth-avg)/s,-.2,.36),marks:{centerX,eyeY,eyeSpan,mouthY,hairline,eyeDepth}}
}

// Le panneau d'ajustement et l'export emploient le même repère. X, Y, Z
// mesurés depuis le minimum de la boîte du modèle, Y de bas en haut.
export function faceLandmarks(pos,adjust={}){
  return anchors(pos,adjust).marks
}

function skeleton(info){
  const {box,marks,offset,mouthZ}=info;
  const u=box.w*marks.eyeSpan,x=box.x+marks.centerX*box.w,y=box.y+marks.eyeY*box.h,z=box.z+marks.eyeDepth*box.d;
  const gap=(marks.eyeY-marks.mouthY)*box.h/u,base=-marks.eyeY*box.h/u,line=(marks.hairline-marks.eyeY)*box.h/u;
  const joints=[],bones=[];
  const place=(name,parent,dx,dy,dz)=>{
    const point=[dx,max(base,dy),dz];joints.push(point);
    const translation=parent===-1?[x,box.y,z+dz*u]:point.map((v,k)=>(v-joints[parent][k])*u);
    return bones.push({name,parent,translation})-1
  };
  const root=place('Root',-1,0,base,-.9);
  const chest=place('Chest',root,0,-gap-2.10,-.9);
  const neck=place('Neck',chest,0,-gap-.85,-.83);
  const head=place('Head',neck,0,-gap-.1,-.82);
  const jaw=place('Jaw',head,0,-gap*.59,mouthZ-.87);
  const top=place('LipTop',head,0,-gap+.055,mouthZ);
  const bottom=place('LipBottom',jaw,0,-gap-.055,mouthZ);
  const back=place('HairBack',head,0,.65,-1.7);
  const sides=[-1,1].map(sign=>{
    const add=(name,dx,dy,dz,parent=head)=>place(name+(sign>0?'_L':'_R'),parent,dx*sign,dy,dz);
    const fringe=add('HairSide',1.04,.58,-.52);
    const eyeZ=offset*sign-.186;
    return {
      shoulder:add('Shoulder',1.08,-gap-1.42,-.9,chest),
      eye:add('Eye',.5,0,eyeZ),
      upper:add('LidTop',.5,0,eyeZ),
      lower:add('LidBottom',.5,0,eyeZ),
      brow:add('Brow',.5,.248,eyeZ+.22),
      corner:add('LipCorner',.305,-gap,mouthZ),
      nose:add('Nose',.14,-gap*.6,mouthZ+.04),
      front:add('HairFront',.38,min(1.37,line+.49),-.21),
      fringe,tip:add('HairTip',1.15,-.53,-.57,fringe)
    }
  });
  return {bones,x,y,z,u,base,line,gap,root,chest,neck,head,jaw,top,bottom,back,sides}
}

// Quatre articulations maximum en glTF. Une interface de texture peut
// dédoubler un sommet, donc les poids ne dépendent que de sa position.
function assign(values,weights,joints,k){
  let sum=0;
  for(let i=0;i<values.length;i++){
    const v=values[i];
    if(v<=1e-7||v<=weights[k+3])continue;
    sum+=v-weights[k+3];
    let j=k+3;
    while(j>k&&v>weights[j-1]){
      weights[j]=weights[j-1];joints[j]=joints[j-1];j--
    }
    weights[j]=v;joints[j]=i
  }
  for(let j=k;j<k+4;j++)weights[j]=min(1,weights[j]/sum)
}
// Lissage des limites des zones, y compris derrière le menton.
function field(x,y,rx,ry){
  return 1-smooth(.015,1,(x/rx)**2+(y/ry)**2)
}
export function faceRig(pos,index,adjust={}){
  if(!pos||!index||index.length<3||index.length%3||index.length>3300000)throw new Error('Maillage triangulé incomplet.');
  for(let k=0;k<index.length;k++){
    const i=index[k];
    if(!Number.isInteger(i)||i<0||i>=pos.length/3)throw new Error('Triangle hors du maillage.')
  }
  const info=anchors(pos,adjust),frame=skeleton(info);
  const {bones,u,gap,line,root,chest,neck,head,jaw,top,bottom,back,sides}=frame;
  const hair=Number.isFinite(adjust.faceHair)?clamp(adjust.faceHair,0,1):1;
  const n=pos.length/3,values=new Float64Array(bones.length);
  const joints=new Uint16Array(n*4),weights=new Float32Array(n*4);
  for(let k=0;k<n;k++){
    const x=(pos[3*k]-frame.x)/u,y=(pos[3*k+1]-frame.y)/u,z=(pos[3*k+2]-frame.z)/u;
    const a=abs(x),b=sides[x>=0?1:0],dx=a-.5,lip=y+gap;
    // Le bassin, les jambes et les extrémités d'un corps entier restent au repos.
    const rib=smooth(-3.7,-1.46,lip)*(1-smooth(2.15,3.8,a));
    if(rib<.00001){weights[k*4]=1;continue}
    const skull=smooth(-.79,-.245,lip+.14*clamp(z,-1,0))*(1-smooth(1.5,2.4,a));
    const collar=smooth(-1.47,-.65,lip)*(1-smooth(.52,1.20,a));
    const arm=.86*smooth(.42,1.54,a)*(1-smooth(-1.31,-.14,lip));
    const face=smooth(-.49,-.13,z);
    values.fill(0);
    // Mèches périphériques seulement. Aucun entraînement de l'orbite,
    // de la joue ou des épaules quand une coiffure est absente.
    const hairBase=hair*smooth(-1.08,-.28,lip)*(1-smooth(1.66,2.08,a));
    const tips=.53*hairBase*smooth(.86,1.37,a)*(1-smooth(.22,.96,y));
    const ends=1-smooth(-1,.03,y);
    values[b.tip]=tips*ends;
    values[b.fringe]=tips*(1-ends);
    values[back]=.32*hairBase*(1-smooth(-1.93,-1.30,z))*(1-smooth(.05,1,y));
    values[b.front]=.35*hairBase*face*smooth(.015,.39,a)*field(a-.42,y-line,.82,.59)*smooth(.39,.79,y);
    const scalp=values[back]+values[b.front]+tips;
    const torso=(1-scalp)*(1-skull);
    values[root]=torso*(1-rib);
    values[chest]=torso*rib*(1-collar)*(1-arm);
    values[b.shoulder]=torso*rib*(1-collar)*arm;
    values[neck]=torso*rib*collar;
    let rest=skull*(1-scalp);
    if(face>0&&rest>0&&a<1.01&&y<.68){
      // Les paupières se rabattent sur le centre. La pupille garde sa
      // propre rotation même quand les yeux sont peints sur le maillage.
      const orbit=field(dx,y,.335,.245)*smooth(-.28,-.075,z-(x>=0?1:-1)*info.offset);
      const lid=orbit*smooth(0,y>=0?.132:.102,abs(y));
      const iris=(orbit-lid)*.67*field(dx,y,.263,.165);
      const brow=.89*field(dx,y-.262,.397,.183)*face;
      values[b.eye]=rest*iris;
      values[y>=0?b.upper:b.lower]=rest*lid;
      values[b.brow]=rest*(1-iris-lid)*brow;
      rest*=(1-iris-lid)*(1-brow);
      const wing=.93*field(a-.142,(y+.6*gap)/gap,.213,.235)*smooth(-.2,.04,z)*smooth(.004,.095,a);
      values[b.nose]=rest*wing;rest*=1-wing;
      // Le pivot de mâchoire recule derrière la bouche. Les commissures
      // ont leur propre mouvement ; la lèvre du bas suit aussi la mâchoire.
      const oral=face*smooth(info.mouthZ-.29,info.mouthZ-.07,z);
      const corner=.86*oral*field(a-.304,lip,.229,.217);
      values[b.corner]=rest*corner;rest*=1-corner;
      const low=1-smooth(-.096,.062,lip);
      const vermilion=.87*oral*field(a,lip,.362,.165);
      values[top]=rest*vermilion*(1-low);values[bottom]=rest*vermilion*low;
      rest*=1-vermilion;
      const chin=face*low*(1-smooth(.35,.91,a))*(1-smooth(.37,.69,-lip));
      values[jaw]=rest*chin;rest*=1-chin
    }
    values[head]=rest;
    assign(values,weights,joints,k*4)
  }
  return {bones,joints,weights,warning:'Repères estimés. Vérifie les yeux et la bouche. Les mèches et paupières dépendent du relief du modèle.'}
}
