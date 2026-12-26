import {SPECIES,usefulBones} from './species.js';
import {EFFECTS} from './weather.js';
import {actionsFor,motionsFor,ACTION_LABELS} from './behavior.js';

const profiles={land:'Terrestre',crawl:'Rampant',water:'Aquatique',air:'Volant',human:'Humanoïde',custom:'Personnalisé'};
const groups={solo:'Indépendant',scatter:'Se disperser',together:'Rester ensemble',follow:'Suivre un meneur',school:'Banc',herd:'Troupeau'};
const tabs={actors:'Modèles',motion:'Gestes',weather:'Météo',project:'Projet'};
const paths={
  back:'M19 12H4m7-7-7 7 7 7',expand:'M4 9V4h5m6 0h5v5m0 6v5h-5m-6 0H4v-5',
  shrink:'M9 4v5H4m16 0h-5V4m0 16v-5h5M4 15h5v5',
  add:'M12 5v14M5 12h14',pause:'M7 5h3v14H7zM14 5h3v14h-3z',play:'M6 4v16l13-8z',
  reset:'M4 4v16M20 5v14L8 12z',record:'M20 12a8 8 0 1 1-16 0 8 8 0 1 1 16 0M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  stop:'M5 5h14v14H5z',close:'M6 6l12 12M6 18 18 6',
  actors:'M12 2 3 7v10l9 5 9-5V7zM3 7l9 5 9-5M12 12v10',
  motion:'M16 4a1.6 1.6 0 1 1-3.2 0A1.6 1.6 0 1 1 16 4M5 11l3-4 5 1 3 4 5-1M13 8l-3 6 5 2 1 5M10 14l-3 5H3',
  weather:'M4 5l1 1m5-4v1M2 10h1m11-4 1-1M6 14a5 5 0 1 1 8-5M7 20h12a3 3 0 0 0 0-6 5 5 0 0 0-10-1A3.6 3.6 0 1 0 7 20Z',
  project:'M2 7V5q0-1 1-1h6l3 3h8q2 0 2 2v9q0 2-2 2H4q-2 0-2-2zM2 10h20',
  place:'M12 2v4m0 12v4M2 12h4m12 0h4m-2 0a8 8 0 1 1-16 0 8 8 0 1 1 16 0M14 12a2 2 0 1 1-4 0 2 2 0 1 1 4 0',
  duplicate:'M8 8h13v13H8zM15 5V3H3v12h2',remove:'M3 6h18M9 6V3h6v3m-9 0 1 15h10l1-15m-8 5v6m4-6v6',
  save:'M4 3h13l4 4v14H3V3zM8 3v6h8V3M7 21v-8h10v8',
  export:'M12 15V3m-5 5 5-5 5 5M4 13v6q0 2 2 2h12q2 0 2-2v-6',
  demo:'M3 4h18v16H3zM3 17l6-6 4 4 3-3 5 5M17 8h.1',
  danger:'M12 3 2 21h20ZM12 10v4m0 3v.2',
  light:'M4 19c-2-9 5-11 16-15 1 10-1 17-11 16M3 22 15 11'
};
function el(tag,cls='',...children){
  const n=document.createElement(tag);
  if(cls)n.className='lv-'+cls;
  n.append(...children);
  return n
}
function icon(key){
  const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
  svg.setAttribute('viewBox','0 0 24 24');svg.setAttribute('aria-hidden','true');
  const line=document.createElementNS(svg.namespaceURI,'path');
  line.setAttribute('d',paths[key]);svg.append(line);return svg
}
function button(key,label,click,cls='',compact=false){
  const b=el('button',cls);b.type='button';b.onclick=click;
  if(key)b.append(icon(key));
  if(compact){b.title=label;b.setAttribute('aria-label',label)}else b.append(label);
  return b
}
function pressed(b,value){b.setAttribute('aria-pressed',String(!!value))}
function options(list,selection,change,title){
  const s=el('select');
  s.setAttribute('aria-label',title);
  for(const [key,label] of Object.entries(list))s.add(new Option(label,key));
  s.value=String(selection);s.onchange=()=>change(s.value);
  return s
}
const row=(...nodes)=>el('div','row',...nodes);
const field=(label,content)=>el('label','field',label,content);
const help=text=>el('p','help',text);
const section=(label,...nodes)=>el('details','block',el('summary','',label),...nodes);
const decimal=value=>Number(value.toFixed(2)).toLocaleString('fr-FR');
const own=(o,k)=>Object.prototype.hasOwnProperty.call(o,k);
const actionName=id=>own(ACTION_LABELS,id)?ACTION_LABELS[id]:id;
const anatomy={
  Hips:'Bassin',Spine:'Colonne',Chest:'Thorax',Neck:'Cou',Head:'Tête',Jaw:'Mâchoire',Ear:'Oreille',
  Tail:'Queue',TailTip:'Bout de la queue',Wing:'Aile',WingTip:'Bout de l’aile',
  ForeUpper:'Épaule avant',ForeLower:'Avant-bras',ForePaw:'Patte avant',
  HindUpper:'Cuisse arrière',HindLower:'Jambe arrière',HindPaw:'Patte arrière',
  UpperArm:'Bras',ForeArm:'Avant-bras',Hand:'Main',UpperLeg:'Cuisse',LowerLeg:'Jambe',Foot:'Pied',
  ForePaddle1:'Nageoire avant',RearPaddle1:'Nageoire arrière',Pectoral1:'Nageoire pectorale'
};
function jointName(key){
  const k=key.replace(/_[LR]$/,'');
  if(!own(anatomy,k))return key;
  return anatomy[k]+(k===key?'':key.endsWith('_L')?' · G':' · D')
}

