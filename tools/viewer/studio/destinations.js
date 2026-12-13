import {t,localizeTree} from './i18n.js';
import {profiles,isBiped,isMarine,isMechanical} from './profiles.js';

const targets=[
  ['start','Départ','Avance tout droit pour franchir les obstacles.'],
  ['hurdle','Barrière','Avance droit vers la barrière pour la franchir.'],
  ['gap','Fossé','Avance vers le fossé pour sauter automatiquement.'],
  ['platform','Plateforme','Monte dessus au bord et laisse-toi transporter.'],
  ['tree','Arbre','Grimpe puis déplace-toi sur la branche.'],
  ['vine','Liane','Prends de l’élan et lâche au bon moment.'],
  ['wall','Mur','Grimpe en haut du mur ou lâche la prise.'],
  ['cliff','Falaise','Monte jusqu’au sommet de la falaise.'],
  ['ladder','Échelle','Monte ou tire le joystick vers toi pour redescendre.'],
  ['rope','Corde','Accroche-toi, puis monte ou descends.'],
  ['bridge','Pont suspendu','Traverse la rivière.'],
  ['rocks','Relief','Teste les changements de pente.'],
  ['water','Lac','Plonge ou remonte pour varier la profondeur.'],
  ['runway','Piste','La piste se prolonge devant toi.']
];
const grips=['tree','vine','wall','cliff','ladder','rope'];
export function travelMenu(container,profile,terrain,move){
  const marine=isMarine(profile),pilot=isMechanical(profile),human=isBiped(profile);
  const title=msg=>{const h=document.createElement('h3');h.textContent=t(msg);container.append(h)};
  const text=msg=>{const p=document.createElement('p');p.textContent=t(msg);container.append(p)};
  const group=(actions)=>{
    const grid=document.createElement('div');grid.className='vc-grid';
    for(const [key,label,help] of actions){
      if(!terrain.spawns[key])continue;
      const button=document.createElement('button');
      button.dataset.spot=key;button.textContent=t(label);
      button.onclick=()=>move(key,help);
      grid.append(button)
    }
    container.append(grid)
  };
  if(marine||pilot){
    text(marine?'Nage en profondeur et teste les esquives dans le lac.':'Dirige au joystick. Depuis un bipède, tu peux aussi embarquer et descendre.');
    group([marine?['water','Retour au lac','Prêt pour la plongée.']:[profile,'Replacer','Véhicule replacé.']]);
    return
  }
  text('Choisis un départ ou explore librement au joystick. Les deux premiers sauts sont automatiques.');
  if(human){
    title('Montures et véhicules');
    group(Object.keys(terrain.mounts).map(id=>[id,profiles[id].title,'Touche le bouton doré pour embarquer.']));
  }
  title('Parcours');
  group(targets.filter(([id])=>!grips.includes(id)));
  if(human){title('Grimpe et équilibre');group(targets.filter(([id])=>grips.includes(id)))}
}
