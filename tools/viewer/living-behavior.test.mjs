import test from 'node:test';
import assert from 'node:assert/strict';
import {
  createAgent,stepAgents,resetAgent,actionsFor,DEMO_AGENTS,ACTION_LABELS
} from './studio/living/behavior.js';
import {height} from './studio/living/weather-shore.js';

const dist=(a,b)=>Math.hypot(a.x-b.x,a.z-b.z);
const coast={bounds:9,height,level:0,water:(x,z)=>z<0,
  obstacles:[{x:4.4,z:4.4,r:.51},{x:-2.1,z:4.2,r:.46}]};
const zone={x:0,z:0,r:6};

test('Berge · la loutre traverse, la tortue débarque et les oiseaux se posent à des instants distincts',()=>{
  const agents=DEMO_AGENTS.map(createAgent);
  const seen=agents.map(()=>new Set()),landed=[];
  for(let i=0;i<330;i++){
    stepAgents(agents,1/30,coast);
    agents.forEach((a,j)=>{
      seen[j].add(a.action);
      if(a.species==='bird'&&a.grounded&&landed[j]===undefined)landed[j]=i;
      if(a.grounded)assert.equal(a.y,coast.height(a.x,a.z));
      if(a.species==='rabbit')assert.ok(!a.inWater);
      assert.ok(a.y>=height(a.x,a.z)-1e-6);
      for(const b of [...agents.slice(0,j),...coast.obstacles])
        assert.ok(dist(a,b)>=a.radius+(b.radius??b.r)-1e-6);
    })
  }
  for(const [i,sequence] of ['hop sniff alert','trot slide dive swim emerge','swim walk','glide land','glide land'].entries())
    for(const action of sequence.split(' '))assert.ok(seen[i].has(action),i+' '+action);
  assert.ok(landed[3]>0&&landed[4]>0&&landed[3]!==landed[4]);
  assert.ok(!agents[1].inWater);
});

test('Les flux de décision et horloges sont propres à chaque animal, y compris au retour au début',()=>{
  const options={x:1,z:2,species:'rabbit',speed:.75,zone:{x:1,z:2,r:.8}};
  const a=createAgent({...options,id:'a'}),b=createAgent({...options,id:'b',x:-2,zone:{x:-2,z:2,r:1}});
  assert.notEqual(a.phase,b.phase);assert.notEqual(a.tempo,b.tempo);
  const other=structuredClone(b);
  stepAgents([a,b],1,coast);stepAgents([other],1,coast);
  const snapshot=structuredClone(a);
  a.paused=true;a.speed=3;
  const frozen=structuredClone(a);
  stepAgents([a,b],3,coast);stepAgents([other],3,coast);
  assert.deepEqual(b,other);assert.deepEqual(a,frozen);
  a.paused=false;a.speed=options.speed;
  resetAgent(a);stepAgents([a],1,coast);
  assert.deepEqual(a,snapshot);
  const saved=JSON.parse(JSON.stringify(a));
  stepAgents([a],2,coast);stepAgents([saved],2,coast);
  assert.deepEqual(saved,a)
});

test('Un meneur de l’autre côté d’un obstacle est rejoint sans traversée et les pauses restent locales',()=>{
  const leader=createAgent({id:'lead',species:'rabbit',x:0,z:3,paused:true});
  const follower=createAgent({id:'f',species:'rabbit',group:'follow',leader:'lead',x:0,z:-3,zone,speed:1});
  const rock={x:0,z:0,r:.4},env={obstacles:[rock]};
  for(let k=0;k<200;k++){
    stepAgents([leader,follower],.05,env);
    assert.ok(dist(follower,rock)>=rock.r+follower.radius);
    assert.ok(dist(follower,leader)>=follower.radius+leader.radius)
  }
  assert.ok(dist(follower,leader)<1.9);
  assert.equal(leader.elapsed,0)
});

