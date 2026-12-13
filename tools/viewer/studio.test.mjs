import test from 'node:test';
import assert from 'node:assert/strict';
import {robot} from './studio/robot.js';
import {inspect,writeGLB} from './studio/codec.js';
import {floorSamples,makeClip,beatWindow} from './studio/motions.js';

import {ids,packs,matches,cyclic} from './studio/catalog.js';
import {orient} from './studio/orient.js';
import {readSeries,vary} from './studio/combat.js';
const {buffer,rig}=robot(), m=inspect(buffer);
const {bones,joints,weights}=rig, support=floorSamples(m.pos,joints,weights,bones);
const clip=(id,speed=1)=>makeClip(id,bones,{speed,lift:true,support});
const all=writeGLB(m,rig,ids.map(id=>clip(id)),false);

test('Les 50 actions restent lisibles sur le même maillage',()=>{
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
  assert.equal(mixed.animations.length,50);
  assert.deepEqual(new Set(mixed.animations),new Set(ids));
});
test('Le lecteur refuse les données tronquées ou étrangères',()=>{
  assert.throws(()=>inspect(all.slice(0,-4)));
  assert.throws(()=>inspect(new ArrayBuffer(99)));
});

test('Les packs ne contiennent que des mouvements distincts et disponibles',()=>{
  assert.equal(ids.length,50);
  assert.equal(new Set(ids).size,50);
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

test('Deux séries indépendantes survivent au GLB et au remplacement partiel',()=>{
  const desired={punch:'GGGG',kick:'GDDGDG'};
  const series=(id,pattern)=>makeClip(id,bones,{pattern,support});
  const first=inspect(writeGLB(m,rig,[series('combo',desired.punch),series('kick_combo',desired.kick)],false));
  assert.deepEqual(readSeries(first.doc.animations),desired);
  const next=inspect(writeGLB(first,null,[series('combo','DD')],true));
  assert.deepEqual(readSeries(next.doc.animations),{punch:'DD',kick:desired.kick});
  assert.deepEqual(next.pos,m.pos);
  assert.deepEqual(next.index,m.index);
  assert.deepEqual(readSeries([{name:'combo',extras:{sync30Pattern:['GGGG']}}]),{punch:'GDGD',kick:'GDGD'});
  for(const id of ['combo','kick_combo']){
    const a=series(id,'GG'),b=series(id,'DD'),c=series(id,'GDGDGDGD');
    assert.ok(c.tracks[0].times.at(-1)>2*a.tracks[0].times.at(-1));
    assert.ok(a.tracks.some((t,i)=>t.values.some((v,j)=>Math.abs(v-b.tracks[i].values[j])>.01)));
    assert.equal(series(id,'GxD').pattern,'GDGD')
  }
});
test('Les variantes incluent un double et évitent les triples, même en boucle',()=>{
  const seen=new Set();
  for(let i=0;i<100;i++){
    const s=vary('',()=>i/100);
    seen.add(s);
    assert.ok(/^[GD]{2,8}$/.test(s)&&/GG|DD/.test(s)&&!/GGG|DDD/.test(s+s));
    assert.ok(s!==vary(s,()=>i/100))
  }
  assert.ok(seen.size>=8)
});
test('Les raccourcis et les clips unitaires des deux côtés restent disponibles',()=>{
  assert.equal(packs['Séries de coups'],'combo kick_combo');
  assert.ok(matches('combo','Action','enchaînement poing'));
  assert.ok(matches('kick_combo','Action','enchaînement pied'));
  for(const name of ['punch_left','punch_right','kick','kick_left'])assert.ok(clip(name).tracks.length)
});

test('Les touches utilisent le bon intervalle du GLB, y compris à vitesse modifiée',()=>{
  for(const name of ['combo','kick_combo']){
    for(const pattern of ['GDGD','GDDGDG','GGGG','DDDD','DDGGDGDG']){
      const duration=makeClip(name,bones,{speed:1.75,pattern,support}).tracks[0].times.at(-1);
      let end=0;
      for(let i=0;i<pattern.length;i++){
        const w=beatWindow(name,pattern,i,duration);
        if(i)assert.ok(Math.abs(w.start-end)<.00001);
        assert.ok(w.end>w.start&&w.end<duration);
        end=w.end
      }
    }
  }
});
