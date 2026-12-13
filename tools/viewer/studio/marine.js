import {plain} from './catalog.js';
import {marineDemo} from './marine-demo.js';
import {marineRig,marineFits} from './marine-rig.js';
import {marineClip} from './marine-motion.js';
export {marineDemo,marineRig,marineFits,marineClip};

export const marineProfiles={
  fish:{title:'Poisson',description:'Nageoires et queue verticale',demo:'Poisson-clown'},
  shark:{title:'Requin',description:'Dos fuselé et aileron',demo:'Requin gris'},
  dolphin:{title:'Dauphin',description:'Rostre et queue horizontale',demo:'Grand dauphin'},
  whale:{title:'Baleine',description:'Corps massif et longues nageoires',demo:'Baleine à bosse'},
  octopus:{title:'Pieuvre',description:'Huit bras déployés sous la tête',demo:'Pieuvre corail'},
  turtle:{title:'Tortue marine',description:'Carapace et quatre palettes',demo:'Tortue verte'},
  leviath:{title:'Créature marine',description:'Serpent de mer à nageoires',demo:'Léviathan'}
};
export const isMarine=id=>Object.prototype.hasOwnProperty.call(marineProfiles,id);
const signature={
  fish:['Coup de queue','fan','Déployer les nageoires'],
  shark:['Morsure','prowl','Rôder'],
  dolphin:['Coup de rostre','spin','Vrille'],
  whale:['Frappe de queue','sound','Montrer la queue'],
  octopus:['Saisir','jet','Propulsion à réaction'],
  turtle:['Coup de bec','tuck','Rentrer la tête'],
  leviath:['Morsure','coil','Ondulation du serpent']
};
export function marineCatalogue(profile){
  if(!isMarine(profile))throw new Error('Choisis un animal marin.');
  const [hit,special,title]=signature[profile];
  const groups={
    'Nage':{swim:'Nager',sprint:'Accélérer',swim_idle:'Sur place',swim_dive:'Plonger',rise:'Remonter'},
    'Manœuvres':{turn_left:'Virage gauche',turn_right:'Virage droit',dodge_left:'Esquive gauche',dodge_right:'Esquive droite'},
    'Attitudes':{idle:'Repos',look:'Observer',[special]:title},
    'Attaques':{attack_melee:hit,hit:'Impact'}
  };
  const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
  const cyclic=new Set('idle look swim swim_idle sprint swim_dive rise turn_left turn_right'.split(' ').filter(id=>ids.includes(id)));
  const packs={'Sous l’eau':'swim swim_idle swim_dive rise sprint turn_left turn_right','Action':'sprint dodge_left dodge_right attack_melee hit '+special,'Vie marine':'idle look swim_idle '+special};
  const matches=(id,group,q)=>plain([group,titles[id],id.replaceAll('_',' '),id==='attack_melee'?'attaquer':''].join(' ')).includes(plain(q));
  return {groups,titles,ids,cyclic,packs,matches}
}
