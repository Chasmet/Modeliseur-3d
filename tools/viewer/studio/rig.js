// Upright, +Y up, +Z forward. All analysis uses fractions of the character's
// height. Only the bind pose is converted back to the original mesh units.
const clamp=(v,l,h)=>Math.max(l,Math.min(h,v));
function smooth(a,b,t){
  const u=clamp((t-a)/(b-a),0,1);
  return u*u*(3-2*u);
}
// Only uncertain, upright humanoids offer the explicit assisted retry.
// Orientation, corrupt data and unsupported objects have separate diagnoses.
function poseError(reason,message,assisted=false){
  const e=new Error(message);
  e.name='RigPoseError';e.reason=reason;e.assisted=assisted;
  return e;
}
const incompatible=()=>poseError('shape',"Silhouette incompatible. Choisis un bipède debout, de face. Les objets et véhicules ne peuvent pas recevoir ce squelette.");
function bounds(){
  return {n:0,x0:Infinity,x1:-Infinity,y0:Infinity,y1:-Infinity,z0:Infinity,z1:-Infinity};
}
function include(b,x,y,z){
  b.n++;
  if(x<b.x0)b.x0=x;if(x>b.x1)b.x1=x;
  if(y<b.y0)b.y0=y;if(y>b.y1)b.y1=y;
  if(z<b.z0)b.z0=z;if(z>b.z1)b.z1=z;
}
const midX=b=>(b.x0+b.x1)*.5;
const midZ=b=>(b.z0+b.z1)*.5;

// Weld identical points across UV charts. An open-addressed table avoids
// keeping one string key and one array per vertex on the phone.
function surface(pos,index,assisted){
  if(!(pos instanceof Float32Array)||pos.length%3||pos.length<9||
      !index||index.length<3||index.length%3)throw new Error("Maillage triangulé incomplet.");
  const n=pos.length/3, e=index.length;
  if(n>600000||e>3300000)throw new Error("Modèle trop dense. Réduis le nombre de triangles avant de créer le squelette.");
  const box=bounds();
  for(let i=0;i<pos.length;i+=3){
    const x=pos[i],y=pos[i+1],z=pos[i+2];
    if(!Number.isFinite(x+y+z))throw new Error("Sommet illisible.");
    include(box,x,y,z);
  }
  const height=box.y1-box.y0, width=box.x1-box.x0, depth=box.z1-box.z0;
  if(!Number.isFinite(height+width+depth)||height<1e-8||width<1e-8||depth<1e-8)
    throw poseError('shape',"Le maillage doit avoir un volume en trois dimensions.");
  const w=width/height,d=depth/height;
  if(w>1.42||d>1.42||(w>1.18&&d>.94)||(d>1.18&&w>.94))
    throw poseError('axes',"Le modèle semble couché. Redresse-le pour placer sa tête en haut et ses pieds en bas.");
  // A wide, deep object (for example a kart) is not just a fused pair of legs.
  if((w>.91&&d>.91)||Math.min(w,d)<.007)throw incompatible();
  if(w<.09&&d>.18)throw poseError('profile',"Le modèle semble de profil. Tourne-le d’un quart de tour pour présenter le visage de face.");
  if(w<.09)throw incompatible();
  const cap=1<<Math.ceil(Math.log2(2*n)),keys=new Int32Array(cap);
  const id=new Uint32Array(n), first=new Uint32Array(n);
  const bits=new Int32Array(pos.buffer,pos.byteOffset,pos.length);
  const x=new Float32Array(n),y=new Float32Array(n),z=new Float32Array(n);
  let count=0;
  for(let i=0;i<n;++i){
    const a=3*i;
    let h=(Math.imul(pos[a]?bits[a]:0,73856093)^Math.imul(pos[a+1]?bits[a+1]:0,19349663)^Math.imul(pos[a+2]?bits[a+2]:0,83492791))>>>0;
    h=(h^(h>>>16))&(cap-1);
    while(keys[h]){
      const b=first[keys[h]-1]*3;
      if(pos[b]===pos[a]&&pos[b+1]===pos[a+1]&&pos[b+2]===pos[a+2])break;
      h=(h+1)&(cap-1);
    }
    if(!keys[h]){
      x[count]=(pos[a]-midX(box))/height;
      y[count]=(pos[a+1]-box.y0)/height;
      z[count]=(pos[a+2]-midZ(box))/height;
      first[count]=i;keys[h]=++count;
    }
    id[i]=keys[h]-1;
  }
  // Symmetric adjacency, including open and inconsistently wound surfaces.
  const row=new Uint32Array(count+1),edges=new Uint32Array(e*2);
  for(let i=0;i<e;i++){
    const v=index[i];
    if(!Number.isInteger(v)||v<0||v>=n)throw new Error("Triangle hors du maillage.");
    row[id[v]+1]+=2;
  }
  for(let i=1;i<=count;i++)row[i]+=row[i-1];
  const next=row.slice();
  for(let i=0;i<e;i+=3){
    const a=id[index[i]],b=id[index[i+1]],c=id[index[i+2]];
    edges[next[a]++]=b;edges[next[b]++]=a;
    edges[next[b]++]=c;edges[next[c]++]=b;
    edges[next[c]++]=a;edges[next[a]++]=c;
  }
  return {box,height,count,id,first,x,y,z,row,edges,assisted};
}