test('Pluie, danger, mouvement désactivé et clip importé',()=>{
  const a=createAgent({id:'f',species:'rabbit',x:0,z:-3,zone,speed:1});
  const env={obstacles:[{x:0,z:0,r:.4}],shelter:{x:0,z:3},rain:()=>1};
  stepAgents([a],8,env);
  assert.equal(a.reason,'shelter');assert.ok(dist(a,env.shelter)<.8);
  env.danger={x:a.x,z:a.z-.5};
  stepAgents([a],.8,env);
  assert.equal(a.reason,'flee');assert.ok(dist(a,env.danger)>.7);
  const at=a.distance;
  a.autonomy='off';stepAgents([a],1,env);
  assert.equal(a.distance,at);assert.equal(a.action,'idle');
  a.clip='Mouvement du GLB';stepAgents([a],1,env);
  assert.equal(a.action,a.clip);assert.equal(a.distance,at);
  a.autonomy='light';a.allowed=['look'];a.clip='';
  stepAgents([a],.2,env);assert.equal(a.action,'look');assert.equal(a.distance,at);
});

test('Chaque espèce garde un domaine valide et respecte son rayon sur une minute',()=>{
  for(const species of 'rabbit otter snake lizard giraffe horse turtle fish shark crab octopus bird frog squirrel human quad custom'.split(' ')){
    const a=createAgent({species,id:species,x:0,z:1,zone,speed:4,frequency:30});
    const names=actionsFor(species);
    assert.ok(names.every(id=>ACTION_LABELS[id]));
    for(let i=0;i<240;i++){
      stepAgents([a],.25,coast);
      assert.ok(Number.isFinite(a.y)&&Number.isFinite(a.yaw));
      assert.ok(dist(a,a.zone)<=a.zone.r+1e-6,species);
      assert.ok(names.includes(a.action),species+' '+a.action);
      if(['fish','shark','octopus'].includes(species))assert.ok(a.inWater,species);
      if(['human','giraffe','horse','snake','rabbit'].includes(species))assert.ok(!a.inWater,species);
      for(const b of coast.obstacles)assert.ok(dist(a,b)>=a.radius+b.r-1e-6)
    }
    assert.ok(a.distance>0,species);
  }
});

test('La grimpe suit le tronc et le portage implique prise puis dépose',()=>{
  const tree={x:0,z:0,r:.3,h:1.75,tree:true};
  const climber=createAgent({id:'l',species:'lizard',x:0,z:-1.6,allowed:['crawl','climb'],zone});
  const env={obstacles:[tree],trees:[tree]};
  let highest=0;
  for(let i=0;i<180;i++){
    stepAgents([climber],.1,env);
    highest=Math.max(highest,climber.y);
    assert.ok(dist(climber,tree)>=climber.radius+tree.r)
  }
  assert.ok(highest>1.3);
  const human=createAgent({id:'h',species:'human',autonomy:'off'});
  for(const [clip,carrying] of [['pickup',true],['carry',true],['drop',false]]){
    human.clip=clip;stepAgents([human],.8,{});
    assert.equal(human.carrying,carrying)
  }
});

test('Banc, troupeau, cohésion et dispersion modifient les distances sans chevauchement',()=>{
  for(const group of ['school','scatter','herd','together']){
    const actors=[0,1,2,3].map(i=>createAgent({id:i,species:'fish',group,z:-3,
      x:(i-1.5)*(group==='scatter'?.7:2),zone:{x:0,z:-3,r:5},speed:.8,radius:.2}));
    const gap=()=>actors.reduce((s,p)=>s+actors.reduce((t,q)=>t+dist(p,q),0),0)/12;
    const start=gap();
    for(let i=0;i<120;i++){
      stepAgents(actors,1/30,coast);
      for(const a of actors)for(const b of actors)if(a!==b)assert.ok(dist(a,b)>=a.radius+b.radius)
    }
    assert.ok(group==='scatter'?gap()>start:gap()<start,group);
  }
});

test('Écureuil · le bond relie deux arbres en hauteur sans traverser les troncs',()=>{
  const trees=[{x:-5.8,z:1.35,r:.21,h:1.64,tree:true},{x:-7.1,z:2.9,r:.25,h:1.9,tree:true}];
  const a=createAgent({id:'b',species:'squirrel',x:-5,z:1,zone:{x:-5,z:1.5,r:4},allowed:['climb','hop']});
  let leap=false,reached=false;
  for(let i=0;i<180;i++){
    stepAgents([a],.1,{trees,obstacles:trees});
    for(const tree of trees)assert.ok(dist(a,tree)>=a.radius+tree.r);
    if(a.action==='hop'&&a.altitude>1.3)leap=true;
    if(leap&&a.altitude>1.3&&dist(a,trees[1])<.9)reached=true
  }
  assert.ok(leap&&reached)
});
