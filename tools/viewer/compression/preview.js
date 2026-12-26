import * as THREE from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {OrbitControls} from 'three/addons/controls/OrbitControls.js';
import {MeshoptDecoder} from 'meshoptimizer';
import {readGlb} from '../lossless-glb.js';

const MAX_SAMPLED_VERTICES=32, MAX_KEY_SAMPLES=9;
const MAX_IMAGE_SIDE=8192, MAX_IMAGE_PIXELS=32_000_000;
const nextTask=()=>new Promise(resolve=>setTimeout(resolve,0));
const finite=values=>{for(const value of values)if(!Number.isFinite(value))return false;return true};
const check=(condition,message)=>{if(!condition)throw new Error(message)};
const clipName=(clip,index)=>clip.name||'Animation '+(index+1);
const setStatus=(id,status,title,detail)=>({id,status,title,detail});

function imageDimensions(bytes,mime){
  const view=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
  const at=(offset,text)=>offset+text.length<=bytes.length&&[...text].every((letter,i)=>bytes[offset+i]===letter.charCodeAt(0));
  if(mime==='image/png'){
    check(bytes.length>=33&&bytes[0]===137&&at(1,'PNG\r\n\x1a\n')&&view.getUint32(8,false)===13&&at(12,'IHDR'),
      'En-tête PNG illisible : aperçu interrompu avant le décodage.');
    return [view.getUint32(16,false),view.getUint32(20,false)];
  }
  if(mime==='image/jpeg'){
    check(bytes.length>=4&&bytes[0]===255&&bytes[1]===216,'En-tête JPEG illisible.');
    let offset=2,dimensions=null;
    while(offset<bytes.length){
      check(bytes[offset]===255,'En-tête JPEG invalide.');
      while(offset<bytes.length&&bytes[offset]===255)offset++;
      const marker=bytes[offset++];
      if(marker===217||marker===218)break;
      if(marker===1||marker>=208&&marker<=215)continue;
      check(offset+2<=bytes.length,'En-tête JPEG tronqué.');
      const size=view.getUint16(offset,false);
      check(size>=2&&offset+size<=bytes.length,'Bloc JPEG tronqué.');
      if([192,193,194,195,197,198,199,201,202,203,205,206,207].includes(marker)){
        check(size>=8,'Dimensions JPEG absentes.');
        check(!dimensions,'Plusieurs en-têtes JPEG : aperçu non pris en charge.');
        dimensions=[view.getUint16(offset+5,false),view.getUint16(offset+3,false)];
      }
      offset+=size;
    }
    check(dimensions,'Dimensions JPEG introuvables avant décodage.');
    return dimensions;
  }
  if(mime==='image/webp'){
    check(bytes.length>=20&&at(0,'RIFF')&&at(8,'WEBP'),'En-tête WebP illisible.');
    const end=view.getUint32(4,true)+8;
    check(end<=bytes.length&&end>=20,'Image WebP tronquée.');
    const dimensions=[];
    for(let offset=12;offset+8<=end;){
      const size=view.getUint32(offset+4,true),data=offset+8;
      check(data+size<=end,'Bloc WebP tronqué.');
      check(dimensions.length<3,'Image WebP contenant plusieurs blocs d’image.');
      if(at(offset,'VP8X')){
        check(size>=10,'Dimensions WebP absentes.');
        check(!(bytes[data]&2),'WebP animé : aperçu non pris en charge ; le fichier original reste intact.');
        const uint24=p=>bytes[p]+(bytes[p+1]<<8)+(bytes[p+2]<<16);
        dimensions.push([1+uint24(data+4),1+uint24(data+7)]);
      }else if(at(offset,'VP8L')){
        check(size>=5&&bytes[data]===47,'En-tête WebP sans perte illisible.');
        const packed=view.getUint32(data+1,true);
        dimensions.push([1+(packed&16383),1+((packed>>>14)&16383)]);
      }else if(at(offset,'VP8 ')){
        check(size>=10&&bytes[data+3]===157&&bytes[data+4]===1&&bytes[data+5]===42,'En-tête WebP VP8 illisible.');
        dimensions.push([view.getUint16(data+6,true)&16383,view.getUint16(data+8,true)&16383]);
      }
      offset=data+size+(size&1);
    }
    check(dimensions.length>0,'Dimensions WebP introuvables.');
    return [Math.max(...dimensions.map(d=>d[0])),Math.max(...dimensions.map(d=>d[1]))];
  }
  throw new Error('Format de texture non pris en charge dans l’aperçu : '+String(mime||'inconnu')+'.');
}

/** Enforce decoded image limits before GLTFLoader invokes the browser decoder.
 * This limits the preview only; it never resizes or rewrites embedded textures.
 */
