import test from 'node:test';
import assert from 'node:assert/strict';
import {Group} from 'three';
import validator from 'gltf-validator';
import {unzipSync,strFromU8} from 'three/addons/libs/fflate.module.js';
import {exportGame} from './studio/living/game.js';
import {sampleSpecies} from './studio/living/species.js';
import {actor,disposeActor,pose,setup} from './studio/living/actor.js';

const environment={source:sampleSpecies('rabbit').buffer};
const terrain={root:new Group()};
terrain.root.position.set(-2,.4,3);
terrain.root.scale.setScalar(1.7);
async function checked(bytes){
  const {issues}=await validator.validateBytes(new Uint8Array(bytes));
  assert.equal(issues.numErrors,0,JSON.stringify(issues.messages));
  return JSON.parse(strFromU8(new Uint8Array(bytes,20,new DataView(bytes).getUint32(12,true))))
}
test('Jeu · un décor seul sans clip est un export complet',async()=>{
  const doc=await checked(await exportGame({environment,actors:[]},terrain,null,false));
  assert.deepEqual(doc.scenes[0].nodes.map(i=>doc.nodes[i].matrix),[terrain.root.matrix.elements]);
  assert.ok(doc.meshes.length);
  await assert.rejects(exportGame({environment:{source:new ArrayBuffer(16)},actors:[]},terrain,null,true))
});
test('Jeu · copies, rotations, clips et arborescence Godot sans chemin injecté',async()=>{
  const name='../"\n[ext_resource path="https://test"]';
  const a=await setup(actor({species:'rabbit',name,x:2,y:.4,z:-1,yaw:.7}));
  const b=await setup(actor({species:'rabbit',name,x:0,y:.6,z:2,yaw:-.5},a.runtime.bytes));
  const actors=[a,b],state={environment,actors};
  for(const item of actors)pose(item,0,{height:()=>0});
  const before=a.runtime.bytes.slice(0);
  const doc=await checked(await exportGame(state,terrain,null,false));
  const files=unzipSync(new Uint8Array(await exportGame(state,terrain,null,true)));
  const text=strFromU8(files['Scene.tscn']);
  assert.doesNotMatch(text,/https:|\.\.\//);
  assert.deepEqual(Object.keys(files).sort(),['Lisez-moi.txt','Scene.tscn','piece_1.glb','piece_2.glb','piece_3.glb']);
  const rows=[...text.matchAll(/Transform3D\(([^)]+)\)/g)].map(m=>m[1].split(', ').map(Number));
  assert.equal(rows.length,3);
  assert.equal(doc.skins.length,2);
  assert.equal(doc.animations.length,a.runtime.clips.size+b.runtime.clips.size);
  assert.equal(new Set(doc.animations.map(c=>c.name)).size,doc.animations.length);
  for(const [i,id] of doc.scenes[0].nodes.entries()){
    const m=doc.nodes[id].matrix;
    assert.deepEqual(rows[i],[0,4,8,1,5,9,2,6,10,12,13,14].map(k=>m[k]));
    if(i>0)assert.ok(Math.abs(Math.atan2(m[8],m[0])-actors[i-1].yaw)<1e-6);
    await checked(files['piece_'+(i+1)+'.glb'].slice().buffer)
  }
  assert.deepEqual(a.runtime.bytes,before);
  actors.forEach(disposeActor)
});
test('Jeu · pont Android, format et transfert octet pour octet',async()=>{
  const chunks=[],calls=[];
  globalThis.window={StudioAndroid:{
    beginGame(...args){calls.push(args);return true},
    chunk(data){chunks.push(Buffer.from(data,'base64'));return true},
    finish(){calls.push('finish')}
  }};
  try{
    const {saveCopy}=await import('./studio/living/io.js');
    for(const zip of [true,false]){
      const bytes=await exportGame({environment,actors:[]},terrain,null,zip);
      const name=zip?'Sync3D-Godot.zip':'Sync3D-Scene.glb';
      await saveCopy(bytes,name,false,zip?'godot':'gameGlb');
      assert.deepEqual(calls.splice(0),[[name,bytes.byteLength,zip],'finish']);
      assert.deepEqual(Buffer.concat(chunks.splice(0)),Buffer.from(bytes))
    }
  }finally{delete globalThis.window}
})
