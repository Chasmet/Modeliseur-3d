import test from 'node:test';
import assert from 'node:assert/strict';
import {point,extract,buildGlb,ISO} from '../../app/src/main/assets/sf3d/mesh.mjs';
function sphere(n){return Float32Array.from({length:n**3},(_,i)=>ISO+.54-Math.hypot(...point(i,n)));}
test('sphere: closed indexed surface and outward normals, valid GLB 2.0',()=>{
 const mesh=extract(sphere(24),24);
 assert.ok(mesh.positions.length>1000);
 const edges=new Map();
 for(let i=0;i<mesh.indices.length;i+=3){const t=mesh.indices.slice(i,i+3);for(let j=0;j<3;j++){const a=t[j],b=t[(j+1)%3];const key=[Math.min(a,b),Math.max(a,b)].join(':');edges.set(key,(edges.get(key)||0)+1);}}
 assert.ok([...edges.values()].every(n=>n===2));
 const bytes=buildGlb(mesh,new Float32Array(mesh.positions.length).fill(.5));
 const d=new DataView(bytes.buffer);assert.equal(d.getUint32(0,true),0x46546c67);assert.equal(d.getUint32(4,true),2);assert.equal(d.getUint32(8,true),bytes.length);
 const len=d.getUint32(12,true),j=JSON.parse(new TextDecoder().decode(bytes.slice(20,20+len)));
 assert.equal(j.asset.version,'2.0');assert.equal(j.asset.extras.engine,'stable-fast-3d');assert.equal(j.meshes[0].primitives[0].attributes.COLOR_0,2);
 const start=28+len;const pos=new Float32Array(bytes.buffer,start,j.accessors[0].count*3),norm=new Float32Array(bytes.buffer,start+j.bufferViews[1].byteOffset,pos.length);
 for(let i=0;i<pos.length;i+=3){assert.ok(pos[i]*norm[i]+pos[i+1]*norm[i+1]+pos[i+2]*norm[i+2]>0);assert.ok(Math.abs(Math.hypot(norm[i],norm[i+1],norm[i+2])-1)<1e-5);}
 assert.equal(d.getUint32(20+len,true),j.buffers[0].byteLength);
});
test('rejects empty or nonfinite density and invalid colors',()=>{assert.throws(()=>extract(new Float32Array(24**3),24),/Aucun volume/);const s=sphere(24);s[0]=NaN;assert.throws(()=>extract(s,24),/non finie/);const m=extract(sphere(24),24);assert.throws(()=>buildGlb(m,new Float32Array(3)),/invalide/);});
test('bounded learned offsets and colors',()=>{const n=20,m=extract(sphere(n),n,{offsets:new Float32Array(3*n**3).fill(10)});assert.ok(m.positions.every(Number.isFinite));const b=buildGlb(m,new Float32Array(m.positions.length).fill(1.2));assert.ok(b.length<32*1024*1024);});
