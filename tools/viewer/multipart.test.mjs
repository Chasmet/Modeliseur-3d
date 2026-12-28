import test from 'node:test';
import assert from 'node:assert/strict';
import validator from 'gltf-validator';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {inspect,writeGLB,staticCopy} from './studio/codec.js';
import {orient} from './studio/orient.js';

// Two meshes share attributes. The first is drawn twice, the second is
// mirrored and uses byte indices. All three live under a translated parent.
function fixture(edit=()=>{}){
  const d={asset:{version:'2.0'},scene:0,scenes:[{nodes:[0]}],
    nodes:[{translation:[10,0,0],children:[1,2,3]},
      {mesh:0,translation:[1,2,3]},
      {mesh:1,matrix:[-2,0,0,0,0,3,0,0,0,0,1,0,-2,0,0,1]},
      {mesh:0,translation:[0,-1,-1],scale:[.5,.5,1]}],
    materials:[{name:'A'},{name:'B'}],buffers:[{}],bufferViews:[],accessors:[]};
  const chunks=[];
  let length=0;
  function add(data,type,count,bounds={}){
    const bufferView=d.bufferViews.push({buffer:0,byteOffset:length,byteLength:data.byteLength})-1;
    chunks.push(new Uint8Array(data.buffer));
    length+=Math.ceil(data.byteLength/4)*4;
    return d.accessors.push({bufferView,type,count,componentType:data instanceof Float32Array?5126:5121,...bounds})-1;
  }
  const s=Math.SQRT1_2;
  const attributes={
    POSITION:add(new Float32Array([0,0,0,1,0,0,0,1,1]),'VEC3',3,{min:[0,0,0],max:[1,1,1]}),
    NORMAL:add(new Float32Array([0,-s,s,0,-s,s,0,-s,s]),'VEC3',3),
    COLOR_0:add(new Uint8Array(12).fill(255),'VEC4',3,{normalized:true})
  };
  const indices=add(new Uint8Array([0,1,2]),'SCALAR',3);
  d.meshes=[{primitives:[{attributes,material:0}]},{primitives:[{attributes,material:1,indices}]}];
  edit(d,chunks,add);
  d.buffers[0].byteLength=length;
  const json=new TextEncoder().encode(JSON.stringify(d)),meta=Math.ceil(json.length/4)*4;
  const out=new Uint8Array(28+meta+length),header=new DataView(out.buffer);
  [0x46546c67,2,out.length,meta,0x4e4f534a].forEach((v,i)=>header.setUint32(i*4,v,true));
  out.fill(32,20,20+meta);out.set(json,20);
  header.setUint32(20+meta,length,true);header.setUint32(24+meta,0x004e4942,true);
  chunks.forEach((v,i)=>out.set(v,28+meta+d.bufferViews[i].byteOffset));
  return out.buffer
}

function checkWinding(m){
  for(let i=0;i<m.index.length;i+=3){
    const [a,b,c]=Array.from(m.index.slice(i,i+3),j=>j*3),p=m.pos;
    assert.ok((p[b]-p[a])*(p[c+1]-p[a+1])-(p[c]-p[a])*(p[b+1]-p[a+1])>0);
  }
}

test('Pièces instanciées, miroir, indices locaux et orientation de tout le modèle',()=>{
  const input=fixture(),before=input.slice(0),m=inspect(input);
  assert.equal(m.pos.length,27);assert.equal(m.index.length,9);
  assert.deepEqual(m.box,{min:[6,-1,-1],max:[12,3,4]});
  assert.equal(new Set(m.index).size,9);
  checkWinding(m);
  const turned=orient(m,0,1,0);
  for(let i=0;i<m.pos.length;i+=3){
    assert.equal(turned.pos[i],m.pos[i+2]);
    assert.equal(turned.pos[i+1],m.pos[i+1]);
    assert.equal(turned.pos[i+2],-m.pos[i]);
  }
  assert.deepEqual(input,before);
});

test('Les pièces gardent matériaux, normales et influences sur deux exports',async()=>{
  const m=inspect(fixture()),joints=new Uint16Array(36),weights=new Float32Array(36);
  const bones=[0,1,2].map(i=>({name:'Joint'+i,parent:i-1,translation:[0,0,0]}));
  for(let i=0;i<9;i++){joints[i*4]=Math.floor(i/3);weights[i*4]=1}
  const copy=inspect(writeGLB(m,{bones,joints,weights},[],false));
  const bytes=writeGLB(copy,null,[],true),result=inspect(bytes);
  assert.deepEqual(Array.from(result.skinData.joints),Array.from(joints));
  assert.deepEqual(result.skinData.weights,weights);
  const flat=staticCopy(result);
  assert.equal(flat.bones.length,0);
  assert.deepEqual(flat.pos,m.pos);assert.deepEqual(flat.index,m.index);
  const {issues}=await validator.validateBytes(new Uint8Array(bytes));
  assert.equal(issues.numErrors,0,JSON.stringify(issues.messages));
  const {scene}=await new GLTFLoader().parseAsync(bytes,''),materials=[];
  scene.traverse(o=>{
    if(!o.isSkinnedMesh)return;
    materials.push(o.material.name);
    const {color,normal}=o.geometry.attributes;
    assert.equal(color.getX(0),1);
    if(o.material.name==='B')assert.ok(Math.abs(normal.getY(0)+1/Math.sqrt(10))<1e-5);
  });
  assert.deepEqual(materials.sort(),['A','A','B']);
});

