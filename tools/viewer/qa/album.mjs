import assert from 'node:assert/strict';
import {readFile,mkdir,writeFile} from 'node:fs/promises';
import {resolve,dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
import {chromium} from 'playwright';
import {sampleBody,make,attach,measureSupport} from '../studio/pipeline.js';
import {inspect,writeGLB} from '../studio/codec.js';
import {readGlb,expandGlb} from '../lossless-glb.js';

const here=dirname(fileURLToPath(import.meta.url)),root=resolve(here,'../../..');
function animated(profile){
  const sample=sampleBody(profile),source=inspect(sample.buffer),rig=attach(source,profile,{},sample);
  const project={profile,bones:rig.bones,support:measureSupport(source,rig,profile)};
  return new Uint8Array(writeGLB(source,rig,['idle','walk','run'].map(id=>make(project,id,1,true)),false,profile));
}
const original=animated('human');
const base='https://modeliseur.local';
const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--use-angle=swiftshader','--enable-unsafe-swiftshader']});
try {
 const page=await browser.newPage({viewport:{width:390,height:844},isMobile:true,hasTouch:true});
 const errors=[];
 page.on('pageerror',e=>{errors.push(e.message);console.log(e.message)});
 page.on('console',m=>{if(m.type()==='error')console.log(m.text().slice(0,200))});
 const id='12345678123456781234567812345678';
 await page.route('**/*',async r=>{
  const u=new URL(r.request().url());
  if(u.origin!==base)return r.abort();
  if(u.pathname==='/model/'+id+'.glb')return r.fulfill({body:Buffer.from(original),contentType:'model/gltf-binary'});
  if(['/viewer/index.html','/viewer/viewer.js'].includes(u.pathname))
   return r.fulfill({body:await readFile(resolve(root,'app/src/main/assets'+u.pathname)),contentType:u.pathname.endsWith('.html')?'text/html':'application/javascript'});
  return r.abort();
 });
 await page.goto(base+'/viewer/index.html?id='+id+'&play=1');
 await page.waitForSelector('#animation:not([hidden])',{timeout:30000});
 const sel=page.locator('#clips'), pause=page.locator('#pause');
 assert.equal(await sel.inputValue(),'0');
 assert.equal(await page.locator('#clips option').count(),4);
 await pause.click();assert.equal(await pause.textContent(),'Lecture');
 await pause.click();assert.equal(await pause.textContent(),'Pause');
 await sel.selectOption('1');assert.equal(await sel.inputValue(),'1');
 const a=await page.locator('canvas').screenshot();await page.waitForTimeout(360);
 const b=await page.locator('canvas').screenshot();assert.ok(!a.equals(b));
 await sel.selectOption('');assert.ok(await pause.isDisabled());
 assert.deepEqual(errors,[]);
 console.log('ALBUM_WEBGL_OK',await page.locator('#clips option').allTextContents());
} finally {await browser.close()}
