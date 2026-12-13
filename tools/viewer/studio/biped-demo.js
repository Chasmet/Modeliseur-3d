import {Vector3,Box3,Color,SphereGeometry,OctahedronGeometry,DodecahedronGeometry,TorusGeometry} from 'three';
import {mergeVertices} from 'three/addons/utils/BufferGeometryUtils.js';

// Original primate and stone guardian. The attachment points are in the same
// +Y-up rest frame as the phone's synthetic clips. The meshes share no atlas.
export function bipedDemo(profile){
  const ape=profile==='ape';
  if(!ape&&profile!=='humanoid')throw new Error('Choisis un exemple bipède.');
  const bones=[],world=[],p=[],n=[],c=[],ix=[],j=[],w=[];
  function jointAt(name,parent,x,y,z=0){
    const t=new Vector3(x,y,z),local=t.clone();
    if(parent>=0)local.sub(world[parent]);
    world.push(t);return bones.push({name,parent,translation:local.toArray()})-1
  }
  const ball=new SphereGeometry(1,14,10),stone=mergeVertices(new DodecahedronGeometry(1)),gem=mergeVertices(new OctahedronGeometry(1));
  function part(bone,color,x,y,z,rx,ry,rz,spin=0,template=ape?ball:stone){
    const geom=template.clone().scale(rx,ry,rz).rotateZ(spin).translate(x,y,z);
    const start=p.length/3,base=new Color(color);
    for(const a of geom.index.array)ix.push(start+a);
    const {position,normal}=geom.attributes;
    for(let i=0;i<position.count;i++){
      p.push(position.getX(i),position.getY(i),position.getZ(i));
      n.push(normal.getX(i),normal.getY(i),normal.getZ(i));
      c.push(base.r,base.g,base.b);
      j.push(bone,0,0,0);w.push(1,0,0,0)
    }
    geom.dispose()
  }
  const brown=0x6a321e,mahogany=0x3e201b,coat=0x8c4621,sand=0xffc48a,peach=0xe99561,black=0x1b1416;
  const rock=0x41586e,slate=0x7895aa,basalt=0x1a273b,jade=0x4d7878,amber=0xff9419,gold=0xffd350,hot=0xfff29f;
  const root=jointAt('Root',-1,0,0),hips=jointAt('Hips',root,0,ape?.755:.86);
  const spine=jointAt('Spine',hips,0,ape?.921:1.021),chest=jointAt('Chest',spine,0,ape?1.091:1.165);
  const neck=jointAt('Neck',chest,0,ape?1.331:1.434),head=jointAt('Head',neck,0,ape?1.397:1.486,.02);
  if(ape){
    part(hips,brown,0,.774,-.021,.229,.173,.178);
    part(spine,coat,0,.963,.005,.213,.246,.175);
    part(spine,sand,0,.945,.121,.146,.19,.075);
    part(chest,coat,0,1.176,-.008,.295,.216,.2);
    part(chest,sand,0,1.145,.136,.198,.155,.069);
    part(neck,brown,0,1.34,.017,.155,.139,.129);
    part(head,brown,0,1.568,.038,.258,.25,.226);
    for(let i=-1;i<=1;i++)part(head,coat,.055*i,1.798-.025*Math.abs(i),.04,.057,.085,.062,-.44-.22*i);
    part(head,sand,0,1.495,.214,.189,.117,.125);
    part(head,mahogany,0,1.526,.323,.063,.034,.026);
    const smile=new TorusGeometry(1,.096,6,20,1.97);
    part(head,mahogany,0,1.483,.327,.072,.036,.027,Math.PI*1.5-.985,smile);
    smile.dispose()
  }else{
    part(hips,basalt,0,.867,0,.304,.167,.205);
    part(hips,slate,0,.824,.127,.211,.12,.099);
    part(spine,basalt,0,1.023,0,.206,.193,.162);
    for(let k=0;k<3;k++)part(spine,k===1?amber:rock,0,.971+.07*k,.008,.252,.07,.195);
    part(chest,rock,0,1.274,-.015,.423,.254,.245);
    part(chest,basalt,0,1.27,.174,.205,.251,.102,0,gem);
    part(chest,amber,0,1.27,.204,.156,.198,.12,0,gem);
    part(chest,hot,0,1.27,.268,.078,.115,.084,0,gem);
    part(chest,amber,0,1.304,-.218,.108,.158,.057,0,gem);
    part(neck,basalt,0,1.46,0,.168,.135,.141);
    part(head,rock,0,1.649,.014,.254,.228,.217);
    part(head,basalt,0,1.63,.133,.237,.134,.112);
    part(head,jade,0,1.53,.125,.186,.101,.144);
    part(head,slate,0,1.782,.103,.213,.103,.113);
    part(head,amber,0,1.804,.202,.048,.077,.034,0,gem)
  }
  for(const s of [-1,1]){
    const side=s<0?'_R':'_L';
    const arm=jointAt('UpperArm'+side,chest,s*(ape?.288:.386),ape?1.26:1.332);
    const elbow=jointAt('ForeArm'+side,arm,s*(ape?.341:.458),ape?.91:1.029,-.014);
    const hand=jointAt('Hand'+side,elbow,s*(ape?.367:.469),ape?.583:.756,.025);
    const leg=jointAt('UpperLeg'+side,hips,s*(ape?.125:.156),ape?.736:.845);
    const knee=jointAt('LowerLeg'+side,leg,s*(ape?.135:.181),ape?.42:.501,.024);
    const foot=jointAt('Foot'+side,knee,s*(ape?.14:.187),ape?.107:.135);
    const toe=jointAt('Toe'+side,foot,s*(ape?.14:.187),ape?.052:.071,.157);
    if(ape){
      part(head,brown,.254*s,1.57,.026,.121,.126,.069);
      part(head,peach,.268*s,1.57,.067,.084,.093,.044);
      part(head,sand,.092*s,1.608,.198,.113,.132,.068,-s*.13);
      part(head,black,.091*s,1.62,.257,.045,.059,.03);
      part(head,0xfffcf6,.089*s-.012,1.643,.283,.013,.015,.008);
      part(head,black,.027*s,1.528,.344,.011,.009,.006);
      part(head,peach,s*.145,1.522,.283,.03,.017,.012);
      part(arm,coat,.29*s,1.231,-.007,.129,.143,.138);
      part(arm,brown,.315*s,1.086,-.007,.105,.214,.106,s*.14);
      part(elbow,brown,.343*s,.903,-.014,.098,.101,.096);
      part(elbow,coat,.358*s,.756,.003,.108,.193,.114,s*.08);
      part(hand,mahogany,.366*s,.55,.033,.091,.109,.106);
      for(let f=-1;f<=1;f++)part(hand,brown,(.369+.05*f)*s,.474,.068,.033,.077-.008*Math.abs(f),.052);
      part(hand,peach,.302*s,.539,.092,.047,.061,.052);
      part(leg,brown,.131*s,.60,-.002,.116,.216,.139);
      part(knee,brown,.135*s,.419,.015,.093,.104,.101);
      part(knee,coat,.139*s,.269,.006,.094,.177,.092);
      part(foot,mahogany,.14*s,.078,.052,.109,.079,.161);
      for(let f=-1;f<=1;f++)part(toe,peach,(.14+.061*f)*s,.047,.174,.039,.046,.069-.012*Math.abs(f));
    }else{
      part(head,gold,.093*s,1.63,.235,.069,.031,.027,.16*s,gem);
      part(head,slate,.112*s,1.712,.179,.146,.054,.072,.211*s);
      part(head,rock,.188*s,1.565,.119,.078,.101,.087);
      part(chest,slate,.214*s,1.306,.118,.181,.118,.108,.25*s);
      part(arm,basalt,.4*s,1.30,0,.187,.178,.177);
      part(arm,slate,.425*s,1.39,-.017,.204,.177,.201,s*.23);
      part(arm,amber,.478*s,1.557,-.022,.076,.166,.088,-.37*s,gem);
      part(arm,gold,.552*s,1.483,.063,.057,.119,.063,-.65*s,gem);
      part(arm,rock,.434*s,1.164,-.005,.129,.171,.136);
      part(elbow,basalt,.458*s,1.02,-.014,.131,.137,.129);
      part(elbow,amber,.46*s,.962,-.007,.145,.066,.148);
      part(elbow,jade,.465*s,.871,.004,.161,.191,.179);
      part(elbow,slate,.465*s,.906,.132,.107,.116,.062);
      part(hand,basalt,.47*s,.685,.03,.154,.146,.151);
      for(let f=-1;f<=1;f++)part(hand,rock,(.469+f*.08)*s,.641,.109,.06,.085,.072);
      part(hand,slate,.366*s,.708,.111,.063,.082,.08);
      part(leg,rock,.17*s,.685,.002,.164,.208,.177,.071*s);
      part(knee,basalt,.18*s,.496,.022,.14,.132,.154);
      part(knee,slate,.18*s,.487,.13,.123,.123,.096);
      part(knee,amber,.183*s,.401,.004,.149,.061,.161);
      part(knee,jade,.186*s,.293,.003,.154,.185,.161);
      part(foot,basalt,.187*s,.114,.048,.168,.119,.223);
      part(toe,slate,.187*s,.089,.189,.164,.095,.131)
    }
  }
  ball.dispose();gem.dispose();stone.dispose();
  const buffers=[new Float32Array(p),new Float32Array(n),new Float32Array(c),new Uint32Array(ix)];
  const views=[];let size=0;
  for(const a of buffers){views.push({buffer:0,byteOffset:size,byteLength:a.byteLength});size+=a.byteLength}
  const acc=buffers.map((a,i)=>({bufferView:i,type:i===3?'SCALAR':'VEC3',count:i===3?a.length:a.length/3,componentType:i===3?5125:5126}));
  const bb=new Box3().setFromArray(buffers[0]);Object.assign(acc[0],{min:bb.min.toArray(),max:bb.max.toArray()});
  const d={asset:{version:'2.0',generator:'Modéliseur 3D · Bipèdes'},scene:0,scenes:[{nodes:[0]}],nodes:[{name:'Corps',mesh:0}],
    meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:.1,roughnessFactor:.57}}],bufferViews:views,buffers:[{byteLength:size}],accessors:acc};
  const json=new TextEncoder().encode(JSON.stringify(d)),len=(json.length+3)&~3;
  const out=new Uint8Array(28+len+size),dv=new DataView(out.buffer);
  [0x46546c67,2,out.length,len,0x4e4f534a].forEach((a,i)=>dv.setUint32(4*i,a,true));
  out.fill(32,20,20+len);out.set(json,20);dv.setUint32(20+len,size,true);dv.setUint32(24+len,0x004e4942,true);
  buffers.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+len+views[i].byteOffset));
  return {buffer:out.buffer,rig:{bones,joints:new Uint16Array(j),weights:new Float32Array(w)}}
}
