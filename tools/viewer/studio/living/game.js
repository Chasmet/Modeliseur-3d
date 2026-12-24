// Inputs are the self-contained GLBs already checked by the living editor.
// Work on fresh JSON, never on a playing mixer, shared mesh or source buffer.
import {Group,Mesh,MeshStandardMaterial,Matrix4,Color,DoubleSide} from 'three';
import {GLTFExporter} from 'three/addons/exporters/GLTFExporter.js';
import {zipSync,strToU8} from 'three/addons/libs/fflate.module.js';
import {LIMIT} from '../codec.js';
import {PROJECT_LIMIT} from './project.js';

const fail=message=>{throw new Error(message)};
const clean=s=>String(s).normalize('NFKD').replace(/[\u0300-\u036f]/g,'').replace(/[^a-zA-Z0-9_]+/g,'_').slice(0,80)||'Modele';
const sizeError='Scène trop lourde pour un seul GLB (96 Mio). Choisis le ZIP Godot.';
const zipError='Scène trop lourde pour le ZIP (256 Mio). Réduis le nombre de modèles.';

// Bake the procedural shore once without renderer helpers, shader code,
// weather or GPU instancing (not universally supported by game importers).
async function bakeCoast(coast){
  const scene=new Group(),matrix=new Matrix4(),tint=new Color();
  for(const item of coast.children){
    if(!item.isMesh)continue;
    const count=item.isInstancedMesh?item.count:1;
    const geometry=item.geometry.clone();
    // The ridge uses HDR highlights in the editor. Core glTF restricts
    // vertex colors to [0,1]. Never clamp the renderer’s live attributes.
    const colors=geometry.attributes.color?.array;
    if(colors)for(let k=0;k<colors.length;k++)colors[k]=Math.max(0,Math.min(1,colors[k]));
    for(let i=0;i<count;i++){
      const mat=new MeshStandardMaterial({vertexColors:!!item.geometry.attributes.color,side:DoubleSide});
      if(item.isInstancedMesh){item.getColorAt(i,tint);mat.color.copy(tint)}
      if(item.name==='Eau'){mat.color.setHex(0x278f9b);mat.transparent=true;mat.opacity=.68}
      const mesh=new Mesh(geometry,mat);
      mesh.name=item.name+'_'+i;
      mesh.applyMatrix4(item.matrix);
      if(item.isInstancedMesh){item.getMatrixAt(i,matrix);mesh.applyMatrix4(matrix)}
      scene.add(mesh)
    }
  }
  return new GLTFExporter().parseAsync(scene,{binary:true})
}

function decode(bytes){
  const view=new DataView(bytes),n=view.getUint32(12,true);
  const doc=JSON.parse(new TextDecoder().decode(new Uint8Array(bytes,20,n)),(key,value)=>{
    if(key==='uri')fail('Ressource externe interdite.');
    if(key==='extras'||key==='copyright'||key==='generator')return undefined;
    return key==='name'?clean(value):value
  });
  const scene=doc.scenes?.[doc.scene??0];
  if(!scene?.nodes?.length||!doc.meshes?.length||!doc.meshes.some(m=>m.primitives?.length))
    fail('Un élément de la scène est vide.');
  return {doc,bin:new Uint8Array(bytes,28+n)}
}

function pack(doc,parts){
  const length=parts.reduce((sum,b)=>sum+b.length,0);
  doc.buffers=[{byteLength:length}];
  const json=strToU8(JSON.stringify(doc)),meta=Math.ceil(json.length/4)*4,total=28+meta+length;
  if(total>LIMIT||meta>4*1024*1024)fail(sizeError);
  const bytes=new Uint8Array(total),header=new DataView(bytes.buffer);
  [0x46546c67,2,total,meta,0x4e4f534a].forEach((value,i)=>header.setUint32(4*i,value,true));
  bytes.fill(32,20,20+meta);bytes.set(json,20);
  header.setUint32(20+meta,length,true);header.setUint32(24+meta,0x004e4942,true);
  let start=28+meta;
  for(const part of parts){bytes.set(part,start);start+=part.length}
  return bytes
}

