import test from 'node:test';
import assert from 'node:assert/strict';
import validator from 'gltf-validator';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {AnimationMixer,Vector3} from 'three';
import {inspect,writeGLB} from './studio/codec.js';
import {SPECIES,sampleSpecies,buildMotion,usefulBones} from './studio/living/species.js';
import {motionsFor,profileFor} from './studio/living/behavior.js';

function setup(id){
  const fixture=sampleSpecies(id),m=inspect(fixture.buffer);
  const out=buildMotion(m,id,{fixture});
  return {fixture,m,...out}
}

test('Décor vivant · chaque espèce passe le validateur et anime sa propre géométrie',async()=>{
  for(const [id,spec] of Object.entries(SPECIES)){
    const {fixture,m,rig,bones,missing,profile,clips}=setup(id);
    assert.equal(profileFor(id),spec.profile);
    assert.deepEqual(missing,[],id);
    assert.deepEqual(clips.map(c=>c.name),motionsFor(id),id);
    const original=fixture.buffer.slice(0);
    const buffer=writeGLB(m,rig,clips,true,profile),out=inspect(buffer);
    assert.deepEqual(fixture.buffer,original);
    assert.deepEqual(out.pos,m.pos);
    assert.equal(out.bones.length,bones.length);
    assert.deepEqual(out.animations,motionsFor(id));
    const {issues}=await validator.validateBytes(new Uint8Array(buffer));
    assert.equal(issues.numErrors,0,id+' '+JSON.stringify(issues.messages.slice(0,3)));
    const {scene,animations}=await new GLTFLoader().parseAsync(buffer,'');
    const mixer=new AnimationMixer(scene),meshes=[],v=new Vector3();
    scene.traverse(o=>{if(o.isSkinnedMesh)meshes.push(o)});
    assert.ok(meshes.length);
    for(const clip of animations){
      const samples=[],action=mixer.clipAction(clip).play();
      for(const t of [.06,.32,.5,.75,.93]){
        action.time=clip.duration*t;mixer.update(0);scene.updateMatrixWorld(true);
        const data=[];
        for(const mesh of meshes){
          const n=mesh.geometry.attributes.position.count;
          for(let k=0;k<n;k+=Math.max(1,Math.floor(n/280))){
            mesh.getVertexPosition(k,v);
            assert.ok(Number.isFinite(v.lengthSq()));
            data.push(v.x,v.y,v.z)
          }
        }
        samples.push(data)
      }
      assert.ok(samples.slice(1).some(data=>data.some((x,i)=>Math.abs(x-samples[0][i])>1e-5)),id+' · '+clip.name);
      action.stop()
    }
  }
});

test('Les associations corrigent un os manquant sans modifier les pistes importées',()=>{
  const {m,rig,clips,profile}=setup('rabbit');
  const unknown=rig.bones.findIndex(b=>b.name==='HindUpper_L');
  const skin={...rig,bones:rig.bones.map((b,i)=>i===unknown?{...b,name:'ThighZ'}:b)};
  const original=writeGLB(m,skin,clips.slice(0,1),true,profile),src=inspect(original);
  const absent=buildMotion(src,'rabbit');
  assert.equal(absent.clips.length,0);
  assert.ok(absent.missing.includes('HindUpper_L'));
  assert.ok(usefulBones('rabbit').includes('HindUpper_L'));
  const repaired=buildMotion(src,'rabbit',{mapping:{HindUpper_L:unknown}});
  assert.equal(repaired.rig,null);
  assert.deepEqual(repaired.missing,[]);
  assert.equal(src.bones[unknown].name,'ThighZ');
  const other=writeGLB(src,null,repaired.clips.slice(1),true,profile);
  assert.deepEqual(inspect(other).animations,motionsFor('rabbit'));
  assert.deepEqual(src.animations,['idle']);
  const invalid=buildMotion(src,'rabbit',{mapping:{Hips:unknown,HindUpper_L:unknown}});
  assert.equal(invalid.clips.length,0);
  assert.ok(invalid.missing.length)
});

test('Profil aérien sur une armature terrestre · aucune aile fictive',()=>{
  const {m,rig,profile}=setup('rabbit');
  const out=buildMotion(inspect(writeGLB(m,rig,[],false,profile)),'rabbit',{profile:'air'});
  assert.ok(out.missing.length);
  assert.ok(!out.clips.some(c=>c.name==='fly'));
  assert.ok(out.clips.some(c=>c.name==='walk'))
});

test('Appuis sur la berge · pas de flottement de la tortue ni de bond effacé',async()=>{
  for(const [id,move] of [['turtle','walk'],['rabbit','hop'],['otter','slide']]){
    const {m,rig,profile,clips}=setup(id);
    const bytes=writeGLB(m,rig,clips.filter(c=>c.name===move),false,profile);
    const {scene,animations}=await new GLTFLoader().parseAsync(bytes,'');
    const mixer=new AnimationMixer(scene),action=mixer.clipAction(animations[0]).play();
    const feet=[],v=new Vector3(),meshes=[];
    scene.traverse(o=>{if(o.isSkinnedMesh)meshes.push(o)});
    for(let k=0;k<12;k++){
      action.time=animations[0].duration*k/12;mixer.update(0);scene.updateMatrixWorld(true);
      let bottom=Infinity;
      for(const o of meshes)for(let i=0;i<o.geometry.attributes.position.count;i++){
        o.getVertexPosition(i,v);bottom=Math.min(bottom,v.y)
      }
      feet.push((bottom-m.box.min[1])/(m.box.max[1]-m.box.min[1]))
    }
    assert.ok(Math.min(...feet)>-.04,id+' pénètre le sol');
    if(id==='rabbit')assert.ok(Math.max(...feet)>.12);
    else assert.ok(Math.max(...feet)<.04,id+' flotte au-dessus du sol')
  }
});
