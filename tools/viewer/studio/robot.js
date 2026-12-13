import {SphereGeometry,Vector3,Color,Box3} from 'three';
import {RoundedBoxGeometry} from 'three/addons/geometries/RoundedBoxGeometry.js';
import {mergeVertices} from 'three/addons/utils/BufferGeometryUtils.js';

// Original articulated service robot. Rigid shells avoid blending across mechanical joints.
export function robot(){
  const shell=0xf0f6ff,ink=0x203446,joint=0x405775,glass=0x061f32,signal=0xff7926,light=0x52ffe0,edge=0xaac0d3;
  const bones=[],world=[],p=[],n=[],c=[],ix=[],j=[],w=[];
  function jointAt(name,parent,x,y,z=0){
    const t=new Vector3(x,y,z),local=t.clone();
    if(parent>=0)local.sub(world[parent]);
    world.push(t);return bones.push({name,parent,translation:local.toArray()})-1;
  }
  function part(bone,color,xyz,scale,radius=0){
    const geom=radius ? mergeVertices(new RoundedBoxGeometry(...scale,1,radius)) : new SphereGeometry(1,16,10).scale(...scale);
    geom.translate(...xyz);
    const start=p.length/3, base=new Color(color);
    for(const a of geom.index.array)ix.push(start+a);
    const normal=geom.attributes.normal;
    for(let i=0;i<normal.count;i++){
      p.push(...geom.attributes.position.array.subarray(i*3,i*3+3));n.push(...normal.array.subarray(i*3,i*3+3));
      c.push(base.r,base.g,base.b);j.push(bone,0,0,0);w.push(1,0,0,0)
    }
    geom.dispose()
  }
  const root=jointAt('Root',-1,0,0),hips=jointAt('Hips',root,0,.84),spine=jointAt('Spine',hips,0,.98),
    chest=jointAt('Chest',spine,0,1.14),neck=jointAt('Neck',chest,0,1.365),head=jointAt('Head',neck,0,1.42);
  part(hips,ink,[0,.86,0],[.386,.18,.263],.078);
  part(hips,signal,[0,.905,0],[.4,.046,.277],.02);
  part(hips,joint,[0,.905,.14],[.113,.065,.025],.012);
  part(spine,joint,[0,1,0],[.155,.145,.118]);
  for(let i=0;i<3;i++)part(spine,ink,[0,.964+i*.052,0],[.317,.026,.228],.012);
  part(chest,shell,[0,1.212,-.01],[.454,.308,.32],.115);
  part(chest,ink,[0,1.236,.134],[.28,.157,.068],.031);
  part(chest,light,[0,1.24,.17],[.072,.043,.012],.006);
  part(chest,signal,[0,1.095,.135],[.185,.03,.021],.008);
  part(chest,ink,[0,1.18,-.171],[.32,.235,.125],.054);
  part(neck,joint,[0,1.38,0],[.094,.088,.09]);
  part(head,shell,[0,1.593,0],[.52,.392,.423],.148);
  part(head,glass,[0,1.591,.155],[.454,.245,.173],.084);
  part(head,signal,[0,1.775,0],[.104,.034,.23],.015);
  part(head,joint,[0,1.447,.177],[.095,.016,.027],.007);
  for(const s of [-1,1]){
    const suffix=s<0?'_R':'_L';
    const arm=jointAt('UpperArm'+suffix,chest,s*.296,1.26),lower=jointAt('ForeArm'+suffix,arm,s*.343,.993),
      hand=jointAt('Hand'+suffix,lower,s*.355,.786);
    const thigh=jointAt('UpperLeg'+suffix,hips,s*.123,.827),shin=jointAt('LowerLeg'+suffix,thigh,s*.129,.47,.018),
      foot=jointAt('Foot'+suffix,shin,s*.13,.119),toe=jointAt('Toe'+suffix,foot,s*.13,.058,.159);
    part(head,signal,[s*.254,1.59,0],[.045,.102,.099]);
    part(head,ink,[s*.29,1.59,0],[.023,.069,.07]);
    part(head,light,[s*.096,1.603,.238],[.047,.098,.023],.011);
    part(chest,light,[s*.084,1.205,-.233],[.038,.115,.013],.006);
    part(arm,ink,[s*.288,1.26,0],[.099,.089,.092]);
    part(arm,signal,[s*.315,1.258,.003],[.18,.164,.203],.067);
    part(arm,ink,[s*.324,1.12,-.001],[.064,.132,.068]);
    part(arm,edge,[s*.33,1.124,.007],[.133,.118,.145],.05);
    part(lower,joint,[s*.342,.995,0],[.07,.077,.072]);
    part(lower,shell,[s*.355,.894,0],[.161,.182,.172],.058);
    part(lower,signal,[s*.355,.824,0],[.157,.041,.161],.019);
    part(hand,ink,[s*.36,.737,.012],[.074,.095,.082]);
    part(hand,joint,[s*.317,.747,.061],[.041,.056,.042]);
    part(thigh,joint,[s*.124,.678,.004],[.085,.192,.086]);
    part(thigh,shell,[s*.127,.657,.014],[.178,.213,.186],.062);
    part(shin,ink,[s*.129,.47,.018],[.09,.098,.091]);
    part(shin,signal,[s*.129,.474,.086],[.138,.108,.073],.035);
    part(shin,shell,[s*.13,.30,.003],[.187,.244,.193],.053);
    part(shin,edge,[s*.13,.235,.092],[.108,.039,.028],.01);
    part(shin,joint,[s*.13,.164,0],[.073,.093,.076]);
    part(foot,ink,[s*.13,.04,.055],[.218,.08,.335],.034);
    part(foot,signal,[s*.13,.099,.063],[.212,.104,.306],.045);
    part(foot,shell,[s*.13,.119,.113],[.214,.095,.227],.044);
    part(toe,light,[s*.13,.08,.222],[.082,.021,.014],.006)
  }
  const buffers=[new Float32Array(p),new Float32Array(n),new Float32Array(c),new Uint32Array(ix)];
  const views=[];let size=0;
  for(const a of buffers){views.push({buffer:0,byteOffset:size,byteLength:a.byteLength});size+=a.byteLength}
  const acc=buffers.map((a,i)=>({bufferView:i,type:i===3?'SCALAR':'VEC3',count:i===3?a.length:a.length/3,componentType:i===3?5125:5126}));
  const bb=new Box3().setFromArray(buffers[0]);Object.assign(acc[0],{min:bb.min.toArray(),max:bb.max.toArray()});
  const d={asset:{version:'2.0',generator:'Modéliseur 3D · Nao'},scene:0,scenes:[{nodes:[0]}],nodes:[{name:'Corps',mesh:0}],
    meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:.1,roughnessFactor:.57}}],bufferViews:views,buffers:[{byteLength:size}],accessors:acc};
  const json=new TextEncoder().encode(JSON.stringify(d)),len=(json.length+3)&~3;
  const out=new Uint8Array(28+len+size),dv=new DataView(out.buffer);
  [0x46546c67,2,out.length,len,0x4e4f534a].forEach((a,i)=>dv.setUint32(4*i,a,true));
  out.fill(32,20,20+len);out.set(json,20);dv.setUint32(20+len,size,true);dv.setUint32(24+len,0x004e4942,true);
  buffers.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+len+views[i].byteOffset));
  return {buffer:out.buffer,rig:{bones,joints:new Uint16Array(j),weights:new Float32Array(w)}}
}
