import {profiles,families,isAnimal,hasWings,isMarine,isMechanical} from './profiles.js';
const icons={
  rabbit:'M8 16C-1 0 10 -3 13 13L18 13C20 -4 31 1 23 16Q32 29 16 29T8 16M11 20h1m8 0h1m-6 4h2',
  frog:'M4 17C0 6 10 5 13 11H19C23 5 32 6 28 17Q35 28 16 28T4 17M8 13h1m14 0h1M9 20q7 6 14 0',
  otter:'M3 23Q13 24 11 15Q4 6 13 5Q25 2 26 10L30 12L25 16L22 23L26 27H13Q6 28 3 23M21 9h1',
  squirrel:'M11 23C-4 18 2 -1 12 4Q20 9 10 12Q7 14 12 18L18 12L21 5L24 9L29 14L24 16L21 22L26 28H10Z',
  giraffe:'M4 27V14H16L19 4H26L30 8H23L21 20V28H18L16 20H9L7 27ZM20 4V1M25 4V1M4 15L1 21',
  snake:'M5 26Q26 30 25 22Q24 17 13 18T7 11Q9 7 19 9L22 5Q31 3 29 10Q25 14 19 10M25 8h1',
  lizard:'M2 28Q10 26 11 17L19 8Q28 0 29 6L23 14L15 21ZM10 18L6 13H2M16 20L19 25H24M16 10L14 4M23 14L29 17',
  crab:'M7 18Q16 10 25 18Q23 27 9 24ZM8 18L2 12V6L6 10L10 6V12ZM24 18L30 12V6L26 10L22 6V12ZM7 20L2 24M10 24L6 29M25 20L30 24M22 24L26 29',
  horse:'M6 17 4 9l8 3 6-1 3-8 3 4 6 3-2 4-5-1-2 6v10h-2l-2-9h-5l-3 9H7l1-10-3-3-3 7',
  fish:'M3 9l7 4Q20 4 29 16 20 28 10 19l-7 4 2-7zm20 6h1m-6-4q-3 5 0 10',
  octopus:'M11 18a8 8 0 1 1 10 0M3 27q2-9 10-10L10 28m19-1q-2-9-10-10l3 11m-6-10v11m-3-17h1m4 0h1',
  turtle:'M6 17q10-14 20 0L6 19zm19-3q4-6 5-1l-4 5m-14-1-6 7m13-7 6 7M7 16 2 14',
  car:'M3 23V13l4-7h18l4 7v10H3zm0-9h26M8 18h3m10 0h3M7 23v4m18-4v4',
  bike:'M2 21a5 5 0 1 0 10 0 5 5 0 1 0-10 0m18 0a5 5 0 1 0 10 0 5 5 0 1 0-10 0M7 21l5-9 5 9H7l14-10-3-5h-3m6 5 4 10',
  boat:'M3 16 16 11l13 5-6 10H9zm6-2V7h14v7M16 3v4m0 4v11M3 29h26',
  plane:'M16 2q2 0 2 9l12 7-1 2-11-3-1 8 4 3v1H11v-1l4-3-1-8-11 3-1-2 12-7q0-9 2-9',
  heli:'M4 5h19M13 5v6M2 20q0-10 10-9t7 10H3m16-6 10-5m0-4v9M4 26h16m-12-5v5m7-5v5',
  face:'M9 10Q9 3 16 3T23 10V14Q22 21 16 22Q10 21 9 14ZM12 12h1m6 0h1m-6 5q2 1.5 4 0M9 10q5 0 8-4 2 3 6 3M12 21v2l-6 2q-2 1-2 4h24q0-3-2-4l-6-2v-2',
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
      b.innerHTML='<svg viewBox="0 0 32 32" aria-hidden="true"><path d="'+(icons[id]||icons.fish)+'"/></svg><span>'+v.title+'<small>'+v.description+'</small></span>';
      b.onclick=()=>choose(id);root.append(b)
    }
  }
}
export function orientationHint(profile,replace){
  const front='Place le modèle de face, tête en haut. ';
  const body=profile==='face'?'Cadre les yeux à l’horizontale. Tu pourras ajuster les repères dans « Régler ».':profile==='snake'?'Déplie le serpent, tête vers toi et queue en arrière.':profile==='crab'?'Écarte les huit pattes, pinces vers toi.':isMarine(profile)?'Oriente le museau vers toi, le dos en haut et les nageoires écartées. Pour la pieuvre, étale les bras.':
    isMechanical(profile)?'Présente l’avant vers toi, roues ou coque en bas. Les pièces mobiles doivent être distinctes.':hasWings(profile)?'Les ailes doivent être déployées et les pattes visibles.':isAnimal(profile)?
    'Les quatre pattes doivent être séparées, au sol.':'Dégage les bras et les jambes.';
  return (isMarine(profile)||isMechanical(profile)?'':front)+body+(replace?' La copie aura un nouveau squelette, sans les anciennes animations. Ton original reste intact.':'')
}
