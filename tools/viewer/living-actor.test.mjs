import test from 'node:test';
import assert from 'node:assert/strict';
import {actor,disposeActor,pose,recognize,setup} from './studio/living/actor.js';
import {DEMO_AGENTS,stepAgents} from './studio/living/behavior.js';
import {saveProject,readProject} from './studio/living/project.js';
import {verifyExport,withTrajectory} from './studio/living/export.js';
import {sampleSpecies} from './studio/living/species.js';
import {inspect} from './studio/codec.js';

const env={height:(x,z)=>Math.max(-1,z*.04),water:(x,z)=>z<0,bounds:9,obstacles:[]};

test('Berge · personnages, horaires, pauses, trajet et relecture indépendants',async()=>{
  const actors=await Promise.all(DEMO_AGENTS.map(c=>setup(actor(c))));
  const [rabbit,otter,turtle,first,second]=actors;
  assert.notEqual(first.runtime.mixer,second.runtime.mixer);
  const frames=[],seen=new Set();
  for(let i=0;i<180;i++){
    stepAgents(actors,1/30,env);
    for(const a of actors)pose(a,1/30,env);
    seen.add(otter.action);
    const {x,y,z,yaw,action,runtime}=rabbit;
    frames.push({x,y,z,yaw,action,t:i/30,localTime:runtime.active.time,clipName:runtime.active.getClip().name})
  }
  assert.ok(seen.has('dive')&&seen.has('swim'));
  assert.ok(turtle.z>0);
  assert.notEqual(first.phase,second.phase);
  const clock=rabbit.runtime.mixer.time,other=otter.runtime.mixer.time;
  rabbit.paused=true;stepAgents(actors,.1,env);
  actors.forEach(a=>pose(a,.1,env));
  assert.equal(clock,rabbit.runtime.mixer.time);assert.ok(otter.runtime.mixer.time>other);
  rabbit.frames=frames;
  const scene=readProject(saveProject({actors,selected:rabbit.id}));
  const r=rabbit.runtime;
  const bytes=withTrajectory(r.bytes,scene.actors[0].frames,r.scale,r.center.position.toArray());
  const {asset}=await verifyExport(bytes,r.m);
  assert.equal(asset.animations.at(-1).name,'Trajet');
  assert.equal(asset.animations.length,rabbit.gestures.length+1);
  actors.forEach(disposeActor)
});

test('Le choix d’une piste native est conservé sur une copie importée',async()=>{
  const m=inspect(sampleSpecies('rabbit').buffer);
  assert.equal(recognize('Mini-Lapin',m),'rabbit');
  const a=await setup(actor({species:'rabbit'}));
  const b=await setup(actor({species:'rabbit',clip:'Sync · hop'},a.runtime.bytes));
  assert.ok(b.clips.includes('Sync · hop'));
  assert.equal(b.runtime.generated.get('hop'),'Sync · hop 2');
  pose(b,.1,env);
  assert.equal(b.runtime.active.getClip().name,'Sync · hop');
  disposeActor(a);disposeActor(b)
});
