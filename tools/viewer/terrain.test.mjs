import {test} from 'node:test';
import assert from 'node:assert/strict';
import {Scene} from 'three';
import {createTerrain} from './studio/terrain.js';

function setup(name,dt=1/30,scene){
  const w=createTerrain(scene),p={...w.spawns[name]};
  p.y=Math.max(0,w.ground(p.x,p.z));
  const history=[];
  let frame=0;
  function tick(options={}){
    w.update(dt,frame*dt,false,p);
    const r=w.tick(dt,p,p.heading,options);
    frame++;
    assert.ok([r.heading,p.x,p.z,p.y].every(Number.isFinite));
    assert.ok(r.phase===null||r.phase>=0&&r.phase<=1);
    if(history.at(-1)!==r.clip)history.push(r.clip);
    p.heading=r.heading;
    return r
  }
  return {w,p,history,tick}
}

test('Terrain · budget mobile, repères, architecture et espaces navigables',()=>{
  const scene=new Scene(),{w}=setup('start',1/30,scene);
  const rows=[];
  let draws=0,triangles=0;
  scene.traverse(o=>{
    if(!o.isMesh)return;
    const g=o.geometry,vertices=g.attributes.position;
    assert.ok(vertices.array.every(Number.isFinite));
    draws++;triangles+=(o.count||1)*(g.index?.count||vertices.count)/3;
    if(o.isInstancedMesh)rows.push(o)
  });
  assert.ok(triangles<90000&&draws<=22&&rows.length>4);
  for(const [key,p] of Object.entries(w.spawns)){
    assert.equal(w.water(p.x,p.z),key==='water',key);
    assert.ok(!w.blocked(p.x,p.z,Math.max(0,w.ground(p.x,p.z))),key)
  }
  for(const [key,p] of Object.entries(w.mounts)){
    assert.equal(w.water(p.x,p.z),key==='boat');
    assert.ok(!w.blocked(p.x,p.z,0,.82),key);
    assert.ok(Math.hypot(p.x-w.spawns[key].x,p.z-w.spawns[key].z)<2.35);
    const spawn=w.spawns[key];
    assert.ok(Math.cos(spawn.heading-Math.atan2(p.x-spawn.x,p.z-spawn.z))>.99)
  }
  for(const x of [5,8,20,-22,-32,-9]){
    for(let z=-6;z>=-15;z-=.25){
      assert.ok(!w.blocked(x,z,0,.68),'Départ libre à '+x+' / '+z);
      assert.equal(w.water(x,z),x===20)
    }
  }
  const time=4.37;
  w.update(.03,time,true,w.spawns.water);
  assert.ok(rows.every(o=>o.instanceMatrix.array.every(Number.isFinite)));
  assert.ok(w.ground(35,0)<-8);
  assert.ok(w.water(-10,-58)&&!w.water(6,-58));
  assert.ok(w.ground(-10,-58)<-4);
  assert.ok(w.ground(-44,1)>.55);
  assert.equal(w.ground(-32,-5),0);
  assert.ok(w.blocked(-7,-36)&&!w.blocked(-7,-36,3.55));
  assert.ok(w.blocked(-9,-47)&&!w.blocked(-9,-47,5.2));
  assert.ok(w.blocked(-5,-20)&&!w.blocked(-5,-20,7))
});

test('Terrain · saut sans commande, vide et navette à plusieurs cadences et vitesses',()=>{
  for(const dt of [1/60,1/30,.063,.085])for(const speed of [1.32,4.7,7.4])for(const canClimb of [true,false]){
    const {w,p,history,tick}=setup('hurdle',dt);
    let waited=false;
    for(let i=0;i<Math.ceil((36/speed+13)/dt)&&p.z>-31;i++){
      const before=p.z;
      const r=tick({dz:-dt*speed,canClimb});
      if(Math.abs(p.z+8)<.22)assert.ok(p.y>=.56,'Contact avec la barrière');
      if(Math.abs(p.z+15)<.62)assert.ok(p.y>0,'Chute dans le vide');
      if(Math.abs(p.z+25)<3.99)assert.ok(w.ground(p.x,p.z)>0,'La navette supporte le joueur');
      if(p.z===before&&p.z<-19)waited=true;
      assert.equal(r.wet,false)
    }
    assert.ok(p.z<=-31,'Traversée complète après attente éventuelle '+waited);
    assert.deepEqual(history.filter(Boolean),[canClimb?'vault':'jump','jump'])
  }
  // Also traverse in the opposite direction and leave the manual jump usable.
  const {p,history,tick}=setup('platform');
  for(let i=0;i<240;i++)tick({dz:.12});
  assert.deepEqual(history.filter(Boolean),['jump','vault']);
  assert.ok(p.z>-4);
  assert.equal(tick({jump:true}).clip,'jump');
  let peak=0;
  for(let i=0;i<44;i++){tick();peak=Math.max(peak,p.y)}
  assert.ok(peak>.67);assert.equal(p.y,0)
});

