// Original, metre-scale practice vehicles. The edit path starts from a single
// static GLB. Keep component ownership outside glTF until the bind step.
import {BoxGeometry,CylinderGeometry,TorusGeometry,Vector3,Quaternion,Euler,Color,Box3} from 'three';
const Pi=Math.PI,half=Pi/2;
const white=0xfff6df,ink=0x172636,tire=0x17202b,slate=0x3e5260,silver=0xb6ccd4,glass=0x5cc4ce;
const gold=0xffb835,cherry=0xef4535,teal=0x058c92,navy=0x163c5b,blue=0x2376d7;
const sign=s=>s>0?'_L':'_R';
const cache={};
export function blueprint(type){
  if(cache[type])return cache[type];
  const p=[],n=[],c=[],ix=[],parts=[],joints=[];
  let current='Chassis';
  function joint(name,x,y,z,parent='Chassis'){
    joints.push({name,parent,p:[x,y,z]});current=name
  }
  function body(){current='Chassis'}
  function add(col,geometry,x,y,z,rx=0,ry=0,rz=0){
    const base=p.length/3,color=new Color(col);
    const q=rx?.isQuaternion?rx:new Quaternion().setFromEuler(new Euler(rx,ry,rz,'YXZ'));
    geometry.applyQuaternion(q).translate(x,y,z);
    const {position,normal}=geometry.attributes;
    for(let i=0;i<position.count;i++){
      p.push(position.getX(i),position.getY(i),position.getZ(i));
      n.push(normal.getX(i),normal.getY(i),normal.getZ(i));
      c.push(color.r,color.g,color.b);parts.push(current)
    }
    for(const i of geometry.index.array)ix.push(base+i);
    geometry.dispose()
  }
  function block(col,x,y,z,w,h,d,...angle){
    add(col,new BoxGeometry(w,h,d),x,y,z,...angle)
  }
  function drum(col,x,y,z,r,h,...angle){
    add(col,new CylinderGeometry(r,r,h,16),x,y,z,...angle)
  }
  function rod(col,r,a,b){
    const v=new Vector3(...a),end=new Vector3(...b),len=v.distanceTo(end);
    const mid=v.clone().lerp(end,.5),q=new Quaternion().setFromUnitVectors(new Vector3(0,1,0),end.sub(v).normalize());
    add(col,new CylinderGeometry(r,r,len,8),...mid.toArray(),q)
  }
  function torus(col,x,y,z,r,t,...angles){
    add(col,new TorusGeometry(r,t,8,24),x,y,z,...angles)
  }
  // Loft a chamfered hull. Each quad has one face normal. The sloped
  // gunwales, cowling, tail boom and swept surfaces keep sharp silhouettes.
  function loft(col,sections,axis=2){
    let before;
    const color=new Color(col);
    function face(vs){
      const offset=p.length/3;
      const normal=new Vector3().crossVectors(vs[1].clone().sub(vs[0]),vs[2].clone().sub(vs[0])).normalize();
      for(const v of vs){
        p.push(v.x,v.y,v.z);n.push(normal.x,normal.y,normal.z);
        c.push(color.r,color.g,color.b);parts.push(current)
      }
      for(let j=2;j<vs.length;j++)ix.push(offset,offset+j-1,offset+j)
    }
    const reversed=sections[0][axis]>sections[sections.length-1][axis];
    for(const [x,y,z,rx,ry] of sections){
      const loop=[[1,.48],[.70,1],[-.70,1],[-1,.48],[-1,-.48],[-.70,-1],[.70,-1],[1,-.48]]
        .map(([u,v])=>axis===2?new Vector3(x+rx*u,y+ry*v,z):new Vector3(x,y+ry*v,z-rx*u));
      if(reversed)loop.reverse();
      if(!before)face([...loop].reverse());
      else for(let j=0;j<8;j++){
        const k=(j+1)%8;face([before[j],before[k],loop[k],loop[j]])
      }
      before=loop
    }
    face(before)
  }
  function wheel(name,x,y,z,w,col,parent='Root'){
    joint(name,x,y,z,parent);
    const side=Math.sign(x)||1;
    drum(tire,x,y,z,y,w,0,0,half);
    for(const s of x?[side]:[-1,1]){
      const edge=x+s*w*.5;
      drum(slate,edge,y,z,.73*y,.012,0,0,half);
      torus(col,edge+s*.01,y,z,.64*y,.025*y,0,half);
      for(let i=0;i<5;i++){
        const phi=i*Pi*.4;
        block(silver,edge+s*.012,y+.34*y*Math.cos(phi),z+.34*y*Math.sin(phi),.022,.64*y,.1*y,phi)
      }
      drum(ink,edge+.028*s,y,z,.25*y,.026,0,0,half);
      drum(col,edge+.047*s,y,z,.11*y,.022,0,0,half)
    }
    body()
  }
  function seat(y,z,w=.56,back=true){
    joint('Seat',0,y,z);
    block(ink,0,y-.06,z,w,.12,.43);
    if(back){
      block(ink,0,y+.275,z-.239,w,.628,.115,-.13);
      block(slate,0,y+.275,z-.182,w*.70,.57,.047,-.13);
      block(ink,0,y+.672,z-.32,w*.68,.18,.135,-.12)
    }
    body()
  }
  function helm(y,z){
    rod(ink,.049,[0,y-.24,z+.15],[0,y,z]);
    joint('Steering',0,y,z);
    torus(ink,0,y,z,.18,.022,-.40);
    block(slate,0,y,z,.366,.04,.036,-.40);
    drum(gold,0,y,z,.044,.052,half-.4);
    body()
  }
  function yoke(y,z){
    rod(ink,.031,[0,y-.36,z+.089],[0,y-.069,z]);
    joint('Steering',0,y-.069,z);
    for(const s of [-1,1]){
      rod(slate,.019,[0,y-.069,z],[s*.212,y-.069,z]);
      rod(ink,.026,[s*.212,y-.089,z],[s*.212,y+.053,z]);
      drum(cherry,s*.212,y+.057,z,.017,.015)
    }
    body()
  }
  joint('Root',0,0,0,null);
  if(type==='car'){
    joint('Chassis',0,.46,0,'Root');
    loft(ink,[[0,.34,-1.85,.70,.1],[0,.32,-1.45,.76,.14],[0,.32,1.36,.74,.15],[0,.28,1.90,.80,.066]]);
    loft(cherry,[[0,.62,-1.82,.81,.282],[0,.624,-.95,.79,.294],[0,.585,-.51,.655,.24],[0,.518,-.425,.535,.115]]);
    loft(cherry,[[0,.631,.46,.70,.227],[0,.61,.90,.651,.214],[0,.547,1.5,.72,.166],[0,.434,1.854,.716,.107]]);
    block(ink,0,.42,1.851,.73,.147,.05);
    block(white,0,.72,1.37,.165,.016,.952,.207);
    block(white,0,.927,-1.35,.165,.02,.932);
    block(ink,0,.273,-1.84,1.49,.18,.12);
    block(ink,0,1.13,-1.62,1.82,.069,.285,.097);
    // Air scoops and running lights around a central, open driver bay.
    for(const s of [-1,1]){
      block(ink,.49*s,.995,-1.62,.056,.25,.135,.11);
      block(cherry,.924*s,1.131,-1.62,.032,.187,.335);
      block(cherry,.63*s,.536,-.03,.30,.427,1.71);
      block(ink,.786*s,.52,-.168,.017,.24,.68);
      for(let i=0;i<4;i++)block(slate,.802*s,.54,-.424+i*.122,.017,.189,.04,.25);
      block(white,.65*s,.676,1.754,.316,.073,.064,.38,s*-.16);
      block(ink,.57*s,.538,1.834,.313,.051,.041);
      block(ink,.51*s,.657,-1.825,.458,.171,.035);
      block(0xff5e43,.51*s,.666,-1.849,.37,.045,.02);
      drum(silver,s*.554,.368,-1.887,.062,.141,half);
      drum(ink,s*.554,.368,-1.96,.044,.01,half);
      for(const m of [-1,1]){
        const z=1.20*m;
        loft(cherry,[[s*.768,.645,z-.459,.092,.04],[s*.771,.775,z-.235,.18,.061],
          [s*.771,.78,z+.17,.185,.054],[s*.768,.673,z+.386,.098,.029]]);
        if(m>0)joint('Axle'+sign(s),s*.802,.336,z,'Root');
        wheel((m>0?'FrontWheel':'RearWheel')+sign(s),s*.835,.336,z,.254,white,m>0?'Axle'+sign(s):'Root')
      }
      rod(ink,.022,[s*.561,.721,.405],[s*.727,.899,.411]);
      block(cherry,s*.76,.888,.414,.21,.091,.092);
      block(silver,s*.76,.888,.363,.175,.064,.016)
    }
    seat(.559,-.186);
    block(glass,0,.931,.54,1.108,.247,.037,.58);
    block(ink,0,.81,.468,1.141,.135,.126);
    helm(.883,.20)
  }else if(type==='bike'){
    joint('Chassis',0,.58,0,'Root');
    wheel('RearWheel',0,.323,-.79,.205,gold);
    for(const s of [-1,1]){
      rod(slate,.055,[.136*s,.323,-.79],[.137*s,.462,-.094]);
      rod(blue,.047,[.125*s,.362,-.2],[.137*s,.98,.354]);
      rod(blue,.045,[.103*s,.485,-.22],[.124*s,.92,-.702]);
      rod(ink,.043,[.115*s,.469,-.041],[.312*s,.437,-.247]);
      rod(silver,.047,[.15*s,.41,.162],[.26*s,.468,-.434]);
      rod(slate,.069,[.26*s,.468,-.434],[.257*s,.603,-.776]);
      drum(silver,s*.183,.498,.01,.153,.102,0,0,half);
      drum(slate,s*.239,.498,.01,.111,.019,0,0,half)
    }
    block(slate,0,.468,.011,.323,.445,.529,-.171);
    for(let i=0;i<5;i++)block(ink,0,.455+i*.046,.16,.431,.027,.29);
    loft(blue,[[0,.926,-.994,.107,.041],[0,.84,-.639,.181,.074],[0,.736,-.246,.143,.05]]);
    loft(blue,[[0,.789,-.13,.14,.08],[0,.848,.104,.242,.159],[0,.886,.33,.204,.149],[0,.849,.498,.117,.086]]);
    block(white,0,1.012,.154,.072,.022,.291,-.088);
    block(cherry,0,.923,-1,.19,.046,.026);
    seat(.842,-.273,.322,false);
    joint('Fork',0,.938,.429,'Root');
    for(const s of [-1,1]){
      rod(gold,.042,[s*.134,.323,.79],[s*.134,1.027,.399]);
      rod(silver,.05,[s*.134,.323,.79],[s*.134,.589,.641]);
      rod(slate,.025,[0,1.061,.355],[s*.337,1.114,.219]);
      rod(ink,.037,[s*.256,1.104,.238],[s*.412,1.122,.204]);
      rod(ink,.019,[s*.283,1.107,.229],[s*.35,1.313,.304]);
      block(ink,s*.356,1.33,.288,.149,.087,.033,0,.31*s)
    }
    drum(ink,0,.97,.581,.155,.20,half);
    drum(white,0,.97,.688,.13,.025,half);
    block(glass,0,1.151,.553,.32,.271,.039,.41);
    loft(blue,[[0,.636,.491,.102,.018],[0,.709,.812,.126,.028],[0,.66,1.002,.083,.012]]);
    wheel('FrontWheel',0,.323,.79,.167,gold,'Fork')
  }else if(type==='boat'){
    joint('Chassis',0,.436,0,'Root');
    loft(navy,[[0,.471,-1.587,.724,.312],[0,.443,-.428,.791,.327],[0,.492,.971,.693,.313],[0,.661,1.736,.421,.252],[0,.873,2.218,.035,.126]]);
    for(const s of [-1,1]){
      loft(white,[[.673*s,.759,-1.635,.115,.197],[.72*s,.74,.159,.119,.22],[.674*s,.774,.982,.122,.222],[.421*s,.851,1.685,.102,.163],[.035*s,.969,2.218,.021,.062]]);
      loft(teal,[[.781*s,.756,-1.64,.024,.061],[.838*s,.727,.181,.031,.067],[.794*s,.762,.969,.023,.06],[.527*s,.835,1.682,.023,.052],[.051*s,.961,2.218,.013,.028]]);
      rod(silver,.022,[s*.662,.931,.467],[s*.574,1.202,.593]);
      rod(silver,.022,[s*.574,1.202,.593],[s*.363,1.201,1.32]);
      rod(silver,.022,[s*.363,1.201,1.32],[s*.384,1.018,1.51]);
      rod(silver,.022,[s*.363,1.201,1.32],[0,1.13,1.977]);
      torus(cherry,s*.79,.927,-.848,.194,.044,0,half);
      for(const k of [-1,1])block(white,s*.79,.927+k*.194,-.848,.101,.092,.068);
    }
    loft(white,[[0,.912,.433,.663,.141],[0,.941,1.135,.569,.09],[0,.968,1.699,.39,.066],[0,.974,2.228,.029,.035]]);
    block(teal,0,.961,-1.131,1.265,.247,.522);
    block(white,0,1.089,-1.131,1.276,.054,.525);
    block(glass,0,1.181,.49,1.041,.34,.043,.461);
    block(navy,0,1.028,.393,1.131,.196,.112);
    seat(1.007,-.336);helm(1.331,.05);
    joint('Rudder',0,.48,-1.644);
    block(ink,0,.745,-1.775,.416,.509,.301);
    block(teal,0,.952,-1.775,.419,.068,.302);
    block(slate,0,.374,-1.741,.151,.441,.149,.161);
    drum(ink,0,.205,-1.772,.069,.203,half);
    joint('Propeller',0,.205,-1.906,'Rudder');
    drum(silver,0,.205,-1.906,.053,.136,half);
    for(let i=0;i<4;i++){
      const angle=i*half;
      block(gold,.101*Math.sin(angle),.205+.101*Math.cos(angle),-1.906,.088,.182,.03,0,.318,-angle)
    }
  }else if(type==='plane'){
    joint('Chassis',0,.869,.124,'Root');
    loft(gold,[[0,.955,-2.63,.036,.091],[0,.892,-2.303,.135,.17],[0,.864,-.709,.366,.383],
      [0,.83,.443,.431,.438],[0,.99,1.551,.427,.437],[0,1.027,1.997,.377,.365]]);
    loft(ink,[[0,1.201,-.752,.139,.108],[0,1.186,-.233,.321,.071],[0,1.218,.377,.342,.074],[0,1.302,.551,.211,.024]]);
    for(const s of [-1,1]){
      const side=sign(s);
      loft(gold,[[s*.16,.863,.623,.578,.096],[s*1.164,.932,.597,.556,.071],[s*2.914,1.077,.556,.457,.051],
        [s*3.304,1.111,.52,.371,.038]],0);
      block(cherry,s*3.216,1.104,.539,.199,.093,.691,0,0,.084*s);
      block(white,s*2.85,1.071,.563,.128,.116,.873,0,0,.084*s);
      block(ink,s*1.237,.945,.635,.174,.149,1.063,0,0,.084*s);
      loft(gold,[[s*.061,.976,-2.068,.252,.041],[s*1.088,1.01,-2.196,.164,.036]],0);
      rod(slate,.043,[s*.241,.67,.769],[s*.78,.184,.707]);
      rod(slate,.031,[s*.241,.67,.068],[s*.78,.184,.707]);
      wheel('Gear'+side,.784*s,.184,.707,.152,white);
      joint('Aileron'+side,1.978*s,1.008,.076);
      block(cherry,1.978*s,1.008,-.029,1.871,.052,.224,0,0,.084*s);body();
    }
    rod(slate,.033,[0,.907,-1.689],[0,.117,-1.868]);
    wheel('TailWheel',0,.117,-1.868,.095,white);
    block(gold,0,1.316,-2.145,.087,.68,.424,-.34);
    block(cherry,0,1.644,-2.279,.088,.092,.38);
    joint('Rudder',0,1.221,-2.411);
    block(cherry,0,1.321,-2.481,.071,.656,.137,-.325);body();
    joint('Elevator',0,.974,-2.345);
    block(cherry,0,.968,-2.442,2.076,.046,.19);body();
    seat(1.276,-.272,.47);block(glass,0,1.463,.419,.537,.419,.064,.478);
    yoke(1.559,.115);
    drum(ink,0,1.027,2.034,.39,.18,half);
    joint('Propeller',0,1.027,2.162);
    for(const s of [-1,1]){
      block(ink,0,1.027+.454*s,2.162,.109,.856,.051,0,.215);
      block(white,0,1.027+.838*s,2.162,.112,.088,.055,0,.215)
    }
    add(cherry,new CylinderGeometry(.04,.152,.381,12),0,1.027,2.397,half)
  }else if(type==='heli'){
    joint('Chassis',0,1.079,0,'Root');
    loft(cherry,[[0,1.422,-3.457,.093,.11],[0,1.295,-1.836,.158,.152],[0,1.174,-.354,.302,.291]]);
    loft(cherry,[[0,.992,-.889,.32,.355],[0,1.003,-.525,.609,.584],[0,.811,.371,.681,.438],[0,.863,1.172,.449,.281],[0,.955,1.491,.163,.132]]);
    loft(white,[[0,.704,-.764,.293,.101],[0,.603,-.208,.615,.199],[0,.711,.759,.589,.186],[0,.938,1.493,.19,.041]]);
    loft(ink,[[0,1.533,-.826,.192,.197],[0,1.618,-.511,.406,.373],[0,1.65,-.187,.387,.378],[0,1.679,.116,.181,.278]]);
    block(cherry,0,1.812,-3.137,.079,.987,.301,-.28);
    block(white,0,2.216,-3.259,.08,.157,.316,-.28);
    block(ink,0,1.322,-2.614,1.096,.076,.279);
    for(const s of [-1,1]){
      rod(slate,.061,[s*.358,.578,-.293],[s*.735,.052,-.486]);
      rod(slate,.061,[s*.358,.653,.517],[s*.735,.052,.724]);
      rod(ink,.052,[s*.735,.052,-1.151],[s*.735,.052,1.125]);
      rod(ink,.052,[s*.735,.052,1.125],[s*.735,.209,1.358]);
      rod(slate,.089,[s*.271,1.678,-.468],[s*.278,1.63,-1.01]);
      for(let i=0;i<4;i++)block(slate,s*.406,1.669,-.666+i*.128,.032,.185,.039,.331);
      rod(white,.038,[s*.45,1.021,1.128],[s*.39,1.54,.966]);
      drum(gold,s*.179,1.057,1.396,.072,.098,half)
    }
    seat(1.259,.411,.539);
    block(glass,0,1.351,1.112,.818,.51,.049,.368);
    yoke(1.542,.798);
    drum(slate,0,2.163,.041,.09,.488);
    joint('Rotor',0,2.475,.041);
    drum(ink,0,2.475,.041,.224,.17);
    for(let i=0;i<4;i++){
      const a=i*half;
      block(ink,1.465*Math.sin(a),2.475,.041+1.465*Math.cos(a),.179,.051,2.931,0,a,.098);
      block(gold,2.937*Math.sin(a),2.475,.041+2.937*Math.cos(a),.179,.055,.188,0,a,.098);
    }
    joint('TailRotor',-.147,1.683,-3.14);
    drum(ink,-.094,1.683,-3.14,.087,.187,0,0,half);
    for(let i=0;i<3;i++){
      const a=i*2*Pi/3;
      block(ink,-.147,1.683+.248*Math.cos(a),-3.14+.248*Math.sin(a),.038,.491,.096,a);
      block(white,-.147,1.683+.449*Math.cos(a),-3.14+.449*Math.sin(a),.041,.11,.099,a)
    }
  }else throw new Error('Choisis un véhicule.');
  const buffers=[new Float32Array(p),new Float32Array(n),new Float32Array(c),new Uint32Array(ix)];
  const bb=new Box3().setFromArray(buffers[0]),min=bb.min.toArray(),max=bb.max.toArray();
  const mapping=Uint16Array.from(parts,k=>joints.findIndex(j=>j.name===k));
  return cache[type]={buffers,min,max,joints,mapping}
}

