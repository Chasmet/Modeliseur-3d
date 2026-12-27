import {compressGlb,expandGlb,readGlb} from '../lossless-glb.js';
import {inspectAsset,compareAssets} from './audit.js';

let original=null;
const clean=value=>{
  if(Array.isArray(value))return value.map(clean);
  if(value&&typeof value==='object')return Object.fromEntries(Object.entries(value).filter(([k])=>!k.startsWith('_')).map(([k,v])=>[k,clean(v)]));
  return value;
};
self.onmessage=async({data})=>{
  const {id,action,bytes,options}=data;
  const progress=(value,total)=>self.postMessage({id,progress:typeof value==='string'?value:('Blocs vérifiés : '+value+' / '+total)});
  try{
    if(action==='load'){
      original=null;
      const next=new Uint8Array(bytes);
      readGlb(next); // Refuse external resources before any renderer is allowed to see them.
      const report=await inspectAsset(next,progress);
      if(report.ok)original=next;
      self.postMessage({id,result:{report:clean(report)}});
      return;
    }
    if(!original)throw new Error('Choisis un GLB valide avant de continuer.');
    let candidate,detail;
    if(action==='compress'){
      progress('Compression sans perte des données originales…');
      const input=await expandGlb(original);
      const compressed=await compressGlb(input,progress,options);
      if(options?.compressAnimations===false&&readGlb(original).compressed){
        candidate=compressed.bytes??input.slice();
        detail='Données d’animation laissées non compressées selon le réglage choisi. La copie peut être plus grande que l’original déjà compressé.';
      }else if(compressed.bytes&&compressed.bytes.length<original.length){candidate=compressed.bytes;detail=compressed.blocks+' blocs compressés sans perte.'}
      else{candidate=original.slice();detail='Aucune réduction supplémentaire avec ces réglages. La copie conserve la taille et les données de l’original.'}
    }else if(action==='expand'){
      progress('Restauration et vérification du GLB standard…');
      candidate=(await expandGlb(original)).slice();detail='Copie GLB standard. Les données originales sont conservées.';
    }else if(action==='compare'){
      candidate=new Uint8Array(bytes);detail='Fichier relu et comparé à l’original.';
    }else throw new Error('Opération inconnue.');
    const report=await compareAssets(original,candidate,progress);
    // Drop inspection buffers/documents; only the bytes to preview and a bounded report cross the worker boundary.
    const result={bytes:candidate.buffer,report:clean(report),detail};
    self.postMessage({id,result},[candidate.buffer]);
  }catch(error){self.postMessage({id,error:error?.message||'Vérification impossible. Aucun export validé.'})}
};