export function createUI(host,callbacks){
  let state,actor,tab='actors',effect='wind',structure='',expanded=false,timeout;
  // Only transient controls are redrawn. In particular a slider stays mounted
  // throughout its pointer gesture, even when the controller calls refresh.
  let bindings=[];
  const on=(key,value)=>callbacks.on(key,value);
  const edit=patch=>on('edit',patch);
  const cmd=(key,label,glyph=key,cls='',compact=false)=>{
    const b=button(glyph,label,()=>on(key),cls,compact);b.dataset.lvOp=key;return b
  };
  const full=button('expand','Agrandir la scène',()=>{
    expanded=!expanded;host.classList.toggle('lv-wide',expanded);
    full.replaceChildren(icon(expanded?'shrink':'expand'));
    full.title=expanded?'Afficher les réglages':'Agrandir la scène';
    full.setAttribute('aria-label',full.title)
  },'icon',true);
  const top=el('div','top',cmd('exit','Retour à Sync Motion','back','icon',true),
    el('h2','','Décor vivant'),cmd('menu','Importer','add','main'),full);
  const canvas=el('canvas'),badge=el('span','badge'),light=button('light','Léger',()=>on('light',!state.light),'light');
  canvas.setAttribute('aria-label','Aperçu de la scène en 3D');
  const info=el('span'),message=el('div','message',info,button('close','Fermer',()=>{message.hidden=true},'icon',true));
  info.setAttribute('role','status');message.hidden=true;
  const stage=el('div','stage',canvas,badge,light,message);
  const play=cmd('play','Lecture','play','main'),record=cmd('record','Trajet');
  const rate=options({'0.25':'× 0,25','0.5':'× 0,5','1':'× 1','1.5':'× 1,5','2':'× 2'},1,v=>on('rate',Number(v)),'Vitesse de lecture');
  // Numeric string keys sort before fractional ones in plain objects.
  for(const o of [...rate.options].sort((a,b)=>a.value-b.value))rate.add(o);
  const transport=el('div','transport',cmd('reset','Revenir au début','reset','icon',true),play,rate,record);
  const nav=el('nav','tabs');nav.setAttribute('aria-label','Réglages de la scène');
  for(const [id,title] of Object.entries(tabs)){
    const b=button(id,title,()=>{tab=id;refresh(state)});
    b.dataset.lvTab=id;nav.append(b)
  }
  const pick=el('select');pick.setAttribute('aria-label','Modèle sélectionné');
  pick.onchange=()=>on('select',state.actors[pick.selectedIndex].id);
  const pauseOne=button('pause','Suspendre ce modèle',()=>edit({paused:!actor.paused}),'icon',true);
  const focus=el('div','focus',pick,pauseOne,cmd('place','Placer'));
  const panel=el('div','panel');
  const inspector=el('div','inspector',nav,focus,panel);
  const menu=el('div','imports');
  menu.hidden=true;
  const choice=(key,label,glyph,cls='')=>button(glyph,label,()=>{menu.hidden=true;on(key)},cls);
  menu.append(el('div','sheet',el('h3','','Importer un GLB'),
    choice('terrain','Ouvrir comme décor','demo','main'),
    help('Remplace la scène et ses modèles si le GLB est valide. Pour la garder, sauvegarde-la d’abord dans Projet.'),
    choice('add','Ajouter un modèle','add'),
    help('Garde le décor actuel et ajoute un personnage ou un objet.'),
    button('close','Annuler',()=>{menu.hidden=true})));
  menu.onclick=e=>{if(e.target===menu)menu.hidden=true};
  host.replaceChildren(top,stage,transport,inspector,menu);

  let cancel=null;
  function closeMenu(){
    if(cancel){cancel();return true}
    if(menu.hidden)return false;
    menu.hidden=true;return true
  }
  function confirmTerrain(name){
    return new Promise(resolve=>{
      const dialog=el('div','imports');
      function finish(result){dialog.remove();cancel=null;resolve(result)}
      cancel=()=>finish(false);
      dialog.append(el('div','sheet',el('h3','','Ouvrir « '+name+' » seul ?'),
        help('Ce décor remplacera la scène actuelle et ses modèles. Les modifications non sauvegardées seront perdues.'),
        button('demo','Remplacer la scène',()=>finish(true),'main'),
        button('close','Annuler et garder ma scène',cancel)));
      host.append(dialog)
    })
  }
  function status(text,isError=false){
    clearTimeout(timeout);
    info.textContent=text;message.hidden=!text;
    message.classList.toggle('lv-error',isError);
    if(!isError)timeout=setTimeout(()=>{message.hidden=true},4400)
  }
  function range(title,get,set,min,max,step,unit='',multiplier=1){
    const s=el('input'),out=el('output');
    Object.assign(s,{type:'range',min,max,step});
    s.setAttribute('aria-label',title);
    const show=v=>{out.textContent=decimal(v*multiplier)+unit};
    s.oninput=()=>{show(s.valueAsNumber);set(s.valueAsNumber)};
    bindings.push(()=>{
      const v=get();
      if(Number.isFinite(v)){if(v!==s.valueAsNumber)s.value=v;show(v)}
    });
    return el('label','slider',el('span','',title),s,out)
  }
  function zone(get,set,weather=false){
    const change=k=>v=>set({...get(),[k]:v});
    return section(weather?'Zone de l’effet':'Zone de déplacement',
      help('Repère au centre de la scène. Les valeurs négatives de Z pointent vers l’eau.'),
      range('Centre X',()=>get().x,change('x'),-9,9,.1,' m'),
      range('Centre Z',()=>get().z,change('z'),-9,9,.1,' m'),
      range('Rayon',()=>get().r,change('r'),.5,weather?30:12,.1,' m'),
      weather?button('expand','Tout le décor',()=>set({x:0,z:0,r:30})):
        button('place','Centrer sur le modèle',()=>set({...get(),x:actor.x,z:actor.z})))
  }
  function models(){
    if(actor.missing?.length)panel.append(button(null,'Animation limitée · Vérifier les os',()=>{
      tab='motion';refresh(state)
    },'red'));
    const choices=el('div','modes');
    for(const [key,label] of Object.entries({off:'Désactivée',light:'Légère',active:'Active'})){
      const b=button(null,label,()=>edit({autonomy:key}));
      bindings.push(()=>pressed(b,actor.autonomy===key));choices.append(b)
    }
    const species=Object.fromEntries(Object.entries(SPECIES).map(([id,s])=>[id,s.label]));
    const other=state.actors.filter(a=>a.id!==actor.id);
    const leader=field('Meneur',options({'':'Automatique',...Object.fromEntries(other.map(a=>[a.id,a.name]))},
      actor.leader??'',v=>edit({leader:other.find(a=>String(a.id)===v)?.id??''}),'Meneur'));
    const together=options(groups,actor.group,v=>edit({group:v}),'Comportement de groupe');
    bindings.push(()=>{leader.hidden=actor.group!=='follow';together.value=actor.group});
    panel.append(
      row(field('Espèce',options(species,actor.species,species=>edit({species}),'Espèce')),
        field('Profil',options(profiles,actor.profile,profile=>edit({profile}),'Profil'))),
      el('div','label','Autonomie'),choices,
      range('Vitesse',()=>actor.speed,speed=>edit({speed}),.1,5,.01,' m/s'),
      range('Actions',()=>actor.frequency,frequency=>edit({frequency}),1,30,1,' / min'),
      zone(()=>actor.zone,zone=>edit({zone})),
      field('Groupe',together),leader,
      cmd('danger','Simuler un danger'),
      row(cmd('duplicate','Dupliquer'),cmd('remove','Retirer','remove','red'))
    )
  }
  function mapping(){
    const missing=actor.missing??[],bones=actor.bones??[],assigned={...actor.mapping};
    if(missing.length)panel.append(el('div','warning','Animation limitée · '+missing.map(jointName).join(' · ')));
    if(!bones.length)return;
    const names=usefulBones(actor.species);
    const box=section('Associer les os',help('Choisis les articulations qui correspondent au modèle. Une case vide conserve la détection automatique.'));
    function populate(){
      if(!box.open||box.children.length>2)return;
      const fields=el('div','grid');
      for(const key of names){
        const s=el('select');s.title=key;
        s.add(new Option('Automatique',''));
        bones.forEach((name,i)=>s.add(new Option(name,i)));
        s.value=assigned[key]??'';
        s.onchange=()=>{if(s.value==='')delete assigned[key];else assigned[key]=Number(s.value)};
        fields.append(field(jointName(key)+(missing.includes(key)?' *':''),s))
      }
      box.append(fields,button(null,'Appliquer les associations',()=>edit({mapping:{...assigned}}),'main'))
    }
    box.ontoggle=populate;
    if(missing.length){box.open=true;populate()}
    if(names.length)panel.append(box)
  }
  function motions(){
    const motion=el('select');motion.setAttribute('aria-label','Animation en aperçu');
    motion.add(new Option('Comportement automatique',''));
    function group(title,keys,translate){
      if(!keys.length)return;
      const g=el('optgroup');g.label=title;
      for(const key of keys)g.append(new Option(translate?actionName(key):key,(translate?'g:':'c:')+key));
      motion.append(g)
    }
    group('Animations du GLB',actor.clips??[],false);
    group('Gestes de l’espèce',actor.gestures??motionsFor(actor.species,actor.profile),true);
    motion.onchange=()=>edit({clip:motion.value.slice(2),nativeClip:motion.value.startsWith('c:'),paused:false});
    bindings.push(()=>{motion.value=actor.clip?((actor.nativeClip??actor.clips.includes(actor.clip))?'c:':'g:')+actor.clip:''});
    panel.append(field('Animation en aperçu',motion));
    mapping();
    if(actor.profile==='human'||actor.species==='human'){
      const get=()=>({point:'hand',x:0,y:0,z:0,...actor.mount});
      const patch=key=>value=>edit({mount:{...get(),[key]:value}});
      panel.append(section('Porter un objet',
        field('Point d’attache',options({hand:'Main',back:'Dos'},get().point,patch('point'),'Point d’attache')),
        ...['x','y','z'].map(k=>range('Décalage '+k.toUpperCase(),()=>get()[k],patch(k),-1,1,.01,' m'))))
    }
    const allowed=el('div','grid');
    const actions=actionsFor(actor.species,actor.profile);
    for(const id of actions){
      const c=el('input');c.type='checkbox';
      c.onchange=()=>{
        const set=new Set(actor.allowed??actions);
        if(c.checked)set.add(id);else set.delete(id);
        edit({allowed:[...set]})
      };
      bindings.push(()=>{c.checked=(actor.allowed??actions).includes(id)});
      allowed.append(el('label','check',c,actionName(id)))
    }
    panel.append(el('div','label','Comportements autorisés'),allowed)
  }
  function weather(){
    if(!state.weather[effect])effect=Object.keys(state.weather)[0];
    const get=()=>state.weather[effect];
    const patch=delta=>on('weather',{id:effect,...get(),...delta});
    const list=el('div','grid');
    for(const [key,title] of Object.entries(EFFECTS)){
      if(!state.weather[key])continue;
      const toggle=el('input');toggle.type='checkbox';
      toggle.setAttribute('aria-label','Activer · '+title);
      toggle.onchange=()=>{
        effect=key;on('weather',{id:key,...state.weather[key],enabled:toggle.checked});
        refresh(state)
      };
      const b=button(null,title,()=>{effect=key;refresh(state);panel.scrollTop=0});
      pressed(b,key===effect);
      bindings.push(()=>{toggle.checked=state.weather[key].enabled});
      list.append(el('div','effect',el('label','',toggle),b))
    }
    if(!get())return;
    const title=el('div','label');
    bindings.push(()=>{title.textContent=EFFECTS[effect]+(get().enabled?' · actif':' · désactivé')});
    panel.append(title,range('Intensité',()=>get().intensity,intensity=>patch({intensity}),0,1,.01,' %',100),
      zone(()=>get().zone,zone=>patch({zone}),true),list)
  }
  function gameMenu(){
    if(cancel)return;
    const dialog=el('div','imports');
    cancel=()=>{dialog.remove();cancel=null};
    const choose=(key,text,cls='')=>{
      const b=button('export',text,()=>{cancel();on(key)},cls);
      b.dataset.lvOp=key;return b
    };
    dialog.append(el('div','sheet',el('h3','','Exporter la scène'),
      help('Décor, modèles à leur position actuelle et clips réutilisables. Mets en pause pour choisir le moment.'),
      choose('godot','Godot 4 · ZIP','main'),
      help('Décompresse dans ton projet, puis ouvre Scene.tscn. Chaque modèle reste séparé.'),
      choose('gameGlb','Scène complète · GLB'),
      help('Un fichier pour les moteurs avec import glTF 2.0.'),
      help('Sans météo, comportements, collisions ni trajets. Si deux squelettes existent : clips d’origine par défaut, ou gestes Sync si tu en choisis un.'),
      button('close','Annuler',cancel)));
    host.append(dialog)
  }
  function project(){
    const sample=options(Object.fromEntries(Object.entries(SPECIES).map(([k,s])=>[k,s.label])),'rabbit',()=>{},'Modèle de démonstration');
    panel.append(el('div','label','Scène complète'),
      row(cmd('save','Sauvegarder'),cmd('load','Ouvrir','project')),
      cmd('game','Exporter pour un moteur de jeu','export','main'),
      help('Sauvegarder (.syncscene) conserve aussi les zones, les comportements et la météo.'),
      row(sample,button('add','Ajouter un modèle',()=>on('sample',sample.value))),
      cmd('demo','Scène de démonstration · La berge'));
    if(actor?.frames?.length>1)panel.append(cmd('clearTrack','Retirer le trajet enregistré','remove'));
    if(actor)panel.append(el('div','label','Modèle sélectionné · '+actor.name),
      cmd('export','Exporter ce GLB','export','main'),
      help('Un seul modèle et ses animations sont exportés. Utilise Trajet pour enregistrer son déplacement. Les règles et la météo restent dans la scène.'))
  }
  function refresh(next){
    const previous=actor?.id;
    state=next;actor=state.actors.find(a=>a.id===state.selected);
    const key=JSON.stringify([tab,actor?.id,actor?.species,actor?.profile,
      state.actors.map(a=>[a.id,a.name]),actor?.missing,tab==='motion'&&[actor?.clips,actor?.bones,actor?.mapping,actor?.gestures],
      tab==='weather'&&effect,tab==='project'&&!!(actor?.frames?.length>1)]);
    const rebuilding=key!==structure;
    if(rebuilding){
      const sameView=previous===actor?.id&&nav.querySelector('[aria-pressed=true]')?.dataset.lvTab===tab;
      const scroll=sameView?panel.scrollTop:0;
      structure=key;bindings=[];
      for(const b of nav.children)pressed(b,b.dataset.lvTab===tab);
      pick.replaceChildren(...state.actors.map(a=>new Option(a.name,a.id)));
      pick.value=actor?.id??'';
      focus.hidden=!actor||tab==='weather'||tab==='project';
      panel.replaceChildren();
      if(tab==='project')project();
      else if(tab==='weather')weather();
      else if(!actor)panel.append(help('Aucun modèle ajouté. Le décor reste indépendant.'),cmd('add','Ajouter un modèle','add','main'));
      else if(tab==='actors')models();
      else motions();
      panel.scrollTop=scroll
    }
    if(actor&&pauseOne.dataset.paused!==String(actor.paused)){
      pauseOne.dataset.paused=String(actor.paused);
      pauseOne.replaceChildren(icon(actor.paused?'play':'pause'));
      pauseOne.title=actor.paused?'Reprendre ce modèle':'Suspendre ce modèle';
      pauseOne.setAttribute('aria-label',pauseOne.title);pressed(pauseOne,actor.paused)
    }
    for(const bind of bindings)bind();
    const caption=actor?actor.name+(actor.paused?' · En pause':actor.clip||actor.action?' · '+actionName(actor.clip||actor.action):''):(state.environment?.name||'Scène vide');
    if(badge.textContent!==caption)badge.textContent=caption;
    pressed(light,state.light);
    if(play.dataset.playing!==String(state.playing)){
      play.dataset.playing=String(state.playing);
      play.replaceChildren(icon(state.playing?'pause':'play'),state.playing?'Pause':'Lecture')
    }
    rate.value=String(state.rate);
    record.disabled=!actor&&!state.recording;
    if(record.getAttribute('aria-pressed')!==String(!!state.recording)){
      pressed(record,state.recording);record.replaceChildren(icon(state.recording?'stop':'record'),state.recording?'Arrêter':'Trajet');
      record.setAttribute('aria-label',state.recording?'Arrêter l’enregistrement':'Enregistrer le trajet du modèle')
    }
  }
  return {canvas,refresh,status,gameMenu,showMenu:()=>{menu.hidden=false},closeMenu,confirmTerrain,dispose(){
    clearTimeout(timeout);host.replaceChildren();host.classList.remove('lv-wide');bindings=[]
  }}
}
