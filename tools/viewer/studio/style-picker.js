import {choices} from './styles.js';
const $=id=>document.getElementById(id);
export function labelFor(title){
 return title==='Pose fixe'?'Pose fixe':'Type de '+title.toLocaleLowerCase('fr')
}
export function openStyle(p,id,title,preview,apply){
 const tray=$('styleTray'),scroll=$('scroll'),top=scroll.scrollTop,options=choices(p.profile,id);
 let n=p.styles[id]??0;
 const pinned=new Set(p.pins[id]??[]);
 const display=()=>{
  $('styleIndex').textContent=(n+1)+' / '+options.length;
  $('styleName').value=String(n);
  $('pinStyle').checked=pinned.has(n);
  $('styleCount').textContent='Exporter '+new Set([...pinned,n]).size+' pour cette action';
  preview(n)
 };
 const close=()=>{
  tray.hidden=true;$('selection').hidden=false;
  $('panel').classList.remove('editingStyle');
  scroll.scrollTop=top;
 };
 $('styleTitle').textContent=labelFor(title);
 $('styleName').replaceChildren(...options.map((name,i)=>new Option(name,String(i))));
 $('styleName').onchange=e=>{n=Number(e.target.value);display()};
 $('stylePrev').onclick=()=>{n=(n+options.length-1)%options.length;display()};
 $('styleNext').onclick=()=>{n=(n+1)%options.length;display()};
 $('pinStyle').onchange=e=>{
  if(e.target.checked)pinned.add(n);else pinned.delete(n);
  $('styleCount').textContent='Exporter '+new Set([...pinned,n]).size+' pour cette action'
 };
 $('applyStyle').onclick=()=>{close();apply(n,[...pinned])};
 $('cancelStyle').onclick=()=>{close();preview(p.styles[id]??0)};
 $('panel').classList.add('editingStyle');
 $('selection').hidden=true;tray.hidden=false;scroll.scrollTop=0;display()
}
