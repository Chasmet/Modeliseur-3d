import test from 'node:test';
import assert from 'node:assert/strict';
import {language,t} from './studio/i18n.js';

test('public studio translations follow Android language without changing internal identifiers',()=>{
  const saved=globalThis.StudioAndroid;
  try {
    for(const [tag,expected] of [
      ['fr-FR','Marche'],['en-US','Walk'],['es-ES','Caminar'],['ar-SA','مشي'],['pt-BR','Caminhada'],['pt-PT','Caminhada']
    ]){
      globalThis.StudioAndroid={languageTag:()=>tag};
      assert.equal(language(),tag.slice(0,2));
      assert.equal(t('Marche'),expected);
      assert.equal(t('Sync Motion'),'Sync Motion');
      assert.equal(t('attack_melee'),'attack_melee');
      assert.equal(t('My-model.glb'),'My-model.glb');
    }
    globalThis.StudioAndroid={languageTag:()=> 'de-DE'};
    assert.equal(language(),'fr');
    assert.equal(t('Marche'),'Marche');
  } finally {if(saved===undefined)delete globalThis.StudioAndroid;else globalThis.StudioAndroid=saved}
});
