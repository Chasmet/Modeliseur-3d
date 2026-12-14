import {CompressionPreview} from './compression/preview.js';

const $=id=>document.getElementById(id),native=window.CompressionAndroid;
const MAX=64*1024*1024,icons={pass:'✅',warn:'⚠️',fail:'❌',na:'—'};
const mb=n=>(n/1e6).toLocaleString('fr-FR',{minimumFractionDigits:2,maximumFractionDigits:2})+' Mo';
const seconds=n=>Number.isFinite(n)?n.toLocaleString('fr-FR',{maximumFractionDigits:2})+' s':'—';
const clock=n=>Math.floor((Number(n)||0)/60)+':'+String(Math.floor((Number(n)||0)%60)).padStart(2,'0');
const paint=()=>new Promise(resolve=>setTimeout(resolve,16));
let source=null,sourceBytes=null,sourceReport=null,sourceRuntime=null,sourceSafe=false;
let output=null,candidateReady=false,previewReady=false,rendererHealthy=true,preview=null,view='original';
let busy=false,cancelable=false,worker=null,workerLoaded=false,pending=null,nextId=0,epoch=0;
let activeReport=null,activeRuntime=null,settingsDirty=false,savedAvailable=false;

function message(text,kind=''){ $('status').textContent=String(text);$('status').className=kind; }
function refresh(){
  for(const id of ['choose','last','back'])$(id).disabled=busy||!native;
  for(const id of ['compress','expand','effort','compress-animations'])$(id).disabled=busy||!sourceSafe;
  $('save').disabled=busy||!output?.verified||settingsDirty||!rendererHealthy;
  $('retest').disabled=busy||!output||settingsDirty;
  $('reopen').disabled=busy;$('reopen').hidden=!savedAvailable;
  $('view-original').disabled=!previewReady;
  $('view-candidate').disabled=$('view-compare').disabled=!candidateReady;
  for(const id of ['camera','skeleton'])$(id).disabled=!previewReady;
  const animated=previewReady&&Boolean(sourceReport?.animations?.length);
  for(const id of ['clips','play','pause','stop','timeline','loop','speed'])$(id).disabled=!animated;
  $('progress').hidden=!busy;$('cancel-work').hidden=!busy||!cancelable;
}
function setBusy(on,canCancel=false){busy=on;cancelable=on&&canCancel;if(on)$('progress').removeAttribute('value');refresh()}
function makeWorker(){
  if(worker)return;
  worker=new Worker('compression-worker.js');
  worker.onmessage=({data})=>{
    if(!pending||data.id!==pending.id)return;
    if(data.progress!==undefined){message(data.progress);return}
    const request=pending;pending=null;
    if(data.error)request.reject(new Error(data.error));else request.resolve(data.result);
  };
  worker.onerror=event=>{
    event.preventDefault();const request=pending;pending=null;
    worker?.terminate();worker=null;workerLoaded=false;
    request?.reject(new Error('Le moteur local de vérification a été interrompu. Relance le traitement.'));
  };
}
function run(action,bytes,options){
  makeWorker();
  return new Promise((resolve,reject)=>{
    if(pending){reject(new Error('Un contrôle est déjà en cours.'));return}
    const id=++nextId;pending={id,resolve,reject};
    const buffer=bytes?bytes.slice().buffer:undefined;
    worker.postMessage({id,action,bytes:buffer,options},buffer?[buffer]:[]);
  });
}
function killWorker(){
  worker?.terminate();worker=null;workerLoaded=false;
  const request=pending;pending=null;request?.reject(new Error('Traitement annulé.'));
}
async function ensureWorker(){
  if(workerLoaded)return;
  const {report}=await run('load',sourceBytes);
  if(!report.ok)throw new Error('Le fichier original ne passe plus les contrôles techniques.');
  workerLoaded=true;
}
function initPreview(){
  if(preview)return preview;
  rendererHealthy=true;
  preview=new CompressionPreview($('stage'),{
    onStatus:text=>{$('viewer-status').textContent=text},
    onError:error=>{
      rendererHealthy=false;sourceSafe=false;previewReady=false;candidateReady=false;
      if(output)output.verified=false;
      $('viewer-status').textContent=error.message||'Affichage 3D interrompu.';
      failReport(new Error('Le lecteur 3D est interrompu. Réimporte le modèle ou relance les vérifications pour recréer l’aperçu.'));
    },
    onTime:({time,duration,playing})=>{
      $('timeline').max=Math.max(.01,duration||0);$('timeline').value=time||0;
      $('time').textContent=clock(time)+' / '+clock(duration);
      $('play').setAttribute('aria-pressed',String(playing));
    }
  });
  preview.setLoop($('loop').checked);preview.setSpeed(Number($('speed').value));
  return preview;
}
async function ensureHealthyPreview(token){
  if(rendererHealthy&&previewReady)return;
  preview?.dispose();preview=null;previewReady=false;candidateReady=false;
  const runtime=runtimeChecked(await initPreview().loadOriginal(sourceBytes),sourceReport);
  if(token!==epoch)return;
  if(!runtime.ok||!rendererHealthy)throw new Error('Le lecteur 3D ne peut pas valider le modèle sur cet appareil.');
  sourceRuntime=runtime;sourceSafe=true;previewReady=true;
  if(sourceReport.animations.length){preview.setAnimation(Number($('clips').value)||0);preview.stop()}
  preview.setSkeleton($('skeleton').getAttribute('aria-pressed')==='true');setView('original');
}
function setView(next){
  if(next!=='original'&&!candidateReady)return;
  view=next;preview?.setView(next);
  for(const v of ['original','candidate','compare'])$('view-'+v).setAttribute('aria-pressed',String(v===next));
  $('label-left').hidden=!previewReady||next==='candidate';
  $('label-right').hidden=!previewReady||next==='original';
  $('divider').hidden=next!=='compare';
}
function clearCandidate(){
  output=null;candidateReady=false;settingsDirty=false;activeRuntime=null;
  preview?.clearCandidate();setView('original');$('metrics').hidden=true;
  $('saved').hidden=true;savedAvailable=false;refresh();
}
function cleanReport(){
  $('report').hidden=true;$('checks').replaceChildren();$('counts').replaceChildren();$('animation-list').replaceChildren();
  activeReport=null;activeRuntime=null;
}
function runtimeChecked(runtime,expected){
  const expectedClips=expected?.animations??[],clips=runtime?.animations??[];
  const countOk=clips.length===expectedClips.length&&clips.every((clip,i)=>Math.abs((clip.duration??0)-(expectedClips[i]?.duration??0))<1e-4);
  return {...runtime,ok:Boolean(runtime?.ok)&&countOk,checks:[...(runtime?.checks??[]),{
    id:'loaded-animations',status:countOk?(clips.length?'pass':'na'):'fail',
    title:clips.length?'Animations reconnues par le lecteur':'Animations du modèle',
    detail:countOk?(clips.length+' animation(s) chargée(s), durées comparées aux données du GLB.'):'Une animation ou sa durée diffère entre le fichier et le lecteur.'
  }]};
}
function showReport(report,runtime=null,comparing=false){
  activeReport=report;activeRuntime=runtime;
  $('report').hidden=false;
  $('report-title').textContent=comparing?'4. Bilan de la comparaison':'Bilan du fichier original';
  const ok=Boolean(report?.ok)&&Boolean(runtime?.ok);
  const checks=[...(report?.checks??[]),...(runtime?.checks??[])];
  const warn=checks.some(c=>c.status==='warn');
  $('verdict').textContent=ok?(comparing?(warn?'Données conservées. Consulte les avertissements avant l’export.':'La copie a passé les contrôles de conservation et de lecture.'):'Original analysé. Tu peux tester ses animations puis lancer la compression.'):'La validation a échoué. L’export reste désactivé.';
  $('verdict').className=ok?(warn?'warning':'ok'):'error';
  $('checks').replaceChildren();
  for(const check of checks){
    const li=document.createElement('li'),title=document.createElement('strong'),detail=document.createElement('small');
    li.className=check.status;title.textContent=(icons[check.status]??'—')+' '+check.title;detail.textContent=check.detail??'';
    li.append(title,detail);$('checks').append(li);
  }
  const original=report?.original??report,candidate=comparing?report?.candidate:null;
  $('counts').replaceChildren();
  for(const [key,label] of [['animations','Animations'],['skins','Squelettes'],['bones','Os référencés'],['meshes','Maillages'],['images','Images'],['textures','Textures'],['materials','Matériaux']]){
    const tr=document.createElement('tr');for(const text of [label,original?.counts?.[key]??'—',candidate?.counts?.[key]??'—']){const td=document.createElement('td');td.textContent=String(text);tr.append(td)}$('counts').append(tr);
  }
  $('animation-list').replaceChildren();
  for(const [i,clip] of (original?.animations??[]).entries()){
    const other=candidate?.animations?.[i],tr=document.createElement('tr');
    for(const text of [clip.name||'Animation '+(i+1),seconds(clip.duration)+' · '+clip.channels+' canaux',candidate?(other?seconds(other.duration)+' · '+other.channels+' canaux':'❌ Absente'):'—']){
      const td=document.createElement('td');td.textContent=text;tr.append(td);
    }$('animation-list').append(tr);
  }
  const details=[...(report?.errors??[]),...(report?.warnings??[]),...(runtime?.errors??[]),...(runtime?.warnings??[])];
  $('issue-details').hidden=!details.length;$('issues').replaceChildren();
  for(const item of details.slice(0,100)){
    const li=document.createElement('li');li.textContent=typeof item==='string'?item:(item.message??item.detail??JSON.stringify(item));$('issues').append(li);
  }
}
function failReport(error){
  if(output)output.verified=false;
  const text=error?.message||'Vérification impossible.';
  showReport({ok:false,original:sourceReport,checks:[...(activeReport?.checks??[]).filter(c=>c.id!=='processing'),{id:'processing',status:'fail',title:'Vérification interrompue',detail:text}],errors:[text]},null,Boolean(sourceReport));
  message(text,'error');refresh();
}
async function fetchFile(uri,size){
  if(!/^https:\/\/modeliseur\.local\/compression\/input\/[a-f0-9-]+\.glb$/.test(uri)||!Number.isSafeInteger(size)||size<28||size>MAX)throw new Error('Fichier local invalide.');
  const response=await fetch(uri,{cache:'no-store'});if(!response.ok)throw new Error('Modèle inaccessible.');
  const bytes=new Uint8Array(await response.arrayBuffer());if(bytes.length!==size)throw new Error('Fichier incomplet.');return bytes;
}
window.compressionLoad=async(uri,name,size)=>{
  const token=++epoch;killWorker();clearCandidate();cleanReport();sourceSafe=false;previewReady=false;
  source={uri,name:String(name),size};sourceBytes=null;sourceReport=null;sourceRuntime=null;
  preview?.dispose();preview=null;$('empty').hidden=false;$('empty').textContent='Analyse du modèle…';
  $('source').textContent=source.name+' · '+mb(size);setBusy(true,true);message('Détection des animations et validation du GLB…');
  try{
    const bytes=await fetchFile(uri,size);if(token!==epoch)return;sourceBytes=bytes;
    const {report}=await run('load',sourceBytes);if(token!==epoch)return;
    sourceReport=report;workerLoaded=report.ok;
    if(!report.ok){showReport(report,null);message('Le fichier original contient des erreurs.','error');return}
    message('Chargement 3D et test des animations originales…');
    sourceRuntime=runtimeChecked(await initPreview().loadOriginal(sourceBytes),report);if(token!==epoch)return;
    previewReady=rendererHealthy;$('empty').hidden=true;sourceSafe=sourceRuntime.ok&&rendererHealthy;
    $('clips').replaceChildren();
    for(const [i,clip] of report.animations.entries())$('clips').add(new Option((clip.name||'Animation '+(i+1))+' · '+seconds(clip.duration),String(i)));
    if(!report.animations.length)$('clips').add(new Option('Aucune animation dans l’original',''));
    else{preview.setAnimation(0);preview.stop()}
    setView('original');showReport(report,sourceRuntime);
    message(sourceSafe?'Modèle prêt. Teste les animations ou lance la compression.':'Le lecteur signale une incompatibilité. Consulte le bilan.',sourceSafe?'ok':'error');
  }catch(error){if(token===epoch){$('empty').textContent='Le modèle n’a pas pu être chargé.';failReport(error)}}
  finally{if(token===epoch)setBusy(false)}
};
window.compressionMessage=(text,ok)=>{setBusy(false);message(text,ok?'ok':'')};
window.compressionExportError=text=>{
  savedAvailable=false;$('saved').hidden=true;
  failReport(new Error(String(text)));setBusy(false);
};
window.compressionActive=active=>preview?.setActive(Boolean(active));
async function acceptCandidate(result,kind,token){
  if(token!==epoch)return;
  const bytes=new Uint8Array(result.bytes),report=result.report;
  if(!report.ok){showReport(report,null,true);message('Une différence ou une erreur a été détectée. Export désactivé.','error');return}
  message('Test de lecture de la copie et de chacune de ses animations…');
  const runtime=runtimeChecked(await initPreview().loadCandidate(bytes),report.candidate);
  if(token!==epoch)return;
  candidateReady=rendererHealthy;output={bytes,name:source.name+(kind==='expand'?'-standard':'-compresse')+'.glb',verified:runtime.ok&&rendererHealthy};settingsDirty=false;
  $('before').textContent=mb(source.size);$('after').textContent=mb(bytes.length);
  const gain=100*(1-bytes.length/source.size);
  $('gain').textContent=gain>=0?gain.toLocaleString('fr-FR',{maximumFractionDigits:1})+' %':'+'+(-gain).toLocaleString('fr-FR',{maximumFractionDigits:1})+' %';
  $('gain').className=gain<0?'warning':'';
  $('compression-detail').textContent=result.detail;$('metrics').hidden=false;
  showReport(report,runtime,true);setView('compare');
  message(runtime.ok?'Vérifications terminées. Compare les modèles puis exporte ta copie.':'Le test de lecture a échoué. Export désactivé.',runtime.ok?'ok':'error');
}
async function process(kind){
  if(busy||!sourceSafe)return;
  const token=++epoch;clearCandidate();preview?.pause();setBusy(true,true);
  message(kind==='expand'?'Préparation de la copie standard…':'Recherche de la meilleure réduction sans perte…');
  try{
    await ensureWorker();
    const result=await run(kind,undefined,{effort:$('effort').value,compressAnimations:$('compress-animations').checked});
    await acceptCandidate(result,kind,token);
  }catch(error){if(token===epoch)failReport(error)}
  finally{if(token===epoch)setBusy(false)}
}
async function retest(bytes,exported=false){
  const pendingSettings=settingsDirty,previousName=output?.name;
  const token=++epoch;preview?.pause();candidateReady=false;preview?.clearCandidate();setView('original');setBusy(true,true);
  if(output)output.verified=false;
  try{
    await ensureHealthyPreview(token);if(token!==epoch)return;
    await ensureWorker();const result=await run('compare',bytes);await acceptCandidate(result,'compare',token);
    if(token!==epoch)return;
    settingsDirty=pendingSettings;if(output&&previousName)output.name=previousName;
    if(exported&&output?.verified){
      savedAvailable=true;$('saved').hidden=false;$('saved').className='ok';
      $('saved').textContent='✅ Fichier enregistré, relu et vérifié dans cet atelier.';
      message('L’export a été relu. Tu peux tester ses animations directement ici.','ok');
    }
    if(settingsDirty)message('Copie revérifiée. Les nouveaux réglages restent à appliquer : relance la compression.');
  }catch(error){if(token===epoch)failReport(error)}
  finally{if(token===epoch)setBusy(false)}
}
window.compressionSaved=async(uri,name,size)=>{
  setBusy(true);message('Relecture et contrôle du fichier réellement enregistré…');
  try{const bytes=await fetchFile(uri,size);await retest(bytes,true)}catch(error){failReport(error);setBusy(false)}
};
$('choose').onclick=()=>{setBusy(true);message('Choisis un fichier…');native.choose()};
$('last').onclick=()=>{setBusy(true);message('Lecture du dernier modèle…');native.last()};
$('back').onclick=()=>native.back();
$('compress').onclick=()=>process('compress');$('expand').onclick=()=>process('expand');
for(const v of ['original','candidate','compare'])$('view-'+v).onclick=()=>setView(v);
$('clips').onchange=()=>{preview?.setAnimation(Number($('clips').value));preview?.stop()};
$('play').onclick=()=>preview?.play();$('pause').onclick=()=>preview?.pause();$('stop').onclick=()=>preview?.stop();
$('timeline').oninput=()=>preview?.seek(Number($('timeline').value));
$('loop').onchange=()=>preview?.setLoop($('loop').checked);$('speed').onchange=()=>preview?.setSpeed(Number($('speed').value));
$('camera').onclick=()=>preview?.resetCamera();
$('skeleton').onclick=()=>{const show=$('skeleton').getAttribute('aria-pressed')!=='true';$('skeleton').setAttribute('aria-pressed',String(show));preview?.setSkeleton(show)};
for(const id of ['effort','compress-animations'])$(id).onchange=()=>{
  if(output){settingsDirty=true;output.verified=false;message('Réglages modifiés. Relance la compression pour valider une nouvelle copie.');refresh()}
};
$('retest').onclick=()=>{if(output&&!busy)retest(output.bytes)};
$('reopen').onclick=()=>{if(!busy){setBusy(true);message('Relecture du fichier enregistré…');native.reopenSaved()}};
$('cancel-work').onclick=()=>{
  ++epoch;killWorker();candidateReady=false;preview?.clearCandidate();setView('original');
  if(!sourceSafe&&!output){preview?.dispose();preview=null;previewReady=false;$('empty').hidden=false;$('empty').textContent='Import annulé. Choisis à nouveau un modèle.';}
  if(output)output.verified=false;setBusy(false);
  message('Traitement annulé. Le fichier original est conservé.');
};
$('save').onclick=async()=>{
  if(!output?.verified||busy||settingsDirty||!rendererHealthy)return;
  setBusy(true);preview?.pause();
  try{
    await preview.ensureRendered();
    if(!rendererHealthy||!preview.healthy)throw new Error('Le rendu 3D doit être rétabli avant l’export.');
    const {bytes,name}=output;message('Préparation de la copie validée…');await paint();
    if(!native.begin(name,bytes.byteLength))throw new Error('Impossible de préparer la copie.');
    for(let i=0;i<bytes.length;i+=131072){
      const end=Math.min(i+131072,bytes.length);let encoded='';
      for(let j=i;j<end;j+=8192)encoded+=String.fromCharCode(...bytes.subarray(j,Math.min(end,j+8192)));
      if(!native.chunk(btoa(encoded)))throw new Error('Copie interrompue.');
      if(i%(131072*16)===0){$('progress').max=bytes.length;$('progress').value=end;await paint()}
    }
    message('Choisis le dossier de destination…');native.finish();
  }catch(error){native.cancel();setBusy(false);message(error.message||'Export impossible.','error')}
};
window.addEventListener('pagehide',()=>{killWorker();preview?.dispose()});
if(!native){message('Ouvre cet atelier dans l’APK personnel Sync 3D.');setBusy(false)}else refresh();
