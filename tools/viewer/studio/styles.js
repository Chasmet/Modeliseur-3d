import {catalogue,isMarine,isMechanical,isBiped} from './profiles.js';
import {wild,specialBody} from './fauna.js';
import {faceChoices} from './face-catalog.js';
import {faceStyled} from './face-motion.js';
import {make} from './pipeline.js';
import {frame,editor,generate} from './living/species.js';
import {motionsFor} from './living/behavior.js';
import {contactSolver} from './living/species-contact.js';
import {plain} from './catalog.js';
const {sin,cos,PI}=Math;
const variants={
 step:'Naturelle|Discrète|Fière|Pesante|Sur la pointe|Détendue|Pressée|En équilibre|Méfiante|Chancelante|Bondissante|Cadencée|Penchée|En zigzag|Déterminée',
 jump:'Classique|Rasant|Vertical|Groupé|Latéral gauche|Latéral droit|En longueur|En arrière|En diagonale|Avec élan|Rebond|En extension|Rotation gauche|Rotation droite|Amorti',
 strike:'Classique|Direct|Remontant|Plongeant|Croisé|En revers|Avec élan|En retrait|Décalé à gauche|Décalé à droite|Double|En extension|Tournant gauche|Tournant droit|Avec feinte',
 water:'Croisière|Furtive|En surface|En profondeur|Bâbord|Tribord|Accélérée|En recul|Diagonale|En roulis|Double impulsion|Ample|Courbe gauche|Courbe droite|À contre-courant',
 air:'Stable|À ras du sol|Ascension|En piqué|Déport gauche|Déport droit|Avec élan|En recul|Oblique|En roulis|Double battement|En extension|Virage gauche|Virage droit|Freiné',
 motor:'Standard|Souple|Sportif|Chargé|Déport gauche|Déport droit|Départ vif|Retenue|En biais|Tout-terrain|Double impulsion|Grande amplitude|Courbe gauche|Courbe droite|Freinage tardif',
 mood:'Naturel|Discret|Fier|Lourd|Vers la gauche|Vers la droite|En avant|En retrait|De biais|Déséquilibré|En deux temps|Ample|Pivot gauche|Pivot droit|Aux aguets'
};
const poses={
 human:'Neutre Salut Victoire Garde Accroupi Assis Agenouillé Étirement Bras-levés Désignation Appui-gauche Appui-droit Inclinaison Départ Course Bond Parade Équilibre Gardien Danse',
 ape:'Debout Jointures Repos Branche Suspension Élan Intimidation Accroupi Grimpe Réception',
 humanoid:'Neutre Léger Lourd Monstrueux Vigilance Garde Bond Accroupi Impact Victoire',
 quad:'Debout Chien-assis Joueur Chat-tapi Étirement Affût Curieux Couché Alerte Départ',
 horse:'Debout Broutage Cabré À-l’écoute Encolure-basse Départ Au-pas Trot Galop Ruade',
 bird:'Perché Replié Déployé Envol Planeur Piqué Atterrissage Guet Picorage Repos',
 snake:'Droit Courbe S Repli Vigilance Méandre Détente Latéral Défense Enroulé',
 crab:'Repos Alerte Pinces-hautes Ouvert Parade Latéral Repli Observation Avancée Appui',
 vehicle:'Arrêt Départ Incliné Virage-gauche Virage-droit Freinage Recul Appui Croisière Arrivée',
 water:'Repos Dérive Déployé Remontée Plongée Virage-gauche Virage-droit Élan Guet Repli',
 animal:'Repos Alerte En-avant Appui-bas Extension Vigilance Impulsion Repli Élan Profil'
};
const sources={
 human:'idle wave cheer defend crouch sit kneel stretch cheer point strafe_left strafe_right bow sprint run jump defend kick idle dance',
 ape:'idle walk sit grab hang swing chest_beat crouch climb land',
 humanoid:'idle walk crouch ground_slam look defend jump crouch hit cheer',
 quad:'idle crouch jump crouch eat look shake sleep look sprint',
 horse:'idle eat rear look drink sprint walk run sprint horse_kick',
 bird:'idle crouch flap takeoff glide talon_dive touchdown look eat sleep',
 snake:'idle turn slither rest look slither rest turn look turn',
 crab:'idle look sidestep idle look sidestep rest look sidestep idle',
 water:'idle swim_idle swim rise swim_dive turn_left turn_right sprint look idle',
 vehicle:'idle run sprint left right brake reverse left run brake',
 animal:'idle look walk crouch jump look jump sleep run idle'
};
const extras={
 horse:{drink:['Boire','eat'],graze:['Brouter','eat'],brake:['Freinage','land'],turn:['Virage','walk'],start:['Départ rapide','sprint']},
 car:{start:['Démarrer','run'],drift:['Déraper','left']},bike:{start:['Démarrer','run'],rough:['Tout-terrain','run'],landing:['Réception','brake']},
 plane:{ascend:['Montée','fly'],descend:['Descente','fly']},heli:{start:['Lancer le rotor','idle'],lateral:['Vol latéral','hover']},
 boat:{start:['Appareiller','run'],swell:['Tangage','idle']},dolphin:{breach:['Saut hors de l’eau','spin']},
 octopus:{seabed:['Marche sur le fond','swim_idle']},leviath:{spiral:['Spirale','swim']},
 human:{guard:['Garde','defend']},humanoid:{guard:['Garde','defend']},ape:{branch_jump:['Saut de branche','drop']},
 frog:{kick_swim:['Propulsion','swim']},snake:{coil_up:['S’enrouler','turn']},crab:{pinch:['Saisir','look']}
};
function family(p){return poses[p]?p:isMarine(p)?'water':isMechanical(p)?'vehicle':'animal'}
function category(p,id){
 if(/jump|hop|land|vault|branch_jump/.test(id))return 'jump';
 if(/punch|kick|attack|combo|bite|claw|slam|sweep|slap|charge|pinch/.test(id))return 'strike';
 if(isMechanical(p))return p==='boat'?'water':['heli','plane'].includes(p)?'air':'motor';
 if(isMarine(p)||/swim|dive|emerge|breaststroke/.test(id))return 'water';
 if(/fly|glide|hover|takeoff|touchdown|flap/.test(id))return 'air';
 if(/walk|run|sprint|trot|gallop|crawl|slither|sidestep/.test(id))return 'step';
 return 'mood'
}
export function choices(p,id){
 if(p==='face')return faceChoices(id);
 if(id==='slither'||p==='snake'&&id==='turn')return 'Ondulation|Furtive|Tête haute|Au ras du sol|Appui gauche|Appui droit|Élan|Retrait|Oblique|En S|Double vague|Ample|Courbe gauche|Courbe droite|Vigilante'.split('|');
 if(id==='pose')return poses[family(p)].split(' ').map(s=>s.replaceAll('-',' '));
 return variants[category(p,id)].split('|')
}
export function studioCatalogue(profile,bones){
 const base=catalogue(profile),added={pose:'Pose fixe'};
 for(const [k,[label]] of Object.entries(extras[profile]??{}))added[k]=label;
 const groups=profile==='face'?{...base.groups}:{'Poses et spécialités':added,...base.groups};
 if(profile==='face'){
   const first=Object.keys(groups)[0];groups[first]={...groups[first],...added}
 }
 const missing=[];
 if(profile==='rabbit'&&!['_L','_R'].every(s=>bones.some(b=>b.name==='Ear'+s))){
   groups.Lapin={...groups.Lapin};delete groups.Lapin.alert;missing.push('Oreilles en alerte indisponible · associe Ear_L et Ear_R.')
 }
 const titles=Object.assign({},...Object.values(groups)),ids=Object.keys(titles);
 const packs=Object.fromEntries(Object.entries(base.packs).map(([k,v])=>[k,v.split(' ').filter(id=>ids.includes(id)).join(' ')]));
 return {...base,missing,groups,ids,titles,packs,matches:(id,g,q)=>plain(titles[id]).includes(plain(q))||base.ids.includes(id)&&base.matches(id,g,q)}
}
// Channel timing is warped monotonically. Preserve shared sampler arrays and loop endpoints.
function retime(clip,rate,bias,rebound){
 const cache=new Map();
 for(const tr of clip.tracks){
  const times=tr.times;
  if(!cache.has(times))cache.set(times,Float32Array.from(times,x=>{
    const a=2*PI*x/times[times.length-1];
    return (x+times[times.length-1]*(bias*sin(a)+rebound*sin(2*a)/2)/(2*PI))/rate
  }));
  tr.times=cache.get(times)
 }
}
// Pitch, yaw, roll, reach, lift, stride bias and timing asymmetry.
const dynamics=[
 [0,0,0,0,0,0,0],[.19,0,.03,-.21,-.032,.5,0],[-.16,0,0,.31,.16,-.32,0],
 [.32,.04,.06,-.32,-.06,.22,.38],[.02,.16,-.23,.12,.02,-.25,.25],
 [.02,-.16,.23,.12,.02,-.25,.25],[.23,0,0,.42,.04,.35,-.3],
 [-.22,-.04,0,-.24,.014,-.4,.15],[.12,.32,-.13,.14,.08,.2,.3],
 [.07,.1,.25,-.11,.03,-.16,.46],[-.09,0,0,.23,.084,.08,-.43],
 [-.24,0,.02,.51,.07,-.29,-.22],[.06,.69,-.16,.19,.02,.55,.13],
 [.06,-.69,.16,.19,.02,.55,.13],[.26,-.1,-.05,-.27,.015,-.26,.41]
];
function stylize(p,clip,id,n,still){
 const {profile,skel}=p,vehicle=isMechanical(profile),human=isBiped(profile),marine=isMarine(profile);
 const kind=category(profile,id),jump=kind==='jump',strike=kind==='strike';
 const [x,y,z,reach,h,bias,echo]=dynamics[n%15];
 const {turn,offset}=editor(skel,clip);
 const wave=(t,a)=>still?1:n===10?sin(a)**2:n===14?sin(a*.5)**2*(1+.68*sin(a)):sin(PI*t)**2;
 const root=vehicle?'Root':profile==='snake'?'Head':'Hips';
 const spine=vehicle?'Chassis':profile==='snake'?'Body_1':profile==='crab'?'Hips':skel.names.has('Spine')?'Spine':'Chest';
 const lateral=[4,5,8,12,13].includes(n)?(n===5||n===13?-1:1):0;
 const arc=jump||marine||vehicle||kind==='air';
 const amp=vehicle?profile==='bike'?.85:profile==='car'?.26:.65:human?1:.73;
 turn(spine,(t,a)=>{
   const w=wave(t,a),s=still?0:sin(a);
   return [amp*x*(.38+.62*w),amp*(y*w+reach*s*.24),amp*(z*w+(n===9?.19:.09)*s*reach)]
 });
 turn('Head',(t,a)=>[-.41*x*wave(t,a),y*.42+reach*.22*cos(a),-.25*z]);
 if(arc||strike&&!human||id==='dodge'||profile==='crab'){
   offset(root,(t,a)=>{
    const w=wave(t,a)*p.extent;
    return [lateral*w*(jump?.19:.075),arc&&!vehicle?w*h:0,w*(n===7?-.13:n===6?.19:reach*.09)]
   })
 }
 for(const s of [-1,1]){
   const tag=s===1?'_L':'_R';
   if(human){
     const leg=id.includes('kick'),channel=leg?'UpperLeg':'UpperArm';
     if(leg&&s!==(id==='kick_left'?1:-1)&&id!=='kick_combo')continue;
     turn(channel+tag,(t,a)=>{
       const w=wave(t,a),swing=kind==='step'?s*cos(a):w;
       return [reach*swing*(leg?.82:1),s*y*.55*w,s*(z+reach*.52)*w]
     });
     turn((leg?'LowerLeg':'ForeArm')+tag,(t,a)=>[-reach*wave(t,a)*.88,s*x*.25,0]);
     if(jump)turn('LowerLeg'+tag,(t,a)=>[Math.max(0,reach+.18)*Math.max(0,s*sin(a))**2*.63])
   }else if(!vehicle){
     for(const key of ['ForeUpper','HindUpper','Wing','Pectoral1','ForePaddle1','Pincer']){
       if(kind==='step'&&['ForeUpper','HindUpper'].includes(key))continue;
       turn(key+tag,(t,a)=>[reach*(arc||strike?.8:.25)*wave(t,a),s*y*.24,s*reach*(arc?.8:.25)*wave(t,a)])
     }
   }else{
     turn('Axle'+tag,(t,a)=>[0,y*.42*wave(t,a)]);
     turn('Aileron'+tag,(t,a)=>[s*z*wave(t,a)])
   }
 }
 if(!vehicle)for(const k of ['Tail','TailTip','Body_2','Body_3','Body_4','Vertebra1','Vertebra2','Neck']){
   turn(k,(t,a)=>[x*.22*wave(t,a),(.12*reach+.18*y)*cos(a)+z*.26,0])
 }
 if(profile==='octopus')for(let j=1;j<=8;j++)turn('Arm'+j+'Link1',(t,a)=>[reach*cos(a+j*.78),y*.33,z*wave(t,a)]);
 if(vehicle)for(const key of ['Rudder','Fork','Steering'])turn(key,(t,a)=>[0,y*.36*wave(t,a),z*.32]);
 return [bias,echo]
}
function specialty(p,id,clip){
 const {turn,offset}=editor(p.skel,clip),height=p.extent;
 const bump=t=>sin(PI*t)**2;
 if(id==='guard')for(const s of ['_L','_R'])turn('ForeArm'+s,()=>[-.38]);
 if(id==='pinch')for(const s of ['_L','_R'])turn('PincerEnd'+s,t=>[0,0,.61*bump(t)*(s==='_L'?1:-1)]);
 if(id==='coil_up')for(const k of ['Body_1','Body_2','Body_3','Body_4','Tail'])turn(k,t=>[0,.82*bump(t)]);
 if(id==='seabed')for(let j=1;j<=8;j++)turn('Arm'+j+'Link1',(_,a)=>[.31*sin(a+j*PI/2),.12*cos(a+j*PI/2)]);
 if(id==='kick_swim')for(const s of ['_L','_R'])turn('HindUpper'+s,(_,a)=>[.42*sin(a),0,0]);
 if(['breach','branch_jump','landing','lateral','ascend','descend','spiral','drift','start','turn','brake','rough','swell'].includes(id)){
   const car=isMechanical(p.profile),key=car?'Root':'Hips';
   turn(car?'Chassis':'Chest',(t,a)=>[({swell:.2*sin(a),ascend:-.23,descend:.24,brake:.17,landing:.15,start:-.11}[id]??0)*bump(t),['drift','turn'].includes(id)?.6*bump(t):0,id==='spiral'?a:0]);
   offset(key,(t,a)=>[({lateral:.34,drift:.21,turn:.09}[id]??0)*height*bump(t),height*({breach:.56*bump(t),branch_jump:.32*bump(t),rough:.04*sin(a*3)**2,landing:.21*(1-t)**2,ascend:.23*t,descend:.23*(1-t)}[id]??0),id==='start'?.22*height*t*t:0])
 }
}
export function initStyles(p){
 if(p.profile==='face')return;
 p.skel=frame(p.bones);
 p.extent=Math.max(...p.m.box.max.map((v,k)=>v-p.m.box.min[k]));
 if(!isMechanical(p.profile)&&(!isMarine(p.profile)||p.profile==='turtle'))p.contact=contactSolver(p.m,p.rig??p.m.skinData,p.bones)
}
export function styled(p,action,n=0,speed=1,lift=p.lift,config=p.combat){
 if(p.profile==='face')return faceStyled(p,action,n,speed);
 const profile=p.profile,still=action==='pose';
 const id=still?sources[family(profile)].split(' ')[n]:action;
 const base=extras[profile]?.[id]?.[1]??id;
 const body=wild(profile)?'quad':profile;
 const proj={...p,profile:body,lift};
 if(!still&&n&&category(profile,id)==='step'){
   const [pitch,,roll,reach,,,echo]=dynamics[n];
   proj.stepShape={stance:pitch*.16+roll*.06-echo*.04,clearance:1+reach*.82-pitch*.54}
 }
 let clip;
 if(specialBody(profile)||((wild(profile)||['turtle','horse'].includes(profile))&&motionsFor(profile).includes(id))){
   clip=generate(proj,profile,id==='pinch'||id==='coil_up'?base:id,p.skel,p.m.box.max[1]-p.m.box.min[1])
 }else clip=make(proj,base==='ground_slam'&&profile==='humanoid'?'crouch':base,1,lift,config);
 if(extras[profile]?.[id])specialty(p,id,clip);
 if(still){
   const at=[0,.51,.6,.77,.71,.88,.79,.51,.36,.48,.4,.65,.53,.25,.36,.5,.61,.52,.71,.37][n];
   for(const tr of clip.tracks){
     const k=tr.path==='rotation'?4:3,i=Math.round((tr.times.length-1)*at)*k;
     const v=tr.values.slice(i,i+k);tr.times=new Float32Array([0,1]);tr.values=new Float32Array([...v,...v])
   }
   const {turn}=editor(p.skel,clip);
   if(profile==='quad'&&n===1){
     turn('HindUpper_L',()=>[-.85]);turn('HindUpper_R',()=>[-.85]);turn('Chest',()=>[-.55])
   }
   if(profile==='quad'&&n===2)turn('Chest',()=>[.48]);
   if(profile==='bike'&&n===0)turn('Chassis',()=>[0,0,.19])
 }
 // A second impulse repeats the entire anatomical sequence, including the recovery.
 if(!still&&n===10&&['jump','strike'].includes(category(profile,id))){
   for(const tr of clip.tracks){
     const len=tr.times.length,dim=tr.values.length/len,old=tr.values;
     tr.times=Float32Array.from({length:2*len-1},(_,i)=>i*tr.times[len-1]*.77/(len-1));
     tr.values=new Float32Array((2*len-1)*dim);tr.values.set(old);
     tr.values.set(old.subarray(dim),old.length)
   }
 }
 const [bias,echo]=n?stylize(p,clip,id,n,still):[0,0];
 if(p.contact&&(n||wild(profile)||profile==='turtle'||still)&&!(/swim|fly|hover|dive|takeoff|glide|climb|emerge|branch|hang|swing|drop/.test(id))){
   const delta=p.contact(clip,still||profile==='turtle'&&id==='walk');
   if(delta)editor(p.skel,clip).offset(profile==='snake'?'Head':'Hips',delta)
 }
 const stride=category(profile,id)==='step'&&['walk','run','sprint','trot','gallop','crawl'].includes(id);
 retime(clip,speed*(stride?1-.24*bias:1),stride?0:bias,stride?0:echo);
 clip.name=action;
 return clip
}
