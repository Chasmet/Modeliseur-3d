import * as T from 'three';
const {sin,cos,min,max,PI,sqrt}=Math;
const smooth=T.MathUtils.smoothstep;
const f=x=>x-Math.floor(x);

// Weather volumes are reused as the controls change. Snow drifts and rain
// falls inside a disk; fog uses a stack of soft, low, camera-facing banks.
function precipitation(root,random,kind,count){
  const rain=kind==='rain',fog=kind==='fog';
  const p=new Float32Array(count*(rain?6:3)),g=new T.BufferGeometry();
  const attr=new T.BufferAttribute(p,3).setUsage(T.DynamicDrawUsage);
  g.setAttribute('position',attr);
  const props={color:fog?0xdbe7ee:rain?0xc6ebff:0xf7fbff,transparent:true,depthWrite:false};
  const item=rain?new T.LineSegments(g,new T.LineBasicMaterial(props)):new T.Points(g,new T.PointsMaterial({...props,size:fog?3.5:.054}));
  if(!rain)item.material.onBeforeCompile=shader=>{
    shader.fragmentShader=shader.fragmentShader.replace('#include <opaque_fragment>',`
      diffuseColor.a*=1.-smoothstep(${fog?'0.0':'0.24'},.5,length(gl_PointCoord-.5));
      #include <opaque_fragment>
    `)
  };
  item.name=kind;item.frustumCulled=false;item.renderOrder=5;root.add(item);
  const seeds=Array.from({length:count},()=>[random(),random()*2*PI,sqrt(random()),.8+.4*random()]);
  return (time,{x,z,r,value},light,wind)=>{
    item.visible=value>.008;
    if(!item.visible)return;
    const n=max(1,Math.floor(count*(light?.42:1)*sqrt(value)));
    item.material.opacity=(fog?.24:rain?.56:.91)*sqrt(value);
    if(fog)item.material.size=min(4,r*1.14);
    g.setDrawRange(0,n*(rain?2:1));
    for(let i=0,k=0;i<n;i++){
      const [a,b,c,s]=seeds[i],u=f(a-time*s*(fog?.021:rain?1.12:.17));
      const angle=b+(fog?.08*time:.025*sin(time*1.9+b))*(.2+wind);
      const X=x+cos(angle)*c*r,Z=z+sin(angle)*c*r;
      const Y=fog?.18+u*1.55:u*6.4;
      p[k++]=X;p[k++]=Y;p[k++]=Z;
      if(rain){p[k++]=X-.096*wind;p[k++]=Y+.21*s;p[k++]=Z+.03}
    }
    attr.needsUpdate=true
  }
}

function clouds(root,random){
  const tmp=new T.Object3D(),items=[];
  const cloud=new T.InstancedMesh(new T.IcosahedronGeometry(1,0),new T.MeshLambertMaterial({flatShading:true}),44);
  cloud.name='Nuages';cloud.frustumCulled=false;cloud.castShadow=true;
  cloud.instanceMatrix.setUsage(T.DynamicDrawUsage);root.add(cloud);
  for(let i=0;i<11;i++)items.push([random(),random()*.85+.08,3.04+random()*1.2,.32+random()*.49]);
  return (time,rule,storm,light)=>{
    const {x,z,r,value}=rule;
    cloud.visible=value>.009;
    if(!cloud.visible)return;
    const n=light?6:11;
    cloud.count=n*4;
    cloud.material.color.setRGB(1.-storm*.69,1.-storm*.63,1.-storm*.57);
    for(let i=0,k=0;i<n;i++){
      const [initial,offset,y,size]=items[i],width=sqrt(1-offset*offset)*r;
      const t=f(initial+time/max(4,width*2));
      const h=size*smooth(min(t,1-t),0,.1)*sqrt(value)*min(1,r*.48);
      for(let j=0;j<4;j++){
        tmp.position.set(x+width*(2*t-1)+h*(j-1.5),y+h*(j===1?.37:0),z-offset*r);
        tmp.scale.set(h*1.54,h*(j===1?.83:.55),h*.95);tmp.updateMatrix();
        cloud.setMatrixAt(k++,tmp.matrix)
      }
    }
    cloud.instanceMatrix.needsUpdate=true
  }
}

// A long, soft cloud-lightning pulse, with no strobing.
function lightning(root){
  const light=new T.PointLight(0xc9dfff,0,9,1.4);
  const bolt=new T.Line(new T.BufferGeometry().setFromPoints(
    [[0,5,0],[.22,4.5,.1],[.08,4.1,.05],[.3,3.5,0],[.05,3.53,.1],[.32,2.88,.18],[.2,2.5,0],[.52,1.7,.1]].map(v=>new T.Vector3(...v))
  ),new T.LineBasicMaterial({transparent:true,depthWrite:false,color:0xdfebff}));
  bolt.name='Éclair';root.add(light,bolt);
  return (time,{x,z,r,value})=>{
    const v=time/8.4+.22,phase=f(v),i=Math.floor(v);
    const pulse=value*Math.exp(-((phase-.45)**2)*630);
    light.position.set(x+r*.51*sin(27*i),3.7,z-r*.44*cos(9*i));
    light.distance=max(1,r);light.intensity=pulse*7;
    bolt.visible=pulse>.01;bolt.material.opacity=pulse;
    bolt.position.set(light.position.x,0,light.position.z)
  }
}