// A horizontal cut often isolates a hand from a nearby thigh even where
// projected pixels overlap. Search several cut levels for each limb.
function regions(g){
  const {count,x,y,z,row,edges}=g;
  const labels=new Uint32Array(count),queue=new Uint32Array(count);
  function pieces(limit,main,cut=0,center=0){
    labels.fill(0);
    const top=[];
    let label=0;
    for(let i=0;i<count;i++){
      if(labels[i]||y[i]>=limit||(main&&!main[i])||Math.abs(x[i]-center)<cut)continue;
      let end=1;queue[0]=i;labels[i]=++label;
      const b=bounds();
      for(let j=0;j<end;j++){
        const v=queue[j];
        include(b,x[v],y[v],z[v]);
        for(let l=row[v];l<row[v+1];l++){
          const k=edges[l];
          if(!labels[k]&&y[k]<limit&&Math.abs(x[k]-center)>=cut){
            labels[k]=label;queue[end++]=k;
          }
        }
      }
      b.label=label;
      if(top.length<12||b.n>top[top.length-1].n){
        top.push(b);top.sort((a,b)=>b.n-a.n);if(top.length>12)top.pop();
      }
    }
    return top;
  }
  const body=pieces(2)[0];
  const fragmented=body.n<count*.38||body.y1-body.y0<.76;
  // A GLB built from separate boots, clothing and a head can still be a
  // single humanoid. Include all connected parts when no single part spans it.
  const aggregate=fragmented||body.y0>.096||body.y1<.885;
  const main=new Uint8Array(count), head=bounds(),trunk=bounds();
  for(let i=0;i<count;i++)if(aggregate||labels[i]===body.label){
    main[i]=1;
    if(y[i]>.88&&y[i]<.97)include(head,x[i],y[i],z[i]);
    if(y[i]>.65&&y[i]<.82)include(trunk,x[i],y[i],z[i]);
  }
  const low=bounds();
  for(let i=0;i<count;i++)if(main[i]){
    if(y[i]<.24)include(low,x[i],y[i],z[i]);
  }
  // With coarse triangulations, seams or floating gear, the narrow
  // measurement bands can fall entirely in the gap between connected parts.
  if(!head.n||!trunk.n){
    const findHead=!head.n,findTrunk=!trunk.n;
    for(let i=0;i<count;i++)if(main[i]){
      if(findHead&&y[i]>=.84)include(head,x[i],y[i],z[i]);
      if(findTrunk&&y[i]>.57&&y[i]<.875)include(trunk,x[i],y[i],z[i]);
    }
  }
  const span=trunk.x1-trunk.x0,depth=trunk.z1-trunk.z0;
  if(!head.n||!trunk.n||!low.n||span<.06||count<16)throw incompatible();
  if(span<depth*.79&&(low.x1-low.x0)<(low.z1-low.z0)*.94)
    throw poseError('profile',"Les épaules semblent vues de profil. Tourne le personnage d’un quart de tour pour le placer de face.");
  const wideHead=head.x1-head.x0>span*1.12;
  const cx=wideHead||aggregate?midX(trunk):clamp(midX(head),midX(trunk)-.035,midX(trunk)+.035);
  if(wideHead){
    let central=0;
    const base=bounds();
    for(let i=0;i<count;i++)if(main[i]){
      if(y[i]>.88&&y[i]<.97&&Math.abs(x[i]-cx)<.035)central++;
      if(y[i]<.116)include(base,x[i],y[i],z[i]);
    }
    if(!central&&base.n&&(base.x1-base.x0)<(head.x1-head.x0)*.77)
      throw poseError('flipped',"Les pieds semblent en haut. Retourne le personnage avant de lancer l’animation.");
  }
  const arms=new Int8Array(count),legs=new Int8Array(count);
  const armInfo=[null,null],legInfo=[null,null];
  for(const cut of [.74,.705,.665,.61,.56,.51]){
    const groups=pieces(cut,main);
    for(let s=0;s<2;s++){
      if(armInfo[s])continue;
      const side=s?1:-1;
      const hand=groups.find(b=>b.n>count*.001&&b.y0>.28&&b.y0<cut-.045&&
        b.y1>cut-.04&&b.x1-b.x0<.27&&(midX(b)-cx)*side>.085);
      if(!hand)continue;
      armInfo[s]=hand;
      for(let i=0;i<count;i++)if(main[i]&&(x[i]-cx)*side>0&&y[i]<cut)
        arms[i]=labels[i]===hand.label?side:2;
    }
    if(armInfo.every(Boolean))break;
  }
  // If cloth joins a wrist to the hip in the middle of a slice, take a
  // second cut at the outside of the trunk to recover the free forearm.
  for(const lateral of [.105,.147,.182,.205]){
    if(armInfo.every(Boolean))break;
    const groups=pieces(.646,main,lateral,cx);
    for(let s=0;s<2;s++){
      if(armInfo[s])continue;
      const side=s?1:-1;
      const hand=groups.find(b=>b.n>count*.005&&b.y0>.336&&b.y0<.503&&
        b.y1>.623&&b.x1-b.x0<.185&&(midX(b)-cx)*side>.15);
      if(!hand)continue;
      hand.partial=true;armInfo[s]=hand;
      for(let i=0;i<count;i++)if(main[i]&&(x[i]-cx)*side>0&&y[i]<.646){
        if(labels[i]===hand.label)arms[i]=side;
        else if(Math.abs(x[i]-cx)<lateral-.057||y[i]<hand.y0+.015)arms[i]=2;
      }
    }
  }
  for(const cut of [.44,.38,.31,.25,.19,.145,.105]){
    const groups=pieces(cut,main);
    const pair=[-1,1].map(side=>groups.filter(b=>b.n>count*.002&&b.y0<.09&&b.y1>cut-.035&&
      (midX(b)-cx)*side>.021&&b.x1-b.x0<.28).sort((a,b)=>midZ(b)-midZ(a))[0]);
    if(pair.some(b=>!b))continue;
    legInfo[0]=pair[0];legInfo[1]=pair[1];
    for(let i=0;i<count;i++)if(main[i]&&y[i]<cut){
      legs[i]=labels[i]===pair[0].label?-1:labels[i]===pair[1].label?1:2;
    }
    break;
  }
  const pairedLegs=legInfo.every(Boolean);
  const pairedArms=armInfo.every(Boolean);
  const largeDepth=(g.box.z1-g.box.z0)>g.height*.76;
  const narrow=(g.box.x1-g.box.x0)<g.height*.12;
  const broad=(g.box.x1-g.box.x0)>g.height*1.3;
  // Require independent anatomical evidence before relaxing the old
  // silhouette gates. A large hairstyle alone must not reject a real biped.
  const uncertain=(!pairedLegs&&!pairedArms)||
      ((aggregate||wideHead||largeDepth||narrow||broad)&&!pairedLegs);
  if(uncertain&&!g.assisted){
    if(aggregate)throw poseError('parts',"Plusieurs parties du corps sont séparées. Vérifie la vue de face, puis essaie le réglage assisté.",true);
    if(wideHead||largeDepth||narrow||broad)
      throw poseError('shape',"Proportions inhabituelles. Si ton personnage est debout et de face, essaie le réglage assisté.",true);
    throw poseError('pose',"Bras ou jambes difficiles à isoler. Vérifie la vue de face et ajuste le squelette en mode assisté.",true);
  }
  return {cx,body,head,trunk,main,arms,legs,armInfo,legInfo,aggregate,uncertain};
}

