import {sampleBody,attach} from './pipeline.js';
import {inspect} from './codec.js';
import {fitsProfile} from './profiles.js';
const $=id=>document.getElementById(id);
export function mapPanel(source,profile,done){
 const details=$('jointMap'),fields=$('jointFields');
 details.hidden=!source;details.open=false;fields.replaceChildren();
 $('bindJoints').onclick=null;
 if(!source)return;
 const fixture=sampleBody(profile),demo=inspect(fixture.buffer);
 const keys=attach(demo,profile,{},fixture).bones.map(b=>b.name);
 const controls=new Map(),names=source.bones.map(b=>b.name);
 const message=document.createElement('p');fields.append(message);
 const missing=keys.filter(k=>!names.includes(k));
 message.textContent=missing.length?'Non reconnus · '+missing.slice(0,8).join(', ')+(missing.length>8?'…':''):'Tu peux corriger les associations reconnues.';
 // Populate only the focused menu on large imported armatures.
 for(const key of [...missing,...keys.filter(k=>names.includes(k))]){
  const label=document.createElement('label'),select=document.createElement('select');
  const current=names.indexOf(key);
  select.add(new Option('Non associé','-1'));
  if(current>=0)select.add(new Option(key,String(current)));
  select.value=String(current);
  const fill=()=>{
    if(select.dataset.ready)return;
    const value=select.value;
    select.replaceChildren(new Option('Non associé','-1'),...names.map((v,i)=>new Option(v+' · '+(i+1),String(i))));
    select.value=value;select.dataset.ready='true'
  };
  select.onpointerdown=select.onfocus=fill;
  label.append(key,select);fields.append(label);controls.set(key,select)
 }
 $('bindJoints').onclick=()=>{
  const mapped=new Map(),bones=source.bones.map(b=>({...b}));
  for(const [key,control] of controls){
   const i=Number(control.value);if(i<0)continue;
   if(mapped.has(i)){message.textContent='Même os pour '+mapped.get(i)+' et '+key+'. Choisis deux os distincts.';details.scrollIntoView();return}
   mapped.set(i,key)
  }
  const doc=JSON.parse(source.json);
  bones.forEach((b,i)=>{
   b.name=mapped.get(i)??(controls.has(b.name)?'Source_'+i:b.name);
   doc.nodes[doc.skins[0].joints[i]].name=b.name
  });
  if(!fitsProfile(bones,profile)){message.textContent='Il manque des articulations nécessaires à ce profil. Complète les associations ou crée une copie.';details.scrollIntoView();return}
  done({...source,bones,doc,json:JSON.stringify(doc)})
 }
}