export function sky(scene,root,random){
  const key=new T.DirectionalLight(0xffedcc,2.13);
  key.shadow.mapSize.set(1024,1024);
  Object.assign(key.shadow.camera,{left:-12,right:12,bottom:-12,top:12,near:1,far:48});
  key.shadow.camera.updateProjectionMatrix();key.shadow.bias=-.0002;key.shadow.normalBias=.021;
  const hemi=new T.HemisphereLight(0xe4f6ff,0xd7b694,1.66);
  const sun=new T.Mesh(new T.SphereGeometry(1.19,16,10),new T.MeshBasicMaterial({color:0xffeba5,fog:false}));
  const moon=new T.Mesh(new T.SphereGeometry(.97,16,10),new T.MeshBasicMaterial({color:0xd9edff,fog:false}));
  sun.name='Soleil';moon.name='Lune';
  root.add(hemi,key,sun,moon);
  const daylightSky=new T.Mesh(new T.SphereGeometry(37,32,14),new T.ShaderMaterial({
    side:T.BackSide,depthWrite:false,uniforms:{tint:{value:new T.Color()},sunset:{value:0},night:{value:0}},
    vertexShader:`varying vec3 direction;
      void main(){direction=position;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}`,
    fragmentShader:`uniform vec3 tint;
      uniform float sunset,night;
      varying vec3 direction;
      void main(){
        vec3 ray=normalize(direction);
        float h=smoothstep(.0,.68,ray.y);
        vec3 glow=mix(vec3(.86,.95,1.),vec3(1.,.51,.19),sunset);
        vec3 sky=mix(mix(glow,vec3(.085,.14,.23),night),tint,sqrt(h));
        gl_FragColor=vec4(sky,1.);
        #include <colorspace_fragment>
      }`
  }));
  daylightSky.name='Ciel';daylightSky.renderOrder=-2;root.add(daylightSky);
  const air=new T.FogExp2(0xcfe8e8,.032);
  const clear=new T.Color(0x91ceef),dim=new T.Color(0x152640),overcast=new T.Color(0x71899a);
  const night=new T.Color(0x90b4ff),warm=new T.Color(0xffc284),morning=new T.Color(0xfff0d7);
  const background=new T.Color();
  scene.fog=air;scene.background=background;
  const rain=precipitation(root,random,'rain',1280);
  const snow=precipitation(root,random,'snow',1000);
  const fog=precipitation(root,random,'fog',154);
  const thunder=lightning(root),cloud=clouds(root,random);
  let angle=0,drift=0;
  function reset(){angle=1.09;drift=0}
  reset();
  return {reset,update(dt,time,rules,amount,light){
    const cycle=rules.cycle;
    angle=cycle.value>0?angle+dt*cycle.value*.108:1.09;
    // Keep motion continuous while the wind dial changes.
    drift+=dt*(.21+.47*rules.wind.value);
    const global=cycle.r>=12.73+Math.hypot(cycle.x,cycle.z);
    const shade=(1-smooth(sin(angle),-.18,.48))*min(1,cycle.value*5);
    cycle.localNight=global?0:shade;
    const daylight=global?1-shade:1;
    const damp=.38*amount('rain',0,0)+.58*amount('storm',0,0);
    const dusk=1-smooth(Math.abs(sin(angle)),.11,.67);
    key.castShadow=!light;
    key.intensity=(.45+daylight*1.62)*(1-.72*damp);
    hemi.intensity=(.43+daylight*1.19)*(1-.35*damp);
    key.color.copy(morning).lerp(warm,dusk).lerp(night,1-daylight);
    hemi.color.copy(night).lerp(morning,daylight);
    background.copy(dim).lerp(clear,daylight).lerp(overcast,damp);
    const u=daylightSky.material.uniforms;
    u.tint.value.copy(background);u.sunset.value=dusk*daylight;u.night.value=1-daylight;
    air.color.copy(background);air.density=.029+(rules.fog.r>=12.73?amount('fog',0,0)*.042:0);
    sun.position.set(17*cos(angle),15*sin(angle),-19);
    moon.position.set(-17*cos(angle),-15*sin(angle),-19);
    key.position.set(16*cos(angle)*(sin(angle)>0?1:-1),6+12*Math.abs(sin(angle)),-7);
    sun.visible=sin(angle)>-.07;moon.visible=cycle.value>.01&&sin(angle)<.07;
    cloud(drift,rules.clouds,rules.storm.value,light);
    rain(time,rules.rain,light,rules.wind.value);
    snow(time,rules.snow,light,rules.wind.value);
    fog(time,rules.fog,light,rules.wind.value);
    thunder(time,rules.storm);
    return (.28+.72*daylight)*(1-.38*damp)
  }}
}