// Propagate certainty through the surface graph. The distance is measured
// along edges, so empty space between a wrist and a hip costs no influence.
function spread(g,mask,positive,limit){
  const {x,y,z,row,edges,count}=g;
  const dist=new Float32Array(count).fill(limit), queued=new Uint8Array(count),q=new Uint32Array(count);
  let tail=0,head=0;
  for(let i=0;i<count;i++)if(positive?Math.abs(mask[i])===1:mask[i]===2){
    dist[i]=0;queued[i]=1;q[tail++]=i;
  }
  let budget=edges.length*10;
  while(head<tail){
    const i=q[head++%count];queued[i]=0;
    for(let t=row[i];t<row[i+1];t++){
      if(--budget<0)throw new Error("Maillage trop complexe pour identifier les membres.");
      const j=edges[t];
      if(dist[j]<=dist[i])continue;
      const dx=x[i]-x[j],dy=y[i]-y[j],dz=z[i]-z[j];
      const v=dist[i]+Math.sqrt(dx*dx+dy*dy+dz*dz);
      if(v+1e-7<dist[j]){
        dist[j]=v;
        if(!queued[j]){q[tail++%count]=j;queued[j]=1;}
      }
    }
  }
  return dist;
}

function analysis(g,r,adjust){
  const {x,y,z,count}=g;
  const {cx,head,trunk,main,arms,legs,armInfo,legInfo}=r;
  const setting=(name,l,h,def=0)=>Number.isFinite(adjust[name])?clamp(adjust[name],l,h):def;
  const longHair=head.x1-head.x0>.19;
  const shoulder=(longHair?.739:.795)+setting('shoulder',-.07,.07);
  const hip=(longHair?.48:.525)+setting('hip',-.065,.065);
  const knee=(longHair?.236:.274)+setting('knee',-.06,.06);
  const waist=bounds(),chest=bounds();
  for(let i=0;i<count;i++)if(main[i]&&Math.abs(x[i]-cx)<.055){
    if(Math.abs(y[i]-hip)<.025)include(waist,x[i],y[i],z[i]);
    if(Math.abs(y[i]-shoulder)<.04)include(chest,x[i],y[i],z[i]);
  }
  if(!waist.n||!chest.n){
    const missingWaist=!waist.n,missingChest=!chest.n;
    for(let i=0;i<count;i++)if(main[i]&&Math.abs(x[i]-cx)<.119){
      if(missingWaist&&Math.abs(y[i]-hip)<.085)include(waist,x[i],y[i],z[i]);
      if(missingChest&&Math.abs(y[i]-shoulder)<.09)include(chest,x[i],y[i],z[i]);
    }
    if(!waist.n||!chest.n){
      if(!g.assisted)throw poseError('pose',"Bassin ou épaules difficiles à situer. Vérifie leur hauteur en mode assisté.",true);
      if(!waist.n)Object.assign(waist,trunk);
      if(!chest.n)Object.assign(chest,trunk);
      r.uncertain=true;
    }
  }
  const sw=clamp((trunk.x1-trunk.x0)*.32,.083,.167)*setting('width',.8,1.2,1);
  const rearPanel=legInfo[0]&&legInfo[0].y1<.32&&trunk.z0+.065<midZ(legInfo[0])&&
    waist.z1-waist.z0>.22&&waist.z0<head.z0-.025;
  const hipZ=waist.z0+(waist.z1-waist.z0)*(rearPanel?.67:.5);
  const chestZ=chest.z0+(chest.z1-chest.z0)*(rearPanel?.64:.5);
  const sides=[-1,1].map((side,s)=>{
    const arm=armInfo[s],leg=legInfo[s];
    const wrist=clamp(arm?arm.y0+.072:shoulder-.302,.385,shoulder-.18);
    const elbow=(wrist+shoulder)*.5;
    const foot=bounds(),shin=bounds(),upper=bounds(),lower=bounds();
    for(let i=0;i<count;i++)if(main[i]&&(x[i]-cx)*side>0){
      const lat=Math.abs(x[i]-cx);
      if(legs[i]===side||(!leg&&lat<.24)){
        if(y[i]<.106)include(foot,x[i],y[i],z[i]);
      }
      if(lat<.232&&Math.abs(y[i]-knee)<.024&&(legs[i]===side||(!legs[i]&&(!rearPanel||z[i]>hipZ-.035))))include(shin,x[i],y[i],z[i]);
      if(arms[i]===side||(!arms[i]&&lat>sw*1.05&&(!rearPanel||z[i]>hipZ-.03))){
        if(Math.abs(y[i]-elbow)<.026)include(upper,x[i],y[i],z[i]);
        if(Math.abs(y[i]-wrist)<.023)include(lower,x[i],y[i],z[i]);
      }
    }
    const ankleX=foot.n?midX(foot):cx+side*.095;
    const ankleZ=foot.n?foot.z0+(foot.z1-foot.z0)*.34:hipZ;
    const ground=foot.n?foot.y0:0;
    const center=shin.n?midX(shin):(cx+ankleX)*.5;
    const hipX=cx+side*clamp(Math.abs(center-cx)*.6,.044,.089);
    const t=(hip-knee)/(hip-ground-.057);
    const lineX=hipX+(ankleX-hipX)*t,lineZ=hipZ+(ankleZ-hipZ)*t;
    const kneeX=lineX+side*clamp((center-lineX)*side,.001,.012);
    const kneeZ=clamp(shin.n?midZ(shin):lineZ+.015,lineZ+.011,lineZ+.027);
    const elbowX=upper.n?midX(upper):cx+side*sw*1.24;
    const elbowZ=upper.n?midZ(upper):chestZ;
    const handX=lower.n?midX(lower):elbowX;
    const handZ=lower.n?midZ(lower):elbowZ+.026;
    return {hipX,ankleX,ankleZ,kneeX,kneeZ,ground,elbow,elbowX,elbowZ,wrist,handX,handZ};
  });
  return {cx,hip,knee,shoulder,sw,hipZ,chestZ,sides,rearPanel};
}
function skeleton(g,a,r){
  const {cx,hip,knee,shoulder,sw,hipZ,chestZ,sides}=a;
  const bones=[],world=[];
  function append(name,parent,x,y,z){
    const v=[midX(g.box)+x*g.height,g.box.y0+y*g.height,midZ(g.box)+z*g.height];
    const translation=parent<0?v:v.map((p,d)=>p-world[parent][d]);
    world.push(v);bones.push({name,parent,translation});
    return bones.length-1;
  }
  const root=append('Root',-1,cx,0,(sides[0].ankleZ+sides[1].ankleZ)*.5);
  const pelvis=append('Hips',root,cx,hip,hipZ);
  const spine=append('Spine',pelvis,cx,hip+(shoulder-hip)*.37,(hipZ+chestZ)*.5);
  const chest=append('Chest',spine,cx,shoulder-.075,chestZ);
  const neck=append('Neck',chest,cx,shoulder+.037,chestZ);
  append('Head',neck,cx,shoulder+.083,midZ(r.head));
  for(let s=0;s<2;s++){
    const side=s?1:-1,tag=s?'_L':'_R',v=sides[s];
    const arm=append('UpperArm'+tag,chest,cx+side*sw,shoulder,chestZ);
    const fore=append('ForeArm'+tag,arm,v.elbowX,v.elbow,v.elbowZ);
    append('Hand'+tag,fore,v.handX,v.wrist,v.handZ);
    const upper=append('UpperLeg'+tag,pelvis,v.hipX,hip,hipZ);
    const lower=append('LowerLeg'+tag,upper,v.kneeX,knee,v.kneeZ);
    const foot=append('Foot'+tag,lower,v.ankleX,v.ground+.057,v.ankleZ);
    append('Toe'+tag,foot,v.ankleX,v.ground+.022,v.ankleZ+.061);
  }
  return bones;
}

