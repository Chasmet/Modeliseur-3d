import test from 'node:test';
import assert from 'node:assert/strict';
import {restoreControls,ordered} from './studio/controls.js';
test('Un échange de touches est local au profil et au mode et conserve chaque action',()=>{
  const keys=['jump','speed','claw','charge'];
  const settings=restoreControls(JSON.stringify({mirror:true,latch:true,order:{'beast.foot':[1,0,2,3]}}));
  assert.equal(settings.mirror&&settings.latch,true);
  assert.deepEqual(ordered(keys,settings.order['beast.foot']),['speed','jump','claw','charge']);
  assert.deepEqual(ordered(keys,settings.order['quad.foot']),keys);
  assert.deepEqual(ordered(keys.slice(0,2),settings.order['beast.foot']),keys.slice(0,2))
});
test('Un réglage ancien ou invalide laisse les commandes accessibles',()=>{
  for(const a of [[0,0],[1,2],[-1,0],['0',1],['<i>'],null,{}]){
    const settings=restoreControls(JSON.stringify({mirror:'yes',order:{'bird.fly':a}}));
    assert.deepEqual(ordered(['a','b'],settings.order['bird.fly']),['a','b']);
    assert.equal(settings.mirror,false)
  }
  assert.equal(Object.keys(restoreControls('{').order).length,0)
})
