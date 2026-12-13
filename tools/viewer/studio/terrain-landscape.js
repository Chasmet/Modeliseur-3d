import * as T from 'three';
const {sin,cos,PI}=Math,TAU=2*PI;
const {min}=Math;
const navy=0x203744,cream=0xfff3d9,gold=0xffa636,coral=0xe45a36,lagoon=0x22b698;
const walnut=0x814631,oat=0xd88e4e,cedar=0xab6746,stone=0xaf7260;
const grass=0x86bd70,pine=0x246e59,road=0x445462;
const up=new T.Vector3(0,1,0),triangle=new T.Vector3();
// Per-colour instancing keeps the number of GPU submissions independent
// of the number of slats, trail markings, leaves and rock faces.
function batcher(root){
  const kinds={},tmp=new T.Object3D();
  const geometry={
    box:()=>new T.BoxGeometry(),
    pole:()=>new T.CylinderGeometry(1,1,1,6),
    cone:()=>new T.ConeGeometry(1,1,6),
    orb:()=>new T.IcosahedronGeometry(1),
    pebble:()=>new T.DodecahedronGeometry(1),
    disc:()=>new T.CylinderGeometry(1,1,1,28),
    loop:()=>new T.TorusGeometry(1,.044,5,28),
    stem:()=>new T.CylinderGeometry(.6,1,1,7)
  };
  function add(shape,c,x,y,z,w,h,d,yaw=0,tilt=0,bank=0){
    tmp.position.set(x,y,z);
    if(yaw?.isQuaternion)tmp.quaternion.copy(yaw);else tmp.rotation.set(tilt,yaw,bank,'YXZ');
    tmp.scale.set(w,h,d);tmp.updateMatrix();
    (kinds[shape]??=[]).push([tmp.matrix.clone(),new T.Color(c)])
  }
  const box=(...args)=>add('box',...args);
  function bar(c,r,x1,y1,z1,x2,y2,z2){
    triangle.set(x2-x1,y2-y1,z2-z1);
    const length=triangle.length();
    const rot=new T.Quaternion().setFromUnitVectors(up,triangle.normalize());
    add('pole',c,(x1+x2)/2,(y1+y2)/2,(z1+z2)/2,r,length,r,rot)
  }
  function finish(){
    const material=new T.MeshLambertMaterial({flatShading:true});
    for(const [kind,items] of Object.entries(kinds)){
      const mesh=new T.InstancedMesh(geometry[kind](),material,items.length);
      items.forEach(([matrix,color],i)=>{mesh.setMatrixAt(i,matrix);mesh.setColorAt(i,color)});
      mesh.name='Parcours / '+kind;
      mesh.computeBoundingSphere();root.add(mesh)
    }
  }
  return {add,box,bar,finish}
}
function groundMesh(root){
  const pts=[],colors=[];
  function tri(c,a,b,d){
    const t=new T.Color(c);
    pts.push(...a,...b,...d);
    for(let i=0;i<3;i++)colors.push(t.r,t.g,t.b)
  }
  function plane(c,x1,z1,x2,z2,y=0){
    if(x2<=x1||z2<=z1)return;
    const a=[x1,y,z1],b=[x2,y,z1],d=[x1,y,z2],e=[x2,y,z2];
    tri(c,a,d,b);tri(c,d,e,b)
  }
  function grid(x1,z1,x2,z2,step,hue,height){
    for(let z=z1;z<z2;z+=step)for(let x=x1;x<x2;x+=step){
      const x3=min(x2,x+step),z3=min(z2,z+step);
      const a=[x,height(x,z),z],b=[x3,height(x3,z),z],d=[x,height(x,z3),z3],e=[x3,height(x3,z3),z3];
      tri(hue(x,z),a,d,b);tri(hue(x3,z3),d,e,b)
    }
  }
  function finish(){
    const g=new T.BufferGeometry();
    g.setAttribute('position',new T.Float32BufferAttribute(pts,3));
    g.setAttribute('color',new T.Float32BufferAttribute(colors,3));
    g.computeVertexNormals();
    const mesh=new T.Mesh(g,new T.MeshLambertMaterial({vertexColors:true,flatShading:true}));
    mesh.name='Relief et fonds marins';root.add(mesh)
  }
  return {grid,plane,tri,finish}
}
// All signs share a 1024 px texture. No DOM is required for numerical tests.
function panels(root,box,bar){
  const boards=[];
  function sign(x,z,text,color=lagoon,angle=0,y=1.5,width=2.15){
    const v=Math.sin(angle),w=Math.cos(angle);
    const height=width/4;
    bar(navy,.058,x,.02,z,x,y,z);
    box(navy,x,y,z,width+.07,height+.07,.096,angle);
    box(color,x+w*width*.47,y,z-v*width*.47,.11,height+.09,.112,angle);
    boards.push({x:x+v*.051,y,z:z+w*.051,text,color,angle,width,height})
  }
  function finish(){
    if(typeof document==='undefined')return;
    const canvas=document.createElement('canvas');
    const ctx=canvas.getContext('2d');if(!ctx)return;
    const n=4,h=256,w=h/4;
    canvas.width=n*h;canvas.height=2**Math.ceil(Math.log2(w*Math.ceil(boards.length/n)));
    ctx.fillStyle='#153646';ctx.fillRect(0,0,canvas.width,canvas.height);
    const positions=[],uv=[],indices=[];
    boards.forEach(({x,y,z,text,color,angle,width,height},i)=>{
      const x0=i%n*h,y0=Math.floor(i/n)*w;
      ctx.fillStyle='#fffcf0';ctx.font='700 31px sans-serif';ctx.textAlign='center';ctx.textBaseline='middle';
      ctx.fillText(text,x0+h/2-5,y0+w/2+1,h-34);
      ctx.fillStyle='#'+color.toString(16).padStart(6,'0');
      ctx.fillRect(x0+h-11,y0+3,8,w-6);
      for(const [a,b] of [[0,0],[1,0],[1,1],[0,1]]){
        positions.push(x+(a-.5)*width*cos(angle),y+(b-.5)*height,z-(a-.5)*width*sin(angle));
        uv.push((x0+2+a*(h-4))/canvas.width,1-(y0+2+(1-b)*(w-4))/canvas.height)
      }
      const m=i*4;
      indices.push(m,m+1,m+2,m,m+2,m+3)
    });
    const map=new T.CanvasTexture(canvas);map.colorSpace=T.SRGBColorSpace;
    const g=new T.BufferGeometry();
    g.setAttribute('position',new T.Float32BufferAttribute(positions,3));
    g.setAttribute('uv',new T.Float32BufferAttribute(uv,2));g.setIndex(indices);
    const mat=new T.MeshBasicMaterial({map});
    mat.addEventListener('dispose',()=>map.dispose());
    const mesh=new T.Mesh(g,mat);mesh.name='Panneaux directionnels';root.add(mesh)
  }
  return {sign,finish}
}
function surface(root){
  const time={value:0},focus={value:new T.Vector2()};
  const material=new T.ShaderMaterial({
    uniforms:{time,focus},transparent:true,side:T.DoubleSide,depthWrite:false,
    vertexShader:`
      uniform float time;
      uniform vec2 focus;
      varying vec4 pigment;
      varying vec2 xz;
      void main(){
        vec3 p=(modelMatrix*vec4(position,1.)).xyz;
        xz=p.xz;
        vec3 k=vec3(dot(xz,vec2(.91,.42))+1.76*time,
                    dot(xz,vec2(1.59,-1.37))-1.22*time,
                    dot(xz,vec2(.71,-.67))+1.44*time);
        vec3 amp=vec3(.024,.012,.014);
        p.y+=dot(amp,sin(k));
        vec3 d=amp*cos(k);
        vec3 n=normalize(vec3(-dot(d,vec3(.91,1.59,.71)),1.,-dot(d,vec3(.42,-1.37,-.67))));
        vec3 v=normalize(cameraPosition-p);
        float line=1.-clamp(abs(dot(v,n)),0.,1.);
        float sheen=pow(max(dot(n,normalize(v+normalize(vec3(-.25,.84,-1.)))),0.),250.);
        vec3 blue=mix(vec3(.036,.58,.68),vec3(.056,.38,.55),.42+4.8*n.z);
        blue=mix(blue,vec3(.41,.78,.85),pow(line,2.1))+.65*sheen;
        float show=smoothstep(.35,2.8,distance(focus,p.xz));
        pigment=vec4(blue,mix(.32,.68+.23*line,show));
        gl_Position=projectionMatrix*viewMatrix*vec4(p,1.);
      }`,
    fragmentShader:`
      uniform float time;
      varying vec4 pigment;
      varying vec2 xz;
      void main(){
        float z=xz.y*13.+sin(xz.x*3.+time)+time*2.7;
        float ridge=sin(z)+sin(4.5*xz.x-xz.y*9.-1.4*time);
        float glint=smoothstep(1.52,2.,ridge)*(1.-smoothstep(.5,1.8,fwidth(z)));
        gl_FragColor=vec4(pigment.rgb+glint*vec3(.15,.16,.12),pigment.a);
      }`
  });
  for(const [x,z,w,h,n,m] of [[53,0,70,176,51,109],[1.5,-59,33,8,36,9]]){
    const mesh=new T.Mesh(new T.PlaneGeometry(w,h,n,m),material);
    mesh.name='Lagon';mesh.position.set(x,0,z);mesh.rotation.x=-PI/2;mesh.renderOrder=1;root.add(mesh)
  }
  return (t,p)=>{time.value=t;if(p)focus.value.set(p.x,p.z)}
}
function lighting(scene){
  scene.background=new T.Color(0xbde6f6);
  const air=new T.FogExp2(0xc0e5e9,.0128),sub=new T.FogExp2(0x196c7e,.059);
  const sun=new T.DirectionalLight(0xffefd2,2.36);
  sun.position.set(-25,38,19);
  scene.add(sun,new T.HemisphereLight(0xfffdf5,0xaecfde,1.85));
  const sky=new T.Mesh(new T.SphereGeometry(218,32,14),new T.ShaderMaterial({
    side:T.BackSide,depthWrite:false,
    vertexShader:'varying vec3 ray;void main(){ray=position;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
    fragmentShader:'varying vec3 ray;void main(){float h=clamp(normalize(ray).y*2.5,0.,1.);gl_FragColor=vec4(mix(vec3(.83,.956,.97),vec3(.18,.56,.88),pow(h,.68)),1.);}'
  }));
  scene.add(sky);
  return submerged=>{
    scene.fog=submerged?sub:air;
    scene.background.setHex(submerged?0x196c7e:0xbde6f6);sky.visible=!submerged
  }
}
function bridge(root,bridgeY,box,bar){
  // The ropes and deck share the same sag function as the footprint solver.
  for(const z of [-54,-64])for(const x of [-1.12,1.12]){
    bar(walnut,.13,x,-.16,z,x,2.16,z);
    box(gold,x,1.96,z,.29,.12,.29)
  }
  const slats=25;
  const g=new T.BoxGeometry(),m=new T.MeshLambertMaterial();
  const pieces=new T.InstancedMesh(g,m,slats*3+12);
  const t=new T.Object3D();pieces.frustumCulled=false;
  pieces.name='Pont suspendu';pieces.instanceMatrix.setUsage(T.DynamicDrawUsage);
  root.add(pieces);
  for(let i=0;i<pieces.count;i++)pieces.setColorAt(i,new T.Color(i%3===0&&i<slats*3?(i%2?cedar:oat):walnut));
  function set(i,x,y,z,w,h,d,angle=0){
    t.position.set(x,y,z);t.rotation.x=angle;t.scale.set(w,h,d);t.updateMatrix();
    pieces.setMatrixAt(i,t.matrix)
  }
  return time=>{
    let n=0;
    for(let i=0;i<slats;i++){
      const z=-54-(i+.5)*.4,lo=bridgeY(z+.2,time),hi=bridgeY(z-.2,time);
      const a=Math.atan2(hi-lo,.4),y=(lo+hi)/2;
      set(n++,0,y-.046,z,2.29,.092,.381,a);
      for(const x of [-1.12,1.12])set(n++,x,y+1.05,z,.062,.062,.427,a)
    }
    for(let i=1;i<=6;i++){
      const z=-54-i*10/7;
      for(const x of [-1.12,1.12])set(n++,x,bridgeY(z,time)+.5,z,.047,1.12,.047)
    }
    pieces.instanceMatrix.needsUpdate=true
  }
}
function moving(root,ferry,vine){
  const deck=new T.Group(),swing=new T.Group();
  root.add(deck,swing);deck.name='Navette';swing.name='Liane';
  swing.position.set(vine.x,vine.h,vine.z);
  const platform=batcher(deck),rope=batcher(swing);
  platform.box(navy,0,-.17,0,ferry.width-.04,.31,ferry.length);
  platform.box(0x228984,0,-.03,0,ferry.width-.3,.06,ferry.length-.19);
  for(let j=-4;j<=4;j++)for(const k of [-1,1]){
    platform.box(j%2?gold:cream,j*.385,-.004,k*(ferry.length/2-.08),.373,.017,.14)
  }
  for(const i of [-1,1])platform.box(cream,i*.19,.01,0,.49,.024,.094,-i*.63);
  const L=vine.length;
  rope.bar(0x5c682f,.052,0,0,0,0,-L,0);
  rope.bar(0xf8ba45,.075,-.12,-L,0,.12,-L,0);
  for(let j=0;j<7;j++){
    const x=(j%2?1:-1)*.081;
    rope.add('orb',j%3?pine:0x84a846,x,-j*.39-.27,0,.08,.19,.075,0,0,-Math.sign(x)*.84)
  }
  platform.finish();rope.finish();
  return {deck,swing}
}
function track({box,bar,add},mesh,sign){
  const half=3.85,R=9;
  for(const x of [6.2,-63]){
    box(road,x,-.093,-5.5,2*half,.21,117);
    for(const dir of [-1,1]){
      box(cream,x+dir*3.59,.019,-5.5,.075,.014,117);
      for(let i=0;i<78;i++)box(i%2?coral:cream,x+dir*3.79,.019,-63.25+1.5*i,.158,.018,1.49)
    }
    for(let i=0;i<29;i++)box(cream,x,.019,-62+4*i,.074,.018,1.4)
  }
  for(const z of [-73,62]){
    box(road,-28.4,-.093,z,51.2,.21,half*2);
    for(const dir of [-1,1])box(cream,-28.4,.019,z+dir*3.59,51.2,.014,.075);
    for(let i=0;i<13;i++)box(cream,-52+4*i,.019,z,1.4,.018,.074)
  }
  for(const [x,z,start] of [[-2.8,-64,-PI/2],[-2.8,53,0],[-54,53,PI/2],[-54,-64,PI]]){
    const p=(a,r,y)=>[x+cos(a)*r,y,z+sin(a)*r];
    for(let j=0;j<20;j++){
      const a=start+PI*j/40,b=start+PI*(j+1)/40;
      for(const [r1,r2,c,y] of [[R-half,R+half,road,.012],[R-3.63,R-3.56,cream,.019],[R+3.56,R+3.63,cream,.019]]){
        mesh.tri(c,p(a,r1,y),p(b,r1,y),p(b,r2,y));
        mesh.tri(c,p(a,r1,y),p(b,r2,y),p(a,r2,y))
      }
    }
  }
  for(const s of [-1,1]){
    const x=6.2+4.25*s;
    box(navy,x,2.4,-36,.34,4.8,.34);box(coral,x,2.1,-36,.37,1.7,.37);
    for(let i=0;i<21;i++)box((i+(s+1)/2)%2?cream:navy,2.61+i*.36,.03,-36+s*.18,.36,.025,.36)
  }
  box(navy,6.2,4.65,-36,8.94,.58,.36);
  for(let i=0;i<24;i++)box(i%2?coral:gold,2.18+i*.3496,4.65,-36,.23,.26,.38);
  sign(11.9,-11,'Circuit',coral,-.41);
  // Raised road bridge and paired lane barriers at the river.
  box(0x677a7c,6.2,-.44,-59,7.69,.67,8.04);
  for(const x of [2.41,9.99]){
    box(0xa6c0b9,x,.56,-59,.12,.19,8.25);
    for(let i=0;i<=6;i++)box(navy,x,.24,-55-i*1.34,.12,.58,.13);
    for(const z of [-56.7,-61.3])bar(0x747679,.34,x,-6,z,x,0,z)
  }
  // Bush airstrip, landing pad and flight course.
  box(0x586673,-22,-.07,-17,9.4,.16,99);
  for(const s of [-1,1]){
    box(cream,-22+s*4.4,.018,-17,.085,.014,99);
    for(const z of [-62,26]){
      for(let k=1;k<=5;k++)box(cream,-22+s*.7*k,.02,z,.38,.014,4.5)
    }
    for(let i=0;i<17;i++)add('pole',0xffda76,-22+s*4.78,.11,-65+6*i,.089,.22,.089)
  }
  for(let i=0;i<13;i++)box(cream,-22,.022,-57+6.6*i,.14,.017,3.8);
  add('disc',navy,-32,-.082,-5,4.5,.18,4.5);
  add('disc',cream,-32,.014,-5,3.55,.018,3.55);
  add('disc',0x397d78,-32,.03,-5,3.31,.026,3.31);
  for(const s of [-1,1])box(cream,-32+s,.048,-5,.44,.018,3.7);
  box(cream,-32,.048,-5,1.93,.018,.44);
  sign(-16,-11,'Piste  01',coral,.25);
  for(let i=0;i<8;i++){
    const x=-9+3.8*sin(i*.92),z=-16-i*8.15,y=6.8+1.4*sin(i*1.47)+i*.55;
    add('loop',i%2?gold:0x55e6c6,x,y,z,2.28,2.28,2.28);
    add('orb',cream,x,y+2.28,z,.18,.18,.18)
  }
}
function earth(m,b,cfg,rand){
  const {hills,bed,gap,ferry}=cfg;
  const {plane,grid}=m;
  // Flat cells stop exactly at the edges of the ravine, water and shuttle.
  const w=ferry.width/2;
  for(const [x1,z1,x2,z2] of [
    [-88,-88,-57,88],[-57,-88,-31,-21],[-57,21,-31,88],[-31,-88,-15,88],
    [-15,-88,18,-63],[-15,-55,-w,88],[w,-55,18,88],
    [-w,-55,w,ferry.z-ferry.depth*.5],[-w,ferry.z+ferry.depth*.5,w,gap.z-gap.depth*.5],
    [-w,gap.z+gap.depth*.5,w,88]
  ])plane(grass,x1,z1,x2,z2);
  const moss=[0x8db769,0x86b268,0x97be75,0x72a45c,0x9cbc6b];
  grid(-57,-21,-31,21,1,()=>moss[Math.floor(rand()*moss.length)],hills);
  grid(18,-88,88,88,4,()=>rand()>.42?0x4d958c:0x569b94,bed);
  grid(-15,-63,18,-55,2,()=>0x44877c,bed);
  const {box,bar,add}=b;
  for(const [z1,z2] of [[-88,-63],[-55,88]]){
    box(0xc39570,17.94,-6,(z1+z2)/2,.12,11.98,z2-z1);
    box(0xe5c18b,16.3,-.08,(z1+z2)/2,3.4,.17,z2-z1);
    for(let j=0;j<18;j++){
      const z=z1+(z2-z1)*rand();
      if(Math.abs(z+6)<4)continue;
      add('pebble',0x659389,17.41,-.49,z,.75,.9,.91,rand()*TAU)
    }
  }
  for(const z of [-55,-63]){
    box(0x8a7064,1.5,-4,z,33,7.98,.06)
  }
  box(0x887663,-15,-3,-59,.3,6,8);
  box(0x54817f,17.94,-8,-59,.13,4,8);
  // The river begins below a stepped hillside and flows into the lagoon.
  for(let i=0;i<10;i++){
    add('orb',i%2?0x638278:0x7d9084,-15.86,1,-62.6+i*.8,1.3,1.45+rand(),1.42,rand());
    bar(i%2?0x6abbd3:0x83d6cc,.33,-14.91,2.26,-62.2+i*.73,-14.23,.12,-62.2+i*.73);
    add('orb',0xd7f7e6,-14,.046,-62.3+i*.72,.87,.17,.55)
  }
  // Layered horizon and a scattered, low-poly reef.
  for(let i=0;i<52;i++){
    const a=TAU*i/52,r=94+rand()*11,x=cos(a)*r,z=sin(a)*r,h=9+rand()*25;
    add('cone',i%2?0x526e7f:0x63848c,x,h*.35-2,z,12,h,14,a);
    if(i%3===0)add('cone',0xf3f4ea,x,h*.724-1.94,z,3.12,.259*h,3.64,a);
    if(i%2===0)add('orb',0xfffffd,x*.82,19.5+rand()*15,z*.84,9.3,1.8,4,a)
  }
  const reef=[0xff936e,0xefa348,0xe07282,0xdf9273,0x60b5a9];
  for(let i=0;i<147;i++){
    const x=20+rand()*61,z=rand()*156-78,y=bed(x,z),r=.72+rand()*1.28;
    add('orb',i%2?0x367b76:0x2d6872,x,y-.22,z,1.4*r,.83*r,r,rand()*TAU);
    if(i%3===0){
      const color=reef[i%reef.length];
      for(let j=-1;j<=1;j++){
        bar(color,.116,x,y+.55*r,z,x+j*.78,y+1.3*r,z+.18*j);
        bar(color,.085,x+j*.78,y+1.3*r,z+.18*j,x+j*.81,y+1.3*r+rand()*.84,z+.18*j)
      }
    }else{
      add('cone',0x60ae79,x+.4,y+r,z,.38,r*1.67,.24,rand(),.32)
    }
  }
  for(let i=0;i<9;i++){
    const z=-4-i*7.7;
    add('loop',i%2?cream:gold,35+sin(i),-4.9,z,2.4,2.4,2.4);
    for(const s of [-1,1]){
      add('stem',coral,35+4*s,-.04,z,.36,.9,.36);
      add('pole',cream,35+4*s,.19,z,.26,.15,.26);
      bar(0x407078,.022,35+4*s,-.41,z,35+4*s,-12,z)
    }
  }
  // Reef pillars near the swim lane give the player parallax and depth cues.
  for(let i=0;i<7;i++){
    const dir=i%2?1:-1,z=-2.7-i*4.68,x=35+dir*(4.68+rand()),y=-5.3+.68*cos(i);
    add('pebble',0x36797c,x,y-3.1,z,2.26,3.54,2.28,i);
    add('orb',0x4f948b,x-.1,y-1.42,z,1.85,1.57,1.92,i);
    for(let n=0;n<3;n++){
      const ra=i+n*TAU/3,px=x+cos(ra)*.78,pz=z+sin(ra)*.81;
      for(let j=0;j<4;j++){
        const a=ra+j*.43;
        add('cone',j%3?0x6ab670:0xb8c65f,px+.14*j,y+.38,pz,.128,1.78+.71*cos(a),.18,ra,0,(j-1.6)*.32)
      }
    }
    const coralColor=reef[i%3];
    for(let j=-1;j<2;j++){
      const dx=x+.63*j-dir*.83,dz=z+.37*j;
      const top=y+2.13+.44*sin(1.4*j+i);
      bar(coralColor,.129,x-dir*.65,y-.36,z,dx,top-.58,dz);
      for(const s of [-1,1])bar(coralColor,.088,dx,top-.68,dz,dx+s*.25,top,dz+.15*s)
    }
  }
  for(let i=0;i<12;i++){
    box(i%2?cedar:oat,15.92+.24*i,.028,-6,.226,.183,2.64);
  }
  for(const z of [-7.24,-4.76])for(const x of [16,18.36]){
    bar(walnut,.107,x,-2,z,x,.72,z);bar(cream,.117,x,.44,z,x,.59,z)
  }
}
function course({bar,box,add},sign,cfg,rand){
  const {obstacle,trees,vine,gap,ferry,hurdle,walls}=cfg;
  // A continuous ochre trail links the automatic vault with the slatted bridge.
  const path=0xe6b977;
  for(const [z1,z2] of [[-54,-29],[-21,gap.z-gap.depth/2],[gap.z+gap.depth/2,2]]){
    box(path,0,-.045,(z1+z2)/2,3.55,.104,z2-z1);
    for(const dir of [-1,1])box(cream,dir*1.68,.012,(z1+z2)/2,.048,.011,z2-z1)
  }
  for(const z of [-3,-4,-11,-18,-31,-42,-51]){
    for(const s of [-1,1])box(cream,s*.235,.022,z,.615,.021,.118,-s*.59)
  }
  // Twin rails and a contrasting top cap mark the vault.
  for(const x of [-1.4,1.4]){
    box(navy,x,.275,hurdle.z,.17,.55,.44);
    box(gold,x,.56,hurdle.z,.21,.036,.39)
  }
  box(navy,0,.354,hurdle.z,2.85,.349,.32);
  for(let i=0;i<10;i++)box(i%2?coral:cream,(i-4.5)*.258,.431,hurdle.z,.257,.244,.36);
  for(const a of [gap,ferry]){
    const depth=a===gap?1.32:1.6;
    box(0x304658,0,-depth-.067,a.z,a.width,.134,a.depth);
    for(const s of [-1,1]){
      box(0x8c695a,s*a.width*.5,-depth*.5,a.z,.03,depth,a.depth);
      box(0x986c59,0,-depth*.5,a.z+a.depth*.5*s,a.width,depth,.025);
      for(let j=0;j<12;j++)box(j%2?navy:gold,(j-5.5)*.294,.018,a.z+s*(a.depth*.5+.082),.287,.014,.134);
      bar(0x789aa2,.048,s*1.64,-.42,a.z-a.depth*.5,s*1.64,-.42,a.z+a.depth*.5)
    }
  }
  // An accessible branch extends across the front of each marked trunk.
  for(const a of trees){
    const {x,z,h}=a;
    bar(walnut,.42,x,0,z-.42,x,h+1.9,z-.42);
    bar(cedar,.18,x,h-.79,z-.42,x,h,z+.32);
    bar(cedar,.099,x-1.79,h,z+.26,x+1.79,h,z+.26);
    for(const s of [-1,1]){
      bar(cedar,.21,x,h+.15,z-.41,x+s*1.74,h+1.66,z-.82);
      bar(gold,.111,x+s*1.52,h,z+.26,x+s*1.7,h,z+.26);
      add('pebble',s<0?pine:0x559958,x+s*1.67,h+2.25,z-.56,1.82,1.57,1.84,s*.63)
    }
    add('pebble',0x398858,x,h+3.1,z-1.05,2.59,2.13,2.31,.27);
    add('pole',0x608e57,x,.02,z-.4,1.19,.035,.94)
  }
  const {x:vx,z:vz,h:vy}=vine;
  for(const x of [vx-2.37,vx+2.37]){
    bar(walnut,.197,x,0,vz,x,vy+.28,vz);obstacle(x,vz,.2,vy);
    bar(cedar,.116,x,vy-1.42,vz,x<vx?x+1.54:x-1.54,vy,vz)
  }
  bar(cedar,.17,vx-2.65,vy,vz,vx+2.65,vy,vz);
  // One connected terrace allows traversing from the ladder to the rope.
  const [wall,cliff]=walls;
  for(const w of walls){
    box(w===wall?0x947068:stone,w.x,w.h/2-.022,w.z,w.w,w.h-.044,w.d);
    box(w===wall?0xe2a273:0x74a162,w.x,w.h-.049,w.z,w.w,.098,w.d)
  }
  for(let i=0;i<13;i++){
    box(i%2?0xb68267:0xc4916c,-13.57+i*.95,1.744,-35.035,.924,3.41,.104)
  }
  for(const x of [-3.16,-2.34])bar(walnut,.068,x,.015,-34.93,x,3.75,-34.93);
  for(let i=0;i<11;i++)bar(cream,.047,-3.16,.22+i*.298,-34.87,-2.34,.22+i*.298,-34.87);
  bar(cream,.057,-12,.015,-34.9,-12,3.68,-34.9);
  bar(cream,.057,-12,3.68,-34.9,-12,3.68,-35.85);
  for(let i=0;i<9;i++)add('orb',gold,-12,.2+i*.38,-34.9,.09,.08,.09);
  for(let i=0;i<13;i++){
    add('orb',i%3?0xb1775e:0xa56555,-14.5+i,2.45,-47.72,.96,2.68,.73,rand()*.13);
    add('orb',i%2?0xc2876c:stone,-14.5+i,1.7,-47.34,.71,2.13,.37,rand()*.1)
  }
  for(const [cx,z,n] of [[-7,-35,11],[-9,-47,16]]){
    for(let i=0;i<n;i++)add('orb',i%3?gold:lagoon,cx+(i%2?.28:-.24)+.1*sin(i*2),i*.302+.29,z+.034,.188,.113,.1,.4*i)
  }
  for(const x of [-9,-7,-4,-12]){
    bar(navy,.042,x,3.45,-38.9,x,4.78,-38.9);
    box(x===-9?coral:gold,x+.28,4.5,-38.9,.56,.47,.03)
  }
  // Trailhead signs stay on the shoulder rather than between player and target.
  sign(-2.87,-8.8,'Franchir',gold,.33,1.15,1.87);
  sign(1.77,-15.8,'Saut auto',gold,-.49,1.22,1.32);
  sign(-2.95,-24.3,'Navette',gold,.34,1.27,1.88);
  sign(-6.95,-20.4,'Branches',lagoon,.34);
  sign(-14.53,-19.7,'Liane',lagoon,.4);
  sign(-12,-36.2,'Corde',gold,0,4.22,1.85);
  sign(-7,-36.2,'Mur',gold,0,4.22,1.85);
  sign(-2.75,-36.2,'Échelle',gold,0,4.22,1.85);
  sign(-5.84,-47.8,'Falaise',gold,0,5.88,2.8);
  for(let i=0;i<21;i++){
    const x=-14.42+i*.59,z=-47.12+.05*sin(i);
    if(Math.abs(x+9)<.77)continue;
    const h=.55+rand()*1.27;
    add('orb',i%3?0x935447:0xedab7e,x,h*.45,z,.77,h,.28,rand()*.28);
    add('cone',0x568b5d,x,5.25,z-.15,.106,.47,.12)
  }
  sign(-1.91,-54,'Pont',gold,.23,1.35,1.53);
  sign(15.6,-8.5,'Lagon',0x2adad0,-.28);
  sign(-47,16,'Relief',gold,.4);
  sign(-2.25,-2.36,'←  Montures',lagoon,.35,.72,1.25);
  sign(1.58,-2.45,'Circuit  →',coral,-.24,.72,1.23)
}
function greenery({bar,box,add},cfg,rand){
  const {obstacle}=cfg;
  function fir(x,z,h){
    const r=h*.055;
    obstacle(x,z,r,h*.9);
    add('pole',0x659952,x,.022,z,h*.22,.025,h*.19);
    add('stem',walnut,x,h*.245,z,r,h*.51,r);
    add('cone',pine,x,h*.54,z,h*.236,h*.53,h*.229,rand());
    add('cone',rand()>.42?0x3c9666:0x5da45e,x,h*.76,z,h*.176,h*.55,h*.171,rand())
  }
  for(const [x,z] of [[-14.9,-10.8],[-14.3,-29.4],[-14.6,6],[12,-15.3],[13,-17.6],[13,-28],[12,-42],[12.4,-45.6],[-4.5,-47],[-33,-18]])fir(x,z,3.8+rand()*2.9);
  for(let i=0;i<22;i++){
    fir(-71-rand()*5,rand()*137-68,3.9+rand()*5.6);
    fir(-31-rand()*23,-26-rand()*26,3.8+rand()*5.8);
    fir(-32-rand()*22,32+rand()*23,4.2+rand()*5.4)
  }
  for(let i=0;i<30;i++){
    const x=-14+rand()*14,z=16+rand()*34;
    if(i%4===0)fir(x,z,3.85+rand()*4.6);
    else{
      const r=.42+rand()*.76;
      add('orb',0x77925b,x,.15,z,r,r*.79,r*.89,rand()*PI);
      obstacle(x,z,r*.77,r*.83)
    }
  }
  for(let i=0;i<115;i++){
    const x=-13.5+rand()*11.3,z=rand()*44-36;
    if(z>-8||z<-34)continue;
    for(let j=0;j<3;j++)add('cone',j%3?0xaac973:0x5c9e57,x+.11*j,.077,z,.064,.186,.06,0,0,(1-j)*.37)
  }
}
function bubbles(root){
  const mesh=new T.InstancedMesh(new T.IcosahedronGeometry(1),
    new T.MeshBasicMaterial({transparent:true,opacity:.38,color:0xbbf3ff,depthWrite:false}),74);
  const marker=new T.Object3D();
  mesh.name='Bulles du récif';mesh.frustumCulled=false;
  mesh.instanceMatrix.setUsage(T.DynamicDrawUsage);
  root.add(mesh);
  return (time,underwater)=>{
    mesh.visible=underwater;
    if(!underwater)return;
    for(let i=0;i<mesh.count;i++){
      const u=(i*.417+time*(.116+.018*cos(7*i)))%1;
      const r=.024+.017*(1+sin(8*i+time));
      marker.position.set(35+(i%2?1:-1)*(2.91+.28*sin(i+time)),-7.7+7.61*u,-.15*Math.floor(i/2)*3+.59*cos(i));
      marker.scale.set(r,r*1.1,r);marker.updateMatrix();mesh.setMatrixAt(i,marker.matrix)
    }
    mesh.instanceMatrix.needsUpdate=true
  }
}
export function landscape(scene,cfg){
  if(!scene)return null;
  let seed=8147;
  const rand=()=>((seed=(seed*1664525+1013904223)>>>0)/4294967296);
  const root=new T.Group();root.name='Baie des cèdres';scene.add(root);
  const staticWorld=batcher(root),mesh=groundMesh(root),{box,bar}=staticWorld;
  const boards=panels(root,box,bar);
  const light=lighting(scene),waves=surface(root),air=bubbles(root);
  const shift=bridge(root,cfg.bridgeY,box,bar);
  const {deck:platform,swing}=moving(root,cfg.ferry,cfg.vine);
  earth(mesh,staticWorld,cfg,rand);
  track(staticWorld,mesh,boards.sign);
  course(staticWorld,boards.sign,cfg,rand);
  greenery(staticWorld,cfg,rand);
  boards.finish();mesh.finish();staticWorld.finish();
  return {swing,update(time,deck,y,theta,immersed,focus){
    shift(time);platform.position.set(0,y,deck);swing.rotation.x=theta;
    light(immersed);waves(time,focus);air(time,immersed)
  }}
}