// Diffuse only mixed boundary fields across connected vertices. Blending a
// few scalar fields first avoids allocating a dense vertices × joints matrix.
function soften(g,f){
  const {count,row,edges}=g;
  const scratch=new Float32Array(count);
  for(let n=0;n<10;n++){
    const a=n%2?scratch:f,b=n%2?f:scratch;
    for(let i=0;i<count;i++){
      let total=0;
      for(let j=row[i];j<row[i+1];j++)total+=a[edges[j]];
      const samples=row[i+1]-row[i];
      b[i]=samples?.2*a[i]+.8*total/samples:a[i];
    }
  }
}

// TripoSR triangles can have a sub-micron edge next to much longer ones.
// Trilinear splatting followed by sampling enforces a smooth field even on
// those irregular boundaries. Detached accessories retain their own bind.
function interpolate(g,r,fields){
  const {count,x,y,z,box,height}=g;
  const scale=r.armInfo.some(arm=>arm?.partial)?43:62;
  const w=Math.ceil((box.x1-box.x0)*scale/height)+3,d=Math.ceil((box.z1-box.z0)*scale/height)+3;
  const plane=w*d;
  const data=new Float32Array(4*plane*(scale+3));
  const order=[0,1,w,w+1,plane,plane+1,plane+w,plane+w+1];
  for(let pass=0;pass<2;pass++){
    for(let i=0;i<count;i++){
      if(!r.main[i])continue;
      const X=x[i]*scale+w*.5,Y=y[i]*scale,Z=z[i]*scale+d*.5;
      const xx=Math.floor(X),yy=Math.floor(Y),zz=Math.floor(Z);
      const ix=xx+w*zz+plane*yy;
      const u=X-xx,v=Y-yy,t=Z-zz;
      let a=0,b=0,c=0,m=0;
      for(let j=0;j<8;j++){
        const k=(ix+order[j])*4;
        const s=(j&1?u:1-u)*(j&2?t:1-t)*(j&4?v:1-v);
        if(!pass){
          data[k]+=s;data[k+1]+=s*fields[0][i];data[k+2]+=s*fields[1][i];data[k+3]+=s*fields[2][i];
        }else if(data[k]>0){
          const q=s/data[k];
          m+=s;a+=q*data[k+1];b+=q*data[k+2];c+=q*data[k+3];
        }
      }
      if(pass&&m>0){
        fields[0][i]=a/m;fields[1][i]=b/m;fields[2][i]=c/m;
      }
    }
  }
}

