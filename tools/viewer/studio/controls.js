import {t,localizeTree} from './i18n.js';
// Layouts are scoped to a body and a mode. Only indices, never captions or
// markup, are read from storage. Keep a session fallback for private WebViews.
const key='studio.controls.v1';
let memory;
export function restoreControls(raw){
  let obj;
  try{obj=JSON.parse(raw)}catch{}
  const order=Object.create(null);
  if(obj?.order&&typeof obj.order==='object'){
    for(const [k,a] of Object.entries(obj.order)){
      if(/^[a-z]{3,8}\.(foot|tree|swim|car|fly|r-(?:horse|dragon|car|bike|boat|plane|heli))$/.test(k)&&Array.isArray(a)&&a.length<=10&&
        a.every(n=>Number.isInteger(n)&&n>=0&&n<a.length)&&new Set(a).size===a.length)order[k]=a;
    }
  }
  return {mirror:obj?.mirror===true,latch:obj?.latch===true,order}
}
export function ordered(list,order){
  return order?.length===list.length?order.map(i=>list[i]):list
}
export function setupControls(host,profile,pads,refresh){
  if(!memory){
    let raw;
    try{raw=localStorage.getItem(key)}catch{}
    memory=restoreControls(raw)
  }
  const opts=memory,container=host.querySelector('[data-custom]');
  const slot=mode=>profile+'.'+mode;
  const get=mode=>ordered(pads[mode],opts.order[slot(mode)]);
  const apply=()=>{
    host.querySelector('.vc-foot').classList.toggle('vc-mirror',opts.mirror);
  };
  apply();
  function open(mode){
    const modeKey=slot(mode);
    let pick=-1;
    const save=()=>{
      apply();refresh();
      try{localStorage.setItem(key,JSON.stringify(opts))}
      catch{container.querySelector('[data-storage]').hidden=false}
    };
    container.innerHTML='<div class="vc-settings">'+
      '<button data-mirror></button><button data-latch></button></div>'+
      '<p>Touche deux boutons pour échanger leurs places dans ce mode. Les flèches d’esquive gardent leur direction.</p>'+
      '<div class="vc-order"></div><button data-stock>Rétablir les touches de ce mode</button>'+
      '<p hidden data-storage>Le navigateur conserve ce réglage pour cette session seulement.</p>';
    localizeTree(container);
    const side=container.querySelector('[data-mirror]'),latch=container.querySelector('[data-latch]');
    const grid=container.querySelector('.vc-order');
    function draw(){
      side.textContent=t(opts.mirror?'Joystick à droite':'Joystick à gauche');
      side.setAttribute('aria-pressed',String(opts.mirror));
      latch.textContent=t(opts.latch?'Sprint par appui':'Sprint maintenu');
      latch.setAttribute('aria-pressed',String(opts.latch));
      grid.replaceChildren();
      get(mode).forEach(([id,label],i)=>{
        const b=document.createElement('button');
        b.textContent=t(label);b.dataset.swap=id;b.setAttribute('aria-pressed',String(pick===i));
        b.onclick=()=>{
          if(pick===-1)pick=i;
          else{
            const a=opts.order[modeKey]?.length===pads[mode].length?opts.order[modeKey]:pads[mode].map((_,i)=>i);
            [a[i],a[pick]]=[a[pick],a[i]];
            opts.order[modeKey]=a;
            pick=-1;save()
          }
          draw()
        };
        grid.append(b)
      })
    }
    side.onclick=()=>{opts.mirror=!opts.mirror;save();draw()};
    latch.onclick=()=>{opts.latch=!opts.latch;save();draw()};
    container.querySelector('[data-stock]').onclick=()=>{
      delete opts.order[modeKey];pick=-1;opts.mirror=opts.latch=false;save();draw()
    };
    draw()
  }
  return {get,open,opts}
}
