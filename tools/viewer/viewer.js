import * as THREE from 'three';
import {GLTFLoader} from 'three/addons/loaders/GLTFLoader.js';
import {MeshoptDecoder} from 'meshoptimizer';
import {OrbitControls} from 'three/addons/controls/OrbitControls.js';

const byId = id => document.getElementById(id);
const status = byId('status'), stage = document.querySelector('main');
try {
  const scene = new THREE.Scene();
  scene.background = new THREE.Color(0x10283d);
  const camera = new THREE.PerspectiveCamera(40, 1, .01, 1000);
  const renderer = new THREE.WebGLRenderer({antialias: true, powerPreference: 'low-power'});
  stage.appendChild(renderer.domElement);
  scene.add(new THREE.HemisphereLight(0xffffff, 0x657189, 2));
  const light = new THREE.DirectionalLight(0xffffff, 3);
  light.position.set(3,5,4);
  scene.add(light);
  const controls = new OrbitControls(camera, renderer.domElement);
  controls.enableDamping = true;
  controls.autoRotateSpeed = 1.4;
  let mixer, action, running = true, frameId = 0, last = 0, sharp = false;
  let radius = 0, distance = 1, userZoomed = false;
  const center = new THREE.Vector3();
  const meshes = new Map();
  const clay = new THREE.MeshStandardMaterial({color:0xbac7d8,roughness:.95,metalness:0});
  const wire = clay.clone();
  wire.wireframe = true;

  // Static models stop scheduling frames once orbit damping has settled.
  function requestFrame() {
    if (running && !document.hidden && !frameId) frameId = requestAnimationFrame(draw);
  }
  function draw(now) {
    frameId = 0;
    if (!running || document.hidden) { last = 0; return; }
    const dt = last ? Math.min((now-last)/1000,.1) : 1/60;
    if (last && dt < 1/30-.001 && (controls.autoRotate || action?.isRunning())) {
      requestFrame();
      return;
    }
    last = now;
    if (action?.isRunning()) mixer.update(dt);
    const moved = controls.update(dt);
    renderer.render(scene,camera);
    if (moved || controls.autoRotate || action?.isRunning()) requestFrame();
    else last = 0;
  }
  controls.addEventListener('change', requestFrame);
  controls.addEventListener('start', () => { userZoomed = true; });
  window.viewerActive = active => {
    running = active;
    if (!active && frameId) { cancelAnimationFrame(frameId); frameId = 0; }
    last = 0;
    requestFrame();
  };
  document.addEventListener('visibilitychange', () => { last=0; requestFrame(); });

  function frameModel(direction = new THREE.Vector3(1.2,.7,2)) {
    if (!radius) return;
    const half = THREE.MathUtils.degToRad(camera.fov / 2);
    const angle = Math.min(half, Math.atan(Math.tan(half) * camera.aspect));
    distance = 1.08 * radius / Math.sin(angle);
    // Discard residual drag inertia before applying an exact view direction.
    const turning=controls.autoRotate;
    controls.autoRotate=false;
    controls.enableDamping=false;
    controls.update();
    controls.target.copy(center);
    camera.position.copy(center).addScaledVector(direction.normalize(), distance);
    camera.near = radius/1000;
    camera.far = Math.max(distance*20,radius*100);
    controls.minDistance = radius*.03;
    controls.maxDistance = camera.far*.4;
    camera.updateProjectionMatrix();
    controls.update();
    controls.enableDamping=true;
    controls.autoRotate=turning;
    userZoomed=false;
    requestFrame();
  }
  function resize() {
    const w=Math.max(1,stage.clientWidth), h=Math.max(1,stage.clientHeight);
    const pixels = sharp ? 4000000 : 1600000;
    renderer.setPixelRatio(Math.min(devicePixelRatio, sharp ? 2 : 1.5, Math.sqrt(pixels/(w*h))));
    renderer.setSize(w,h,false);
    camera.aspect=w/h;
    camera.updateProjectionMatrix();
    if (radius && !userZoomed) frameModel(camera.position.clone().sub(center));
    requestFrame();
  }
  if ('ResizeObserver' in window) new ResizeObserver(resize).observe(stage);
  window.addEventListener('resize',resize);
  resize();

  const appearance=byId('appearance'), quality=byId('quality'), panel=byId('panel');
  const select=byId('clips'), pause=byId('pause'), turn=byId('turn');
  appearance.onchange=()=>{
    for(const [mesh,original] of meshes) mesh.material=appearance.value==='texture'?original:appearance.value==='wire'?wire:clay;
    requestFrame();
  };
  quality.onclick=()=>{
    sharp=!sharp;
    quality.setAttribute('aria-pressed',String(sharp));
    resize();
  };
  panel.onclick=()=>{
    const hide=document.body.classList.toggle('immersive');
    panel.textContent=hide?'Outils':'Masquer';
    panel.setAttribute('aria-expanded',String(!hide));
    resize();
  };
  function spin(value) {
    controls.autoRotate=value;
    turn.setAttribute('aria-pressed',String(value));
    requestFrame();
  }
  turn.onclick=()=>spin(!controls.autoRotate);
  byId('reset').onclick=()=>{ spin(false); frameModel(); };

  const id = new URLSearchParams(location.search).get('id');
  if (!/^[a-f0-9]{32}$/.test(id)) throw new Error('Identifiant GLB invalide.');
  new GLTFLoader().setMeshoptDecoder(MeshoptDecoder).load('/model/' + id + '.glb', gltf => {
    const box=new THREE.Box3().setFromObject(gltf.scene);
    const sphere=box.getBoundingSphere(new THREE.Sphere());
    if(!Number.isFinite(sphere.radius)||sphere.radius<=0){status.textContent='Ce fichier ne contient aucun volume affichable.';return;}
    center.copy(sphere.center);
    radius=sphere.radius;
    scene.add(gltf.scene);
    let triangles=0;
    gltf.scene.traverse(object=>{
      if(!object.isMesh) return;
      meshes.set(object,object.material);
      triangles+=Math.floor((object.geometry.index?.count ?? object.geometry.attributes.position.count)/3);
    });
    appearance.disabled=false;
    byId('reset').disabled=turn.disabled=false;
    const directions={front:[0,0,1],back:[0,0,-1],right:[1,0,0],left:[-1,0,0]};
    for(const button of document.querySelectorAll('[data-view]')){
      button.disabled=false;
      button.onclick=()=>{spin(false);frameModel(new THREE.Vector3(...directions[button.dataset.view]));};
    }
    const metadata=gltf.userData;
    byId('provenance').textContent=[metadata?.projectName,metadata?.engine,metadata?.appVersion?'v'+metadata.appVersion:''].filter(Boolean).join(' · ') || 'Fichier GLB';
    status.textContent=triangles.toLocaleString('fr-FR')+' triangles · Pince pour zoomer';
    const clips=gltf.animations;
    if(clips.length){
      byId('animation').hidden=false;
      mixer=new THREE.AnimationMixer(gltf.scene);
      clips.forEach((clip,i)=>select.add(new Option(clip.name||'Animation '+(i+1),String(i))));
      select.onchange=()=>{
        mixer.stopAllAction();
        const clip=select.value===''?null:clips[Number(select.value)];
        action=clip?mixer.clipAction(clip).reset().play():null;
        if(action && /^(Jump|Land|Attack|Dodge)$/.test(clip.name)){
          action.setLoop(THREE.LoopOnce,1);
          action.clampWhenFinished=true;
        }
        pause.disabled=!action;
        pause.textContent='Pause';
        requestFrame();
      };
      if(new URLSearchParams(location.search).get('play')==='1'){
        select.value='0';
        select.onchange();
      }
      mixer.addEventListener('finished',()=>{pause.textContent='Rejouer';});
      pause.onclick=()=>{
        if(!action)return;
        if(pause.textContent==='Rejouer')action.reset().play();
        else action.paused=!action.paused;
        pause.textContent=action.paused?'Lecture':'Pause';
        requestFrame();
      };
    }
    resize();
    frameModel();
  }, undefined, () => { status.textContent='GLB illisible. Vérifie le fichier et ses textures intégrées.'; });
} catch { status.textContent='Lecteur WebGL indisponible sur cet appareil.'; }
