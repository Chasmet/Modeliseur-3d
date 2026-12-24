import {OrthographicCamera,Vector3} from 'three';
import {faceLandmarks} from './face-rig.js';

const $=id=>document.getElementById(id);
const limit=(v,min,max)=>Math.min(max,Math.max(min,v));
const settings=[
  ['intensity','Expression',0,140],['gaze','Regard',0,130],['mouth','Articulation',0,130],
  ['breath','Respiration',0,200],['hair','Cheveux',0,200]
];
const guides=[
  ['centerX','Axe du visage',50,950],['eyeY','Hauteur des yeux',100,990],
  ['eyeSpan','Écart des yeux',15,750],['mouthY','Lèvres',20,980],['hairline','Naissance des cheveux',100,1000]
];
export function faceOptions(data){
  return Object.fromEntries(settings.map(([key,,lo,hi])=>[key,
    Number.isFinite(data?.[key])?limit(data[key],lo/100,hi/100):1]))
}

// Frame by the actual bind-pose eye spacing, including translated parents.
// On a full-length import the face must not become a thumbnail.
export function portraitFrame(p){
  p.model.updateWorldMatrix(true,true);
  const position=k=>p.joints[p.bones.findIndex(b=>b.name===k)].getWorldPosition(new Vector3());
  const l=position('Eye_L'),r=position('Eye_R'),d=l.distanceTo(r);
  if(!Number.isFinite(d)||d<.002||d>p.size.x*1.1){
    return {center:new Vector3(0,p.size.y*.61,0),d:Math.min(p.size.x*.25,p.size.y*.22)}
  }
  const center=l.lerp(r,.5);
  center.z-=d*.78;
  return {center,d}
}
export function framePortrait(p,camera,orbit,side,close){
  const {center,d}=p.portrait;
  const target=center.clone(),angle=side?.82:0;
  let height;
  if(close){
    height=d*Math.max(3.85,3.8/camera.aspect);
    target.y-=.13*d
  }else{
    // A bust remains visible down to the shoulders. Preserve the subject's
    // horizontal centre even when a hairstyle extends to just one side.
    height=Math.min(p.size.y,d*5.7);
    target.y=limit(center.y-d*.7,height/2,p.size.y-height/2);
    height=Math.max(height*1.12,Math.min(p.size.x,d*5.5)*1.1/camera.aspect)
  }
  const range=height/(2*Math.tan(camera.fov*Math.PI/360))+.81*d;
  orbit.minDistance=Math.max(.012,d*.87);
  orbit.maxDistance=Math.max(10,range*3);
  orbit.target.copy(target);
  camera.position.copy(target).add(new Vector3(Math.sin(angle)*range,d*.05,Math.cos(angle)*range));
  orbit.update()
}

