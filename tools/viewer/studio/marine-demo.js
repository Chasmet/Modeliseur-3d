import {Box3,BufferAttribute,BufferGeometry,Color} from 'three';
const {sin,cos,sqrt,PI,abs}=Math;
const sides=[-1,1],ink=0x102541,white=0xfff8dd,gold=0xffb944;

// Each example is an ordinary unrigged indexed mesh. No part IDs or
// precomputed weights are passed from these fixtures to the skin fitter.
export function marineDemo(profile){
  const p=[],ix=[],rgb=[],colors=new Map();
  function add(x,y,z,c){
    if(!colors.has(c))colors.set(c,new Color(c));
    const {r,g,b}=colors.get(c);
    p.push(x,y,z);rgb.push(r,g,b)
  }
  function rings(count,n,reverse,make){
    const base=p.length/3,tri=(a,b,c)=>reverse?ix.push(a,c,b):ix.push(a,b,c);
    for(let i=0;i<count;i++)for(let j=0;j<n;j++)make(i,2*PI*j/n);
    const last=base+n*(count-1);
    for(let i=base;i<last;i+=n)for(let j=0;j<n;j++){
      const a=i+j,b=i+(j+1)%n;tri(a,b,a+n);tri(b,b+n,a+n)
    }
    for(let i=1;i<n-1;i++){tri(base,base+i+1,base+i);tri(last,last+i,last+i+1)}
  }
  // Loft through elliptic sections. Interpolate extra rings where the mesh
  // needs to bend and use the cross-section angle for countershading.
  function loft(axis,col,path,n=10,k=3){
    const u=(axis+1)%3,v=(axis+2)%3;
    rings(k*(path.length-1)+1,n,path[0][axis]>path[path.length-1][axis],(i,a)=>{
      const h=Math.min(path.length-2,Math.floor(i/k)),f=i/k-h,A=path[h],B=path[h+1];
      const pt=A.map((x,j)=>x+(B[j]-x)*f);
      pt[u]+=pt[3]*cos(a);pt[v]+=pt[4]*sin(a);
      add(pt[0],pt[1],pt[2],typeof col==='function'?col(pt,a,i/(k*(path.length-1))):col)
    })
  }
  const along=(col,path,n=12,k=4)=>loft(2,col,path,n,k);
  function oval(c,x,y,z,w,h,d,n=10){
    along(c,[-.99,-.75,-.39,0,.39,.75,.99].map(t=>[x,y,z+d*t,w*sqrt(1-t*t),h*sqrt(1-t*t)]),n,1)
  }
  function eye(s,x,y,z,r,shade=gold){
    oval(ink,s*x,y,z,r*.72,r,r);
    oval(shade,s*(x+.24*r),y,z+r*.25,r*.65,r*.82,r*.82);
    oval(ink,s*(x+.41*r),y,z+r*.40,r*.62,r*.63,r*.66);
    oval(0xffffff,s*(x+.87*r),y+.23*r,z+r*.65,.18*r,.18*r,.18*r,8)
  }
  if(profile==='octopus'){
    const coral=0xea4d3e,peach=0xff9a63,rose=0xb42759,tip=0xff754f;
    // Arms point radially away from the mouth, with the underside carrying
    // two alternating rows of suckers. The end of each arm curls upward.
    for(let j=0;j<8;j++){
      const theta=(j+.5)*PI/4;
      function arm(t,w=0,h=0){
        const r=.124+t*(.99+.04*sin(3*j)),a=theta+.16*sin(5*t+j);
        const y=.32-.23*sin(2.2*t)+(.04+.12*cos(j)**2)*t**5;
        return [r*sin(a)+w*cos(a),y+h,r*cos(a)-w*sin(a)]
      }
      rings(17,10,false,(i,a)=>{
        const t=i/16,w=.15*(1-t)**.81+.011;
        add(...arm(t,w*cos(a),w*sin(a)),sin(a)<-.45?peach:t>.72?tip:coral)
      });
      for(let i=2;i<16;i++){
        const t=i/16,r=.15*(1-t)**.81+.011,b=.32*r;
        oval(white,...arm(t,(i%2?.34:-.34)*r,-r*.91),b,b*.45,b,6)
      }
    }
    oval(coral,0,.459,.018,.371,.342,.368,16);
    loft(1,([,y],a)=>y>1.13?peach:sin(a)<-.6?rose:coral,
      [[0,.398,.0,.27,.25],[0,.69,-.042,.403,.395],[0,.928,-.106,.371,.358],[0,1.119,-.135,.24,.227],[0,1.203,-.14,.05,.052]],16);
    for(const s of sides){
      eye(s,.204,.544,.28,.138,0xffcf57);
      for(let i=0;i<5;i++)oval(peach,s*(.314-.09*(i/4)),.85+.149*sin(1.7*i),.065+.122*cos(i*2),.052,.053,.05,8)
    }
    along(rose,[[0,.401,.311,.091,.052],[0,.412,.402,.074,.08],[0,.405,.477,.057,.065]],10,1);
    oval(ink,0,.405,.477,.043,.05,.011)
  }else if(profile==='turtle'){
    const jade=0x409669,lime=0x92d56f,edge=0xe4c682,brown=0x4e4929;
    // Hard carapace, broad scutes and a pale ventral plastron.
    oval(edge,0,.035,-.08,.614,.218,.788,20);
    oval(brown,0,.12,-.08,.59,.276,.74,20);
    for(let k=-2;k<=2;k++){
      const t=k*.31;
      oval(k%2?0x808533:0x8c9837,0,.1+.262*sqrt(1-t*t),-.08+.74*t,.189,.061,.149,8)
    }
    for(const s of sides){
      for(let k=-2;k<=2;k++){
        const t=k*.32;
        oval(k%2?0x6f8026:0x61732c,s*.284*sqrt(1-t*t),.098+.225*sqrt(1-t*t),-.08+.74*t,.154,.058,.143,8)
      }
      const col=([x],a,t)=>sin(a)<-.4?lime:t>.82?0x2a704e:jade;
      loft(0,col,[[s*.34,.006,.316,.145,.165],[s*.544,-.012,.395,.101,.195],[s*.826,-.083,.327,.072,.191],[s*1.07,-.187,.165,.052,.142],[s*1.206,-.257,.01,.012,.024]],10,5);
      loft(0,col,[[s*.176,-.016,-.427,.126,.159],[s*.392,-.065,-.562,.083,.167],[s*.579,-.057,-.699,.049,.119],[s*.703,-.041,-.817,.015,.022]],10,6);
      for(let k=0;k<6;k++)oval(lime,s*(.604+.084*k),.054-.031*k,.458-.042*k,.04,.031,.048,8);
      for(let k=0;k<4;k++)oval(lime,s*(.435+.049*k),.01-.012*k,-.537-.068*k,.028,.021,.036,8)
    }
    along(jade,[[0,0,-.685,.117,.094],[0,.002,-.854,.071,.044],[0,-.005,-.986,.013,.012]]);
    along((p,a)=>sin(a)<-.3?edge:jade,[[0,.01,.36,.175,.162],[0,.036,.644,.144,.139],[0,.084,.783,.197,.173],[0,.094,.938,.208,.186],[0,.054,1.092,.106,.114],[0,.01,1.153,.047,.045]],14);
    for(const s of sides){
      eye(s,.166,.135,.978,.063,0xfdc451);
      oval(ink,s*.048,.085,1.104,.012,.012,.011);
      for(let i=0;i<3;i++)oval(lime,s*(.074+.042*i),.251-.025*i,.903-.052*i,.034,.019,.04,8)
    }
  }else{
    const fish=profile==='fish',whale=profile==='whale',shark=profile==='shark',serpent=profile==='leviath',dolphin=profile==='dolphin',mammal=dolphin||whale;
    if(!fish&&!mammal&&!serpent&&!shark)throw new Error('Choisis un exemple aquatique.');
    const skin=fish?0xff691c:whale?0x35588a:shark?0x497e9c:serpent?0x135e69:0x3099cf;
    const flank=fish?0xff9421:whale?0x547faf:shark?0x87b8c5:serpent?0x129d93:0x58c0dd;
    const trim=fish?ink:whale?0xc1def1:serpent?0xffb734:shark?0x244562:0x126795;
    const belly=serpent?0x8dffe1:fish?flank:0xe6f6f1;
    const body=fish?
      [[-.915,.084,.094],[-.762,.107,.166],[-.613,.157,.266],[-.398,.227,.373],[-.135,.257,.434],[.176,.252,.415],[.41,.214,.332],[.604,.156,.208],[.739,.084,.111],[.782,.034,.051]]:
      shark?
      [[-.941,.039,.065],[-.705,.091,.125],[-.438,.133,.178],[-.128,.192,.209],[.14,.224,.239],[.456,.242,.239],[.675,.209,.192],[.867,.153,.116],[1.028,.051,.041],[1.051,.012,.013]]:
      whale?
      [[-.95,.087,.074],[-.716,.124,.141],[-.53,.168,.188],[-.221,.218,.274],[.097,.286,.33],[.4,.336,.342],[.654,.341,.322],[.861,.294,.259],[1.034,.215,.193],[1.134,.114,.098],[1.154,.031,.036]]:
      dolphin?
      [[-.948,.054,.045],[-.703,.088,.106],[-.433,.121,.156],[-.14,.164,.199],[.162,.217,.227],[.459,.249,.236],[.624,.236,.227],[.755,.182,.164],[.807,.112,.094],[.842,.104,.082],[1.058,.061,.048],[1.092,.022,.021]]:
      [[-1.173,.03,.046],[-.938,.039,.077],[-.654,.078,.099],[-.35,.106,.126],[.013,.111,.14],[.244,.137,.151],[.551,.104,.107],[.768,.124,.113],[.942,.208,.176],[1.11,.178,.129],[1.303,.113,.087],[1.34,.037,.043]];
    const axis=z=>fish?0:serpent?.092*sin(4*z-2.25):whale?.027*cos(3*z):dolphin?.042*cos(3.2*z)-.08*Math.max(0,z-.77):.025*cos(4*z-1);
    along(([x,y,z],a)=>{
      if(fish){
        const band=Math.min(abs(z+.688)*1.61,abs(z+.138+.07*sin(a)),abs(z-.41+.047*sin(a)));
        if(band<.084)return white;
        if(band<.121)return ink
      }
      if((shark&&z>.67||serpent&&z>1.078)&&sin(a)<-.51)return ink;
      if(whale&&z>.445&&sin(a)<-.28&&sin(a)>-.43)return 0x30456f;
      if(whale&&z>.47&&sin(a)<-.5&&cos(a*16)>.95)return 0xb9cfe0;
      return sin(a)<-.42?belly:sin(a)<.33?flank:skin
    },body.map(([z,w,h])=>{
      const chin=shark?Math.max(0,Math.min(.052,(z-.46)*.26,(1.064-z)*.181)):
        serpent?Math.max(0,Math.min(.041,(z-.915)*.24,(1.33-z)*.197)):0;
      return [0,axis(z)+chin,z,w,h-chin]
    }),whale?32:16,7);
    if(shark||serpent){
      // A separate lower mandible lets the jaws part without stretching
      // the snout. The general fitter recognises the submental shell.
      const jaw=shark?
        [[0,-.099,.554,.136,.065],[0,-.122,.673,.176,.067],[0,-.092,.827,.138,.049],[0,-.082,.948,.071,.032],[0,-.071,.976,.028,.017]]:
        [[0,-.004,.925,.138,.064],[0,-.038,1.083,.146,.053],[0,-.041,1.193,.123,.044],[0,-.077,1.279,.091,.031],[0,-.078,1.305,.025,.013]];
      along((p,a)=>sin(a)>.28?ink:belly,jaw,14,4)
    }
    const [eyeX,eyeY,eyeZ,eyeR]=fish?[.164,.106,.524,.096]:shark?[.169,.041,.813,.042]:dolphin?[.183,.02,.699,.045]:whale?[.333,.009,.594,.039]:[.187,.102,1.034,.055];
    const tail=body[0][0],y=axis(tail);
    for(const s of sides){
      eye(s,eyeX,eyeY,eyeZ,eyeR,serpent?0x51fff2:gold);
      const fin=(p,a,t)=>t>.81?trim:cos(a)>.28?skin:flank;
      const flipper=whale?[[.234,-.048,.384,.099,.149],[.438,-.104,.213,.076,.148],[.588,-.133,.06,.05,.121],[.748,-.153,-.164,.047,.103],[.912,-.134,-.426,.018,.033]]:
        fish?[[.193,-.06,.269,.126,.057],[.265,-.067,.169,.165,.098],[.397,-.111,.085,.136,.14],[.477,-.15,-.045,.074,.066],[.502,-.174,-.135,.017,.024]]:
        [[.131,-.036,.409,.065,.132],[.248,-.046,.34,.044,.139],[.446,-.091,.219,.038,.112],[.623,-.144,.071,.024,.083],[.723,-.176,-.04,.008,.015]];
      loft(0,fin,flipper.map(([x,y,z,r,h])=>[s*x,y,z,r,h]),10,4);
      if(mammal){
        loft(0,(p,a,t)=>cos(a)<-.22?belly:t>.92?trim:skin,
          [[s*.007,y,tail-.038,.048,.118],[s*.158,y+.003,tail-.076,.038,.129],[s*.367,y+.033,tail-.173,.024,.094],[s*(whale?.605:.518),y+.063,tail-.312,.009,.012]],10,4)
      }else{
        const h=fish?.302:serpent?.397:shark&&s>0?.488:.303;
        loft(1,(p,a,t)=>fish&&t<.84?skin:t>.82?trim:flank,
          [[0,y+s*.002,tail-.049,.127,.066],[0,y+s*h*.36,tail-.086,.125,.043],[0,y+s*h*.743,tail-.18,.085,.025],[0,y+s*h,tail-(fish?.273:shark&&s>0?.401:.291),.018,.006]],10,4)
      }
      if(shark){
        for(let i=0;i<4;i++)oval(ink,s*.237,.004,.344+i*.034,.012,.081-i*.008,.009,6);

      }
      if(dolphin)for(let i=0;i<8;i++)oval(ink,s*(.126-.012*i),-.08,.795+.035*i,.021,.008,.033,6);
      if(serpent){
        loft(0,trim,[[s*.134,.156,1.013,.038,.062],[s*.219,.277,.821,.037,.056],[s*.292,.347,.687,.008,.008]]);
        for(let i=0;i<8;i++)oval(0x67f7de,s*(.108-.006*i),axis(.38-.169*i),.38-.169*i,.023,.023,.023,6)
      }
    }
    const h=fish?.552:serpent?.37:whale?.399:.502;
    const dorsal=fish?[[0,.279,.039,.38,.06],[0,.459,-.022,.295,.052],[0,.538,-.148,.168,.029],[0,.56,-.27,.049,.006]]:
      serpent?[[0,axis(0)-.027,-.015,.212,.048],[0,.104,-.091,.161,.044],[0,.254,-.189,.081,.027],[0,.299,-.235,.017,.007]]:
      [[0,h*.36,-.018,.235,.056],[0,h*.59,-.068,.173,.044],[0,h*.81,-.101,.079,.026],[0,h,-.188,.013,.006]];
    loft(1,(p,a,t)=>t>.81?trim:skin,dorsal,12,4);
    if(serpent)for(let i=0;i<11;i++){
      const z=.759-.168*i,y=axis(z);
      loft(1,(p,a,t)=>t>.6?trim:flank,[[0,y-.012,z,.087,.031],[0,y+.212,z-.071,.057,.027],[0,y+.278,z-.149,.009,.006]],8,2)
    }
  }
  return staticMesh(p,ix,rgb)
}

