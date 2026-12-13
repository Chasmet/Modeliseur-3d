import test from 'node:test';
import assert from 'node:assert/strict';
import {robot} from './studio/robot.js';
import {inspect,writeGLB} from './studio/codec.js';
import {floorSamples,makeClip} from './studio/motions.js';

import {ids,packs,matches,cyclic} from './studio/catalog.js';
import {orient} from './studio/orient.js';
const {buffer,rig}=robot(), m=inspect(buffer);
const {bones,joints,weights}=rig, support=floorSamples(m.pos,joints,weights,bones);
const clip=(id,speed=1)=>makeClip(id,bones,{speed,lift:true,support});
const all=writeGLB(m,rig,ids.map(id=>clip(id)),false);

test('Les 48 actions restent lisibles sur le même maillage',()=>{
  const result=inspect(all);
  assert.deepEqual(result.animations,ids);
  assert.equal(result.bones.length,20);
  assert.deepEqual(result.pos,m.pos);
  assert.deepEqual(result.index,m.index);
  assert.ok(result.doc.animations.every(a=>a.channels.length>0));
  assert.deepEqual(inspect(buffer).animations,[]);
});
test('Réexport sélectif, sans doublon si les autres actions sont conservées',()=>{
  const prior=inspect(all);
  const only=inspect(writeGLB(prior,null,[clip('run',1.25)],false));
  assert.deepEqual(only.animations,['run']);
  const mixed=inspect(writeGLB(prior,null,[clip('run',1.25)],true));
  assert.equal(mixed.animations.length,48);
  assert.deepEqual(new Set(mixed.animations),new Set(ids));
});
test('Le lecteur refuse les données tronquées ou étrangères',()=>{
  assert.throws(()=>inspect(all.slice(0,-4)));
  assert.throws(()=>inspect(new ArrayBuffer(99)));
});

test('Les packs ne contiennent que des mouvements distincts et disponibles',()=>{
  assert.equal(ids.length,48);
  assert.equal(new Set(ids).size,48);
  for(const set of Object.values(packs)){
    const list=set.split(' ');
    assert.equal(new Set(list).size,list.length);
    assert.ok(list.every(k=>ids.includes(k)));
  }
  for(const k of cyclic)assert.ok(ids.includes(k));
  assert.ok(matches('drive','Exploration','conduire'));
  assert.ok(matches('attack_energy','Action','energie'));
});
test('Les quarts de tour laissent la source intacte',()=>{
  const before=m.pos.slice();
  const upright=orient(orient(m,1,0,0),-1,0,0);
  assert.deepEqual(m.pos,before);
  assert.deepEqual(upright.index,m.index);
  assert.ok(upright.pos.every((v,i)=>Math.abs(v-before[i])<0.00001));
});
