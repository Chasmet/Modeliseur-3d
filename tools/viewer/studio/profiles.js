import {fauna,wild,specialBody,namesBySpecies} from './fauna.js';
import {snakeKeys,crabKeys} from './living/species-crawl.js';
import {ACTION_LABELS,motionsFor} from './living/behavior.js';
import {marineProfiles,isMarine,marineCatalogue,marineFits} from './marine.js';
import {mechanicalProfiles,isMechanical,mechanicalCatalogue,mechanicalFits} from './mechanical.js';
import {adventureGroups,adventureLoops} from './adventure.js';
export {isMarine,isMechanical};
import {faceCatalogue} from './face-catalog.js';
import * as bipeds from './catalog.js';
import {attackNames} from './animal-attacks.js';

// Stable compact identifiers are also embedded in the exported GLB.
export const profiles={
  human:{title:'Humain',description:'Bipède debout',demo:'Robot'},
  face:{title:'Visage',description:'Buste, regard et cheveux',demo:'Portrait'},
  ape:{title:'Singe',description:'Primate à bras longs · sol et arbres',demo:'Primate'},
  humanoid:{title:'Humanoïde',description:'Créature à deux jambes',demo:'Golem'},
  quad:{title:'Animal à 4 pattes',description:'Renard, chien, chat, cheval',demo:'Renard'},
  horse:{title:'Cheval',description:'Monture, galop et ruade',demo:'Cheval'},
  beast:{title:'Créature à 4 pattes',description:'Fauve ou créature massive',demo:'Fauve'},
  bird:{title:'Animal ailé',description:'Deux pattes et deux ailes',demo:'Oiseau'},
  dragon:{title:'Dragon',description:'Quatre pattes et deux ailes',demo:'Dragon'},
  ...Object.fromEntries(Object.entries(fauna).map(([id,[title,description]])=>[id,{title,description,demo:title}])),
  ...marineProfiles,...mechanicalProfiles
};
export const families=[
  ['Bipèdes',['human','face','ape','humanoid']],
  ['Petits animaux',['rabbit','frog','otter','squirrel']],
  ['Quatre pattes',['quad','horse','giraffe','beast']],
  ['Rampants',['snake','lizard']],
  ['Animaux ailés et créatures fantastiques',['bird','dragon']],
  ['Animaux aquatiques',['crab',...Object.keys(marineProfiles)]],
  ['Véhicules',Object.keys(mechanicalProfiles)]
];
import {validProfile} from './body-ids.js';
export {validProfile};
export const isBiped=id=>['human','ape','humanoid'].includes(id);
export const isAnimal=id=>wild(id)||['quad','horse','beast','bird','dragon'].includes(id);
export const baseProfile=id=>id==='horse'||wild(id)?'quad':id;
export const groundDemo=id=>id==='face'?'idle':wild(id)?fauna[id][2]:isMarine(id)?'swim':isMechanical(id)?'run':hasWings(id)?'fly':isAnimal(id)?'walk':'run';
export const hasWings=id=>id==='bird'||id==='dragon';
export const treeClips=['grab','hang','swing','brachiate','climb','drop'];
function advanced(base){
  const groups={...base.groups,...adventureGroups},titles=Object.assign({},...Object.values(groups));
  const cyclic=new Set([...base.cyclic,...adventureLoops]);
  const packs={...base.packs,...Object.fromEntries(Object.entries(adventureGroups).map(([k,v])=>[k,Object.keys(v).join(' ')]))};
  return {groups,titles,ids:Object.keys(titles),cyclic,packs,
    matches:(id,g,q)=>bipeds.plain([g,titles[id],id.replaceAll('_',' ')].join(' ')).includes(bipeds.plain(q))||base.matches(id,g,q)}
}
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
  if(profile==='face')return faceCatalogue;
  if(wild(profile)||profile==='turtle'){
    const base=profile==='turtle'?marineCatalogue(profile):specialBody(profile)?null:animalCatalogue('quad');
    const actions=motionsFor(profile).filter(k=>!base?.ids.includes(k)&&!['idle','look','rest'].includes(k));
    if(specialBody(profile))actions.push('idle','look','rest');
    const first=Object.fromEntries(actions.map(k=>[k,ACTION_LABELS[k]]));
    if(profile==='rabbit')Object.assign(first,{hop:'Petits bonds',sprint:'Fuite rapide'});
    if(profile==='turtle')first.walk='Marche sur le sable';
    if(profile==='frog')first.swim='Brasse de grenouille';
    if(profile==='giraffe')first.walk='Marche de girafe';
    const title=profiles[profile].title;
    const groups={[title]:first};
    for(const [g,v] of Object.entries(base?.groups??{})){
      const rest=Object.fromEntries(Object.entries(v).filter(([id])=>!(id in first)));
      if(Object.keys(rest).length)groups[g]=rest
    }
    const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
    return {groups,titles,ids,cyclic:new Set([...(base?.cyclic??[]),...Object.keys(first).filter(k=>!['slide','dive','emerge'].includes(k))]),
      packs:{[title]:Object.keys(first).join(' '),...base?.packs},matches:(id,g,q)=>bipeds.plain([g,titles[id],id].join(' ')).includes(bipeds.plain(q))||!!base?.matches(id,g,q)}
  }
  if(isMarine(profile))return marineCatalogue(profile);
  if(isMechanical(profile))return mechanicalCatalogue(profile);
  if(isBiped(profile))return advanced(profile==='ape'?primateCatalogue():bipeds);
  return animalCatalogue(profile)
}
function animalCatalogue(profile){
  const bird=profile==='bird',wings=hasWings(profile),attacks=profile==='horse'?{rear:'Se cabrer',horse_kick:'Ruade'}:attackNames(profile);
  const groups={
    'Déplacements':{idle:'Repos',walk:'Marche',run:bird?'Course':'Trot',sprint:bird?'Sprint':'Galop',jump:'Saut',land:'Réception',crouch:'Se baisser'},
    ...(wings?{'Ailes':{takeoff:'Décollage',fly:'Vol',glide:'Vol plané',hover:'Vol stationnaire',flap:'Battre des ailes',touchdown:'Atterrissage'}}:{}),
    'Attitudes':{look:'Observer',eat:bird?'Picorer':'Manger',sleep:'Dormir',shake:'Se secouer',
      ...(!bird?{tail_wag:'Remuer la queue',roar:profile==='horse'?'Hennir':profile==='quad'?'Donner de la voix':'Rugir'}:{})},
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
    'Action':(profile==='horse'?'run jump horse_kick':'run jump attack_melee')+' dodge_left dodge_right hit',
    'Natation':'swim swim_idle swim_dive'
  };
  const matches=(id,group,q)=>bipeds.plain(titles[id]).includes(bipeds.plain(q))||bipeds.matches(id,group,q);
  return {groups,titles,ids,cyclic,packs,matches}
}
export function fitsProfile(bones,profile){
  if(!validProfile(profile)||!bones?.length)return false;
  if(specialBody(profile))return (profile==='snake'?snakeKeys:crabKeys).every(k=>bones.filter(b=>b.name===k).length===1);
  if(isMechanical(profile))return mechanicalFits(bones,profile);
  if(isMarine(profile))return marineFits(bones,profile);
  const names=new Set(bones.map(b=>b.name));
  if(profile==='face'){
    // A standard body or a jaw-only skin cannot drive a complete expression.
    const pairs=['Shoulder','Eye','LidTop','LidBottom','Brow','LipCorner','Nose','HairFront','HairSide','HairTip'];
    const required=['Root','Chest','Neck','Head','Jaw','LipTop','LipBottom','HairBack',...pairs.flatMap(k=>[k+'_L',k+'_R'])];
    return required.every(k=>names.has(k)&&bones.filter(b=>b.name===k).length===1)
  }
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
  return ['face','snake','crab','dragon','bird','quad','human',...Object.keys(marineProfiles),...Object.keys(mechanicalProfiles)].find(id=>fitsProfile(m.bones,id))
}

