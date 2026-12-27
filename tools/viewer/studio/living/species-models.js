// Small, original +Z reference animals for offline use. The demos pass
// through the same vertex binding and glTF writer as imported geometry.
import {Color,Euler,Quaternion,SphereGeometry,Vector3} from 'three';
import {mergeVertices} from 'three/addons/utils/BufferGeometryUtils.js';
import {staticMesh} from '../marine-demo.js';
import {sampleBody} from '../pipeline.js';

function builder(){
  const p=[],ix=[],rgb=[],source=new SphereGeometry(1,12,8),v=new Vector3();
  // UV poles have duplicate vertices, including two unreferenced points.
  // Weld each unit sphere before styling so all authored normals are valid.
  source.deleteAttribute('uv');source.deleteAttribute('normal');
  const sphere=mergeVertices(source,1e-5);
  source.dispose();
  const axis=new Vector3(0,1,0);
  function oval(color,x,y,z,w,h,d,rx=0,rz=0){
    const c=new Color(color),q=rx instanceof Quaternion?rx:new Quaternion().setFromEuler(new Euler(rx,0,rz));
    const base=p.length/3,positions=sphere.attributes.position;
    for(let i=0;i<positions.count;i++){
      v.fromBufferAttribute(positions,i);
      v.set(v.x*w,v.y*h,v.z*d).applyQuaternion(q);
      p.push(x+v.x,y+v.y,z+v.z);rgb.push(c.r,c.g,c.b)
    }
    for(const j of sphere.index.array)ix.push(base+j)
  }
  function limb(color,from,to,radius){
    const a=new Vector3(...from),b=new Vector3(...to),c=a.clone().lerp(b,.5);
    const orient=new Quaternion().setFromUnitVectors(axis,b.clone().sub(a).normalize());
    oval(color,c.x,c.y,c.z,radius,a.distanceTo(b)*.53+radius*.48,radius,orient)
  }
  function finish(){sphere.dispose();return {buffer:staticMesh(p,ix,rgb)}}
  return {oval,limb,finish}
}
const ink=0x211c22,cream=0xffecc8,white=0xfff9f2;
function furry(kind){
  const {oval,limb,finish}=builder();
  const rabbit=kind==='rabbit',otter=kind==='otter',frog=kind==='frog',lizard=kind==='lizard';
  const fur={rabbit:0xd9ae85,otter:0x805235,frog:0x7fbb3c,lizard:0x48a478,squirrel:0xc86228}[kind];
  const trim={rabbit:0xf9dfbf,otter:0xc89869,frog:0xe9f796,lizard:0xcee078,squirrel:0xf1ad70}[kind];
  const dark={rabbit:0xad7359,otter:0x573527,frog:0x406427,lizard:0x236747,squirrel:0x933a1e}[kind];
  const height=otter?.34:lizard?.235:frog?.29:.48,length=otter?.74:lizard?.65:.46;
  const hy=height+(rabbit?.19:otter?.075:frog?.075:lizard?.02:.17),hz=length+.036;
  const size=frog?.33:otter?.224:lizard?.194:.261;
  const depth=lizard?.145:otter?.221:.292;
  oval(fur,0,height,0,.32,depth,length+.1);
  oval(trim,0,height-depth*.42,.065,.285,depth*.62,length*.84);
  oval(fur,0,hy,hz,size*1.1,size*.94,size);
  if(!frog&&!lizard){
    oval(cream,0,hy-size*.40,hz+size*.7,size*.75,size*.49,size*.51);
    oval(ink,0,hy-size*.21,hz+size*1.177,.049,.035,.032)
  }else oval(trim,0,hy-size*.31,hz+.095,size*1.01,size*.49,size*.81);
  for(const s of [-1,1]){
    const x=s*size*.646,y=hy+size*(frog?.68:.229),z=hz+size*.718;
    if(frog)oval(fur,x,y-.02,z-.034,.127,.123,.114);
    oval(ink,x,y,z,frog?.092:.051,frog?.099:.061,frog?.088:.054);
    oval(white,x+.013,y+.022,z+(frog?.077:.045),.017,.017,.017);
    if(rabbit){
      oval(fur,s*.129,hy+.413,hz-.062,.081,.315,.063,-.24,-s*.145);
      oval(0xff9b97,s*.13,hy+.412,hz-.023,.046,.255,.035,-.24,-s*.145)
    }else if(!lizard&&!frog)oval(dark,s*size*.80,hy+size*.714,hz-.046,.08,otter?.069:.118,.065,0,-s*.3);
    for(const front of [true,false]){
      const legLength=length*(front?.68:-.67),out=frog||lizard?.36:.211;
      const hip=[s*.201,height,legLength];
      const knee=[s*out,height*.506,legLength+(front?-.065:.111)];
      const paw=[s*(out+.022),.072,legLength-.021];
      limb(fur,hip,knee,front||lizard?.091:otter?.13:.178);
      limb(dark,knee,paw,front?.071:.085);
      oval(frog||lizard?dark:trim,paw[0],.062,paw[2]+.066,.093,.062,!front&&rabbit?.204:.13)
    }
  }
  if(rabbit)oval(white,0,height+.074,-length-.075,.147,.147,.147);
  if(kind==='squirrel'){
    limb(fur,[0,height,-.36],[0,.653,-1.05],.195);
    oval(fur,0,.881,-.985,.233,.45,.21,.23);
    oval(trim,0,1.165,-.852,.195,.221,.215)
  }
  if(otter||lizard)for(let k=0;k<8;k++){
    const u=k/8,r=(1-u)*.151+.019;
    oval(k%2&&lizard?dark:fur,0,height*(.851-.52*u),-length-.125*k,r,r*.733,.223)
  }
  if(lizard)for(let j=0;j<7;j++)oval(trim,0,height+.131,.373-.132*j,.047,.048,.045);
  return finish()
}
function giraffe(){
  const {oval,limb,finish}=builder(),gold=0xefad45,spot=0x8c4b21;
  oval(gold,0,1.27,0,.35,.36,.91,.095);
  limb(gold,[0,1.28,.47],[0,2.77,1.04],.235);
  oval(gold,0,2.74,1.16,.22,.21,.314);
  oval(cream,0,2.65,1.387,.187,.134,.211);
  for(const s of [-1,1]){
    const x=s*.224;
    for(const z of [-.54,.56]){
      limb(gold,[x,.096,z],[x,1.29,z],.081);
      oval(gold,x,1.072,z,.127,.369,.174);
      oval(ink,x,.055,z+.02,.091,.058,.116)
    }
    for(let i=0;i<6;i++)oval(spot,s*.198,1.593+.18*i,.606+.071*i,.045,.086,.084);
    for(let i=0;i<5;i++)oval(spot,s*(.337-.054*Math.abs(i-2)),1.28+.048*(i%2),.54-.27*i,.058,.127,.123);
    oval(gold,s*.215,2.865,1.025,.155,.05,.077,0,.42*s);
    limb(spot,[s*.093,2.871,1.07],[s*.093,3.051,1.055],.035);
    oval(spot,s*.093,3.039,1.055,.052,.054,.05);
    oval(ink,.173*s,2.796,1.295,.055,.064,.046);
    oval(ink,.074*s,2.694,1.569,.027,.02,.018)
  }
  limb(spot,[0,1.32,-.78],[0,.86,-1.06],.043);
  oval(ink,0,.822,-1.081,.067,.109,.063);
  return finish()
}
function snake(){
  const {oval,finish}=builder();
  for(let j=0;j<42;j++){
    const size=.13*(1-.89*(j/42)**4);
    oval(j%5<2?0x2a7150:0x7eb74b,0,size*.74,.82-j*.055,size,size*.74,.13)
  }
  oval(0x7eb74b,0,.142,.91,.188,.139,.274);
  oval(cream,0,.097,1.015,.141,.064,.182);
  for(const s of [-1,1]){
    oval(0xffc33e,s*.122,.19,1.019,.049,.062,.047);
    oval(ink,s*.135,.198,1.051,.019,.042,.016)
  }
  return finish()
}
function crab(){
  const {oval,limb,finish}=builder(),rust=0xbd3925,red=0xf9552c;
  oval(red,0,.302,0,.48,.225,.408);
  oval(0xffb565,0,.247,.043,.436,.154,.392);
  for(const s of [-1,1]){
    for(let i=0;i<4;i++){
      const z=(i-1.6)*.18,hip=[s*.305,.32,z*.72],knee=[s*.68,.295,z],foot=[s*.85,.026,z*1.27];
      limb(red,hip,knee,.057);limb(rust,knee,foot,.045)
    }
    limb(rust,[s*.25,.277,.29],[s*.606,.419,.53],.089);
    oval(red,s*.654,.439,.562,.163,.138,.17);
    oval(red,s*.63,.53,.707,.084,.093,.115);
    oval(red,s*.63,.382,.709,.073,.059,.101);
    limb(rust,[s*.154,.368,.197],[s*.154,.592,.213],.057);
    oval(white,s*.154,.609,.224,.098,.098,.098);
    oval(ink,s*.154,.616,.294,.063,.06,.053)
  }
  return finish()
}
export function sampleAnimal(species,body){
  if(['rabbit','otter','frog','lizard','squirrel'].includes(species))return furry(species);
  if(species==='snake')return snake();
  if(species==='crab')return crab();
  if(species==='giraffe')return giraffe();
  return sampleBody(body)
}
