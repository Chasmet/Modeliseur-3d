import test from 'node:test';
import assert from 'node:assert/strict';
import {robot} from './studio/robot.js';
import {inspect,writeGLB} from './studio/codec.js';
import {floorSamples,makeClip} from './studio/motions.js';

const ids='idle walk run jump crouch crouch_walk attack_melee attack_energy defend dodge roll hit drive fly hover swim climb land wave dance rap defeat'.split(' ');
const {buffer,rig}=robot(), m=inspect(buffer);
const {bones,joints,weights}=rig, support=floorSamples(m.pos,joints,weights,bones);
const clip=(id,speed=1)=>makeClip(id,bones,{speed,lift:true,support});
const all=writeGLB(m,rig,ids.map(id=>clip(id)),false);

test('Les 22 actions restent lisibles sur le même maillage',()=>{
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
  assert.equal(mixed.animations.length,22);
  assert.deepEqual(new Set(mixed.animations),new Set(ids));
});
test('Le lecteur refuse les données tronquées ou étrangères',()=>{
  assert.throws(()=>inspect(all.slice(0,-4)));
  assert.throws(()=>inspect(new ArrayBuffer(99)));
});