export function inspectPreviewTextures({doc,bin}){
  const sources=new Set();
  for(const texture of doc.textures??[]){
    if(texture.source!==undefined)sources.add(texture.source);
    if(texture.extensions?.EXT_texture_webp?.source!==undefined)sources.add(texture.extensions.EXT_texture_webp.source);
    if(texture.extensions?.KHR_texture_basisu&&(doc.extensionsRequired??[]).includes('KHR_texture_basisu'))
      throw new Error('Texture KTX2/BasisU : cet aperçu ne dispose pas du décodeur requis. Les données originales restent intactes.');
  }
  let pixels=0;
  for(const source of sources){
    const image=doc.images?.[source],bufferView=doc.bufferViews?.[image?.bufferView];
    check(image&&bufferView&&bufferView.buffer===0&&!bufferView.extensions?.EXT_meshopt_compression,
      'Image non accessible directement : aperçu interrompu avant le décodage.');
    const offset=bufferView.byteOffset??0;
    const [width,height]=imageDimensions(bin.subarray(offset,offset+bufferView.byteLength),image.mimeType);
    check(width>0&&height>0&&width<=MAX_IMAGE_SIDE&&height<=MAX_IMAGE_SIDE,
      'Aperçu limité aux textures de 8 192 pixels maximum par côté. La texture originale n’a pas été modifiée.');
    pixels+=width*height;
    check(pixels<=MAX_IMAGE_PIXELS,
      'Aperçu limité à 32 millions de pixels de textures par modèle pour préserver la mémoire. Aucune texture n’a été réduite.');
  }
  return {images:sources.size,pixels,maxImageSide:MAX_IMAGE_SIDE,maxPixels:MAX_IMAGE_PIXELS};
}

/** Fixed-size temporal sample: boundaries, midpoint, and up to nine real keys.
 * It deliberately does not claim that every possible interpolated frame was tested.
 */
export function sampleClipTimes(clip){
  const duration=clip.duration;
  check(Number.isFinite(duration)&&duration>=0,'Durée d’animation invalide.');
  const times=new Set([0,duration/2,duration]);
  const total=clip.tracks.reduce((n,track)=>n+track.times.length,0);
  const count=Math.min(MAX_KEY_SAMPLES,total);
  let trackIndex=0,offset=0;
  for(let i=0;i<count;i++){
    const position=count===1?0:Math.floor(i*(total-1)/(count-1));
    while(trackIndex<clip.tracks.length&&offset+clip.tracks[trackIndex].times.length<=position){
      offset+=clip.tracks[trackIndex++].times.length;
    }
    const value=clip.tracks[trackIndex]?.times[position-offset];
    if(Number.isFinite(value)&&value>=0&&value<=duration)times.add(value);
  }
  return [...times].sort((a,b)=>a-b);
}

function savePose(root){
  const pose=[];
  root.traverse(node=>pose.push({node,position:node.position.clone(),quaternion:node.quaternion.clone(),
    scale:node.scale.clone(),matrix:node.matrix.clone(),matrixAutoUpdate:node.matrixAutoUpdate,
    weights:node.morphTargetInfluences?.slice()}));
  return ()=>{
    for(const state of pose){
      const {node}=state;
      node.position.copy(state.position);node.quaternion.copy(state.quaternion);node.scale.copy(state.scale);
      node.matrix.copy(state.matrix);node.matrixAutoUpdate=state.matrixAutoUpdate;
      if(state.weights)for(let i=0;i<state.weights.length;i++)node.morphTargetInfluences[i]=state.weights[i];
    }
    root.updateMatrixWorld(true);
  };
}

function nodesAndMeshes(root){
  const nodes=[],meshes=[],skeletons=new Set();
  root.traverse(node=>{
    nodes.push(node);
    if(node.isMesh){
      const position=node.geometry?.attributes.position;
      if(position&&position.count>0){
        const samples=Math.min(MAX_SAMPLED_VERTICES,position.count),indices=[];
        for(let i=0;i<samples;i++)indices.push(samples===1?0:Math.floor(i*(position.count-1)/(samples-1)));
        meshes.push({mesh:node,indices});
      }
      if(node.isSkinnedMesh){
        check(node.skeleton?.bones?.length>0,'Maillage animé sans os utilisables.');
        check(node.skeleton.boneInverses.length===node.skeleton.bones.length,'Matrices de liaison du squelette incomplètes.');
        check(node.geometry?.attributes.skinIndex&&node.geometry?.attributes.skinWeight,'Indices ou poids des articulations manquants.');
        for(const inverse of node.skeleton.boneInverses)check(finite(inverse.elements),'Matrice de liaison du squelette invalide.');
        skeletons.add(node.skeleton);
      }
    }
  });
  return {nodes,meshes,skeletons};
}

