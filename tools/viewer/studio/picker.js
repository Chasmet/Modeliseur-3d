import {profiles,families,isAnimal,hasWings} from './profiles.js';
const icons={
  human:'M13 5a3 3 0 1 1 6 0 3 3 0 1 1-6 0ZM6 10l10 2 10-2M16 12v7m-6 10 6-10 6 10',
  ape:'M12 9a5 5 0 1 1 10 0 5 5 0 0 1-10 0ZM10 11C4 12 6 21 3 27h5m14-16c6 2 4 11 7 16h-5m-12-9 1 5-2 5m10-10-2 5 2 5M14 10h6',
  humanoid:'M11 5l5 2 5-2-1 6-4 3-4-3-1-6ZM10 13l-6 3-1 10h3l3-7 3 4-2 6m12-16 6 3 1 10h-3l-3-7-3 4 2 6M16 16v5',
  quad:'M6 17c0-6 12 1 15-6l1-5 3 4 5 2-1 3-5 1-2 5 1 6h-3l-3-7-5 1-2 6H7l1-7C4 20 2 15 2 10',
  beast:'M7 16 5 9l8 3 5-1 5-5v5l6 1-1 5-6 2v8h-4l-1-6h-6l-2 6H6l1-9-5-2m10-5-1-5 5 4',
  bird:'M15 13Q11 7 2 6q1 10 10 12l-2 8 6-3 6 3-2-8Q29 15 30 6q-8 1-12 6l-2-4-2 3',
  dragon:'M13 17 6 5l11 6 2 6 3-11 2 5 6 3-1 3-5 1-3 5 2 4h-5l-3-5-4 1-4 4H4l4-7Q3 19 2 14l5 2M8 12H4l4 4'
};
export function buildPicker(root,choose){
  for(const [name,keys] of families){
    const h=document.createElement('h3');h.textContent=name;root.append(h);
    for(const id of keys){
      const b=document.createElement('button'),v=profiles[id];
      b.dataset.profile=id;
      b.innerHTML='<svg viewBox="0 0 32 32" aria-hidden="true"><path d="'+icons[id]+'"/></svg><span>'+v.title+'<small>'+v.description+'</small></span>';
      b.onclick=()=>choose(id);root.append(b)
    }
  }
}
export function orientationHint(profile,replace){
  const front='Place le modèle de face, tête en haut. ';
  const body=hasWings(profile)?'Les ailes doivent être déployées et les pattes visibles.':isAnimal(profile)?
    'Les quatre pattes doivent être séparées, au sol.':'Dégage les bras et les jambes.';
  return front+body+(replace?' La copie aura un nouveau squelette, sans les anciennes animations. Ton original reste intact.':'')
}
