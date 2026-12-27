import {plain} from './catalog.js';

// Stable IDs double as the glTF animation names.
const groups={
  'Présence et buste':{idle:'Portrait vivant',breath:'Respiration profonde',sigh:'Soupir',listen:'Écoute attentive',shrug:'Hausser les épaules'},
  'Yeux et regard':{blink:'Cligner des yeux',wink_left:'Clin d’œil gauche',wink_right:'Clin d’œil droit',
    glance_left:'Regard à gauche',glance_right:'Regard à droite',scan:'Balayer du regard',look_up:'Lever les yeux',look_down:'Baisser les yeux'},
  'Expressions':{smile:'Sourire',laugh:'Éclat de rire',surprise:'Surprise',anger:'Colère contenue',sadness:'Tristesse',
    fear:'Peur',skeptical:'Doute',disgust:'Dégoût',sniff:'Renifler',sneer:'Plisser le nez'},
  'Parole et lèvres':{talk:'Conversation',whisper:'Chuchoter',rap:'Rap rythmé',sing:'Chanter',vowels:'Voyelles A E I O U'},
  'Tête et nuque':{nod:'Dire oui',shake_head:'Dire non',tilt:'Pencher la tête',turn:'Se retourner'},
  'Cheveux':{breeze:'Brise légère',gust:'Rafale',hair_flip:'Rejeter les mèches'}
};
const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
const cyclic=new Set('idle breath listen blink scan talk whisper rap sing vowels breeze'.split(' '));
const packs={
  'Portrait':'idle breath listen smile blink nod shake_head tilt turn',
  'Interprétation':'idle talk whisper rap sing vowels smile laugh sigh',
  ...Object.fromEntries(Object.entries(groups).map(([g,list])=>[g,Object.keys(list).join(' ')]))
};
const aliases={idle:'repos naturel',breath:'inspirer expirer',sigh:'souffler',blink:'clignement paupières',scan:'observer',
  smile:'joie heureux',laugh:'rire joie',surprise:'étonnement',anger:'furieux sourcils froncés',sadness:'triste chagrin',
  fear:'inquiet effroi',skeptical:'sceptique sourcil levé',sniff:'narines nez',sneer:'narines',disgust:'nez',
  talk:'parler dialogue bouche diction',sing:'chant musique',rap:'chanter débit rapide',whisper:'murmure',
  nod:'hocher acquiescer',shake_head:'secouer refuser',breeze:'vent cheveux',gust:'vent fort cheveux'};
function matches(id,group,q){
  return plain([titles[id],group,id.replaceAll('_',' '),aliases[id]].join(' ')).includes(plain(q))
}
export const faceCatalogue={groups,titles,ids,cyclic,packs,matches};

// Poses are sampled at a specific point in the performance, never by
// stopping a running player. The saved pose is identical after reopening.
export const facePoses=[
  ['Neutre','idle',0],['Sourire','smile',.56],['Rire','laugh',.49],['Étonnement','surprise',.38],
  ['Sourcils froncés','anger',.54],['Mélancolie','sadness',.56],['Inquiétude','fear',.37],['Sceptique','skeptical',.43],
  ['Nez plissé','sneer',.51],['Yeux fermés','blink',.35],['Clin d’œil gauche','wink_left',.4],['Clin d’œil droit','wink_right',.4],
  ['Regard à gauche','glance_left',.46],['Regard à droite','glance_right',.46],['Regard levé','look_up',.48],['Regard baissé','look_down',.48],
  ['Tête inclinée','tilt',.51],['Épaules hautes','shrug',.41],['Trois quarts','turn',.51],['Mèches au vent','gust',.45]
];
// Label, amplitude, ease bias, pitch, yaw, roll, smile, brow, eye narrowing.
export const faceNuances=[
  ['Naturel',1,0,0,0,0,0,0,0],
  ['Subtil',.57,.14,0,.03,.01,0,0,0],
  ['Appuyé',1.22,-.13,.025,0,0,0,.16,.12],
  ['Détendu',.8,.22,-.05,-.05,.05,.22,.02,.17],
  ['Sérieux',.93,-.09,.07,.07,0,-.17,-.41,.15],
  ['Souriant',1,.05,-.04,0,-.05,.63,.24,.14],
  ['Curieux',1.02,-.16,.045,-.08,.14,.08,.51,0],
  ['Timide',.69,.13,.14,.15,-.07,.26,.23,.09],
  ['Déterminé',1.1,-.22,.11,0,-.045,0,-.6,.24],
  ['Rêveur',.74,.19,-.12,-.16,-.1,.15,.13,.19],
  ['Impulsif',1.16,.3,-.08,.07,.08,0,.34,.06],
  ['Incliné à gauche',.98,.04,0,0,-.23,.04,.05,.03],
  ['Incliné à droite',.98,.04,0,0,.23,.04,.05,.03],
  ['Tourné à gauche',.97,-.02,0,.37,0,0,.1,.02],
  ['Tourné à droite',.97,-.02,0,-.37,0,0,.1,.02]
];
export function faceChoices(id){
  return (id==='pose'?facePoses:faceNuances).map(row=>row[0])
}