function verifyPose(root,inventory){
  root.updateMatrixWorld(true);
  for(const node of inventory.nodes){
    check(finite(node.matrixWorld.elements),'Transformation non finie : '+(node.name||'nœud sans nom')+'.');
    if(node.morphTargetInfluences)check(finite(node.morphTargetInfluences),'Déformation morphologique non finie.');
  }
  for(const skeleton of inventory.skeletons){
    for(const bone of skeleton.bones)check(bone&&finite(bone.matrixWorld.elements),'Articulation illisible ou non finie.');
    skeleton.update();
    check(finite(skeleton.boneMatrices),'Matrices d’animation du squelette non finies.');
  }
  const position=new THREE.Vector3();
  let vertices=0;
  for(const {mesh,indices} of inventory.meshes){
    for(const index of indices){
      mesh.getVertexPosition(index,position).applyMatrix4(mesh.matrixWorld);
      check(finite([position.x,position.y,position.z]),'Sommet déformé non fini : '+(mesh.name||'maillage')+'.');
      vertices++;
    }
  }
  return vertices;
}

function verifyTrackBinding(root,track){
  const path=THREE.PropertyBinding.parseTrackName(track.name);
  const target=THREE.PropertyBinding.findNode(root,path.nodeName);
  check(target,'Cible d’animation introuvable : '+track.name+'.');
  // The supported GLB paths are TRS and morph weights. Reject unbound properties
  // before AnimationMixer can silently ignore them with a console warning.
  check(!path.objectName&&['position','quaternion','scale','morphTargetInfluences'].includes(path.propertyName),
    'Piste d’animation non prise en charge par cet aperçu : '+track.name+'.');
  check(target[path.propertyName]!==undefined,'Propriété d’animation manquante : '+track.name+'.');
}

/** Runtime check of decoded Three.js objects, with no WebGL/DOM dependency.
 * Data conservation and full glTF schema validation belong to audit.js.
 */
export async function inspectPlayback(root,clips,{expectedAnimations,onProgress=()=>{},yieldTask=nextTask}={}){
  const errors=[],warnings=[],checks=[];
  const animations=clips.map((clip,index)=>({index,name:clipName(clip,index),duration:clip.duration,tracks:clip.tracks.length}));
  const restore=savePose(root),mixer=new THREE.AnimationMixer(root);
  let sampledFrames=0,sampledVertices=0,inventory,validAnimations=0,baseValid=false;
  try{
    if(expectedAnimations!==undefined&&clips.length!==expectedAnimations)
      errors.push('Le lecteur a reconnu '+clips.length+' animation(s) sur '+expectedAnimations+' dans le GLB.');
    inventory=nodesAndMeshes(root);
    sampledVertices+=verifyPose(root,inventory);sampledFrames++;baseValid=true;
    for(let i=0;i<clips.length;i++){
      const clip=clips[i];
      try{
        check(clip.tracks.length>0,'Aucune piste utilisable.');
        check(clip.validate(),'Pistes ou images clés invalides.');
        for(const track of clip.tracks){
          check(finite(track.times)&&finite(track.values),'Images clés contenant des valeurs non finies.');
          verifyTrackBinding(root,track);
        }
        const action=mixer.clipAction(clip);
        action.setLoop(THREE.LoopOnce,1);action.clampWhenFinished=true;action.play();action.paused=true;
        for(const time of sampleClipTimes(clip)){
          action.time=time;action.enabled=true;mixer.update(0);
          sampledVertices+=verifyPose(root,inventory);sampledFrames++;
        }
        validAnimations++;
      }catch(error){errors.push(clipName(clip,i)+' : '+(error.message||'Échec de lecture.'))}
      finally{mixer.stopAllAction();mixer.uncacheClip(clip);restore()}
      onProgress(i+1,clips.length);
      await yieldTask();
    }
  }catch(error){errors.push(error.message||'Modèle 3D inexploitable dans le lecteur.')}
  finally{mixer.stopAllAction();mixer.uncacheRoot(root);restore()}
  const animatedOk=validAnimations===clips.length&&(expectedAnimations===undefined||expectedAnimations===clips.length);
  checks.push(setStatus('runtime-animations',clips.length?(animatedOk?'pass':'fail'):(expectedAnimations?'fail':'na'),
    clips.length?'Lecture technique des animations':'Aucune animation dans le modèle',
    clips.length?validAnimations+' / '+clips.length+' animation(s) : pistes liées à leurs cibles, valeurs finies et poses échantillonnées.':'Le lecteur n’a créé aucune animation supplémentaire.'));
  const skeletonCount=inventory?.skeletons.size??0;
  checks.push(setStatus('runtime-skeleton',skeletonCount?(baseValid&&animatedOk?'pass':'fail'):(baseValid?'na':'fail'),
    skeletonCount?'Squelettes évalués':'Aucun squelette à tester',
    skeletonCount?skeletonCount+' squelette(s) : matrices de liaison, transformations et sommets déformés échantillonnés.':'Les modèles statiques et les animations de nœuds peuvent ne pas posséder de squelette.'));
  checks.push(setStatus('runtime-sampling',baseValid?'warn':'fail','Étendue du test de lecture',
    baseValid?sampledFrames+' pose(s), '+sampledVertices+' positions de sommet contrôlées. Jusqu’à 12 instants par animation et 32 sommets par maillage ; pas une certification visuelle de toutes les images.':'Le modèle ne peut pas être évalué correctement.'));
  return {ok:errors.length===0,animations,checks,errors,warnings,sampledFrames,sampledVertices,
    skeletons:skeletonCount,meshes:inventory?.meshes.length??0};
}