export function staticMesh(p,ix,rgb){
  const geom=new BufferGeometry();
  geom.setIndex(ix);geom.setAttribute('position',new BufferAttribute(new Float32Array(p),3));geom.computeVertexNormals();
  const data=[geom.attributes.position.array,geom.attributes.normal.array,new Float32Array(rgb),new Uint32Array(ix)];
  let size=0;
  const bufferViews=data.map((a,i)=>{
    const v={buffer:0,byteOffset:size,byteLength:a.byteLength,target:i===3?34963:34962};size+=a.byteLength;return v
  });
  const accessors=data.map((a,i)=>({bufferView:i,type:i===3?'SCALAR':'VEC3',count:i===3?a.length:a.length/3,componentType:i===3?5125:5126}));
  const bb=new Box3().setFromArray(data[0]);Object.assign(accessors[0],{min:bb.min.toArray(),max:bb.max.toArray()});
  const doc={asset:{version:'2.0',generator:'Modéliseur 3D'},scene:0,scenes:[{nodes:[0]}],nodes:[{name:'Corps',mesh:0}],
    meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:0,roughnessFactor:.56}}],bufferViews,buffers:[{byteLength:size}],accessors};
  const json=new TextEncoder().encode(JSON.stringify(doc)),len=(json.length+3)&~3;
  const out=new Uint8Array(28+len+size),dv=new DataView(out.buffer);
  [0x46546c67,2,out.length,len,0x4e4f534a].forEach((a,i)=>dv.setUint32(4*i,a,true));
  out.fill(32,20,20+len);out.set(json,20);dv.setUint32(20+len,size,true);dv.setUint32(24+len,0x004e4942,true);
  data.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+len+bufferViews[i].byteOffset));
  geom.dispose();
  return out.buffer
}
