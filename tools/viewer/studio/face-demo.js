import {Box3,BufferAttribute,BufferGeometry,CatmullRomCurve3,Color,Vector3} from 'three';

// Original portrait built in the same bind space as the GLB importer. One
// unit between the pupils. The face is a continuous surface except at the
// lip seam. The lashes turn on the centres of the eyes, the jaw on the ears.
const tau=2*Math.PI;
const {sin,cos,abs,sqrt}=Math;
const sat=x=>Math.max(0,Math.min(1,x));
const smooth=(a,b,x)=>{const u=sat((x-a)/(b-a));return u*u*(3-2*u)};
const bell=x=>Math.exp(-x*x);
const side=x=>x>0?'_L':'_R';
const rgb=hex=>new Color(hex);
function profile(rows,h){
  let i=0;
  while(i+2<rows.length&&rows[i+1][0]<h)i++;
  const a=rows[i],b=rows[i+1],c=rows[i-1]??a,d=rows[i+2]??b;
  const delta=b[0]-a[0],t=sat((h-a[0])/delta);
  return a.slice(1).map((v,k)=>{
    const j=k+1,m=delta*(b[j]-c[j])/(b[0]-c[0]),n=delta*(d[j]-v)/(d[0]-a[0]);
    return v+t*((1-t)*((1-t)*m-t*n)+(b[j]-v)*t*(3-2*t))
  })
}
export function faceDemo(){
  const p=[],c=[],ix=[],j=[],w=[],bones=[],ids={},world={};
  function bone(name,parent,x,y,z){
    const t=world[name]=new Vector3(x,y,z);
    ids[name]=bones.length;
    bones.push({name,parent:parent?ids[parent]:-1,translation:(parent?t.clone().sub(world[parent]):t).toArray()})
  }
  bone('Root',null,0,0,0);
  bone('Chest','Root',0,.35,0);
  bone('Neck','Chest',0,1.35,0);
  bone('Head','Neck',0,2.1,0);
  bone('Jaw','Head',0,2.59,.18);
  bone('LipTop','Head',0,2.245,1.11);
  bone('LipBottom','Jaw',0,2.13,1.11);
  bone('HairBack','Head',0,4.22,-.66);
  const ez=.718,lidNormals=[];
  for(const s of [-1,1]){
    const f=side(s);
    bone('Shoulder'+f,'Chest',1.08*s,.8,0);
    for(const part of ['Eye','LidTop','LidBottom'])bone(part+f,'Head',.5*s,3.15,ez);
    bone('Brow'+f,'Head',.5*s,3.56,1);
    bone('LipCorner'+f,'Head',.369*s,2.228,1.033);
    bone('Nose'+f,'Head',.14*s,2.605,1.13);
    bone('HairFront'+f,'Head',.71*s,4.27,.68);
    bone('HairSide'+f,'Head',1.11*s,3.7,-.14);
    bone('HairTip'+f,'HairSide'+f,1.22*s,2.13,-.08);
  }
  function point(x,y,z,color,weight){
    p.push(x,y,z);
    const col=typeof color==='number'?rgb(color):color;
    c.push(col.r,col.g,col.b);
    if(typeof weight==='string'){
      j.push(ids[weight],0,0,0);w.push(1,0,0,0);
    }else{
      let i=0;
      for(const [name,v] of Object.entries(weight))if(v>1e-8){j.push(ids[name]);w.push(v);i++}
      while(i++<4){j.push(0);w.push(0)}
    }
  }
  function patch(nx,ny,fn,wrap=false,flip=false){
    const off=p.length/3,stride=nx+(wrap?0:1);
    for(let b=0;b<=ny;b++)for(let a=0;a<stride;a++){
      fn(a/nx,b/ny);
      if(a<nx&&b<ny){
        const i=off+b*stride+a,k=off+b*stride+(a+1)%stride;
        if(flip)ix.push(i,i+stride,k,k,i+stride,k+stride);
        else ix.push(i,k,i+stride,k,k+stride,i+stride)
      }
    }
  }
  function oval(bind,color,x,y,z,rx,ry,rz,n=16){
    patch(n,n/2,(u,v)=>{
      const a=u*tau,b=(v-.5)*3.14;
      point(x+sin(a)*cos(b)*rx,y+sin(b)*ry,z+cos(a)*cos(b)*rz,color,bind)
    },true)
  }
  // An ellipse swept along a strand. The short axis follows the outward
  // surface normal so that curved locks keep a stable highlight in motion.
  function strand(controls,weight,color,n=18,m=10,normal=[0,0,1]){
    const curve=new CatmullRomCurve3(controls.map(([x,y,z])=>new Vector3(x,y,z)));
    let center,across,out,rx,rz;
    patch(m,n,(u,t)=>{
      if(u===0){
        center=curve.getPoint(t);
        const dir=curve.getTangent(t);
        across=new Vector3(...normal).cross(dir).normalize();
        out=dir.cross(across);
        [rx,rz]=profile(controls.map((r,i)=>[i/(controls.length-1),r[3],r[4]??r[3]]),t)
      }
      const q=center.clone().addScaledVector(across,rx*sin(tau*u)).addScaledVector(out,rz*cos(tau*u));
      const paint=typeof color==='function'?color(u,t):color;
      point(q.x,q.y,q.z,paint,typeof weight==='function'?weight(t):weight)
    },true,true)
  }
  const skin=0xc17a58,shadow=0x8c4537,lip=0x963448,lipLight=0xcf5661,lash=0x251821;
  const hair=0x331d26,gold=0xf8ba58,teal=0x105063;
  // Radius, anterior depth and posterior depth of the skull at each height.
  const skull=[[1.745,.03,.64,-.56],[1.81,.36,.91,.02],[1.98,.65,1.006,.39],
    [2.19,.82,1.056,.76],[2.43,.963,1.04,.94],[2.74,1.06,1.065,1.08],
    [3.15,1.116,1.078,1.16],[3.58,1.129,1.115,1.19],[4.02,1.026,1.014,1.06],
    [4.34,.81,.81,.85],[4.58,.44,.47,.54],[4.67,.022,.03,.04]];
  function faceZ(x,y,back=false){
    const [r,a,b]=profile(skull,y);
    const ax=abs(x),s=sqrt(Math.max(0,1-(x/r)**2));
    if(back)return (a-b)*.5-s*(a+b)*.5;
    const cheek=bell((ax-.611)/.34)*bell((y-2.833)/.24);
    const socket=bell((ax-.389)/.233)*bell((y-3.15)/.157);
    const bridge=bell(x/.128)*bell((y-2.936)/.435);
    const tip=bell(x/.141)*bell((y-2.665)/.125);
    const wing=bell((ax-.141)/.084)*bell((y-2.616)/.074);
    return (a-b)*.5+s*((a+b)*.5+.104*cheek-.121*socket+.069*bell((ax-.757)/.198)*bell((y-3.15)/.253)+.149*bridge+.203*tip+.119*wing)
  }
  // Move the lower edge with the jaw. Both seams share exactly the same
  // influences at their corners, even during an asymmetric smile.
  function mouthWeights(x,y,low){
    const d=y-2.19,a=abs(x);
    const region=smooth(.69,.369,a)*smooth(.31,.045,abs(d));
    const corner=smooth(.19,1,a/.369),tip=region*(1-corner),end=region*corner*.765;
    const hinge=smooth(.33,-.25,d)*smooth(1.09,.57,a);
    const jaw=(1-region)*hinge+region*.235*corner;
    return {Head:Math.max(0,1-jaw-tip-end),Jaw:jaw,['LipCorner'+side(x)]:end,[low?'LipBottom':'LipTop']:tip}
  }
  for(const low of [true,false]){
    // Non-uniform sampling keeps most of the topology around the mouth and nose.
    const rows=low?27:101;
    patch(128,rows,(u,v)=>{
      const h=low?2.19-.445*(1-v):2.19+2.48*(.48*v+.52*v*v);
      const [radius]=profile(skull,h),x=radius*sin(tau*u),back=cos(tau*u)<0,ax=abs(x);
      const shade=rgb(skin);
      let z=faceZ(x,h,back),y=h,bind='Head';
      if(!back){
        const blush=bell((ax-.639)/.32)*bell((h-2.81)/.21);
        const socket=bell((ax-.479)/.288)*bell((h-3.235)/.182);
        shade.lerp(rgb(0xdd6459),.43*blush).lerp(rgb(shadow),.58*socket);
        const nose=bell((ax-.125)/.122)*bell((h-2.62)/.12);
        shade.lerp(rgb(0xb85546),.32*nose).lerp(rgb(shadow),.47*bell(ax/.21)*bell((h-2.56)/.046));
        if(h>=2.50&&h<2.88){
          const wing=.91*nose*smooth(0,.089,ax);
          bind={Head:1-wing,['Nose'+side(x)]:wing}
        }else if(h<2.50){
          bind=mouthWeights(x,h,low);
          const d=abs(h-2.19),q=sat(ax/.369),t=1-q*q;
          const bow=low?.105:.073+.032*bell((q-.3)/.19);
          const depth=smooth(.019,0,d-bow*t);
          const fill=depth*smooth(.398,.336,ax);
          shade.lerp(rgb(low?lipLight:lip),fill).lerp(rgb(0x5d1a31),fill*.95*bell(d/.018));
          const rim=bell((d-.034)/.049)*t;
          z+=.032*bell(d/.175)*bell(ax/.34)+.062*rim;
          y+=.035*q*q*bell(d/.14)*smooth(.58,.369,ax)+(low?-.006:.004)*t*bell(d/.055);
        }
      }else if(h<2.19){
        const blend=.57*smooth(2.19,1.76,h);
        bind={Jaw:blend,Head:1-blend}
      }
      point(x,y,z,shade,bind)
    },true)
  }
  // Recessed gum, teeth and tongue expand between the lips with their seam.
  patch(32,24,(u,v)=>{
    const x=(u-.5)*.735,q=abs(x)/.369,t=1-q*q;
    const top=mouthWeights(x,2.19,false),low=mouthWeights(x,2.19,true),mix={};
    for(const [k,value] of Object.entries(top))mix[k]=value*v;
    for(const [k,value] of Object.entries(low))mix[k]=(mix[k]||0)+value*(1-v);
    let col=rgb(0x310f21);
    const teeth=smooth(.88,.68,q)*smooth(.604,.68,v)*smooth(.958,.86,v);
    col.lerp(rgb(0x9d3441),smooth(.47,.1,v)*(1-q*q)).lerp(rgb(0xffead9),teeth);
    point(x,2.19+.035*q*q+(.01*v-.006)*t,faceZ(x,2.19)+t*(.043-.064*sin(Math.PI*v)),col,mix)
  });
  for(const s of [-1,1]){
    const f=side(s),cx=.5*s,cy=3.15;
    oval('Head',skin,1.055*s,2.86,-.018,.203,.326,.153);
    oval('Head',shadow,1.109*s,2.86,.049,.107,.223,.118);
    oval('Head',gold,1.151*s,2.605,.123,.064,.071,.056);
    patch(10,36,(u,v)=>{
      const r=.123+.018*cos(tau*u);
      point(s*1.151+r*cos(tau*v),2.437+r*1.245*sin(tau*v),.129+.018*sin(tau*u),gold,'Head')
    },true,true);
    oval('Head',0x2acaab,s*1.151,2.267,.128,.043,.074,.047);
    oval('Nose'+f,0x6f302d,.134*s,2.599,faceZ(.134,2.599)+.002,.048,.02,.026);
    const eye='Eye'+f;
    oval(eye,0xfff4e3,cx,cy,ez,.315,.315,.315,32);
    // A spherical, radially shaded iris and two glints on the ocular globe.
    patch(40,19,(u,v)=>{
      const r=.145*(1-v*.999),k=r/.145;
      const col=rgb(0x388b84).lerp(rgb(0x064240),.5+.47*sin(u*tau))
        .lerp(rgb(0x13242c),smooth(.8,.98,k)).lerp(rgb(0x100f1b),smooth(.58,.47,k));
      col.multiplyScalar(1+.12*sin(17*u*tau));
      point(cx+r*cos(u*tau),cy+.019+r*sin(u*tau),ez+sqrt(.317**2-(r*cos(u*tau))**2-(.019+r*sin(u*tau))**2),col,eye)
    },true);
    oval(eye,0xffffff,cx+.033,cy+.071,ez+.307,.022,.022,.005,12);
    oval(eye,0xa9ffe5,cx-.052,cy-.02,ez+.311,.010,.010,.004,10);
    for(const upper of [true,false]){
      const lid=(upper?'LidTop':'LidBottom')+f;
      const radius=upper?.328:.322;
      const rim=x=>(upper?.516-.281*x*x:-.319+.213*x*x)+.101*s*x;
      patch(28,14,(u,v)=>{
        const x=(2*u-1)*.999,r=radius*sqrt(Math.max(0,1-x*x));
        const a=rim(x)+(upper?1:-1)*v*1.81;
        const col=rgb(upper?0x8c433c:0xc47e5e).lerp(rgb(skin),smooth(.04,.62,v));
        lidNormals.push([p.length/3,upper]);
        point(cx+x*radius,cy+r*sin(a),ez+r*cos(a),col,lid)
      },false,!upper);
      patch(32,3,(u,v)=>{
        const x=(u-.5)*1.933,rr=radius+.0035,r=rr*sqrt(1-x*x);
        const a=rim(x)+(upper?.105:-.035)*(v-.15)*(.78+.46*s*x);
        point(cx+x*rr,cy+r*sin(a),ez+r*cos(a),upper?lash:shadow,lid)
      },false,!upper);
      if(upper)for(const x of [.58,.71,.815]){
        const a=rim(s*x),r=(radius+.003)*sqrt(1-x*x);
        const at=[cx+s*x*radius,cy+r*sin(a),ez+r*cos(a)];
        strand([[...at,.013],[at[0]+s*.03,at[1]+.008,at[2]+.025,.009],
          [at[0]+s*.072,at[1]+.042,at[2]+.039,.0008]],lid,lash,5,6)
      }
    }
    const arch=[[.188,3.546,.014],[.27,3.574,.052],[.465,3.611,.065],[.645,3.616,.051],
      [.75,3.587,.036],[.886,3.50,.003]];
    strand(arch.map(([x,y,r])=>[s*x,y,faceZ(x,y)+.037,r,.023]),'Brow'+f,hair,24,10);
  }
  // Shoulder yoke and ribbed mock neck. Weights taper into the neckline.
  const body=[[0,.022,.03],[.022,1.939,.802],[.078,2.053,.844],[.239,2.063,.842],
    [.54,1.968,.8],[.756,1.783,.729],[.89,1.503,.671],[1.067,.87,.575],
    [1.173,.583,.523],[1.41,.532,.513],[1.49,.491,.479]];
  function contour(h,rot){
    const [rx,rz]=profile(body,h);
    return [rx*sin(rot),h,rz*cos(rot)-.028]
  }
  function suit(x,y){
    const a=abs(x),shoulder=smooth(.63,1.62,a)*smooth(.015,.72,y),fixed=smooth(.64,.02,y);
    return {Root:fixed,Chest:(1-fixed)*(1-shoulder),['Shoulder'+side(x)]:(1-fixed)*shoulder}
  }
  patch(80,32,(u,v)=>{
    const a=u*tau,[x,y,z]=contour(v*1.49,a);
    const col=rgb(teal).lerp(rgb(0x102e4c),.46+.33*sin(2*a)*sin(2*a));
    col.multiplyScalar(1-.17*smooth(1.09,1.21,y)*cos(36*a));
    point(x,y,z,col,suit(x,y))
  },true);
  for(const [h,r,color] of [[.078,.034,0x092439],[.133,.008,gold],[1.433,.013,gold],[1.472,.016,0x0d2934]]){
    patch(80,5,(u,v)=>{
      const a=u*tau,[x,y,z]=contour(h+r*sin(v*tau),a);
      const d=(1.34+cos(v*tau))*r;
      point(x+d*sin(a),y,z+d*cos(a),color,suit(x,y))
    },true)
  }
  patch(48,16,(u,v)=>{
    const a=u*tau,h=1.36+1.02*v,r=.45+.104*v;
    const blend=smooth(1.39,1.78,h),top=smooth(1.8,2.23,h);
    point(sin(a)*r,h,cos(a)*r-.051,rgb(skin).lerp(rgb(shadow),.58*v),{Chest:1-blend,Neck:blend-top,Head:top})
  },true);
  // Fine gold piping follows both shoulder panels.
  for(const s of [-1,1]){
    patch(36,2,(u,v)=>{
      const a=s*(.014+u*1.55),h=.624+.376*sin(1.8*u)+.018*v;
      const [x,y,z]=contour(h,a);
      point(x*1.004,y,(z+.028)*1.013-.028,gold,suit(x,y))
    },false,s<0)
  }
  oval('Chest',gold,0,.632,.761,.107,.154,.037,20);
  oval('Chest',0x41c7b1,0,.632,.782,.08,.12,.034,20);
  // Scalp cap. The boundary rises across the forehead and falls at the nape.
  patch(80,32,(u,v)=>{
    const a=tau*u,latitude=.756-1.71*smooth(.98,-.6,cos(a));
    const b=latitude+v*(1.569-latitude),r=cos(b);
    const col=rgb(hair).lerp(rgb(0x693331),.24+.12*sin(27*a));
    point(1.32*r*sin(a),3.29+1.564*sin(b),1.346*r*cos(a)-.031,col,'Head')
  },true);
  function paint(k){
    return (u,t)=>{
      const band=.5+.5*cos(tau*u*4+.52*sin(6*t+k));
      const lit=.29+.13*sin(61*k)+.21*band+.27*bell((t-.302)/.062);
      return rgb(0x26121f).lerp(rgb(k%4===0?0xab5440:0x7f3b2d),lit*lit)
    }
  }
  // Long articulated waves at the back and temples. Weights run continuously
  // from the scalp to each pendulum and then onto its independent lower tip.
  for(let i=0;i<17;i++){
    const a=1.41+i*.216,dx=sin(a),dz=cos(a),length=.26*sin(2.35*i);
    const lock='HairSide'+side(dx),tip='HairTip'+side(dx);
    const wave=sin(i*2.7),lateral=abs(dx)>.79;
    const controls=[
      [.28*dx,4.741,.26*dz,.247,.165],[.777*dx,4.48,.793*dz,.324,.219],
      [1.17*dx,3.88,1.168*dz,.285,.23],[1.221*dx,3.04,1.18*dz,.276,.206],
      [1.197*dx+.102*wave,2.209,1.192*dz-.081*wave,.243,.197],
      [1.28*dx-.128*wave,1.666,1.11*dz+.084*wave,.236,.206],
      [1.37*dx,1.295+length,1.16*dz-.18,.16,.152],
      [1.255*dx+.108*wave,1.024+length,1.07*dz-.21,.003,.003]];
    strand(controls,t=>{
      const h=smooth(.235,.584,t),tail=smooth(.495,.82,t);
      return lateral?{Head:1-h,[lock]:h-tail,[tip]:tail}:{Head:1-h,HairBack:h}
    },paint(i),28,16,[dx,0,dz])
  }
  // Side-swept parting with uneven layers framing the face.
  for(const s of [-1,1])for(let i=0;i<5;i++){
    const a=i/4,f=side(s),k=s>0?1:0;
    const controls=[
      [-.174,4.457+.201*a,.576-.55*a,.152,.093],
      [s*.288-.212,4.398+.328*a,.973-.486*a,.221,.157],
      [s*.773,4.058+.37*a,.899-.36*a,.245,.154],
      [s*(1.025+.154*a),3.64+.274*a,.63-.436*a,.174,.136],
      [s*(1.09+.207*a),3.103+.141*a,.432-.469*a,.129,.124],
      [s*(1.026+.22*a),2.531+.144*a+.259*k,.526-.486*a,.083,.071],
      [s*(1.138+.229*a),2.052+.157*a+.235*k,.647-.534*a,.066,.059],
      [s*(1.05+.19*a),1.603+.242*a+.317*k,.598-.458*a,.002,.003]];
    strand(controls,t=>{
      const flex=smooth(.25,.708,t);
      return {Head:1-flex,['HairFront'+f]:flex}
    },paint(i+33+k),35,16,[s*.377,0,.927])
  }
  const geo=new BufferGeometry();
  geo.setAttribute('position',new BufferAttribute(new Float32Array(p),3));
  geo.setIndex(ix);geo.computeVertexNormals();
  // Soften the transition into the cheeks while keeping a distinct lash rim.
  const normals=geo.attributes.normal;
  const normal=new Vector3(),surface=new Vector3();
  for(const [i,upper] of lidNormals){
    surface.set(.59*p[3*i],0,1).normalize();
    normal.fromBufferAttribute(normals,i).lerp(surface,upper?.53:.82).normalize();
    normals.setXYZ(i,normal.x,normal.y,normal.z)
  }
  const buffers=[geo.attributes.position.array,geo.attributes.normal.array,new Float32Array(c),new Uint32Array(ix)];
  const views=[];let size=0;
  for(const a of buffers){views.push({buffer:0,target:views.length===3?34963:34962,byteOffset:size,byteLength:a.byteLength});size+=a.byteLength}
  const acc=buffers.map((a,i)=>({bufferView:i,type:i===3?'SCALAR':'VEC3',count:i===3?a.length:a.length/3,componentType:i===3?5125:5126}));
  const bb=new Box3().setFromArray(buffers[0]);Object.assign(acc[0],{min:bb.min.toArray(),max:bb.max.toArray()});
  const d={asset:{version:'2.0',generator:'Sync 3D · Visage'},scene:0,scenes:[{nodes:[0]}],nodes:[{name:'Portrait',mesh:0}],
    meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:.024,roughnessFactor:.712}}],bufferViews:views,buffers:[{byteLength:size}],accessors:acc};
  const json=new TextEncoder().encode(JSON.stringify(d)),len=(json.length+3)&~3;
  const out=new Uint8Array(28+len+size),dv=new DataView(out.buffer);
  [0x46546c67,2,out.length,len,0x4e4f534a].forEach((a,i)=>dv.setUint32(4*i,a,true));
  out.fill(32,20,20+len);out.set(json,20);dv.setUint32(20+len,size,true);dv.setUint32(24+len,0x004e4942,true);
  buffers.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+len+views[i].byteOffset));
  return {buffer:out.buffer,rig:{bones,joints:new Uint16Array(j),weights:new Float32Array(w)}}
}