function disposeModel(record){
  if(!record)return;
  record.mixer?.stopAllAction();record.mixer?.uncacheRoot(record.root);
  const geometries=new Set(),materials=new Set(record.materials??[]),textures=new Set(record.textures??[]),images=new Set(),skeletons=new Set();
  record.root?.traverse(object=>{
    if(object.geometry)geometries.add(object.geometry);
    for(const material of Array.isArray(object.material)?object.material:[object.material])if(material)materials.add(material);
    if(object.skeleton)skeletons.add(object.skeleton);
  });
  for(const material of materials){
    for(const value of Object.values(material))if(value?.isTexture)textures.add(value);
    material.dispose();
  }
  for(const texture of textures){
    if(!texture)continue;
    const image=texture.source?.data??texture.image;
    if(image)images.add(image);
    texture.dispose();
  }
  for(const image of images)if(typeof image.close==='function')image.close();
  for(const geometry of geometries)geometry.dispose();
  for(const skeleton of skeletons)skeleton.dispose();
  for(const helper of record.helpers??[]){helper.geometry.dispose();helper.material.dispose();}
  record.world?.remove(record.root);
}

function makeWorld(){
  const world=new THREE.Scene();world.background=new THREE.Color(0x10283d);
  world.add(new THREE.HemisphereLight(0xffffff,0x657189,2));
  const light=new THREE.DirectionalLight(0xffffff,3);light.position.set(3,5,4);world.add(light);
  return world;
}

function aborted(){const error=new Error('Chargement remplacé par un autre modèle.');error.name='AbortError';return error}

/** One local canvas and one shared clock/camera for original and compressed GLB. */
export class CompressionPreview{
  constructor(container,{onStatus=()=>{},onTime=()=>{},onError=()=>{}}={}){
    check(container?.appendChild,'Zone de prévisualisation introuvable.');
    this.container=container;this.onStatus=onStatus;this.onTime=onTime;this.onError=onError;
    this.models={original:null,candidate:null};this.view='original';this.animation=-1;this.time=0;
    this.playing=false;this.loop=true;this.speed=1;this.stopped=true;this.active=true;this.disposed=false;
    this.contextLost=false;this.gpuFailure=null;
    this.generation=0;this.candidateGeneration=0;this.frame=0;this.lastFrame=0;this.lastTimeEvent=0;
    this.userMoved=false;this.center=new THREE.Vector3();this.radius=1;this.skeletonVisible=false;
    this.camera=new THREE.PerspectiveCamera(40,1,.001,1000);
    this.camera.position.set(2,1.3,3);
    this.renderer=new THREE.WebGLRenderer({antialias:true,powerPreference:'low-power'});
    this.renderer.autoClear=false;
    this.renderer.debug.onShaderError=()=>this._failRenderer(new Error('Un matériau ne peut pas être rendu correctement par le lecteur 3D. Recrée le lecteur avant de relancer le test.'));
    const canvas=this.renderer.domElement;
    canvas.style.cssText='display:block;width:100%;height:100%;touch-action:none;';
    canvas.setAttribute('role','img');canvas.setAttribute('aria-label','Aperçu 3D : faire glisser pour tourner, pincer pour zoomer, deux doigts pour déplacer.');
    container.appendChild(canvas);
    this.controls=new OrbitControls(this.camera,canvas);
    this.controls.enableDamping=true;this.controls.screenSpacePanning=true;
    this._change=()=>this._requestFrame();
    this._start=()=>{this.userMoved=true;this._requestFrame()};
    this._visibility=()=>{this.lastFrame=0;this._requestFrame()};
    this._resize=()=>this.resize();
    this._contextLost=event=>{
      event.preventDefault();this.contextLost=true;
      this._failRenderer(new Error('Le contexte 3D a été perdu. Recrée le lecteur et relance le test avant tout export.'));
    };
    // A restoration event alone cannot establish that textures, shaders and
    // animation buffers are usable again. Only a fresh reader may validate them.
    this._contextRestored=()=>this.onStatus('Contexte 3D rétabli, mais lecteur à recréer avant de relancer la vérification.');
    canvas.addEventListener('webglcontextlost',this._contextLost);
    canvas.addEventListener('webglcontextrestored',this._contextRestored);
    this.controls.addEventListener('change',this._change);this.controls.addEventListener('start',this._start);
    document.addEventListener('visibilitychange',this._visibility);window.addEventListener('resize',this._resize);
    this.observer=typeof ResizeObserver==='undefined'?null:new ResizeObserver(this._resize);this.observer?.observe(container);
    this.resize();this._emitTime();
  }