// Index spaces in glTF are local to each file. Remap the supported codec
// subset, preserving bytes of images, skin weights and animation samplers.
function combine(items){
  const scene={name:'Sync3D',nodes:[]},out={asset:{version:'2.0'},scene:0,scenes:[scene],nodes:[]};
  const parts=[];
  let offset=0;
  for(const {bytes,name,placement} of items){
    const {doc:d,bin}=decode(bytes);
    const base=key=>out[key]?.length??0;
    const shift=(obj,key,group)=>{if(obj[key]!==undefined)obj[key]+=base(group)};
    const nodes=ids=>ids.map(id=>id+base('nodes'));
    for(const v of d.bufferViews)v.byteOffset=(v.byteOffset??0)+offset;
    for(const a of d.accessors)shift(a,'bufferView','bufferViews');
    for(const img of d.images??[])shift(img,'bufferView','bufferViews');
    for(const t of d.textures??[]){shift(t,'source','images');shift(t,'sampler','samplers')}
    for(const mat of d.materials??[]){
      for(const props of [mat,mat.pbrMetallicRoughness,mat.extensions?.KHR_materials_clearcoat])
        for(const [k,v] of Object.entries(props??{}))if(k.endsWith('Texture')&&v)shift(v,'index','textures')
    }
    for(const mesh of d.meshes)for(const p of mesh.primitives){
      shift(p,'indices','accessors');shift(p,'material','materials');
      for(const k of Object.keys(p.attributes))shift(p.attributes,k,'accessors')
    }
    for(const skin of d.skins??[]){
      shift(skin,'inverseBindMatrices','accessors');shift(skin,'skeleton','nodes');
      skin.joints=nodes(skin.joints)
    }
    for(const [i,n] of d.nodes.entries()){
      n.name=name+'_'+i+'_'+(n.name||'Node');
      shift(n,'mesh','meshes');shift(n,'skin','skins');
      if(n.children)n.children=nodes(n.children)
    }
    for(const [i,c] of (d.animations??[]).entries()){
      c.name=name+'_'+i+'_'+(c.name||'Clip');
      for(const ch of c.channels)shift(ch.target,'node','nodes');
      for(const s of c.samplers){shift(s,'input','accessors');shift(s,'output','accessors')}
    }
    const children=nodes(d.scenes[d.scene??0].nodes);
    for(const k of ['nodes','meshes','skins','animations','images','materials','textures','samplers','bufferViews','accessors'])
      if(d[k]?.length)(out[k]??=[]).push(...d[k]);
    for(const k of ['extensionsUsed','extensionsRequired'])if(d[k]?.length)
      out[k]=[...new Set([...(out[k]??[]),...d[k]])];
    scene.nodes.push(out.nodes.length);
    out.nodes.push({name,matrix:placement.elements,children});
    parts.push(bin);offset+=bin.length
  }
  return pack(out,parts)
}

function godot(items){
  const files={},resources=[],nodes=[];
  let budget=PROJECT_LIMIT-65536;
  for(const [i,{bytes,name,placement}] of items.entries()){
    const id=String(i+1),path='piece_'+id+'.glb',m=placement.elements;
    const {doc,bin}=decode(bytes);
    const data=pack(doc,[bin]);
    if((budget-=data.length)<0)fail(zipError);
    files[path]=data;
    resources.push('[ext_resource type="PackedScene" path="'+path+'" id="'+id+'"]');
    // Godot text uses basis rows; Matrix4 stores columns. Translation follows.
    // Keep imported root transforms independent of the placement in Sync3D.
    nodes.push('[node name="'+name+'" type="Node3D" parent="."]',
      'transform = Transform3D('+[0,4,8,1,5,9,2,6,10,12,13,14].map(k=>m[k]).join(', ')+')','',
      '[node name="Modele" parent="'+name+'" instance=ExtResource("'+id+'")]','')
  }
  files['Scene.tscn']=strToU8(['[gd_scene load_steps='+(items.length+1)+' format=3]','',...resources,'',
    '[node name="Sync3D" type="Node3D"]','',...nodes].join('\n'));
  files['Lisez-moi.txt']=strToU8('Godot 4 : décompresse le ZIP dans un nouveau dossier de ton projet. Garde tous les fichiers ensemble. Attends la fin de l’import des GLB puis ouvre Scene.tscn.\nChaque modèle a un parent de placement. Lis les clips disponibles dans son AnimationPlayer. Ajoute caméra, lumière, collisions et logique dans ton jeu. La météo, les comportements et les trajets de Sync3D ne sont pas inclus. Garde aussi ta sauvegarde .syncscene.');
  return zipSync(files,{level:0})
}

export async function exportGame(state,terrain,coast,zip){
  // Capture all transforms before the first await so moving actors agree.
  const items=state.actors.map((a,i)=>{
    const r=a.runtime;
    r.root.updateMatrix();r.center.updateMatrix();
    return {name:'Acteur_'+(i+1)+'_'+clean(a.name),bytes:r.original&&(!a.clip||r.original.model.visible)?a.source:r.bytes,
      placement:r.root.matrix.clone().multiply(r.center.matrix)}
  });
  if(terrain)terrain.root.updateMatrix();
  const placement=terrain?terrain.root.matrix.clone():new Matrix4();
  items.unshift({name:'Decor',placement,bytes:terrain?state.environment.source:await bakeCoast(coast)});
  if(items.some(p=>!p.placement.elements.every(Number.isFinite)))fail('Placement de modèle invalide.');
  if(items.reduce((sum,p)=>sum+p.bytes.byteLength,0)>(zip?PROJECT_LIMIT:LIMIT))fail(zip?zipError:sizeError);
  return (zip?godot(items):combine(items)).buffer
}
