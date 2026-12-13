import test from 'node:test';
import assert from 'node:assert/strict';
import {attach,make,parkInstance,sampleBody,measureSupport} from './studio/pipeline.js';
import {stash,slots,destination} from './studio/park.js';
import {inspect,writeGLB,staticCopy} from './studio/codec.js';
import {importedProfile} from './studio/profiles.js';

function body(profile){
  const fixture=sampleBody(profile),m=inspect(fixture.buffer);
  const rig=attach(m,profile,{},fixture);
  return {profile,rig,bones:rig.bones,m,support:measureSupport(m,rig,profile),name:profile,speed:{}}
}
test('Le parc charge plusieurs copies indépendantes et conserve leurs profils et réglages',async()=>{
  slots.clear();
  for(const [profile,key] of [['horse','horse'],['car','car'],['turtle','guest1'],['ape','guest2']]){
    const p=body(profile);
    p.speed.idle=1.1;
    assert.equal(destination(profile)??null,key.startsWith('guest')?null:key);
    stash(p,key);
    p.speed.idle=.9;
    const e=slots.get(key),m=inspect(e.buffer);
    assert.equal(e.speed.idle,1.1);
    assert.equal(importedProfile(m),profile);
    assert.equal(attach(m,profile),null);
    assert.deepEqual(m.animations,[]);
    const a=await parkInstance(profile,e,key.startsWith('guest'));
    assert.equal(a.custom,true);
    assert.ok(a.clips.some(c=>c.name===(profile==='turtle'?'swim':'idle')&&c.duration>0));
    assert.deepEqual(a.bones.map(b=>b.name),p.bones.map(b=>b.name))
  }
  assert.equal(slots.size,4);
  stash(body('horse'),'horse');
  assert.equal(slots.size,4);
  slots.clear()
});
test('Refaire le squelette travaille sur une copie et préserve le fichier d’origine',()=>{
  const p=body('dragon'),src=writeGLB(p.m,p.rig,[make(p,'fly')],false,p.profile);
  const original=inspect(src),copy=staticCopy(original);
  assert.equal(copy.bones.length,0);
  assert.ok(attach(copy,p.profile).bones.length>=50);
  assert.deepEqual(inspect(src).animations,['fly']);
  assert.deepEqual(inspect(src).bones,original.bones)
});
