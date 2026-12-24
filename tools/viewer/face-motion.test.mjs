import {test} from 'node:test';
import assert from 'node:assert/strict';
import {faceDemo} from './studio/face-demo.js';
import {faceCatalogue,faceChoices} from './studio/face-catalog.js';
import {faceClip,faceStyled} from './studio/face-motion.js';

const {bones}=faceDemo().rig;
const bone=name=>bones.findIndex(b=>b.name===name);
function track(clip,name,path='rotation'){
  const tr=clip.tracks.find(tr=>tr.bone===bone(name)&&tr.path===path);
  assert.ok(tr,clip.name+' / '+name+' / '+path);return tr
}
function component(tr,i){
  const count=tr.path==='rotation'?4:3;
  return Array.from(tr.values).filter((_,k)=>k%count===i)
}
function excursion(tr,i){
  const values=component(tr,i);
  return Math.max(...values)-Math.min(...values)
}

test('Visage · catalogue, continuité et budget de clés GLB',()=>{
  const {ids,matches,packs}=faceCatalogue;
  assert.equal(ids.length,35);assert.equal(faceChoices('pose').length,20);
  assert.equal(faceChoices('rap').length,15);
  assert.ok(matches('sneer','Expressions','narines'));
  assert.ok(matches('wink_left','Yeux et regard','oeil')||matches('wink_left','Yeux et regard','œil'));
  for(const pack of Object.values(packs))for(const id of pack.split(' '))assert.ok(ids.includes(id),id);
  for(const id of ids){
    const clip=faceClip(id,bones,{intensity:1.4,hair:2,breath:2,gaze:1.3,mouth:1.3});
    assert.equal(clip.name,id);
    let count=0;
    for(const {times,values,bone:index,path} of clip.tracks){
      assert.notEqual(index,bone('Root'));
      assert.ok(values.every(Number.isFinite));
      count+=times.length;
      const n=path==='rotation'?4:3;
      assert.deepEqual(values.slice(-n),values.slice(0,n),id+' / '+bones[index].name);
      if(n===4)for(let k=4;k<values.length;k+=4){
        const dot=values[k-4]*values[k]+values[k-3]*values[k+1]+values[k-2]*values[k+2]+values[k-1]*values[k+3];
        assert.ok(dot>.90,id+' / '+bones[index].name+' / '+dot)
      }
    }
    assert.ok(count*128<2000000)
  }
});

test('Visage · clin d’œil unilatéral, regard avant la tête et sourire',()=>{
  for(const left of [true,false]){
    const c=faceClip(left?'wink_left':'wink_right',bones);
    const open=left?'_R':'_L',shut=left?'_L':'_R';
    assert.ok(excursion(track(c,'LidTop'+shut),0)>.24);
    assert.ok(Math.min(...component(track(c,'LidBottom'+shut),0))<-.1);
    assert.equal(excursion(track(c,'LidTop'+open),0),0)
  }
  const glance=faceClip('glance_left',bones);
  const start=name=>component(track(glance,name),1).findIndex(v=>Math.abs(v)>.001);
  assert.ok(start('Eye_L')>0&&start('Eye_L')<start('Head'));
  assert.equal(start('Eye_L'),start('Eye_R'));
  const smile=faceClip('smile',bones);
  assert.ok(excursion(track(smile,'LipCorner_L','translation'),1)>.07);
  assert.ok(excursion(track(faceClip('sniff',bones),'Nose_R','translation'),0)>.022)
});

test('Visage · inertie des pointes, épaules et réglages par zone',()=>{
  const gust=faceClip('gust',bones);
  const onset=name=>component(track(gust,name),2).findIndex(v=>Math.abs(v)>.01);
  assert.ok(onset('HairFront_L')>0&&onset('HairTip_L')>onset('HairFront_L'));
  assert.ok(excursion(track(faceClip('shrug',bones),'Shoulder_L','translation'),1)>.15);
  for(const [id,key,name,axis,path] of [
    ['talk','mouth','Jaw',0],['vowels','mouth','LipTop',2,'translation'],
    ['scan','gaze','Eye_R',1],['breath','breath','Chest',1,'translation'],
    ['gust','hair','HairTip_R',2],['hair_flip','hair','HairBack',0]
  ]){
    const normal=faceClip(id,bones),muted=faceStyled({bones,face:{[key]:0}},id);
    assert.ok(excursion(track(normal,name,path),axis)>.01,id);
    assert.equal(excursion(track(muted,name,path),axis),0,id)
  }
});

test('Visage · indépendance de la vitesse et de l’échelle de l’import',()=>{
  const base=faceClip('rap',bones);
  const scaled=bones.map(b=>({...b,translation:b.translation.map(x=>x*13)}));
  const other=faceClip('rap',scaled,{speed:2});
  for(const {bone:index,path,values,times} of base.tracks){
    const tr=track(other,bones[index].name,path);
    assert.equal(tr.times.at(-1),times.at(-1)/2);
    assert.ok(values.every((v,k)=>Math.abs(v*(path==='rotation'?1:13)-tr.values[k])<.00001))
  }
  assert.throws(()=>faceClip('unknown',bones));
  assert.throws(()=>faceClip('smile',bones,{speed:0}));
  assert.throws(()=>faceClip('idle',bones.map(b=>b.name==='Eye_L'?{...b,name:'missing'}:b)))
});
