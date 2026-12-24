import {test} from 'node:test';
import assert from 'node:assert/strict';
import {Scene,Color} from 'three';
import {createWorld,defaultWeather,EFFECTS} from './studio/living/weather.js';

function setup(){
  const scene=new Scene(),background=scene.background=new Color(0x102030);
  const renderer={shadowMap:{enabled:false}};
  const w=createWorld(scene,renderer),weather=defaultWeather();
  const get=id=>scene.getObjectByName(id);
  return {scene,background,renderer,w,weather,get}
}

test('Berge · terrain cohérent et budget de rendu borné, restauration à la fermeture',()=>{
  const {scene,background,renderer,w,weather,get}=setup();
  for(const x of [-9,0,9]){
    assert.equal(w.height(x,0),w.level);assert.ok(w.height(x,-3)<-1);
    assert.ok(!w.water(x,0)&&w.water(x,-.01)&&!w.water(x,.01));
    assert.ok(w.height(x,1)>w.level)
  }
  assert.ok(w.obstacles.every(o=>Math.abs(o.x)>5||Math.abs(o.z)>3));
  assert.ok(w.trees.length&&w.trees.every(o=>o.h>0&&w.obstacles.includes(o)));
  assert.ok(w.obstacles.every(o=>Math.hypot(w.shelter.x-o.x,w.shelter.z-o.z)>o.r+.4));
  for(const opt of Object.values(weather))opt.enabled=true;
  w.update(.04,[],weather);
  let draws=0,triangles=0;
  scene.traverse(o=>{
    if(!o.geometry)return;
    const g=o.geometry;
    draws++;assert.ok(g.attributes.position.array.every(Number.isFinite));
    if(o.isMesh)triangles+=(o.count??1)*(g.index?.count??g.attributes.position.count)/3;
    if(o.isInstancedMesh)assert.ok(o.instanceMatrix.array.every(Number.isFinite))
  });
  assert.ok(triangles<54000&&draws<=20);
  const grass=get('Herbes').geometry.drawRange.count;
  assert.ok(renderer.shadowMap.enabled);
  w.update(.12,[],weather,true);
  assert.ok(!renderer.shadowMap.enabled&&get('Herbes').geometry.drawRange.count<grass);
  w.dispose();w.dispose();
  assert.equal(scene.background,background);assert.equal(scene.children.length,0);
  assert.equal(scene.fog,null);assert.equal(renderer.shadowMap.enabled,false)
});

test('Berge · les zones sont indépendantes et la pluie arrive progressivement',()=>{
  const {w,weather,get}=setup();
  assert.deepEqual(Object.keys(weather),Object.keys(EFFECTS));
  w.update(0,[],weather);assert.equal(w.rain(2,2),0);
  weather.rain={enabled:true,intensity:.86,zone:{x:2,z:2,r:2}};
  weather.foam={enabled:true,intensity:.5,zone:{x:6,z:0,r:1}};
  assert.equal(weather.waves.zone.x,0);
  w.update(.15,[],weather);
  const first=w.rain(2,2);assert.ok(first>0&&first<.86);
  assert.equal(w.rain(4.01,2),0);
  for(let i=0;i<5;i++)w.update(1,[],weather);
  assert.equal(w.rain(2,2),.86);
  const u=get('Eau').material.uniforms;
  assert.deepEqual(u.foam.value.toArray(),[6,0,1,.5]);assert.ok(u.waves.value.w>0);
  assert.ok(!get('snow').visible&&get('rain').visible);
  w.reset();w.update(0,[],defaultWeather());assert.equal(w.rain(2,2),0);
  w.dispose()
});

test('Berge · vent, ciel et vagues simultanés, poussière aux appuis puis éclaboussures',()=>{
  const {w,weather,get}=setup();
  const a={x:1,z:2,distance:0,grounded:true,moving:true,inWater:false};
  w.update(.1,[a],weather);
  const leaves=get('leaf').instanceMatrix.array.slice(),clouds=get('Nuages').instanceMatrix.array.slice();
  const drops=get('Gouttes et sable'),ripples=get('Sillage');
  assert.equal(drops.count,0);
  a.distance=.4;w.update(.05,[a],weather);
  assert.ok(drops.count>0&&!ripples.count);
  a.z=-.1;a.inWater=true;a.grounded=false;w.update(.06,[a],weather);
  assert.ok(ripples.count>0);
  assert.notDeepEqual(get('leaf').instanceMatrix.array,leaves);
  assert.notDeepEqual(get('Nuages').instanceMatrix.array,clouds);
  assert.ok(get('Eau').material.uniforms.time.value>.18);
  a.paused=true;w.update(1,[a],weather);assert.ok(!drops.count&&!ripples.count);
  weather.cycle.enabled=true;weather.cycle.intensity=1;
  for(let i=0;i<28;i++)w.update(1,[a],weather);
  assert.ok(get('Lune').visible&&!get('Soleil').visible);
  w.reset();w.update(0,[a],weather);
  assert.ok(!get('Lune').visible&&get('Soleil').visible);w.dispose()
});