export function mechanicalDemo(type){
  const {buffers,min,max}=blueprint(type);
  const bufferViews=[];let size=0;
  for(const a of buffers){bufferViews.push({buffer:0,byteOffset:size,byteLength:a.byteLength,target:a instanceof Uint32Array?34963:34962});size+=a.byteLength}
  const accessors=buffers.map((a,i)=>({bufferView:i,type:i===3?'SCALAR':'VEC3',count:i===3?a.length:a.length/3,componentType:i===3?5125:5126}));
  Object.assign(accessors[0],{min,max});
  const doc={asset:{version:'2.0',generator:'Modéliseur 3D · Atelier mécanique'},scene:0,scenes:[{nodes:[0]}],nodes:[{name:'Machine',mesh:0}],
    meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],
    materials:[{pbrMetallicRoughness:{metallicFactor:.13,roughnessFactor:.56}}],bufferViews,buffers:[{byteLength:size}],accessors};
  const json=new TextEncoder().encode(JSON.stringify(doc)),len=(json.length+3)&~3;
  const out=new Uint8Array(28+len+size),dv=new DataView(out.buffer);
  [0x46546c67,2,out.length,len,0x4e4f534a].forEach((a,i)=>dv.setUint32(4*i,a,true));
  out.fill(32,20,20+len);out.set(json,20);
  dv.setUint32(20+len,size,true);dv.setUint32(24+len,0x004e4942,true);
  buffers.forEach((v,i)=>out.set(new Uint8Array(v.buffer),28+len+bufferViews[i].byteOffset));
  return out.buffer
}