  async _load(bytes,label,isCurrent){
    this._assertHealthy();
    const data=bytes instanceof Uint8Array?bytes:new Uint8Array(bytes),parsed=readGlb(data);
    const imageBudget=inspectPreviewTextures(parsed);
    const textureErrors=[],manager=new THREE.LoadingManager();
    manager.onError=()=>textureErrors.push('Une texture intégrée n’a pas pu être décodée.');
    // readGlb already prohibits all URI resources. This second boundary applies to
    // loader requests, permitting only temporary blobs made from embedded images.
    manager.setURLModifier(url=>{
      check(url.startsWith('blob:')||url.startsWith('data:image/'),'Ressource externe refusée dans l’aperçu local.');
      return url;
    });
    let record=null,gltf;
    try{
      const loader=new GLTFLoader(manager).setMeshoptDecoder(MeshoptDecoder);
      const buffer=data.byteOffset===0&&data.byteLength===data.buffer.byteLength?data.buffer:data.slice().buffer;
      gltf=await loader.parseAsync(buffer,'');
      if(!isCurrent())throw aborted();
      const root=new THREE.Group(),world=makeWorld();
      record={gltf,root,world,helpers:[],textures:[],materials:[],mixer:null,action:null};
      const scenes=gltf.scenes?.length?gltf.scenes:[gltf.scene];
      for(const scene of scenes)if(scene){root.add(scene);scene.visible=scene===gltf.scene;}
      // Include detached animation targets for binding checks without displaying
      // them. Their presence does not alter the exported source bytes.
      const nodes=await gltf.parser.getDependencies('node');
      for(const node of nodes)if(node&&!node.parent){node.visible=false;root.add(node);}
      const textures=await gltf.parser.getDependencies('texture');
      record.textures=textures.filter(Boolean);
      record.materials=(await gltf.parser.getDependencies('material')).filter(Boolean);
      if(textures.some(texture=>!texture))textureErrors.push('Au moins une texture référencée est absente dans le lecteur.');
      if(!isCurrent())throw aborted();
      const report=await inspectPlayback(root,gltf.animations,{expectedAnimations:parsed.doc.animations?.length??0,
        onProgress:(done,total)=>this.onStatus(label+' · test des animations '+done+' / '+total)});
      if(!isCurrent())throw aborted();
      report.errors.push(...new Set(textureErrors));
      report.ok=report.errors.length===0;
      report.imageBudget=imageBudget;
      report.checks.push(setStatus('runtime-textures',textureErrors.length?'fail':textures.length?'pass':'na',
        textureErrors.length?'Texture illisible dans le lecteur':textures.length?'Textures chargées dans le lecteur':'Aucune texture à charger',
        textureErrors.length?[...new Set(textureErrors)].join(' '):textures.length+' texture(s) décodée(s). La conservation exacte des images est contrôlée séparément.'));
      if(scenes.length>1){
        const note='Le fichier contient '+scenes.length+' scènes : la scène par défaut est affichée. Les animations des autres scènes restent présentes.';
        report.warnings.push(note);report.checks.push(setStatus('runtime-scenes','warn','Plusieurs scènes',note));
      }
      let visibleMeshes=0;
      gltf.scene?.traverseVisible(node=>{if(node.isMesh&&node.geometry?.attributes.position?.count)visibleMeshes++;});
      if(!visibleMeshes){
        const note='La scène par défaut ne contient aucun maillage affichable.';
        report.warnings.push(note);report.checks.push(setStatus('runtime-visible','warn','Aucun maillage visible',note));
      }
      root.traverse(node=>{if(node.isMesh)node.frustumCulled=false});
      record.mixer=new THREE.AnimationMixer(root);record.report=report;
      record.defaultScene=gltf.scene;world.add(root);
      this._makeSkeletons(record);
      await this._renderProbe(record,isCurrent);
      if(!isCurrent())throw aborted();
      report.checks.push(setStatus('runtime-gpu','pass','Rendu WebGL exécuté',
        'Un rendu réel du modèle et une relecture du tampon GPU ont abouti sans erreur WebGL.'));
      return record;
    }catch(error){
      if(record)disposeModel(record);
      else if(gltf){const root=new THREE.Group();for(const scene of gltf.scenes??[gltf.scene])if(scene)root.add(scene);disposeModel({root});}
      throw error;
    }
  }

