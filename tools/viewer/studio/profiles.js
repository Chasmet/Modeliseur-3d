import * as bipeds from './catalog.js';
import {attackNames} from './animal-attacks.js';

// Stable compact identifiers are also embedded in the exported GLB.
export const profiles={
  human:{title:'Humain',description:'Bipède debout',demo:'Robot'},
  ape:{title:'Singe',description:'Primate à bras longs · sol et arbres',demo:'Primate'},
  humanoid:{title:'Humanoïde',description:'Créature à deux jambes',demo:'Golem'},
  quad:{title:'Animal à 4 pattes',description:'Renard, chien, chat, cheval',demo:'Renard'},
  beast:{title:'Créature à 4 pattes',description:'Fauve ou créature massive',demo:'Fauve'},
  bird:{title:'Animal ailé',description:'Deux pattes et deux ailes',demo:'Oiseau'},
  dragon:{title:'Dragon',description:'Quatre pattes et deux ailes',demo:'Dragon'}
};
export const families=[
  ['Bipèdes',['human','ape','humanoid']],
  ['Quatre pattes',['quad','beast']],
  ['Animaux ailés et créatures fantastiques',['bird','dragon']]
];
export const validProfile=id=>typeof id==='string'&&Object.prototype.hasOwnProperty.call(profiles,id);
export const isAnimal=id=>['quad','beast','bird','dragon'].includes(id);
export const hasWings=id=>id==='bird'||id==='dragon';
export const treeClips=['grab','hang','swing','brachiate','climb','drop'];
function primateCatalogue(){
  const branches={grab:'S’accrocher',hang:'Suspension',swing:'Se balancer',brachiate:'De branche en branche',climb:'Grimper',drop:'Lâcher et sauter'};
  const {climb,...explore}=bipeds.groups.Exploration;
  const groups={
    'Dans les arbres':branches,
    ...bipeds.groups,
    'Action':{ground_slam:'Frapper le sol',chest_beat:'Battre le torse',...bipeds.groups.Action,attack_melee:'Grande gifle'},
    'Exploration':explore
  };
  const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
  const cyclic=new Set([...bipeds.cyclic,'hang','swing','brachiate']);
  const packs={'Dans les arbres':treeClips.join(' '),'Primate':'idle walk run sprint attack_melee chest_beat ground_slam jump land',...bipeds.packs};
  const aliases={grab:'suspendre accrocher attraper branche',hang:'suspendu accroche',brachiate:'balancement brachiation liane',climb:'grimper tronc arbre escalade',drop:'descendre decrocher'};
  const matches=(id,group,q)=>bipeds.plain([titles[id],aliases[id]].join(' ')).includes(bipeds.plain(q))||bipeds.matches(id,group,q);
  return {groups,titles,ids,cyclic,packs,matches}
}
export function catalogue(profile){
  if(!validProfile(profile))throw new Error('Choisis un type de corps.');
  if(profile==='ape')return primateCatalogue();
  if(!isAnimal(profile))return bipeds;
  const bird=profile==='bird',wings=hasWings(profile),attacks=attackNames(profile);
  const groups={
    'Déplacements':{idle:'Repos',walk:'Marche',run:bird?'Course':'Trot',sprint:bird?'Sprint':'Galop',jump:'Saut',land:'Réception',crouch:'Se baisser'},
    ...(wings?{'Ailes':{takeoff:'Décollage',fly:'Vol',glide:'Vol plané',hover:'Vol stationnaire',flap:'Battre des ailes',touchdown:'Atterrissage'}}:{}),
    'Attitudes':{look:'Observer',eat:bird?'Picorer':'Manger',sleep:'Dormir',shake:'Se secouer',
      ...(!bird?{tail_wag:'Remuer la queue',roar:profile==='quad'?'Donner de la voix':'Rugir'}:{})},
    'Attaques':attacks,
    'Action':{dodge_left:'Esquive gauche',dodge_right:'Esquive droite',hit:'Impact'},
    'Nage':{swim:'Nager',swim_idle:'Flotter',swim_dive:'Sous l’eau'}
  };
  const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
  const cyclic=new Set('idle walk run sprint swim swim_idle swim_dive look eat sleep fly hover glide flap tail_wag'.split(' ').filter(id=>ids.includes(id)));
  const packs={
    'Essentiels':'idle walk run sprint jump land crouch',
    ...(wings?{'Vol':'takeoff fly glide hover flap touchdown land'}:{}),
    'Vie animale':'idle look eat shake sleep'+(bird?'':' tail_wag roar'),
    'Attaques':Object.keys(attacks).join(' '),
    'Action':'run jump attack_melee dodge_left dodge_right hit',
    'Natation':'swim swim_idle swim_dive'
  };
  const matches=(id,group,q)=>bipeds.plain(titles[id]).includes(bipeds.plain(q))||bipeds.matches(id,group,q);
  return {groups,titles,ids,cyclic,packs,matches}
}
export function fitsProfile(bones,profile){
  const names=new Set(bones.map(b=>b.name));
  if(!names.has('Hips'))return false;
  const limbs=isAnimal(profile)?['HindUpper','HindLower','HindPaw',
    ...(profile==='bird'?[]:['ForeUpper','ForeLower','ForePaw']),
    ...(hasWings(profile)?['Wing','WingTip']:[])]
    :['UpperArm','ForeArm','Hand','UpperLeg','LowerLeg','Foot'];
  if(isAnimal(profile)&&(!names.has('Head')||!names.has('Chest')||names.has('Wing_L')!==hasWings(profile)))return false;
  if(profile==='bird'&&names.has('ForeUpper_L'))return false;
  return limbs.every(n=>names.has(n+'_L')&&names.has(n+'_R'))
}
export function importedProfile(m){
  const stored=m.doc.asset.extras?.sync30Profile;
  if(validProfile(stored)&&fitsProfile(m.bones,stored))return stored;
  return ['dragon','bird','quad','human'].find(id=>fitsProfile(m.bones,id))
}

// A hint for untagged files, always editable before the user applies it.
// Avoid guessing limb topology from a bounding box alone.
export function suggestProfile(filename,fallback='human'){
  const name=bipeds.plain(filename).replace(/[^a-z]+/g,' ').trim().split(' ');
  for(const [id,words] of [
    ['dragon','dragon drake draconique'],
    ['bird','oiseau aigle faucon corbeau canard hibou perroquet bird hawk duck eagle owl raven parrot'],
    ['ape','singe primate gorille chimpanze monkey gorilla ape'],
    ['humanoid','humanoide golem orc humanoid'],
    ['beast','chimere manticore chimera'],
    ['quad','renard chat chien cheval loup lion tigre panthere cerf lapin ours cat dog horse bear fox wolf tiger deer rabbit']
  ])if(words.split(' ').some(word=>name.includes(word)))return id;
  return fallback
}