test('Terrain · une navette transporte le passager, le pont suit le tablier',()=>{
  const {w,p,tick}=setup('platform');
  for(let i=0;i<130&&p.z>-22;i++)tick({dz:-.065});
  assert.ok(p.z<-21.9);
  let min=p.z,max=p.z;
  for(let i=0;i<220;i++){
    tick();
    min=Math.min(min,p.z);max=Math.max(max,p.z);
    assert.ok(w.ground(p.x,p.z)>0&&p.y>0)
  }
  assert.ok(max-min>5.3);
  const bridge=setup('bridge');
  let top=0;
  for(let i=0;i<138;i++){
    const r=bridge.tick({dz:-.11});
    assert.ok(!r.wet);
    top=Math.max(bridge.p.y,top)
  }
  assert.ok(top>.65&&bridge.p.z<-65);
  p.z=-70;
  for(let i=0;i<120;i++)tick({dz:-.4});
  assert.equal(p.z,-w.limit)
});

test('Terrain · escalade, rétablissement et blocage de parois',()=>{
  for(const [key,clip,y] of [['wall','climb_rock',3.55],['cliff','climb_rock',5.2],['ladder','climb_ladder',3.55],['rope','climb_rope',3.55]]){
    const {w,p,history,tick}=setup(key);
    assert.equal(tick({canClimb:false}).context,'');
    assert.ok(tick().context&&w.interact());
    for(let i=0;i<310;i++)tick();
    assert.deepEqual(history.filter(Boolean),['walk',clip,'mantle']);
    assert.ok(Math.abs(p.y-y)<.001);
    assert.ok(!w.blocked(p.x,p.z,p.y));
    for(let i=0;i<87;i++)tick({dz:-.113});
    assert.ok(history.includes('fall')&&history.includes('land'));
    assert.equal(p.y,0);
    const other=setup(key);
    const z=other.p.z;
    for(let i=0;i<65;i++)other.tick({dz:-.28,canClimb:false});
    assert.ok(other.p.z>z-1.6&&!other.p.y)
  }
});

test('Terrain · accroche, suspension, déplacement latéral et chute amortie',()=>{
  const {w,p,history,tick}=setup('tree');
  assert.match(tick().context,/arbre/);w.interact();
  for(let i=0;i<180;i++)tick({side:1});
  assert.deepEqual(history.filter(Boolean),['walk','climb_tree','branch_hang']);
  assert.ok(Math.abs(p.y+2.06-4.8)<.001&&p.x>-4);
  w.interact();
  for(let i=0;i<64;i++)tick();
  assert.equal(p.y,0);
  assert.ok(history.includes('fall')&&history.includes('land'))
});

test('Terrain · pendule de longueur constante et propulsion selon la phase',()=>{
  for(const delay of [.28,2.38]){
    const {w,p,history,tick}=setup('vine',1/60);
    assert.match(tick().context,/liane/);w.interact();
    for(let i=0;i<300&&history.at(-1)!=='vine_swing';i++)tick();
    assert.ok(history.includes('vine_grab')&&history.includes('vine_swing'));
    for(let i=0;i<delay*60;i++){
      tick({axis:1});
      assert.ok(Math.abs(Math.hypot(6.95-p.y-2.06,p.z+18-.1)-4.45)<1e-5)
    }
    const before=p.z;
    w.interact();
    for(let i=0;i<170;i++)tick();
    assert.ok(history.includes('land'));
    assert.ok(delay<1?p.z<before-.8:p.z>before+.8);
    assert.equal(p.y,0);
    w.reset();
    assert.equal(tick().locked,false)
  }
})

test('Terrain · franchissement de biais, saut manuel et synchronisation des deux mains avec la liane',()=>{
  for(const z of [-8,-15]){
    const {p,history,tick}=setup('hurdle');
    p.x=-3.3;p.z=z-.4;
    for(let i=0;i<80;i++)tick({dx:.145,dz:.016});
    assert.ok(p.x>2&&p.y===0);
    assert.deepEqual(history.filter(Boolean),[z===-8?'vault':'jump'])
  }
  const jump=setup('wall');
  for(let i=0;i<38;i++)jump.tick({dz:-.25,jump:i===0});
  assert.ok(jump.p.z>-35&&jump.p.y===0);
  const scene=new Scene(),{p,w,tick}=setup('vine',.085,scene);
  const rope=scene.getObjectByName('Liane');
  tick();w.interact();
  let poses=0;
  for(let i=0;i<84;i++){
    if(tick({axis:1}).clip!=='vine_swing')continue;
    const theta=rope.rotation.x;
    assert.ok(Math.abs((p.y+2.06)-(rope.position.y-4.45*Math.cos(theta)))<1e-5);
    assert.ok(Math.abs((p.z-.1)-(rope.position.z-4.45*Math.sin(theta)))<1e-5);
    poses++
  }
  assert.ok(poses>55)
})