  async loadOriginal(bytes){
    this._assertHealthy();
    const generation=++this.generation;this.clearCandidate();
    this.pause();disposeModel(this.models.original);this.models.original=null;
    this.animation=-1;this.time=0;this.stopped=true;this.view='original';
    this.onStatus('Chargement de l’original…');this._requestFrame();
    const record=await this._load(bytes,'Original',()=>!this.disposed&&generation===this.generation);
    if(this.disposed||generation!==this.generation){disposeModel(record);throw aborted();}
    try{this._assertHealthy();}catch(error){disposeModel(record);throw error;}
    this.models.original=record;this.animation=record.gltf.animations.length?0:-1;
    this.resize();this.resetCamera();this._emitTime();
    this.onStatus(record.report.ok?'Original prêt à tester.':'Original chargé avec des erreurs de lecture.');
    return record.report;
  }

  async loadCandidate(bytes){
    this._assertHealthy();check(this.models.original,'Charge d’abord le modèle original.');
    const generation=this.generation,candidateGeneration=++this.candidateGeneration;
    this.pause();disposeModel(this.models.candidate);this.models.candidate=null;
    this.onStatus('Chargement de la copie…');
    const record=await this._load(bytes,'Copie',()=>!this.disposed&&generation===this.generation&&candidateGeneration===this.candidateGeneration);
    if(this.disposed||generation!==this.generation||candidateGeneration!==this.candidateGeneration){disposeModel(record);throw aborted();}
    try{this._assertHealthy();}catch(error){disposeModel(record);throw error;}
    this.models.candidate=record;
    const original=this.models.original.gltf.animations,candidate=record.gltf.animations;
    const same=original.length===candidate.length&&original.every((clip,i)=>
      clip.name===candidate[i].name&&clip.duration===candidate[i].duration&&clip.tracks.length===candidate[i].tracks.length);
    if(!same){record.report.ok=false;record.report.errors.push('La liste des animations du lecteur diffère entre l’original et la copie.');}
    record.report.checks.push(setStatus('runtime-inventory',same?'pass':'fail','Animations disponibles dans les deux lecteurs',
      same?candidate.length+' animation(s), mêmes noms, durées et nombres de pistes.':'Une animation manque ou sa durée ou ses pistes ont changé.'));
    if(!this.stopped)this._activateSelection();
    this._requestFrame();this._emitTime();
    this.onStatus(record.report.ok?'Copie prête à comparer.':'Copie chargée avec des erreurs de lecture.');
    return record.report;
  }

  clearCandidate(){
    this.candidateGeneration++;disposeModel(this.models.candidate);this.models.candidate=null;
    if(this.view!=='original'){this.view='original';this.resize();}
    this._requestFrame();
  }

  get healthy(){return !this.disposed&&!this.contextLost&&!this.gpuFailure&&!this.renderer.getContext().isContextLost();}

  _failRenderer(error){
    if(this.disposed)return;
    const first=!this.gpuFailure;
    this.gpuFailure??=error instanceof Error?error:new Error(String(error));
    this.playing=false;this.lastFrame=0;
    if(this.frame){cancelAnimationFrame(this.frame);this.frame=0;}
    if(first){this.generation++;this.candidateGeneration++;this._emitTime();this.onError(this.gpuFailure);}
  }

  _assertHealthy(){
    check(!this.disposed,'Lecteur fermé.');
    if(!this.healthy){
      this._failRenderer(this.gpuFailure??new Error('Le contexte 3D est indisponible. Recrée le lecteur et relance la vérification.'));
      throw this.gpuFailure;
    }
  }

  async _renderProbe(record,isCurrent=()=>!this.disposed){
    this._assertHealthy();if(!isCurrent())throw aborted();
    const renderer=this.renderer,gl=renderer.getContext();
    const target=new THREE.WebGLRenderTarget(32,32);
    const previousTarget=renderer.getRenderTarget(),previousViewport=renderer.getViewport(new THREE.Vector4());
    const previousScissor=renderer.getScissor(new THREE.Vector4()),previousScissorTest=renderer.getScissorTest();
    const previousColor=renderer.getClearColor(new THREE.Color()),previousAlpha=renderer.getClearAlpha();
    try{
      check(gl.getError()===gl.NO_ERROR,'Le lecteur 3D a signalé une erreur GPU avant le test.');
      renderer.setRenderTarget(target);renderer.setScissorTest(false);renderer.setViewport(0,0,32,32);
      renderer.clear();record.root.updateMatrixWorld(true);renderer.render(record.world,this.camera);
      this._assertHealthy();
      // readPixels completes actual GPU work: merely evaluating poses on the CPU
      // or receiving a restored-context event cannot satisfy this check.
      renderer.readRenderTargetPixels(target,16,16,1,1,new Uint8Array(4));
      check(gl.getError()===gl.NO_ERROR,'Le rendu ou la relecture GPU du modèle a échoué.');
      this._assertHealthy();
    }catch(error){this._failRenderer(error);throw error;}
    finally{
      renderer.setRenderTarget(previousTarget);renderer.setViewport(previousViewport);
      renderer.setScissor(previousScissor);renderer.setScissorTest(previousScissorTest);
      renderer.setClearColor(previousColor,previousAlpha);target.dispose();
    }
    await nextTask();
    this._assertHealthy();if(!isCurrent())throw aborted();
  }

