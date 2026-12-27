import * as T from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect} from '../codec.js';
import {inspectPreviewTextures} from '../../compression/preview.js';
import {disposeObject} from './actor.js';

// Rasterize the ground once, not one full triangle raycast per agent and frame.
// Water is recognized on named meshes only; other scenery stays static.
function relief(root,size){
  const n=257,last=n-1,unit=last/size,half=size/2;
  const land=new Float32Array(n*n).fill(-Infinity),water=new Float32Array(n*n).fill(-Infinity);
  const a=new T.Vector3(),b=new T.Vector3(),c=new T.Vector3(),ground=[],others=[];
  root.traverse(o=>{if(o.isMesh)others.push(o)});
  const named=others.filter(o=>/terrain|ground|relief|landscape|^sol\b/i.test(o.name));
  let budget=18000000;
  for(const mesh of others){
    const wet=/eau|water|river|rivière|ocean|lake|lagon/i.test(mesh.name);
    if(!wet&&named.length&&!named.includes(mesh))continue;
    const dst=wet?water:land;
    ground.push(mesh);
    const {index,attributes:{position:p}}=mesh.geometry;
    function project(v,i){
      v.fromBufferAttribute(p,index?index.getX(i):i).applyMatrix4(mesh.matrixWorld);
      v.x=(v.x+half)*unit;v.z=(v.z+half)*unit
    }
    for(let i=0;i<(index?.count??p.count);i+=3){
      project(a,i);project(b,i+1);project(c,i+2);
      const u=b.x-a.x,v=b.z-a.z,w=c.x-a.x,q=c.z-a.z,d=u*q-v*w;
      if(Math.abs(d)<1e-10)continue;
      const x0=Math.max(0,Math.ceil(Math.min(a.x,b.x,c.x))),x1=Math.min(last,Math.floor(Math.max(a.x,b.x,c.x)));
      const z0=Math.max(0,Math.ceil(Math.min(a.z,b.z,c.z))),z1=Math.min(last,Math.floor(Math.max(a.z,b.z,c.z)));
      if((budget-=(x1-x0+1)*(z1-z0+1))<0)throw new Error('Relief trop complexe. Sépare le sol des autres éléments.');
      for(let z=z0;z<=z1;z++)for(let x=x0;x<=x1;x++){
        const s=((x-a.x)*q-(z-a.z)*w)/d,t=((z-a.z)*u-(x-a.x)*v)/d;
        if(s<-.00001||t<-.00001||s+t>1.00001)continue;
        const k=x+n*z;
        dst[k]=Math.max(dst[k],a.y+s*(b.y-a.y)+t*(c.y-a.y))
      }
    }
  }
  if(!land.some(Number.isFinite)&&!water.some(Number.isFinite))throw new Error('Aucun sol horizontal détecté dans ce GLB.');
  function sample(field,x,z){
    const X=(x+half)*unit,Z=(z+half)*unit;
    if(X<0||Z<0||X>last||Z>last)return -Infinity;
    const i=Math.min(last-1,Math.floor(X)),j=Math.min(last-1,Math.floor(Z)),k=i+n*j;
    const l=field[k],r=field[k+1],b=field[k+n],d=field[k+n+1];
    if(!Number.isFinite(l+r+b+d))return field[Math.round(X)+n*Math.round(Z)];
    return (l+(r-l)*(X-i))*(1-Z+j)+(b+(d-b)*(X-i))*(Z-j)
  }
  const floor=(x,z)=>sample(land,x,z),surface=(x,z)=>sample(water,x,z);
  return {ground,bounds:half,obstacles:[],trees:[],shelter:null,
    contains:(x,z)=>Number.isFinite(Math.max(floor(x,z),surface(x,z))),
    water:(x,z)=>surface(x,z)>floor(x,z),
    height:(x,z)=>Number.isFinite(floor(x,z))?floor(x,z):Math.max(0,surface(x,z)-.35),
    levelAt:(x,z)=>Math.max(0,surface(x,z))}
}

export async function loadEnvironment({source}){
  const checked=inspect(source);
  inspectPreviewTextures(checked);
  const root=new T.Group();
  try{
    const gltf=await new GLTFLoader().parseAsync(source,'');
    root.add(gltf.scene);root.name='Décor GLB';
    const box=new T.Box3().setFromObject(root,true),s=box.getSize(new T.Vector3());
    const span=Math.max(s.x,s.z,s.y);
    if(!Number.isFinite(span)||span<=0||Math.min(s.x,s.z)<=0)throw new Error('Dimensions du décor invalides.');
    // One transformation for the entire file preserves the assembly.
    const scale=18/span;
    root.scale.setScalar(scale);
    root.position.set(-(box.min.x+s.x/2)*scale,-box.min.y*scale,-(box.min.z+s.z/2)*scale);
    root.updateMatrixWorld(true);
    return {root,faces:checked.index.length/3,extent:s.multiplyScalar(scale),...relief(root,18)}
  }catch(e){disposeObject(root);throw e}
}
