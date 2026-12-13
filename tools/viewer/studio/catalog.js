export const groups={
  'Déplacements':{idle:'Repos',walk:'Marche',run:'Course',sprint:'Sprint',walk_back:'Reculer',strafe_left:'Pas à gauche',strafe_right:'Pas à droite',turn_left:'Tour à gauche',turn_right:'Tour à droite'},
  'Sauts et postures':{jump:'Saut',jump_forward:'Saut en avant',land:'Réception',fall:'Chute',crouch:'Accroupi',crouch_walk:'Pas accroupis',crawl:'Ramper',kneel:'À genoux',sit:'S’asseoir',stand_up:'Se lever'},
  'Action':{attack_melee:'Attaque',attack_energy:'Énergie',punch_left:'Poing gauche',punch_right:'Poing droit',kick_left:'Pied gauche',kick:'Pied droit',combo:'Série poings',kick_combo:'Série pieds',defend:'Parade',dodge_left:'Esquive gauche',dodge_right:'Esquive droite',dodge:'Esquive sur place',roll:'Roulade',hit:'Impact',hurt_back:'Recul au choc',defeat:'Défaite'},
  'Exploration':{drive:'Conduite',fly:'Vol',hover:'Vol stationnaire',climb:'Escalade',push:'Pousser',pull:'Tirer',carry:'Porter'},
  'Nage':{swim:'Crawl',breaststroke:'Brasse',swim_idle:'Sur place',swim_dive:'Sous l’eau'},
  'Gestes':{wave:'Salut',dance:'Danse',rap:'Rap',cheer:'Victoire',clap:'Applaudir',point:'Montrer',look:'Observer',bow:'S’incliner',stretch:'S’étirer'}
};
export const titles=Object.assign({},...Object.values(groups));
export const ids=Object.keys(titles);
export const cyclic=new Set('idle walk run drive fly hover swim swim_idle swim_dive breaststroke rap climb crouch_walk dance defend sprint walk_back strafe_left strafe_right turn_left turn_right fall crawl push pull carry clap look'.split(' '));
export const packs={
  'Essentiels':'idle walk run jump land crouch attack_melee dodge_left dodge_right',
  'Aventure':'idle walk run sprint jump jump_forward fall land crouch crouch_walk climb swim drive fly hover roll',
  'Combat':'idle walk run crouch attack_melee attack_energy punch_left punch_right kick_left kick combo kick_combo defend dodge_left dodge_right roll hit hurt_back defeat',
  'Séries de coups':'combo kick_combo',
  'Natation':'swim breaststroke swim_idle swim_dive',
  'Vol et conduite':'idle walk run jump drive fly hover land',
  'Danse et scène':'idle walk wave dance rap clap cheer point bow'
};
const aliases={idle:'immobile attendre',walk:'marcher',run:'courir',jump:'sauter',jump_forward:'sauter bondir',crouch:'accroupir baisser',fly:'voler decoller',hover:'leviter voler',drive:'conduire voiture kart piloter',land:'atterrir',swim:'nager eau natation',breaststroke:'nager eau natation',swim_idle:'nager flotter eau',swim_dive:'nager plongee sous marine',attack_melee:'attaquer combat',fall:'tomber',defend:'bloquer garde defense',dodge:'esquiver',climb:'grimper escalader',wave:'saluer bonjour',dance:'danser',defeat:'mort mourir',cheer:'gagner',look:'regarder',punch_left:'coup de poing gauche',punch_right:'coup de poing droit',kick:'frapper coup de pied droit',kick_left:'frapper coup de pied gauche',combo:'enchaînement poings coups de poing',kick_combo:'enchaînement pieds coups de pied',clap:'bravo',sit:'assis asseoir',turn_left:'tourner',turn_right:'tourner'};
export const plain=s=>s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim();
export const matches=(id,group,q)=>plain([group,titles[id],aliases[id]||'',id.replaceAll('_',' ')].join(' ')).includes(plain(q));
