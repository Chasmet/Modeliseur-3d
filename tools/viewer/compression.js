import {compressGlb,expandGlb,readGlb} from './lossless-glb.js';
const $=id=>document.getElementById(id),native=window.CompressionAndroid;
let source=null,output=null,busy=false;
const mb=n=>(n/1e6).toLocaleString('fr-FR',{minimumFractionDigits:2,maximumFractionDigits:2})+' Mo';
const paint=()=>new Promise(r=>setTimeout(r,32));
function message(text,ok=false){$('status').textContent=text;$('status').className=ok?'ok':''}
function setBusy(on){busy=on;for(const id of ['choose','last','back'])$(id).disabled=on;for(const id of ['compress','expand'])$(id).disabled=on||!source;$('save').disabled=on||!output;$('progress').hidden=!on;if(on)$('progress').removeAttribute('value')}
function reset(){output=null;$('result').hidden=true;$('save').disabled=true}
window.compressionLoad=(uri,name,size)=>{
  if(!/^https:\/\/modeliseur\.local\/compression\/input\/[a-f0-9-]+\.glb$/.test(uri)||!Number.isSafeInteger(size)||size>64*1024*1024)return;
  source={uri,name:String(name),size};reset();$('source').textContent=source.name+' · '+mb(size);setBusy(false);message('Modèle prêt.');
};
window.compressionMessage=(text,ok)=>{setBusy(false);message(text,ok)};
async function process(restore){
  if(busy||!source)return;
  reset();setBusy(true);message(restore?'Vérification et restauration…':'Analyse des blocs du GLB…');
  try{
    await paint();const response=await fetch(source.uri,{cache:'no-store'});if(!response.ok)throw new Error('Modèle inaccessible.');
    const input=await response.arrayBuffer();if(input.byteLength!==source.size)throw new Error('Fichier incomplet.');
    const parsed=readGlb(input);
    let bytes,detail;
    if(restore){
      if(!parsed.compressed){message('Ce fichier est déjà un GLB standard. Original conservé.',true);return}
      bytes=await expandGlb(input);detail='Données restaurées et comparées à chaque bloc décompressé.';
    }else{
      const r=await compressGlb(input,(done,total)=>{message('Compression des blocs · '+done+' / '+total);$('progress').max=total;$('progress').value=done});
      if(!r.bytes){message(r.reason+' Original conservé.',true);return}
      bytes=r.bytes;detail=r.blocks+' blocs compressés. Tous les blocs décompressés et la structure GLB ont été comparés.';
    }
    output={bytes,name:source.name+(restore?'-standard':'-compresse')+'.glb'};
    $('before').textContent=mb(input.byteLength);$('after').textContent=mb(bytes.byteLength);
    $('gain').textContent=restore?'GLB standard':('−'+(100*(1-bytes.byteLength/input.byteLength)).toLocaleString('fr-FR',{maximumFractionDigits:1})+' %');
    $('check').textContent=detail;$('result').hidden=false;message('Vérification terminée. Enregistre une nouvelle copie.',true);
  }catch(e){reset();message(e?.message||'Compression impossible. Original conservé.')}
  finally{setBusy(false)}
}
$('choose').onclick=()=>{setBusy(true);message('Choisis un fichier…');native.choose()};
$('last').onclick=()=>{setBusy(true);message('Lecture du dernier modèle…');native.last()};
$('back').onclick=()=>native.back();
$('compress').onclick=()=>process(false);$('expand').onclick=()=>process(true);
$('save').onclick=async()=>{
  if(!output||busy)return;
  setBusy(true);
  try{
    const {bytes,name}=output;message('Préparation de la nouvelle copie…');await paint();
    if(!native.begin(name,bytes.byteLength))throw new Error('Impossible de préparer la copie.');
    for(let i=0;i<bytes.length;i+=131072){
      const end=Math.min(i+131072,bytes.length);let encoded='';
      for(let j=i;j<end;j+=8192)encoded+=String.fromCharCode(...bytes.subarray(j,Math.min(end,j+8192)));
      if(!native.chunk(btoa(encoded)))throw new Error('Copie interrompue.');
      if(i%(131072*16)===0){$('progress').max=bytes.length;$('progress').value=end;await paint()}
    }
    message('Choisis le dossier de destination…');native.finish();
  }catch(e){native.cancel();setBusy(false);message(e.message||'Export impossible.')}
};
if(!native){message('Ouvre cet outil dans Sync 3D.');setBusy(true)}
