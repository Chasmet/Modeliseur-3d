import test from 'node:test';
import assert from 'node:assert/strict';
import {Scene,Group,Vector3} from 'three';
import {canopy} from './studio/canopy.js';

test('Arbres · atteindre le tronc, grimper, redescendre et lâcher à la hauteur des prises',()=>{
  const scene=new Scene(),pos=new Vector3(3,0,8);
  const tree=canopy(scene,{branchX:.36,branchY:2,branchZ:0,trunkZ:.45,brachiate:.89,climb:.66},1,new Group());
  let action;
  const play=id=>{if(action?.id!==id)action={id,time:0,timeScale:1,getClip:()=>({duration:1})}};
  const tick=()=>{
    action.time+=.05*action.timeScale;
    const v=tree.update(.05,0,()=>action,play,pos);
    assert.ok(v.done||Number.isFinite(v.height+v.speed));
    return v
  };
  tree.enter(pos);play('grab');
  assert.equal(tick().height,0);
  tree.choose('climb');
  for(let i=0;i<100;i++)tick();
  assert.equal(action.id,'climb');
  assert.ok(pos.z<8&&tick().height>2);
  tree.choose('drop');
  for(let i=0;i<100;i++){
    const v=tick();
    if(action.id==='drop'&&!v.done)assert.equal(v.height,0);
    if(v.done){tree.hide();assert.equal(scene.children[0].visible,false);return}
  }
  assert.fail('Le singe ne revient pas au sol')
});
