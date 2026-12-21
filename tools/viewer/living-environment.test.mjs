import {test} from 'node:test';
import assert from 'node:assert/strict';
import {saveProject,readProject} from './studio/living/project.js';
import {loadEnvironment} from './studio/living/environment.js';
import {sampleSpecies} from './studio/living/species.js';
import {createAgent,DEMO_AGENTS} from './studio/living/behavior.js';

function fixture(){
  const coords=[-1,0,-1,-1,0,1,1,1,1,-1,0,-1,1,1,1,1,1,-1];
  const d={asset:{version:'2.0'},scene:0,scenes:[{nodes:[0]}],nodes:[{mesh:0,name:'Terrain'}],
    meshes:[{primitives:[{attributes:{POSITION:0}}]}],buffers:[{byteLength:72}],
    bufferViews:[{buffer:0,byteLength:72}],accessors:[{bufferView:0,componentType:5126,count:6,type:'VEC3',min:[-1,0,-1],max:[1,1,1]}]};
  let json=JSON.stringify(d);while(json.length%4)json+=' ';
  const bytes=new TextEncoder().encode(json),n=bytes.length;
  const buf=new ArrayBuffer(28+n+72);
  new Uint32Array(buf,0,5).set([0x46546c67,2,buf.byteLength,n,0x4e4f534a]);
  new Uint8Array(buf,20,n).set(bytes);
  new Uint32Array(buf,20+n,2).set([72,0x004e4942]);
  new Float32Array(buf,28+n).set(coords);
  return {name:'Pente',source:buf}
}
test('Décor seul · ouverture, orientation et relief sans berge',async()=>{
  const environment=fixture(),scene=readProject(saveProject({actors:[],environment}));
  assert.deepEqual(scene.environment,environment);
  assert.equal(scene.actors.length,0);
  const surface=await loadEnvironment(scene.environment);
  assert.equal(surface.faces,2);assert.equal(surface.water(0,0),false);
  assert.ok(surface.contains(0,0)&&!surface.contains(15,15));
  assert.ok(Math.abs(surface.height(0,0)-4.5)<.01&&surface.height(4,0)>surface.height(-4,0));
  await assert.rejects(loadEnvironment({source:new ArrayBuffer(72)}))
});
test('Décor · ajouter un lapin conserve les deux sources distinctes et vérifiées',()=>{
  const environment=fixture(),actor={...createAgent(DEMO_AGENTS[0]),stock:false,source:sampleSpecies('rabbit').buffer};
  const data=saveProject({actors:[actor],environment}),scene=readProject(data);
  assert.deepEqual(scene.environment,environment);
  assert.deepEqual(scene.actors[0].source,actor.source);
  new Uint8Array(data)[data.byteLength-1]^=1;
  assert.throws(()=>readProject(data),/endommagé/)
});
