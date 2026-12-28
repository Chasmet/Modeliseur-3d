// Sync30: bounded marching tetrahedra on an actual learned SF3D density field.
// This beta deliberately exports vertex colors (not the upstream PBR/UV baker).
const TETS=[[0,1,3,7],[0,3,2,7],[0,2,6,7],[0,6,4,7],[0,4,5,7],[0,5,1,7]];
const MAX_VERTICES=180000,MAX_TRIANGLES=360000;
export const RADIUS=.87, ISO=10;
export function point(index,n){const z=Math.floor(index/(n*n)),y=Math.floor(index/n)%n,x=index%n;const s=2*RADIUS/(n-1);return [-RADIUS+x*s,-RADIUS+y*s,-RADIUS+z*s];}
const sub=(a,b)=>a.map((x,i)=>x-b[i]);
const cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]];
const dot=(a,b)=>a.reduce((s,x,i)=>s+x*b[i],0);
export function extract(density,n,{iso=ISO,offsets=null}={}){
 if(!Number.isInteger(n)||n<16||n>96||density.length!==n**3||!Number.isFinite(iso)||offsets&&offsets.length!==3*density.length)throw Error('Grille SF3D invalide');
 for(const v of density)if(!Number.isFinite(v))throw Error('Densité non finie');
 let positions=[],indices=[],edges=new Map();const stride=n*n,step=2*RADIUS/(n-1);
 function vertex(a,b){const key=Math.min(a,b)*density.length+Math.max(a,b);if(edges.has(key))return edges.get(key);
  const da=density[a],db=density[b],t=Math.max(0,Math.min(1,(iso-da)/(db-da)));const p=point(a,n),q=point(b,n);
  const id=positions.length/3;if(id>=MAX_VERTICES)throw Error('Trop de sommets : choisis Aperçu');
  for(let k=0;k<3;k++){
   const off=offsets?Math.tanh(offsets[3*a+k])*(1-t)+Math.tanh(offsets[3*b+k])*t:0;
   if(!Number.isFinite(off))throw Error('Déformation non finie');
   positions.push(p[k]*(1-t)+q[k]*t+off*step*.25);
  }edges.set(key,id);return id;
 }
 function coord(i){return positions.slice(i*3,i*3+3);}
 function triangle(a,b,c,dir){if(a===b||b===c||a===c)return;const normal=cross(sub(coord(b),coord(a)),sub(coord(c),coord(a)));if(dot(normal,normal)<1e-16)return;
  if(indices.length/3>=MAX_TRIANGLES)throw Error('Maillage trop complexe : choisis Aperçu');
  if(dot(normal,dir)<0)indices.push(a,c,b);else indices.push(a,b,c);
 }
 function tet(t){const inside=t.filter(i=>density[i]>=iso),outside=t.filter(i=>density[i]<iso);if(!inside.length||!outside.length)return;
  const avg=arr=>[0,1,2].map(k=>arr.reduce((s,i)=>s+point(i,n)[k],0)/arr.length);const dir=sub(avg(outside),avg(inside));
  if(inside.length===1){const a=inside[0];triangle(...outside.map(b=>vertex(a,b)),dir);}
  else if(outside.length===1){const a=outside[0];triangle(...inside.map(b=>vertex(a,b)),dir);}
  else {const [a,b]=inside,[c,d]=outside;let ac=vertex(a,c),ad=vertex(a,d),bc=vertex(b,c),bd=vertex(b,d);triangle(ac,ad,bd,dir);triangle(ac,bd,bc,dir);}
 }
 for(let z=0;z<n-1;z++)for(let y=0;y<n-1;y++)for(let x=0;x<n-1;x++){let b=x+y*n+z*stride;const c=[b,b+1,b+n,b+n+1,b+stride,b+stride+1,b+stride+n,b+stride+n+1];let count=0;for(let i of c)if(density[i]>=iso)count++;if(!count||count===8)continue;for(let t of TETS)tet(t.map(i=>c[i]));}
 if(indices.length<12)throw Error('Aucun volume SF3D exploitable : vérifie la photo et le modèle');
 // Compact away isolated vertices created by degenerate triangles; compute outward normals later.
 const remap=new Map(),compact=[],out=[];for(let i of indices){if(!remap.has(i)){remap.set(i,compact.length/3);compact.push(...coord(i));}out.push(remap.get(i));}
 return {positions:new Float32Array(compact),indices:new Uint32Array(out)};
}
export function buildGlb(mesh,colors){const p=mesh.positions,ind=mesh.indices;if(p.length%3||ind.length%3||colors.length!==p.length||!p.length||!ind.length)throw Error('Maillage invalide');
 const count=p.length/3,normal=new Float32Array(p.length),pos=new Float32Array(p.length),cl=new Float32Array(colors.length);
 // SF3D coordinates have Z as up; rotate to glTF Y-up, preserving handedness.
 for(let i=0;i<p.length;i+=3){pos[i]=p[i];pos[i+1]=p[i+2];pos[i+2]=-p[i+1];for(let j=0;j<3;j++){if(!Number.isFinite(pos[i+j])||!Number.isFinite(colors[i+j]))throw Error('Attribut invalide');cl[i+j]=Math.min(1,Math.max(0,colors[i+j]));}}
 let min=[Infinity,Infinity,Infinity],max=[-Infinity,-Infinity,-Infinity];for(let i=0;i<pos.length;i+=3)for(let k=0;k<3;k++){min[k]=Math.min(min[k],pos[i+k]);max[k]=Math.max(max[k],pos[i+k]);}
 const read=i=>Array.from(pos.subarray(i*3,i*3+3));for(let i=0;i<ind.length;i+=3){let a=ind[i],b=ind[i+1],c=ind[i+2];if(Math.max(a,b,c)>=count)throw Error('Indices GLB invalides');const n=cross(sub(read(b),read(a)),sub(read(c),read(a)));for(let v of [a,b,c])for(let k=0;k<3;k++)normal[v*3+k]+=n[k];}
 for(let i=0;i<normal.length;i+=3){let l=Math.hypot(normal[i],normal[i+1],normal[i+2]);if(l<1e-12){normal[i+1]=1;continue;}for(let k=0;k<3;k++)normal[i+k]/=l;}
 const arrays=[pos,normal,cl,ind],views=[],length=arrays.reduce((s,a)=>s+a.byteLength,0);let off=0;for(let i=0;i<4;i++){views.push({buffer:0,byteOffset:off,byteLength:arrays[i].byteLength,target:i===3?34963:34962});off+=arrays[i].byteLength;}
 const json={asset:{version:'2.0',generator:'Sync 3D · SF3D WebGPU beta',extras:{engine:'stable-fast-3d',appearance:'vertex-colors',source:'1 image',experimental:true}},scene:0,scenes:[{nodes:[0]}],nodes:[{mesh:0}],meshes:[{primitives:[{attributes:{POSITION:0,NORMAL:1,COLOR_0:2},indices:3,material:0}]}],materials:[{pbrMetallicRoughness:{baseColorFactor:[1,1,1,1],metallicFactor:0,roughnessFactor:.8}}],buffers:[{byteLength:length}],bufferViews:views,accessors:[{bufferView:0,componentType:5126,count,type:'VEC3',min,max},{bufferView:1,componentType:5126,count,type:'VEC3'},{bufferView:2,componentType:5126,count,type:'VEC3'},{bufferView:3,componentType:5125,count:ind.length,type:'SCALAR'}]};
 const enc=new TextEncoder().encode(JSON.stringify(json)),jlen=(enc.length+3)&~3,total=28+jlen+length,bytes=new Uint8Array(total),dv=new DataView(bytes.buffer);dv.setUint32(0,0x46546c67,true);dv.setUint32(4,2,true);dv.setUint32(8,total,true);dv.setUint32(12,jlen,true);dv.setUint32(16,0x4e4f534a,true);bytes.fill(32,20,20+jlen);bytes.set(enc,20);dv.setUint32(20+jlen,length,true);dv.setUint32(24+jlen,0x004e4942,true);off=28+jlen;for(let a of arrays){bytes.set(new Uint8Array(a.buffer,a.byteOffset,a.byteLength),off);off+=a.byteLength;}return bytes;
}