  async ensureRendered(){
    this._assertHealthy();check(this.models.original,'Aucun modèle chargé dans le lecteur.');
    const generation=this.generation,candidateGeneration=this.candidateGeneration;
    const isCurrent=()=>!this.disposed&&generation===this.generation&&candidateGeneration===this.candidateGeneration;
    for(const record of Object.values(this.models))if(record)await this._renderProbe(record,isCurrent);
    this._assertHealthy();return true;
  }

  setView(view){
    check(['original','candidate','compare'].includes(view),'Vue inconnue.');
    if(view!=='original')check(this.models.candidate,'Aucune copie chargée à comparer.');
    this.view=view;this.container.dataset.view=view;this.userMoved=false;
    this.resize();this.resetCamera();this._emitTime();
  }

  setAnimation(index){
    check(Number.isInteger(index)&&index>=-1&&index<(this.models.original?.gltf.animations.length??0),'Animation inconnue.');
    this.playing=false;this.animation=index;this.time=0;this.stopped=index<0;
    this._activateSelection();this.lastFrame=0;this._requestFrame();this._emitTime();
  }

  _activateSelection(){
    for(const record of Object.values(this.models)){
      if(!record)continue;
      record.mixer.stopAllAction();record.action=null;
      const clip=record.gltf.animations[this.animation];
      if(!this.stopped&&clip){
        record.action=record.mixer.clipAction(clip).reset().setLoop(THREE.LoopOnce,1).play();
        record.action.clampWhenFinished=true;record.action.paused=true;
      }
    }
    this._applyTime();
  }

  _applyTime(){
    for(const record of Object.values(this.models)){
      if(!record)continue;
      if(record.action){record.action.enabled=true;record.action.time=this.time;record.mixer.update(0);}
      record.root.updateMatrixWorld(true);
    }
  }

  get duration(){return this.models.original?.gltf.animations[this.animation]?.duration??0}

  play(){
    if(this.animation<0)return;
    if(this.stopped||this.time>=this.duration){this.time=0;this.stopped=false;this._activateSelection();}
    this.playing=true;this.lastFrame=0;this._requestFrame();this._emitTime();
  }
  pause(){this.playing=false;this.lastFrame=0;this._emitTime();this._requestFrame()}
  stop(){this.playing=false;this.time=0;this.stopped=true;this._activateSelection();this.lastFrame=0;this._emitTime();this._requestFrame()}
  setLoop(value){this.loop=Boolean(value);this._emitTime()}
  setSpeed(value){check(Number.isFinite(value)&&value>=.1&&value<=4,'Vitesse autorisée : 0,1× à 4×.');this.speed=value;this.lastFrame=0;this._emitTime()}
  seek(value){
    if(this.animation<0)return;
    check(Number.isFinite(value),'Position de lecture invalide.');
    this.time=Math.max(0,Math.min(value,this.duration));
    if(this.stopped){this.stopped=false;this._activateSelection();}else this._applyTime();
    this.lastFrame=0;this._emitTime();this._requestFrame();
  }

  _makeSkeletons(record){
    if(!record.defaultScene)return;
    const helper=new THREE.SkeletonHelper(record.defaultScene);
    helper.visible=this.skeletonVisible;helper.material.depthTest=false;helper.renderOrder=10;
    record.helpers.push(helper);record.world.add(helper);
  }
  setSkeleton(value){this.skeletonVisible=Boolean(value);for(const record of Object.values(this.models))for(const helper of record?.helpers??[])helper.visible=this.skeletonVisible;this._requestFrame()}

  resetCamera(){
    const box=new THREE.Box3();
    for(const record of Object.values(this.models))if(record?.defaultScene){
      record.root.updateMatrixWorld(true);box.union(new THREE.Box3().setFromObject(record.defaultScene,true));
    }
    if(!box.isEmpty()&&finite([...box.min.toArray(),...box.max.toArray()])){
      const sphere=box.getBoundingSphere(new THREE.Sphere());
      this.center.copy(sphere.center);this.radius=Math.max(sphere.radius,.001);
    }else{this.center.set(0,0,0);this.radius=1;}
    this._frameBounds();
  }