// Keep a single canvas / WebGL context, including while editing landmarks.
// Orthographic front projection maps touch points directly to mesh bounds.
export function openFaceEditor(p,active,titles,controls){
  const manual=!!p.rig&&!p.demo;
  const defaults=manual?faceLandmarks(p.m.pos):{};
  const marks=manual?Object.fromEntries(guides.map(([key])=>[key,p.adjust[key]??defaults[key]])):{};
  const face={...p.face};
  const panel=$('faceTune'),layer=$('faceMarks'),stage=$('stage'),sliders=$('faceSliders');
  const view=new OrthographicCamera(-1,1,1,-1,.001,100);
  const choices=$('faceSample');
  choices.replaceChildren(...[...new Set([active,'idle','scan','smile','talk','sigh','gust'])].map(k=>new Option(titles[k],k)));
  const rows=new Map(),pins=new Map();
  let editing=false,closed=false,zoom=false,bounds,held=null;
  const drawPins=()=>{
    if(!bounds)return;
    const {w,h,x,y}=bounds;
    for(const [key,pin] of pins){
      const offset=key==='left'?-.5:key==='right'?.5:0;
      pin.style.left=x+w*(marks.centerX+offset*marks.eyeSpan)+'px';
      pin.style.top=y-h*(offset?marks.eyeY:marks[key])+'px'
    }
    const scale=marks.eyeSpan*p.size.x/p.size.y,ratio=(marks.eyeY-marks.mouthY)/scale;
    const ok=scale<=.561&&ratio>=.42&&ratio<=1.77&&marks.eyeY<marks.hairline&&
      marks.centerX-marks.eyeSpan/2>0&&marks.centerX+marks.eyeSpan/2<1;
    $('faceTip').textContent=ok?'Glisse les cercles sur les yeux et les lèvres. La barre indique la racine des cheveux.':
      'Vérifie l’écart des yeux et la distance aux lèvres. Place la ligne des cheveux au-dessus des yeux.';
    $('faceApply').disabled=$('faceMovement').disabled=!ok;
    $('faceTip').classList.toggle('faceError',!ok)
  };
  function fit(){
    if(!editing||closed)return;
    const W=stage.clientWidth,H=stage.clientHeight,s=p.size;
    if(!W||!H)return;
    const span=marks.eyeSpan*s.x;
    const height=zoom?Math.max(span*4.4,span*4*H/W):Math.max(s.y*1.055,s.x*1.08*H/W);
    const width=height*W/H;
    const cx=zoom?s.x*(marks.centerX-.5):0,cy=zoom?s.y*marks.eyeY-.12*span:s.y*.5;
    view.left=-width/2;view.right=width/2;view.top=height/2;view.bottom=-height/2;
    view.position.set(cx,cy,5);view.updateProjectionMatrix();view.updateMatrixWorld();
    const scale=H/height;
    bounds={x:W*.5-(cx+s.x*.5)*scale,y:H*.5+cy*scale,w:s.x*scale,h:s.y*scale};
    drawPins();controls.render(view)
  }
  function change(key,value){
    const row=rows.get(key);if(!row)return;
    const {input,output,factor}=row;
    input.value=String(Math.round(value*factor));
    const actual=Number(input.value)/factor;
    (editing?marks:face)[key]=actual;
    output.textContent=(Number(input.value)*100/factor).toLocaleString('fr-FR',{maximumFractionDigits:1})+' %';
    if(editing)drawPins()
  }
  function play(){
    if(!editing&&!closed)controls.preview(choices.value,face)
  }
  function build(positions){
    editing=positions;rows.clear();sliders.replaceChildren();$('faceScroll').scrollTop=0;
    $('faceApply').disabled=$('faceMovement').disabled=false;
    for(const [id,on] of [['faceMovement',!editing],['facePosition',editing]])$(id).setAttribute('aria-pressed',String(on));
    $('work').classList.toggle('facePlacing',editing);
    layer.hidden=$('faceTip').hidden=!editing;
    $('faceSampleRow').hidden=editing;
    const factor=editing?1000:100;
    for(const [key,label,min,max] of editing?guides:settings){
      const row=document.createElement('label'),input=document.createElement('input'),output=document.createElement('output');
      input.type='range';input.min=min;input.max=max;input.step=editing?1:5;
      input.id='face_'+key;row.htmlFor=input.id;
      row.append(document.createTextNode(label),input,output);sliders.append(row);
      rows.set(key,{input,output,factor});change(key,(editing?marks:face)[key]);
      input.oninput=()=>change(key,Number(input.value)/factor);
      input.onchange=play
    }
    if(editing){controls.rest();fit()}
    else {controls.render(null);play()}
  }
  function close(apply){
    if(closed)return;
    closed=true;observer.disconnect();
    panel.hidden=layer.hidden=true;layer.replaceChildren();sliders.replaceChildren();choices.replaceChildren();
    $('work').classList.remove('faceEditing','facePlacing');
    for(const id of ['faceMovement','facePosition','faceReset','faceCancel','faceApply'])$(id).onclick=null;
    choices.onchange=null;
    controls.render(null);
    controls.finish(apply?{face,adjust:{...p.adjust,...marks},lift:p.lift}:null)
  }
  const observer=new ResizeObserver(fit);observer.observe(stage);
  $('work').classList.add('faceEditing');
  $('facePosition').hidden=!manual;$('faceTools').hidden=p.demo;
  $('faceReorient').hidden=!manual;$('faceRebind').hidden=!p.m.bones.length;
  panel.hidden=false;
  $('faceMovement').onclick=()=>build(false);$('facePosition').onclick=()=>build(true);
  choices.onchange=play;
  $('faceApply').onclick=()=>close(true);$('faceCancel').onclick=()=>close(false);
  $('faceReset').onclick=()=>{
    if(editing)Object.assign(marks,defaults);else Object.assign(face,faceOptions());
    build(editing)
  };
  if(manual){
    for(const [key,title] of [['left','Œil à gauche'],['right','Œil à droite'],['mouthY','Lèvres'],['hairline','Cheveux']]){
      const el=document.createElement('button');el.className='facePin '+key;
      el.setAttribute('aria-label',title);layer.append(el);pins.set(key,el);
      let grabX,grabY;
      el.onpointerdown=e=>{
        if(held!==null||!bounds)return;
        const box=el.getBoundingClientRect();
        grabX=e.clientX-box.left-box.width*.5;grabY=e.clientY-box.top-box.height*.5;
        held=e.pointerId;el.setPointerCapture(held);e.preventDefault()
      };
      el.onpointermove=e=>{
        if(e.pointerId!==held)return;
        const rect=layer.getBoundingClientRect();
        const x=(e.clientX-grabX-rect.left-bounds.x)/bounds.w;
        const y=(bounds.y-e.clientY+grabY+rect.top)/bounds.h;
        if(key==='left'||key==='right'){
          const sign=key==='left'?-1:1,other=marks.centerX-sign*marks.eyeSpan/2;
          const span=limit(sign*(x-other),.015,.75);
          change('centerX',other+sign*span/2);change('eyeSpan',span);change('eyeY',y)
        }else change(key,y)
      };
      el.onlostpointercapture=()=>{held=null}
    }
    const lens=document.createElement('button');
    lens.className='faceLens';lens.textContent='Agrandir';
    lens.onclick=()=>{zoom=!zoom;lens.textContent=zoom?'Vue entière':'Agrandir';fit()};
    layer.append(lens)
  }
  build(false);
  return ()=>close(false)
}
