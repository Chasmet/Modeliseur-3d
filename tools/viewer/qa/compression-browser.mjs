import assert from 'node:assert/strict';
import {readFile,mkdir,writeFile} from 'node:fs/promises';
import {resolve,dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
import {chromium} from 'playwright';
import {sampleBody,make,attach,measureSupport} from '../studio/pipeline.js';
import {inspect,writeGLB} from '../studio/codec.js';
import {readGlb,expandGlb} from '../lossless-glb.js';

const here=dirname(fileURLToPath(import.meta.url)),root=resolve(here,'../../..');
const assets=resolve(root,'app/src/main/assets/compression');
const evidence=process.env.COMPRESSION_QA_OUTPUT||resolve(root,'build/compression-browser');
await mkdir(evidence,{recursive:true});
function animated(profile){
  const sample=sampleBody(profile),source=inspect(sample.buffer),rig=attach(source,profile,{},sample);
  const project={profile,bones:rig.bones,support:measureSupport(source,rig,profile)};
  return new Uint8Array(writeGLB(source,rig,['idle','walk','run'].map(id=>make(project,id,1,true)),false,profile));
}
const original=animated('human');
const base='https://modeliseur.local';
const sourcePath='/compression/input/11111111-1111-4111-8111-111111111111.glb';
const savedPath='/compression/input/22222222-2222-4222-8222-222222222222.glb';
const files=new Map([[sourcePath,Buffer.from(original)]]),errors=[],requests=[];
let nativeReadbacks=0,lastSaved=null;
const browser=await chromium.launch({headless:true,executablePath:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE||undefined,
  args:['--no-sandbox','--disable-dev-shm-usage','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
const context=await browser.newContext({viewport:{width:390,height:844},deviceScaleFactor:1,isMobile:true,hasTouch:true,colorScheme:'dark'});
await context.route(base+'/**',async route=>{
  const path=new URL(route.request().url()).pathname;
  if(files.has(path)){await route.fulfill({status:200,body:files.get(path),contentType:'model/gltf-binary'});return}
  if(['/compression/index.html','/compression/compression.js','/compression/compression-worker.js'].includes(path)){
    const body=await readFile(resolve(assets,path.split('/').pop()));
    await route.fulfill({status:200,body,contentType:path.endsWith('.html')?'text/html':'application/javascript'});return;
  }
  requests.push(path);await route.abort();
});
const page=await context.newPage();
page.setDefaultTimeout(20000);page.setDefaultNavigationTimeout(30000);
const watchdog=setTimeout(()=>{console.error('Browser QA exceeded its 120 second budget');browser.close().finally(()=>process.exit(1));},120000);
page.on('pageerror',error=>errors.push(error.message));
page.on('console',message=>{if(message.type()==='error')errors.push(message.text())});
await page.exposeFunction('__saveNative',async encoded=>{
  const bytes=Buffer.from(encoded,'base64');
  files.set(savedPath,bytes);lastSaved=bytes;nativeReadbacks++;
  return {uri:base+savedPath,size:bytes.length};
});
await page.exposeFunction('__readNative',()=>{nativeReadbacks++;return {uri:base+savedPath,size:files.get(savedPath).length}});
await page.addInitScript(({base,sourcePath,size})=>{
  let chunks=[],expected=0;
  window.CompressionAndroid={
    choose(){window.compressionLoad(base+sourcePath,'Personnage-test',size)},
    last(){this.choose()},back(){window.__backCalled=true},
    begin(name,length){chunks=[];expected=length;return true},
    chunk(base64){chunks.push(base64);return true},
    async finish(){
      const decoded=chunks.map(value=>Uint8Array.from(atob(value),c=>c.charCodeAt(0)));
      const total=decoded.reduce((n,x)=>n+x.length,0);if(total!==expected)throw new Error('Export incomplet dans le pont de test');
      const joined=new Uint8Array(total);let offset=0;for(const value of decoded){joined.set(value,offset);offset+=value.length}
      let text='';for(let i=0;i<joined.length;i+=8192)text+=String.fromCharCode(...joined.subarray(i,i+8192));
      const saved=await window.__saveNative(btoa(text));window.compressionSaved(saved.uri,'Copie-test',saved.size);
    },
    async reopenSaved(){const saved=await window.__readNative();window.compressionSaved(saved.uri,'Copie-test',saved.size)},
    cancel(){chunks=[]}
  };
},{base,sourcePath,size:original.length});
try{
  console.log('Browser QA: import and visible viewport');
  await page.goto(base+'/compression/index.html');
  await page.locator('#choose').click();
  await page.waitForFunction(()=>!document.getElementById('compress').disabled,{},{timeout:30000});
  assert.equal(await page.locator('#clips option').count(),3);
  assert.equal(await page.locator('#save').isDisabled(),true);
  assert.equal(await page.locator('canvas').count(),1);
  const placement=await page.evaluate(()=>{
    const canvas=document.querySelector('canvas').getBoundingClientRect(),stage=document.getElementById('stage').getBoundingClientRect(),controls=document.querySelector('.viewer-controls').getBoundingClientRect();
    return {canvasTop:canvas.top,canvasBottom:canvas.bottom,stageTop:stage.top,stageBottom:stage.bottom,controlsTop:controls.top};
  });
  assert.ok(Math.abs(placement.canvasTop-placement.stageTop)<2&&placement.canvasBottom<=placement.stageBottom+2,'Le canvas est réellement visible dans sa zone, sans être rogné par les contrôles');
  assert.ok(placement.controlsTop>=placement.stageBottom,'Les commandes sont hors de la zone 3D');
  console.log('Browser QA: animation playback controls');
  await page.locator('#play').click();
  await page.waitForFunction(()=>Number(document.getElementById('timeline').value)>.1);
  await page.locator('#pause').click();
  const paused=await page.locator('#timeline').inputValue();
  await page.waitForTimeout(200);assert.equal(await page.locator('#timeline').inputValue(),paused);
  await page.locator('#stop').click();assert.equal(Number(await page.locator('#timeline').inputValue()),0);
  await page.locator('#clips').selectOption('1');await page.locator('#speed').selectOption('2');
  await page.locator('#loop').uncheck();
  await page.locator('#play').click();
  await page.waitForFunction(()=>document.getElementById('play').getAttribute('aria-pressed')==='false',{},{timeout:15000});
  assert.ok(Number(await page.locator('#timeline').inputValue())>0);
  await page.locator('#stop').click();await page.locator('#loop').check();
  console.log('Browser QA: compression and GPU recovery');
  await page.locator('#compress').click();
  await page.waitForFunction(()=>!document.getElementById('save').disabled,{},{timeout:30000});
  assert.equal(await page.locator('#view-compare').getAttribute('aria-pressed'),'true');
  assert.ok((await page.locator('#checks').innerText()).includes('conserv'));
  assert.equal(await page.locator('#checks .fail').count(),0);
  assert.equal(await page.locator('#clips option').count(),3);
  // A lost GPU context must invalidate the result; only recreating and rendering a fresh viewer may recover it.
  await page.evaluate(()=>document.querySelector('canvas').getContext('webgl2').getExtension('WEBGL_lose_context').loseContext());
  await page.waitForFunction(()=>document.getElementById('save').disabled);
  assert.ok(await page.locator('#checks .fail').count()>0);
  await page.locator('#retest').click();
  await page.waitForFunction(()=>!document.getElementById('save').disabled,{},{timeout:30000});
  await page.locator('#skeleton').click();assert.equal(await page.locator('#skeleton').getAttribute('aria-pressed'),'true');
  console.log('Browser QA: visible camera rendering');
  await page.locator('#play').click();
  await page.waitForFunction(()=>Number(document.getElementById('timeline').value)>.1);
  await page.locator('#pause').click();
  await page.locator('canvas').scrollIntoViewIfNeeded();
  const cameraBefore=await page.locator('canvas').screenshot();
  const box=await page.locator('canvas').boundingBox();
  await page.mouse.move(box.x+box.width*.3,box.y+box.height*.4);await page.mouse.down();
  await page.mouse.move(box.x+box.width*.5,box.y+box.height*.5,{steps:5});await page.mouse.up();
  await page.waitForTimeout(100);
  assert.notDeepEqual(await page.locator('canvas').screenshot(),cameraBefore,'La rotation modifie réellement le rendu visible');
  await page.mouse.wheel(0,-100);await page.locator('#camera').click();
  await page.locator('#preview-panel').scrollIntoViewIfNeeded();
  await page.screenshot({path:resolve(evidence,'compression-mobile.png'),fullPage:true});
  // Compact visual evidence can be read from CI logs without authenticating a separate artifact download.
  console.log('COMPRESSION_PREVIEW_PNG '+(await page.locator('#preview-panel').screenshot()).toString('base64'));
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>window.innerWidth),false,'pas de débordement horizontal');
  console.log('Browser QA: settings and export readback');
  await page.locator('#effort').selectOption('balanced');assert.equal(await page.locator('#save').isDisabled(),true);
  await page.locator('#compress').click();
  await page.waitForFunction(()=>!document.getElementById('save').disabled,{},{timeout:30000});
  await page.locator('#save').click();
  await page.waitForFunction(()=>!document.getElementById('saved').hidden&&document.getElementById('saved').textContent.includes('relu'),{},{timeout:30000});
  assert.equal(nativeReadbacks,1);assert.ok(lastSaved&&lastSaved.length<original.length);
  const restored=readGlb(await expandGlb(lastSaved)),initial=readGlb(original);
  assert.deepEqual(restored.doc.animations,initial.doc.animations);
  await page.locator('#reopen').click();
  await page.waitForFunction(()=>!document.getElementById('save').disabled,{},{timeout:30000});
  assert.equal(nativeReadbacks,2);
  await page.locator('#retest').click();
  await page.waitForFunction(()=>!document.getElementById('save').disabled,{},{timeout:30000});
  console.log('Browser QA: damaged export must fail');
  // The actual saved-file recheck must reject a deleted animation, not just compare counts shown by the UI.
  const raw=readGlb(original),doc=JSON.parse(JSON.stringify(raw.doc));doc.animations.pop();
  const json=Buffer.from(JSON.stringify(doc)),meta=Math.ceil(json.length/4)*4,bin=Math.ceil(raw.bin.length/4)*4;
  const corrupt=Buffer.alloc(28+meta+bin);[0x46546c67,2,corrupt.length,meta,0x4e4f534a].forEach((value,i)=>corrupt.writeUInt32LE(value,i*4));
  corrupt.fill(32,20,20+meta);json.copy(corrupt,20);corrupt.writeUInt32LE(bin,20+meta);corrupt.writeUInt32LE(0x004e4942,24+meta);Buffer.from(raw.bin).copy(corrupt,28+meta);
  files.set(savedPath,corrupt);
  await page.locator('#reopen').click();
  await page.waitForFunction(()=>document.getElementById('progress').hidden,{},{timeout:30000});
  assert.equal(await page.locator('#save').isDisabled(),true);
  assert.ok(await page.locator('#checks .fail').count()>0,'Une animation supprimée bloque export');
  await page.setViewportSize({width:1100,height:850});
  await page.screenshot({path:resolve(evidence,'compression-report-error.png'),fullPage:true});
  assert.deepEqual(errors,[],'Aucune erreur JS/WebAssembly/CSP');assert.deepEqual(requests,[],'Aucune ressource externe');
  const result={ok:true,tests:['import et détection de 3 animations','lecture, pause, arrêt, vitesse, fin sans boucle','comparaison synchronisée et caméra','réglages invalident ancien export','compression puis export et relecture','retest du vrai contenu relu','animation supprimée détectée et export bloqué','CSP WebAssembly/worker, aucun appel réseau externe','mise en page mobile sans débordement'],originalBytes:original.length,compressedBytes:lastSaved.length,nativeReadbacks,device:'Chromium bureau, vue mobile; pont Android simulé, aucun essai téléphone'};
  await writeFile(resolve(evidence,'results.json'),JSON.stringify(result,null,2));
  console.log(JSON.stringify(result,null,2));
}catch(error){
  console.error('État UI:',await page.locator('#status').textContent());
  console.error('Bilan:',await page.locator('#checks').innerText());
  console.error('Erreurs navigateur:',errors);await page.screenshot({path:resolve(evidence,'failure.png'),fullPage:true});throw error;
}finally{clearTimeout(watchdog);await browser.close()}