  _frameBounds(){
    const half=THREE.MathUtils.degToRad(this.camera.fov/2);
    const angle=Math.min(half,Math.atan(Math.tan(half)*this.camera.aspect));
    const distance=1.1*this.radius/Math.sin(angle);
    this.controls.enableDamping=false;this.controls.update();this.controls.target.copy(this.center);
    this.camera.position.copy(this.center).addScaledVector(new THREE.Vector3(1.2,.7,2).normalize(),distance);
    this.camera.near=Math.max(this.radius/1000,.000001);this.camera.far=Math.max(distance*20,this.radius*100);
    this.controls.minDistance=this.radius*.025;this.controls.maxDistance=this.camera.far*.4;
    this.camera.updateProjectionMatrix();this.controls.update();this.controls.enableDamping=true;
    this.userMoved=false;this._requestFrame();
  }

  resize(){
    if(!this.healthy)return;
    const w=Math.max(1,this.container.clientWidth),h=Math.max(1,this.container.clientHeight);
    this.width=w;this.height=h;
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio||1,1.5,Math.sqrt(1500000/(w*h))));
    this.renderer.setSize(w,h,false);this.camera.aspect=(this.view==='compare'?w/2:w)/h;
    this.camera.updateProjectionMatrix();if(!this.userMoved&&this.models.original)this._frameBounds();
    this._requestFrame();
  }

  _emitTime(){
    if(this.disposed)return;
    this.onTime({time:this.time,duration:this.duration,playing:this.playing,animation:this.animation,index:this.animation,view:this.view,stopped:this.stopped});
  }
  _requestFrame(){if(this.healthy&&this.active&&!document.hidden&&!this.frame)this.frame=requestAnimationFrame(now=>this._draw(now))}
  _draw(now){
    this.frame=0;
    if(!this.healthy||!this.active||document.hidden){this.lastFrame=0;return;}
    try{
      if(this.playing){
        const delta=this.lastFrame?Math.min((now-this.lastFrame)/1000,.1):0;
        this.time+=delta*this.speed;
        if(this.time>=this.duration){
          if(this.loop&&this.duration>0)this.time%=this.duration;
          else{this.time=this.duration;this.playing=false;}
        }
        this._applyTime();
      }
      this.lastFrame=now;
      const moved=this.controls.update();
      this.renderer.setScissorTest(false);this.renderer.setViewport(0,0,this.width,this.height);
      this.renderer.setClearColor(0x10283d,1);this.renderer.clear();
      const panes=this.view==='compare'?[['original',0,Math.floor(this.width/2)],['candidate',Math.floor(this.width/2),Math.ceil(this.width/2)]]:
        [[this.view,0,this.width]];
      this.renderer.setScissorTest(true);
      for(const [key,x,width] of panes){
        const record=this.models[key];if(!record)continue;
        this.renderer.setViewport(x,0,width,this.height);this.renderer.setScissor(x,0,width,this.height);
        this.camera.aspect=width/this.height;this.camera.updateProjectionMatrix();
        this.renderer.render(record.world,this.camera);
      }
      this.renderer.setScissorTest(false);
      if(now-this.lastTimeEvent>100||!this.playing){this.lastTimeEvent=now;this._emitTime();}
      if(this.playing||moved)this._requestFrame();else this.lastFrame=0;
      this._assertHealthy();
      check(this.renderer.getContext().getError()===this.renderer.getContext().NO_ERROR,'Erreur GPU pendant la lecture du modèle.');
    }catch(error){this._failRenderer(error);}
  }

  setActive(value){
    this.active=Boolean(value);this.lastFrame=0;
    if(!this.active&&this.frame){cancelAnimationFrame(this.frame);this.frame=0;}
    this._requestFrame();
  }
  dispose(){
    if(this.disposed)return;
    this.disposed=true;this.generation++;this.candidateGeneration++;
    if(this.frame)cancelAnimationFrame(this.frame);
    this.observer?.disconnect();document.removeEventListener('visibilitychange',this._visibility);window.removeEventListener('resize',this._resize);
    this.controls.removeEventListener('change',this._change);this.controls.removeEventListener('start',this._start);this.controls.dispose();
    const canvas=this.renderer.domElement;canvas.removeEventListener('webglcontextlost',this._contextLost);canvas.removeEventListener('webglcontextrestored',this._contextRestored);
    disposeModel(this.models.original);disposeModel(this.models.candidate);this.models={original:null,candidate:null};
    this.renderer.dispose();this.renderer.forceContextLoss();canvas.remove();
  }
}
