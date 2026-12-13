import {t,localizeTree} from './i18n.js';
// Patterns describe the character's own left (G) and right (D) sides.
const valid=s=>typeof s==='string'&&/^[GD]{2,8}$/.test(s);
export function readSeries(animations=[]){
  function get(name){
    const value=animations.find(a=>a.name===name)?.extras?.sync30Pattern;
    return valid(value)?value:'GDGD'
  }
  return {punch:get('combo'),kick:get('kick_combo')}
}
// Fixed rhythmic phrases allow a double but never a triple, even across loops.
const variants=['GDDGDG','DGGDGD','GDGGDD','DDGDGG','DGDGGD','GDDGDDGD','DGGDDGDG','GGDDGD','GDGDDG','DGGDGGDG'];
export function vary(last,random=Math.random){
  const pool=variants.filter(x=>x!==last);
  return pool[Math.floor(random()*pool.length)]
}
export function editSeries({combat,start,apply,finish}){
  const el=id=>document.getElementById(id);
  const sheet=el('combatSheet'),draft={...combat},manual=el('manualSeries');
  const each=(sel,fn)=>sheet.querySelectorAll(sel).forEach(fn);
  const mark=(b,v)=>b.setAttribute('aria-pressed',String(v));
  const ok=el('applyCombat'),error=el('combatError');
  const previous=document.activeElement,wasLocked=document.body.classList.contains('locked');
  const background=['work','console'].map(el);
  const mixed={punch:variants.includes(draft.punch),kick:variants.includes(draft.kick)};
  let kind=start,closed=false;
  function paint(){
    const s=draft[kind];
    each('[data-limb]',b=>{
      const key=b.dataset.limb;
      b.querySelector('small').textContent=draft[key].split('').join(' ')||'—';
      mark(b,key===kind)
    });
    each('[data-series]',b=>mark(b,b.dataset.series==='mix'?mixed[kind]:s===b.dataset.series));
    const beats=el('beats');
    beats.replaceChildren();
    for(const c of s){
      const token=document.createElement('span');
      token.textContent=c;token.dataset.side=c;beats.append(token)
    }
    if(!s)beats.textContent=t('Ajoute un premier coup');
    el('remix').hidden=!mixed[kind];
    each('[data-add]',b=>b.disabled=s.length>=8);
    el('resetBeats').disabled=el('undoBeat').disabled=!s;
    ok.disabled=!valid(draft.punch)||!valid(draft.kick);
    error.textContent=!valid(draft.punch)?t('Ajoute au moins deux coups de poing.'):
      !valid(draft.kick)?t('Ajoute au moins deux coups de pied.'):''
  }
  function change(s,mix=false){draft[kind]=s;mixed[kind]=mix;paint()}
  function close(result=[]){
    if(closed)return;
    closed=true;sheet.hidden=true;
    document.removeEventListener('keydown',keys,true);
    if(!wasLocked)document.body.classList.remove('locked');
    background.forEach(b=>b.removeAttribute('inert'));
    finish(result,kind);
    previous?.focus?.({preventScroll:true})
  }
  function keys(e){
    if(e.key==='Escape'){e.preventDefault();e.stopImmediatePropagation();close()}
    else if(e.key==='Tab'){
      const list=[...sheet.querySelectorAll('button:not(:disabled),summary')].filter(b=>b.getClientRects().length);
      const first=list[0],last=list[list.length-1];
      if(document.activeElement===(e.shiftKey?first:last)){
        e.preventDefault();(e.shiftKey?last:first).focus()
      }
    }
  }
  each('[data-limb]',b=>b.onclick=()=>{kind=b.dataset.limb;paint()});
  each('[data-series]',b=>b.onclick=()=>{
    manual.open=false;
    const value=b.dataset.series;
    if(value==='mix')change(mixed[kind]?vary(draft[kind]):variants[0],true);
    else change(value)
  });
  each('[data-add]',b=>b.onclick=()=>change((draft[kind]+b.dataset.add).slice(0,8)));
  el('undoBeat').onclick=()=>change(draft[kind].slice(0,-1));
  el('resetBeats').onclick=()=>change('');
  el('remix').onclick=()=>change(vary(draft[kind]),true);
  el('cancelCombat').onclick=()=>close();
  sheet.onclick=e=>{if(e.target===sheet)close()};
  ok.onclick=()=>{
    if(ok.disabled||closed)return;
    let result;
    try{result=apply(draft)}catch(e){error.textContent=t('Série indisponible sur ce modèle. Choisis une autre série.');console.error(e);return}
    close(result)
  };
  document.addEventListener('keydown',keys,true);
  manual.open=false;paint();
  document.body.classList.add('locked');background.forEach(b=>b.setAttribute('inert',''));
  sheet.hidden=false;sheet.firstElementChild.scrollTop=0;
  sheet.querySelector('[data-limb="'+kind+'"]').focus({preventScroll:true});
  return ()=>close()
}
