import {Box3,BufferAttribute,BufferGeometry,Color} from 'three';

// Static, self-contained models. They use the same automatic skinning path
// as an unrigged file from the phone. +Y up, +Z forward.
export function animalDemo(profile){
  if(!['quad','beast','bird','dragon'].includes(profile))throw new Error('Choisis un exemple animal.');
  const dragon=profile==='dragon',beast=profile==='beast',bird=profile==='bird';
  const p=[],ix=[],rgb=[];
  const snow=0xfff1d0,ink=0x202136,amber=0xffb321,teal=0x22e7cf;
  const fur=bird?0x127aed:dragon?0x168781:beast?0x45478e:0xf46d1b;
  const dark=bird?0x162e71:dragon?0x123958:beast?0x282056:0x833022;
  const trim=bird?0x3cdaff:dragon?0xffac37:beast?0x57f7e0:snow;
  const sides=[-1,1];
  // Loft elliptic cross sections, keeping each section indexed. The two
  // radii are along XY for Z lofts, ZX for Y lofts and YZ for X lofts.
  function loft(axis,col,sections,n=10){
    const u=(axis+1)%3,v=(axis+2)%3,base=p.length/3,forward=sections[sections.length-1][axis]>sections[0][axis];
    const tri=(a,b,c)=>forward?ix.push(a,b,c):ix.push(a,c,b);
    for(const [x,y,z,r,h,tint=col] of sections){
      const color=new Color(tint);
      for(let j=0;j<n;j++){
        const a=2*Math.PI*j/n,point=[x,y,z];
        point[u]+=r*Math.cos(a);point[v]+=h*Math.sin(a);
        p.push(...point);rgb.push(color.r,color.g,color.b)
      }
    }
    const last=base+n*(sections.length-1);
    for(let i=base;i<last;i+=n)for(let j=0;j<n;j++){
      const a=i+j,b=i+(j+1)%n;
      tri(a,b,a+n);tri(b,b+n,a+n)
    }
    for(let i=1;i<n-1;i++){tri(base,base+i+1,base+i);tri(last,last+i,last+i+1)}
  }
  const along=(col,...rings)=>loft(2,col,rings,12);
  const up=(col,...rings)=>loft(1,col,rings,8);
  const wing=(col,...rings)=>loft(0,col,rings,8);
  function oval(col,x,y,z,w,h,d){
    loft(2,col,[-.98,-.73,0,.73,.98].map(t=>[x,y,z+d*t,w*Math.sqrt(1-t*t),h*Math.sqrt(1-t*t)]),10)
  }
  if(bird){
    along(fur,[0,.77,-.66,.08,.07,dark],[0,.66,-.32,.23,.19],[0,.63,.03,.325,.31],[0,.67,.29,.28,.30],[0,.83,.48,.21,.23],[0,.90,.60,.09,.08]);
    oval(snow,0,.592,.272,.251,.224,.252);
    oval(fur,0,.977,.439,.276,.265,.279);
    along(amber,[0,.965,.624,.154,.103],[0,.964,.745,.125,.076],[0,.926,.953,.012,.009,0xe05b11]);
    for(let k=-2;k<=2;k++)along(k%2?dark:fur,[k*.041,.69,-.38,.074,.04],[k*.114,.73,-.84,.086,.045],[k*.124,.756,-1.118+.066*Math.abs(k),.03,.014,trim]);
    for(const s of sides){
      const x=s*.133;
      up(amber,[x,.04,.031,.033,.031],[x,.21,-.03,.039,.037],[x,.43,.015,.048,.045]);
      oval(fur,x,.408,.012,.1,.132,.093);
      for(const k of [-1,0,1])along(amber,[x,.045,-.094,.018,.02],[x,.035,.038,.036,.035],[x+.061*k,.023,.20-.033*Math.abs(k),.016,.016]);
      oval(dark,.204*s,1.010,.553,.081,.082,.084);
      oval(ink,.211*s,1.015,.582,.074,.070,.072);
      oval(0xffffff,.244*s,1.037,.632,.02,.02,.02);
      oval(trim,.218*s,.899,.568,.046,.031,.045);
      along(fur,[.102*s,1.16,.386,.088,.048],[.127*s,1.20,.236,.065,.060],[.153*s,1.266,.057,.006,.006,trim]);
      wing(fur,[s*.165,.757,.019,.137,.244],[s*.57,.80,.018,.116,.287],[s*.954,.867,.079,.084,.257],[s*1.323,.896,.094,.035,.108]);
      for(let k=0;k<8;k++){
        const x0=.244+.128*k;
        wing(k%2?0x21448e:dark,[s*x0,.727+.016*k,.065,.044,.085],[s*(x0+.25),.744+.014*k,-.234+.031*k,.05,.143],[s*(x0+.41+.027*k),.77+.02*k,-.606+.071*k,.019,.035,k>4?trim:fur]);
      }
      wing(trim,[s*.30,.818,.211,.047,.049],[s*.672,.860,.215,.059,.073],[s*1.16,.917,.154,.012,.018]);
      for(let k=0;k<5;k++)wing(0x1699ff,[s*(.325+.139*k),.842+.018*k,.053,.044,.076],[s*(.488+.147*k),.867+.014*k,-.167,.037,.103],[s*(.598+.162*k),.844+.013*k,-.338+.025*k,.005,.009,trim]);
    }
  }else{
    const paw=dragon?.26:beast?.25:.212,tip=dragon?amber:beast?teal:ink;
    along(fur,[0,.91,-.794,.145,.143,dark],[0,.886,-.572,.322,.346],[0,.893,-.196,.288,.245],[0,.87,.231,.311,.329],[0,.899,.516,.35,.37],[0,.966,.747,.232,.262],[0,1.08,.842,.128,.145]);
    up(fur,[0,.804,.534,.211,.25],[0,1.046,.586,.291,.302],[0,1.296,.822,.247,.245],[0,1.405,.894,.184,.198]);
    up(dragon?0xffcc79:beast?0xac9bea:snow,[0,.645,.704,.023,.035],[0,.92,.757,.144,.211],[0,1.126,.845,.154,.241],[0,1.232,.975,.088,.197]);
    oval(fur,0,1.347,.916,.365,.303,.314);
    const snout=dragon?1.528:beast?1.295:1.381;
    along(dragon?0xffcd85:snow,[0,1.248,1.015,.282,.15],[0,1.256,1.182,.222,.123],[0,1.26,dragon?snout-.016:snout,dragon?.142:.064,.054]);
    along(fur,[0,1.354,1.107,.194,.121],[0,1.334,1.23,.154,.092],[0,1.306,snout,dragon?.15:.054,.044]);
    if(!dragon)oval(ink,0,1.305,snout,.081,.063,.052);
    for(const s of sides){
      for(const b of sides){
        const x=s*paw,z=.535*b;
        up(dark,[x,.061,z,.069,.069,ink],[x,.219,z-.027,.075,.075,ink],[x,.405,z-.02,.088,.082,dark],
          [x,.574,z-.05*b,.114,.105,fur],[x,.754,z-.006,.159,.131,fur],[x,.928,z-.028,.166,.124,fur],[x,1.082,z-.052,.094,.066,fur]);
        oval(ink,x,.086,z+.04,.099,.09,.143);
        if(beast||dragon)for(let i=-1;i<=1;i++)oval(tip,x+.057*i,.06,z+.146,.033,.031,.059);
        if(beast)oval(teal,x,.324,z-.02,.091,.028,.092);
      }
      if(!dragon)oval(snow,s*.181,1.219,1.116,.136,.075,.117);
      if(beast)wing(0x9e8cff,[s*.113,1.49,1.144,.012,.009],[s*.179,1.51,1.127,.019,.017],[s*.245,1.512,1.066,.007,.01]);
      oval(ink,s*.182,1.406,1.159,.062,.074,.053);
      oval(dragon?amber:beast?teal:0x9b4113,s*.182,1.40,1.179,.049,.054,.042);
      oval(ink,s*.183,1.408,1.189,.031,.047,.037);
      oval(0xffffff,s*.197,1.433,1.215,.014,.017,.014);
      if(dragon){
        oval(dark,s*.076,1.342,1.496,.028,.019,.026);
        wing(0x38bbaa,[s*.115,1.466,1.159,.006,.009],[s*.185,1.498,1.125,.023,.023],[s*.255,1.507,1.076,.007,.01]);
        up(snow,[s*.176,1.488,.814,.099,.097],[s*.259,1.661,.666,.072,.062],[s*.322,1.788,.391,.008,.01,amber]);
        wing(fur,[s*.23,1.367,.877,.132,.131],[s*.445,1.455,.683,.095,.082],[s*.536,1.532,.503,.009,.009,dark]);
      }else{
        const h=beast?1.714:1.846;
        up(fur,[s*.2,1.463,.89,.103,.155],[s*.23,1.603,.882,.092,.134],[s*.288,h-.064,.843,.051,.056,dark],[s*.303,h,.843,.009,.009,ink]);
        if(beast)up(teal,[s*.242,1.557,.969,.022,.081],[s*.261,1.608,.956,.023,.063],[s*.29,1.675,.886,.008,.009]);
        else up(0xffae80,[s*.23,1.566,.973,.024,.087],[s*.251,1.633,.966,.018,.065],[s*.289,h-.065,.893,.009,.009]);
      }
      if(beast){
        for(let i=0;i<5;i++){
          const y=.910+i*.125;
          wing(i%2?0x9369e6:dark,[.12*s,y,.608,.151,.22],[.36*s,y,.52,.118,.181],[.438*s,y+.048,.279,.008,.012,teal])
        }
        for(let i=0;i<4;i++)up(0x252044,[s*.28,.836,-.445+i*.213,.012,.020],[s*.297,.993,-.422+i*.213,.055,.033],[s*.222,1.108,-.394+i*.213,.051,.026]);
      }
      if(dragon){
        wing(dark,[s*.19,1.104,.219,.098,.117],[s*.718,1.376,.337,.09,.101],[s*1.216,1.412,.36,.069,.079],[s*2.15,1.14,-.121,.013,.012]);
        wing(0x1bc8af,[s*.173,1.089,.046,.065,.252],[s*.643,1.31,-.076,.071,.466],[s*.737,1.325,-.18,.065,.538],[s*.923,1.336,-.031,.055,.416],[s*1.291,1.364,-.149,.049,.531],[s*1.521,1.32,-.075,.046,.37],[s*1.82,1.224,-.215,.033,.368],[s*2.164,1.134,-.124,.01,.01]);
        for(const [x,y,z] of [[.737,1.325,-.715],[1.291,1.364,-.682],[1.82,1.224,-.57]])along(dark,[s*.845,1.385,.351,.062,.058],[s*(x+.847)/2,(y+1.385)/2,(z+.351)/2,.041,.046],[s*x,y,z,.017,.021,amber]);
      }
    }
    if(dragon){
      along(fur,[0,.888,-.607,.198,.176],[0,.753,-1.034,.157,.151],[0,.64,-1.403,.101,.102],[0,.69,-1.756,.081,.083],[0,.827,-2.059,.024,.027,amber]);
      for(let i=0;i<8;i++){
        const z=.873-.243*i,y=[1.57,1.42,1.184,1.101,1.074,1.135,1.155,.978][i];
        up(amber,[0,y-.06,z,.113,.068],[0,y+.031,z,.094,.055],[0,y+.174,z-.138,.01,.01,0xff682f]);
      }
    }else if(beast){
      along(dark,[0,.887,-.662,.123,.119],[0,.813,-1.023,.074,.075],[0,.843,-1.368,.055,.055],[0,1.103,-1.644,.063,.061],[0,1.183,-1.72,.133,.122,teal],[0,1.292,-1.882,.022,.02,teal]);
      oval(teal,0,1.557,1.101,.061,.071,.053);
    }else{
      along(fur,[0,.896,-.61,.111,.111],[0,.744,-1.036,.15,.168],[0,.771,-1.287,.193,.213],[0,.912,-1.52,.184,.207],[0,.922,-1.536,.183,.208,snow],[0,1.13,-1.762,.136,.128,snow],[0,1.267,-1.916,.008,.015,snow])
    }
  }
  const geom=new BufferGeometry();
  geom.setAttribute('position',new BufferAttribute(new Float32Array(p),3));
  geom.setIndex(ix);geom.computeVertexNormals();
  const buffers=[geom.attributes.position.array,geom.attributes.normal.array,new Float32Array(rgb),new Uint32Array(ix)];
  const views=[];let size=0;
  for(const a of buffers){views.push({buffer:0,byteOffset:size,byteLength:a.byteLength});size+=a.byteLength}
  const acc=buffers.map((a,i)=>({bufferView:i,type:i===3?'SCALAR':'VEC3',count:i===3?a.length:a.length/3,componentType:i===3?5125:5126}));
  const bb=new Box3().setFromArray(buffers[0]);Object.assign(acc[0],{min:bb.min.toArray(),max:bb.max.toArray()});
  const d={asset:{version:'2.0',generator:'Modéliseur 3D'},scene:0,scenes:[{nodes:[0]}],nodes:[{name:'Corps',mesh:0}],
    meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:0,roughnessFactor:.72}}],bufferViews:views,buffers:[{byteLength:size}],accessors:acc};
  const json=new TextEncoder().encode(JSON.stringify(d)),len=(json.length+3)&~3;
  const out=new Uint8Array(28+len+size),dv=new DataView(out.buffer);
  [0x46546c67,2,out.length,len,0x4e4f534a].forEach((a,i)=>dv.setUint32(4*i,a,true));
  out.fill(32,20,20+len);out.set(json,20);dv.setUint32(20+len,size,true);dv.setUint32(24+len,0x004e4942,true);
  buffers.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+len+views[i].byteOffset));
  geom.dispose();
  return out.buffer
}
