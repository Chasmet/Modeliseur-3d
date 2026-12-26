import {PROJECT_LIMIT} from './project.js';
import {MOTION_GLB_LIMIT} from '../../lossless-glb.js';

const native=window.StudioAndroid;
const later=()=>new Promise(resolve=>setTimeout(resolve,0));

export async function saveCopy(buffer,filename,project,game=null){
  if(!native){
    const type=game==='godot'?'application/zip':project?'application/octet-stream':'model/gltf-binary';
    const url=URL.createObjectURL(new Blob([buffer],{type})),a=document.createElement('a');
    a.href=url;a.download=filename;a.click();
    setTimeout(()=>URL.revokeObjectURL(url),60000);return
  }
  const bytes=new Uint8Array(buffer);
  const started=game?native.beginGame(filename,bytes.length,game==='godot'):project?native.beginProject(filename,bytes.length):native.beginLiving(filename,bytes.length);
  if(!started)throw new Error('Une copie est déjà en cours ou l’espace disponible est insuffisant.');
  try{
    for(let i=0;i<bytes.length;i+=131072){
      const end=Math.min(i+131072,bytes.length);
      let chunk='';
      for(let j=i;j<end;j+=8192)chunk+=String.fromCharCode(...bytes.subarray(j,Math.min(end,j+8192)));
      if(!native.chunk(btoa(chunk)))throw new Error('Écriture interrompue. Vérifie l’espace disponible.');
      if(i%2097152===0)await later()
    }
    native.finish()
  }catch(e){native.cancel();throw e}
}

// Android hands out app-local, single-use URLs. Do not fetch any path or
// network resource supplied by a project, its meshes or its filenames.
export function openFiles(host,receive,message){
  const picker=document.createElement('input');
  picker.type='file';picker.hidden=true;host.append(picker);
  let chain=Promise.resolve();
  function queue(get,name,project,terrain=false){
    chain=chain.then(async()=>{
      const buffer=await get();
      if(buffer.byteLength>(project?PROJECT_LIMIT:MOTION_GLB_LIMIT))throw new Error(project?'Projet supérieur à 256 Mio.':'GLB supérieur à 96 Mio.');
      await receive(buffer,name,project,terrain)
    }).catch(e=>message(e.message,true))
  }
  picker.onchange=()=>{
    for(const f of picker.files){
      const project=picker.accept==='.syncscene';
      if(f.size>(project?PROJECT_LIMIT:MOTION_GLB_LIMIT)){message(f.name+' dépasse la capacité de cet atelier.',true);continue}
      queue(()=>f.arrayBuffer(),f.name,project,!project&&!picker.multiple)
    }
    picker.value=''
  };
  function local(url,name,project,terrain=false){
    if(!/^https:\/\/modeliseur\.local\/model\/[a-f0-9-]+\.(glb|syncscene)$/.test(url))return;
    queue(async()=>{
      const response=await fetch(url);
      if(!response.ok)throw new Error('Accès au fichier expiré. Sélectionne à nouveau le document.');
      return response.arrayBuffer()
    },String(name),project,terrain)
  }
  window.livingTerrain=(url,name)=>local(url,name,false,true);
  window.livingLoad=(url,name)=>local(url,name,false);
  window.livingProject=(url,name)=>local(url,name,true);
  window.livingSaved=(ok,text)=>message(text,!ok);
  window.livingMessage=text=>message(text,true);
  return (project,terrain=false)=>{
    if(native){if(project)native.openProject();else if(terrain)native.openTerrain();else native.openLiving();return}
    picker.multiple=!project&&!terrain;picker.accept=project?'.syncscene':'.glb';picker.click()
  }
}
