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

test('Les 55 actions restent lisibles sur le même maillage',()=>{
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
  assert.equal(mixed.animations.length,55);
  assert.deepEqual(new Set(mixed.animations),new Set(ids));
});
test('Le lecteur refuse les données tronquées ou étrangères',()=>{
  assert.throws(()=>inspect(all.slice(0,-4)));
  assert.throws(()=>inspect(new ArrayBuffer(99)));
});

test('Les packs ne contiennent que des mouvements distincts et disponibles',()=>{
  assert.equal(ids.length,55);
  assert.equal(new Set(ids).size,55);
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

import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {staticCopy} from './studio/codec.js';
import {catalogue,profiles,fitsProfile,importedProfile,suggestProfile} from './studio/profiles.js';
import {animalRig} from './studio/animal-rig.js';
import {animalClip} from './studio/animal-motions.js';
import {animalDemo} from './studio/animal-demo.js';

function loopTrack(track){
  const n=track.path==='rotation'?4:3,v=track.values;
  const sign=n===4&&v[3]*v.at(-1)<0?-1:1;
  for(let i=0;i<n;i++)assert.ok(Math.abs(v[i]-sign*v[v.length-n+i])<.0001)
}
test('Vingt-neuf profils, choix explicite et détection du nom si possible',()=>{
  assert.equal(Object.keys(profiles).length,29);
  assert.equal(suggestProfile('Mon_Buste-03'),'face');
  assert.equal(suggestProfile('Mon_Renard-03'),'quad');
  assert.equal(suggestProfile('modèle 001','humanoid'),'humanoid');
  assert.equal(suggestProfile('AIGLE bleu'),'bird');
  assert.throws(()=>catalogue('constructor'));
  assert.throws(()=>catalogue('__proto__'));
  assert.ok(!fitsProfile(rig.bones,'bird'));
  assert.ok(fitsProfile(rig.bones,'ape'));
});
for(const [profile,n] of Object.entries({quad:22,beast:23,bird:26,dragon:29})){
  test('GLB complet, poses, packs et relecture · '+profile,async()=>{
    const raw=inspect(animalDemo(profile));
    const fit=animalRig(raw.pos,raw.index,profile);
    const cat=catalogue(profile);
    assert.ok(fitsProfile(fit.bones,profile));
    assert.equal(cat.ids.length,n);
    assert.ok(!cat.ids.includes('drive')&&!cat.ids.includes('punch_left'));
    assert.equal(cat.ids.includes('fly'),['bird','dragon'].includes(profile));
    for(const pack of Object.values(cat.packs))assert.ok(pack.split(' ').every(k=>cat.ids.includes(k)));
    const actions=cat.ids.map(id=>animalClip(id,fit.bones,profile));
    for(const c of actions){
      assert.ok(c.tracks.some(t=>t.values.some((v,i)=>Math.abs(v-t.values[i%(t.path==='rotation'?4:3)])>.001)),c.name);
      if(cat.cyclic.has(c.name))c.tracks.forEach(loopTrack)
    }
    const bytes=writeGLB(raw,fit,actions,false,profile),check=inspect(bytes);
    assert.equal(importedProfile(check),profile);
    assert.deepEqual(check.animations,cat.ids);
    assert.deepEqual(check.pos,raw.pos);assert.deepEqual(check.index,raw.index);
    const parsed=await new GLTFLoader().parseAsync(bytes,'');
    assert.equal(parsed.animations.length,n);
    for(const a of parsed.animations)assert.ok(a.duration>0&&a.validate());
    const changed=animalClip('walk',check.bones,profile,{speed:1.75});
    const second=inspect(writeGLB(check,null,[changed],true,profile));
    assert.equal(importedProfile(second),profile);assert.equal(second.animations.length,n);
    const stripped=staticCopy(second);
    assert.equal(stripped.bones.length,0);assert.equal(stripped.animations.length,0);
    assert.deepEqual(stripped.pos,raw.pos);assert.deepEqual(stripped.index,raw.index);
    assert.equal(inspect(bytes).animations.length,n)
  });
}
test('Une esquive à gauche et une à droite déplacent le bassin dans des sens opposés',()=>{
  const read=id=>clip(id).tracks.find(t=>t.path==='translation').values;
  const left=read('dodge_left'),right=read('dodge_right');
  const i=Math.round((left.length/3-1)*.45)*3;
  assert.ok(left[i]>.05&&right[i]<-.05);
  for(let k=0;k<left.length;k+=3)assert.ok(Math.abs(left[k]+right[k])<.00001);
  assert.equal(left[0],left.at(-3));assert.equal(right[0],right.at(-3))
});
test('Nages distinctes et cycliques, démarches du primate et du bipède massif',()=>{
  const moved=(a,b)=>a.tracks.some(t=>{
    const alt=b.tracks.find(u=>u.path===t.path&&u.bone===t.bone);
    return alt&&t.values.some((v,i)=>Math.abs(v-alt.values[i])>.015)
  });
  const strokes=['swim','breaststroke','swim_idle','swim_dive'].map(id=>clip(id));
  strokes.forEach((s,i)=>{s.tracks.forEach(loopTrack);if(i)assert.ok(moved(s,strokes[0]))});
  for(const key of ['walk','run','sprint','idle']){
    for(const profile of ['ape','humanoid']){
      const altered=makeClip(key,bones,{profile,support});
      assert.ok(moved(altered,clip(key)));
      altered.tracks.forEach(loopTrack)
    }
  }
});
import {adventureClip} from './studio/adventure.js';
import {bipedDemo} from './studio/biped-demo.js';
for(const profile of ['ape','humanoid']){
  test('Démonstration bipède et conservation du profil · '+profile,async()=>{
    const source=bipedDemo(profile),raw=inspect(source.buffer);
    const {bones,joints,weights}=source.rig;
    const support=floorSamples(raw.pos,joints,weights,bones);
    const {ids,cyclic,packs}=catalogue(profile);
    assert.equal(new Set(ids).size,profile==='ape'?81:74);
    assert.equal(ids.length,new Set(ids).size);
    for(const pack of Object.values(packs))assert.ok(pack.split(' ').every(k=>ids.includes(k)));
    const clips=ids.map(id=>adventureClip(id,bones,profile,{support})??makeClip(id,bones,{profile,support}));
    for(const c of clips)if(cyclic.has(c.name))c.tracks.forEach(loopTrack);
    const bytes=writeGLB(raw,source.rig,clips,false,profile);
    const baked=inspect(bytes);
    assert.deepEqual(baked.animations,ids);
    assert.equal(importedProfile(baked),profile);
    assert.deepEqual(baked.pos,raw.pos);
    const parsed=await new GLTFLoader().parseAsync(bytes,'');
    assert.ok(parsed.animations.every(a=>a.duration>0&&a.validate()))
  });
}