test('Une pièce secondaire invalide ou une ressource externe bloque tout le fichier',()=>{
  assert.throws(()=>inspect(fixture((d,chunks)=>{chunks[3][2]=3})));
  assert.throws(()=>inspect(fixture(d=>{d.images=[{uri:'https://example.invalid/texture.png'}]})));
});

test('Les bandes et éventails conservent leurs deux faces aux petites et grandes échelles',()=>{
  for(const mode of [5,6]){
    for(const scale of [.0001,1000]){
      const m=inspect(fixture((d,_,add)=>{
        const x=mode===5?0:1,y=mode===5?1:0;
        const POSITION=add(new Float32Array([0,0,0,1,0,0,x,1,0,y,1,0]),'VEC3',4,
          {min:[0,0,0],max:[1,1,0]});
        d.meshes=[{primitives:[{mode,attributes:{POSITION}}]}];
        d.nodes=[{mesh:0,matrix:[scale,0,0,0,0,scale,0,0,0,0,scale,0,0,0,0,1]}];
      }));
      assert.equal(m.index.length,6);
      assert.equal(new Set(m.index).size,4);
      checkWinding(m);
      assert.ok(Math.abs(m.box.max[1]/scale-1)<1e-6);
    }
  }
});

test('Le budget de sommets inclut chaque instance même si le fichier reste petit',()=>{
  function repeated(count){
    return fixture((d,_,add)=>{
      const points=new Float32Array(18000*3);
      for(let i=0;i<points.length;i+=9)points.set([0,0,0,1,0,0,0,1,1],i);
      const POSITION=add(points,'VEC3',18000,{min:[0,0,0],max:[1,1,1]});
      d.meshes=[{primitives:[{attributes:{POSITION}}]}];
      d.nodes=Array.from({length:count},(_,i)=>({mesh:0,translation:[i,0,0]}));
      d.scenes[0].nodes=d.nodes.map((_,i)=>i);
    });
  }
  assert.equal(inspect(repeated(2)).pos.length,2*18000*3);
  assert.throws(()=>inspect(repeated(100)));
});

test('Une armature partagée garde ses pistes et ses indices sur plusieurs maillages',async()=>{
  const input=fixture((d,_,add)=>{
    const JOINTS_0=add(new Uint8Array(12),'VEC4',3);
    const WEIGHTS_0=add(new Float32Array([1,0,0,0,1,0,0,0,1,0,0,0]),'VEC4',3);
    for(const mesh of d.meshes)Object.assign(mesh.primitives[0].attributes,{JOINTS_0,WEIGHTS_0});
    d.extensionsUsed=['KHR_materials_clearcoat'];
    d.materials[0].extensions={KHR_materials_clearcoat:{clearcoatFactor:.1}};
    d.nodes=[{children:[1,2,3]},{mesh:0,skin:0},{mesh:1,skin:0},{name:'Pelvis',children:[4]},{name:'Upper.Fore.L'}];
    d.skins=[{joints:[3,4],skeleton:3}];
    const input=add(new Float32Array([0,1]),'SCALAR',2,{min:[0],max:[1]});
    const output=add(new Float32Array([0,0,0,0,1,0]),'VEC3',2);
    d.animations=[{name:'Saluer',channels:[{sampler:0,target:{node:3,path:'translation'}}],samplers:[{input,output}]}];
  });
  const m=inspect(input);
  assert.deepEqual(m.bones.map(b=>b.name),['Hips','ForeUpper_L']);
  const clip={name:'Nouveau',tracks:[{bone:1,path:'translation',times:new Float32Array([0,1]),values:new Float32Array([0,0,0,1,0,0])}]};
  const bytes=writeGLB(m,null,[clip],true),out=inspect(bytes);
  assert.deepEqual(out.animations,['Saluer','Nouveau']);
  assert.deepEqual(out.doc.materials,m.doc.materials);
  assert.equal(out.skinData.weights.length,24);
  assert.equal(staticCopy(out).pos.length,18);
  const {issues}=await validator.validateBytes(new Uint8Array(bytes));
  assert.equal(issues.numErrors,0,JSON.stringify(issues.messages));
  assert.ok(!issues.messages.some(x=>x.code==='NODE_SKINNED_MESH_NON_ROOT'));
});

test('Les anciennes animations de pièces sont signalées avant de créer une autre armature',()=>{
  const input=fixture((d,_,add)=>{
    const input=add(new Float32Array([0,1]),'SCALAR',2,{min:[0],max:[1]});
    const output=add(new Float32Array([0,0,0,0,1,0]),'VEC3',2);
    d.animations=[{name:'Salut',channels:[{sampler:0,target:{node:1,path:'translation'}}],samplers:[{input,output}]}];
  });
  const original=input.slice(0),copy=inspect(input);
  assert.deepEqual(copy.sourceAnimations,['Salut']);
  assert.equal(copy.animations.length,0);
  assert.deepEqual(input,original);
});