// A hint for untagged files, always editable before the user applies it.
// Avoid guessing limb topology from a bounding box alone.
export function suggestProfile(filename,fallback='human'){
  const name=bipeds.plain(filename).replace(/[^a-z]+/g,' ').trim().split(' ');
  for(const [id,words] of [
    ['face','visage portrait buste face head bust tete'],
    ...Object.entries(namesBySpecies),
    ['horse','cheval poney jument horse pony etalon licorne unicorn'],
    ['shark','requin shark'],['whale','baleine orque whale orca'],['dolphin','dauphin dolphin'],
    ['turtle','tortue turtle'],['octopus','pieuvre poulpe octopus'],['leviath','leviathan kraken'],
    ['fish','poisson poissonclown clownfish fish carpe'],
    ['car','voiture vehicule kart car automobile'],['bike','moto motorbike motorcycle scooter motocross'],
    ['boat','boat bateau navire canot vedette yacht'],['heli','helicoptere helicopter heli'],
    ['plane','avion plane airplane aircraft'],
    ['dragon','dragon drake draconique'],
    ['bird','oiseau aigle faucon corbeau canard hibou perroquet bird hawk duck eagle owl raven parrot'],
    ['ape','singe primate gorille chimpanze monkey gorilla ape'],
    ['humanoid','humanoide golem orc humanoid'],
    ['beast','chimere manticore chimera'],
    ['quad','renard chat chien cheval loup lion tigre panthere cerf lapin ours ourson loutre herisson ecureuil hamster furet lapereau otter hedgehog bunny cub squirrel cat dog horse bear fox wolf tiger deer rabbit']
  ])if(words.split(' ').some(word=>name.includes(word)))return id;
  return fallback
}
