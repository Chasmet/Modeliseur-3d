import test from 'node:test';
import assert from 'node:assert/strict';
import {profiles,importedProfile,groundDemo,families,suggestProfile} from './studio/profiles.js';
import {sampleBody,attach,measureSupport} from './studio/pipeline.js';
import {inspect,writeGLB} from './studio/codec.js';
import {studioCatalogue,choices,initStyles,styled} from './studio/styles.js';
import {verifyExport} from './studio/living/export.js';
import validator from 'gltf-validator';
import {createHash} from 'node:crypto';
for(const profile in profiles)test('Sync Démo · styles et réouverture · '+profile,async()=>{
 const sample=sampleBody(profile),m=inspect(sample.buffer),rig=attach(m,profile,{},sample);
 const p={profile,m,rig,bones:rig.bones,lift:true,support:measureSupport(m,rig,profile)};
 initStyles(p);
 const cat=studioCatalogue(profile,p.bones);
 assert.ok(cat.ids.includes(groundDemo(profile)));
 assert.ok(families.flatMap(a=>a[1]).includes(profile));
 const clips=[];
 for(const id of cat.ids){
  const list=choices(profile,id);
  assert.ok(list.length>=(id==='pose'?profile==='human'?20:10:15));
  const distinct=new Set();
  for(let n=0;n<list.length;n++){
   const clip=styled(p,id,n);
   const hash=createHash('sha256');
   for(const {values,times,path} of clip.tracks){
    assert.ok(values.every(Number.isFinite));
    if(id==='pose')assert.deepEqual(values.slice(0,values.length/2),values.slice(values.length/2),profile+' '+n+' '+path);
    hash.update(Int32Array.from(values,x=>Math.round(x*1e4)));
    assert.ok(times.every((v,i)=>!i||v>times[i-1]));
   }
   distinct.add(hash.digest('hex'));
   if(n===(cat.ids.indexOf(id)+3)%list.length)clips.push(clip)
  }
  assert.equal(distinct.size,list.length,profile+' '+id)
 }
 const bytes=writeGLB(m,rig,clips,false,profile),decoded=inspect(bytes);
 assert.equal(importedProfile(decoded),profile);
 const result=await validator.validateBytes(new Uint8Array(bytes));
 assert.equal(result.issues.numErrors,0,JSON.stringify(result.issues.messages.slice(0,2)));
 const {asset}=await verifyExport(bytes,m);
 assert.equal(asset.animations.length,cat.ids.length);
});
test('Espèces importées',()=>{
 for(const [key,name] of Object.entries({rabbit:'Lapin',otter:'Loutre',frog:'Grenouille',snake:'Serpent',squirrel:'Écureuil',crab:'Crabe',lizard:'Lézard',giraffe:'Girafe'}))assert.equal(suggestProfile('KAYRO_'+name+'.glb'),key)
});
