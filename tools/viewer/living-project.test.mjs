import test from 'node:test';
import assert from 'node:assert/strict';
import {saveProject,readProject} from './studio/living/project.js';
import {DEMO_AGENTS,createAgent,stepAgents} from './studio/living/behavior.js';
import {sampleSpecies} from './studio/living/species.js';
import {defaultWeather} from './studio/living/weather.js';

function example(){
  const actors=DEMO_AGENTS.map(c=>Object.assign(createAgent(c),{stock:true,source:null}));
  return {actors,weather:defaultWeather(),selected:actors[1].id,playing:false,light:true,rate:.5,
    camera:{position:[0,6,9],target:[0,0,0]}}
}
const coast={height:(x,z)=>Math.min(z,0)*.1,water:(x,z)=>z<0};
const manifest=buf=>JSON.parse(new TextDecoder().decode(new Uint8Array(buf,12,new DataView(buf).getUint32(8,true))));

test('Scène · la berge reprend les décisions et les poses, sans sérialiser le moteur',()=>{
  const state=example();
  stepAgents(state.actors,3,coast);
  const a=state.actors[0];
  a.runtime={actor:a};a.missing=['Ear_L'];a.bones=['Hips'];a.gestures=['hop'];
  state.weather.rain={enabled:true,intensity:.4,zone:{x:-2,z:5,r:2}};
  const data=saveProject(state),copy=readProject(data);
  assert.equal(new TextDecoder().decode(data.slice(0,8)),'SYNC3D01');
  for(const key of ['runtime','missing','bones','gestures'])assert.ok(!(key in manifest(data).actors[0]));
  assert.deepEqual(copy.weather,state.weather);
  assert.deepEqual(copy.camera,state.camera);
  for(const key of ['selected','playing','light','rate'])assert.equal(copy[key],state[key]);
  stepAgents(copy.actors,2,coast);stepAgents(state.actors,2,coast);
  assert.deepEqual(saveProject(copy),saveProject(state))
});

test('Scène · un GLB partagé sur disque, deux acteurs et deux rythmes indépendants',()=>{
  const state=example(),source=sampleSpecies('rabbit').buffer;
  const a=state.actors[0];Object.assign(a,{stock:false,source,mapping:{Hips:1},
    mount:{point:'back',x:.1,y:0,z:-.2},frames:[0,1].map(t=>({x:t,y:0,z:0,yaw:0,t,action:'hop',clipName:'Sync · hop',localTime:t}))});
  state.actors.push({...a,id:'copie',name:'Lapin 2',paused:true,speed:2,source:source.slice(0)});
  const data=saveProject(state),copy=readProject(data),other=copy.actors.at(-1);
  assert.equal(manifest(data).table.length,1);
  assert.deepEqual(other.source,source);
  assert.equal(copy.actors[0].source,other.source);
  assert.deepEqual(other.mount,a.mount);assert.deepEqual(other.mapping,a.mapping);
  assert.deepEqual(other.frames,a.frames);assert.notEqual(other.frames,copy.actors[0].frames);
  assert.equal(other.paused,true);assert.equal(other.speed,2);
  new Uint8Array(data)[data.byteLength-1]^=1;
  assert.throws(()=>readProject(data),/endommagé/);
  assert.deepEqual(other.source,source)
});

test('Scène · contrôles de taille, intégrité, types et références',()=>{
  const state=example();
  const data=saveProject(state);
  assert.throws(()=>readProject(data.slice(0,-1)));
  assert.throws(()=>readProject(new ArrayBuffer(16)));
  const corrupt=mutate=>{
    const d=manifest(data);
    mutate(d);
    const json=new TextEncoder().encode(JSON.stringify(d));
    const b=new Uint8Array(12+json.length);b.set(new Uint8Array(data,0,8));
    new DataView(b.buffer).setUint32(8,json.length,true);b.set(json,12);
    assert.throws(()=>readProject(b.buffer))
  };
  corrupt(d=>d.actors.push(d.actors[0]));
  corrupt(d=>d.actors[0].zone.r=999);
  corrupt(d=>d.actors[0].source=123);
  corrupt(d=>d.weather.clouds.intensity=4);
  corrupt(d=>d.actors[0].profile='__proto__');
  corrupt(d=>d.camera=JSON.parse('{"__proto__":{"bad":1}}'));
  corrupt(d=>d.table.push({length:0x7fffffff,hash:3}));
  assert.throws(()=>saveProject({...state,actors:Array(17).fill(state.actors[0])}));
  state.actors[0].speed=NaN;
  assert.throws(()=>saveProject(state));
  state.actors[0].speed=1;
  state.actors[0].stock=false;state.actors[0].source=new ArrayBuffer(44);
  assert.throws(()=>saveProject(state));
});