export function autoRig(pos,index,adjust={}){
  const g=surface(pos,index,adjust?.assisted===true),r=regions(g),a=analysis(g,r,adjust||{});
  const {x,y,z,count,id,first}=g;
  const {main,arms,legs,armInfo,legInfo}=r;
  const {cx,hip,knee,shoulder,sw,hipZ,chestZ,sides,rearPanel}=a;
  const bones=skeleton(g,a,r);
  const ua=new Float32Array(count),ll=new Float32Array(count),separation=new Float32Array(count);
  const da=spread(g,arms,true,.24),dc=spread(g,arms,false,.24);
  const dl=rearPanel?spread(g,legs,true,.24):null,dp=rearPanel?spread(g,legs,false,.24):null;
  for(let i=0;i<count;i++){
    if(!main[i])continue;
    const dx=x[i]-cx,dy=y[i],dz=z[i]-hipZ,lat=Math.abs(dx),s=dx>0?1:0;
    const arm=armInfo[s];
    const aboveElbow=smooth(shoulder-.19,shoulder-.04,dy);
    const outer=sw*(1.09-.38*aboveElbow);
    const lateral=smooth(outer-.047,outer+.044,lat);
    let factor=lateral;
    if(arm){
      const blend=1-smooth(arm.y1+.01,arm.y1+.147,dy);
      const region=arm.partial?.137:.10;
      const near=smooth(-region,region,dc[i]-da[i]);
      factor+=blend*(near-factor);
    }else{
      factor*=smooth(sides[s].wrist-.093,sides[s].wrist+.027,dy);
      if(rearPanel){
        // A continuous cape has no free wrist: taper motion progressively
        // down the sleeve to avoid dragging the entire hem with the hand.
        factor*=smooth(-.10,.025,dz)*smooth(.40,.635,dy);
      }
    }
    const collar=smooth(sw*.27,sw*.74,lat);
    ua[i]=factor*collar*(1-smooth(shoulder-.007,shoulder+.092,dy));
    const spreadWidth=.055+.035*(1-smooth(.25,.48,dy));
    const side=smooth(-spreadWidth,spreadWidth,dx);
    const leg=legInfo[s];
    const independent=leg?1-smooth(leg.y1-.074,leg.y1,dy):0;
    separation[i]=side+independent*((legs[i]===1?1:0)-side);
    let legAmount=1;
    if(rearPanel){
      const distance=smooth(-.105,.105,dp[i]-dl[i]);
      const nearLeg=smooth(-.075,.07,dz);
      legAmount=distance+(nearLeg-distance)*smooth(leg.y1+.012,leg.y1+.24,dy);
    }
    ll[i]=legAmount*(1-smooth(hip-.115,hip+.032,dy));
  }
  soften(g,ua);soften(g,ll);soften(g,separation);
  interpolate(g,r,[ua,ll,separation]);
  // Never smear hand and thigh influences across an air gap smaller than
  // one grid cell. Preserve the cut's certainty away from the armpit.
  for(let i=0;i<count;i++){
    const side=x[i]>cx?1:0,arm=armInfo[side];
    if(!arm||!main[i])continue;
    const difference=dc[i]-da[i];
    const certainty=smooth(arm.partial?.130:.095,arm.partial?.198:.184,Math.abs(difference))*(1-smooth(arm.y1-.085,arm.y1,y[i]));
    ua[i]+=certainty*((difference>0?1:0)-ua[i]);

  }
  const joints=new Uint16Array(id.length*4),weights=new Float32Array(id.length*4);
  // Keep the four strongest influences and renormalise. Zero-weight indices
  // are always zero, including duplicated vertices on texture seams.
  const values=new Float64Array(bones.length);
  for(let i=0;i<count;i++){
    const src=first[i]*4;
    values.fill(0);
    const dy=y[i],s=x[i]>cx?1:0, v=sides[s];
    if(!main[i]){
      values[dy>shoulder+.15?5:dy>hip+.075?3:1]=1;
    }else{
      const k=6+s*7;
      const arm=ua[i],hand=1-smooth(v.wrist-.037,v.wrist+.037,dy);
      const upper=smooth(v.elbow-.055,v.elbow+.055,dy);
      values[k]=arm*upper;
      values[k+1]=arm*Math.max(0,1-upper-hand);
      values[k+2]=arm*hand;
      const leg=(1-arm)*ll[i];
      const thigh=smooth(knee-.063,knee+.067,dy);
      for(let side=0;side<2;side++){
        const w=leg*(side?separation[i]:1-separation[i]),k=9+7*side;
        const foot=1-smooth(sides[side].ground+.021,sides[side].ground+.101,dy);
        values[k]=w*thigh;values[k+1]=w*Math.max(0,1-thigh-foot);values[k+2]=w*foot;
      }
      const torso=Math.max(0,1-arm-leg);
      const lumbar=smooth(hip+.009,hip+.112,dy),rib=smooth(shoulder-.173,shoulder-.064,dy);
      const neck=smooth(shoulder+.005,shoulder+.077,dy);
      const skull=smooth(shoulder+.052,shoulder+.116,dy);
      values[1]=torso*(1-lumbar);
      values[2]=torso*lumbar*(1-rib);
      values[3]=torso*lumbar*rib*(1-neck);
      values[4]=torso*lumbar*rib*neck*(1-skull);
      values[5]=torso*lumbar*rib*neck*skull;
    }
    let sum=0,fifth=0;
    for(let j=1;j<bones.length;j++){
      const v=values[j];if(v<=1e-7)continue;
      if(v<=weights[src+3]){fifth=Math.max(fifth,v);continue;}
      fifth=Math.max(fifth,weights[src+3]);
      sum+=v-weights[src+3];
      let p=src+3;
      while(p>src&&v>weights[p-1]){
        weights[p]=weights[p-1];joints[p]=joints[p-1];p--;
      }
      weights[p]=v;joints[p]=j;
    }
    // Subtract a discarded influence at rank changes to avoid popping.
    if(fifth>0&&sum>4*fifth+1e-5){
      sum-=4*fifth;
      for(let q=0;q<4;q++){
        weights[src+q]=Math.max(0,weights[src+q]-fifth);
        if(!weights[src+q])joints[src+q]=0;
      }
    }
    for(let q=0;q<4;q++)weights[src+q]/=sum;
  }
  for(let i=0;i<id.length;i++){
    const src=first[id[i]];if(src===i)continue;
    for(let q=0;q<4;q++){
      weights[4*i+q]=weights[4*src+q];
      joints[4*i+q]=joints[4*src+q];
    }
  }
  let warning='';
  if(r.uncertain)warning="Pose assistée. Vérifie les épaules, les hanches et les genoux. Les parties soudées peuvent s’étirer.";
  else if(r.aggregate)warning="Corps en plusieurs parties. Vérifie les articulations et les accessoires.";
  else if(!legInfo[0]||armInfo.some(arm=>!arm||arm.partial))
    warning="Certains membres sont collés au corps ou au vêtement. Vérifie la flexion avant l’export.";
  return {bones,joints,weights,assisted:g.assisted,warning};
}
