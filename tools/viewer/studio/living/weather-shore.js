import * as T from 'three';
const {sin,cos,min,max,PI,hypot}=Math;
const smooth=T.MathUtils.smoothstep;

// The pathfinder and the rendered beach use the same zero crossing. The
// slope is gentle at the shoreline; diving animals have room past the shelf.
export function height(x,z){
  return z<0 ? -1.85*smooth(-z,0,3.8) :
    (.15+.028*sin(x*1.45+z)*cos(.76*z))*smooth(z,0,2.1)
    +smooth(max(Math.abs(x),z),9.3,17)*(1.7+.7*sin(x+z*.44))
}

function beach(root,random,shade){
  const g=new T.PlaneGeometry(42,34,112,102).rotateX(-PI/2).translate(0,0,4);
  const p=g.attributes.position,colors=new Float32Array(p.count*3);
  const color=new T.Color(),dry=new T.Color(0xf1d697),wet=new T.Color(0xc69b66);
  const grass=new T.Color(0x86b45b),meadow=new T.Color(0x488b55),lagoon=new T.Color(0x157b89);
  for(let i=0;i<p.count;i++){
    const x=p.getX(i),z=p.getZ(i),noise=.19*sin(x*1.7)+.21*cos(z*2.35-x*.45)+.13*random();
    p.setY(i,height(x,z));
    color.copy(wet).lerp(dry,smooth(z+noise,-.1,.95))
      .lerp(grass,smooth(z+noise,1.35,2.3))
      .lerp(meadow,smooth(z+noise,2.8,8))
      .lerp(lagoon,smooth(-z,0,2.55))
      .multiplyScalar(.92+.11*random()+.055*sin(x*1.27+z));
    color.toArray(colors,3*i);
  }
  g.setAttribute('color',new T.BufferAttribute(colors,3));g.computeVertexNormals();
  const mesh=new T.Mesh(g,new T.MeshLambertMaterial({vertexColors:true}));
  mesh.name='Plage';mesh.receiveShadow=true;root.add(mesh);
  mesh.material.onBeforeCompile=shader=>{
    shader.uniforms.shade=shade;
    shader.vertexShader='uniform vec4 shade;\n'+shader.vertexShader.replace('#include <color_vertex>',`
      #include <color_vertex>
      float shadeMix=shade.w*(1.-smoothstep(.76,1.,distance(position.xz,shade.xy)/max(.01,shade.z)));
      vColor.rgb*=mix(vec3(1.),vec3(.11,.18,.36),shadeMix);
    `)
  }
}

function water(root,shade){
  const uniforms={shade,time:{value:0},waves:{value:new T.Vector4()},river:{value:new T.Vector4()},
    foam:{value:new T.Vector4()},brightness:{value:1},detail:{value:1}};
  // Each layer has its own area of influence, in world coordinates. Level
  // stays fixed for buoyancy even if the wave and current layers are off.
  const mask=`
    uniform vec4 waves,river,foam,shade;
    uniform float time;
    float zone(vec2 p,vec4 rule){
      return rule.w*(1.-smoothstep(.76,1.,distance(p,rule.xy)/max(.01,rule.z)));
    }
  `;
  const mat=new T.ShaderMaterial({uniforms,transparent:true,depthWrite:false,side:T.DoubleSide,
    vertexShader:mask+`
      varying vec2 xz;
      void main(){
        vec3 p=position;
        xz=p.xz;
        float amp=zone(xz,waves)*smoothstep(0.,1.2,-p.z);
        p.y=.008+amp*(.058*sin(p.z*3.-2.4*time+.48*sin(p.x*1.4))+.027*sin(p.z*4.6+p.x*2.+time));
        gl_Position=projectionMatrix*modelViewMatrix*vec4(p,1.);
      }
    `,
    fragmentShader:mask+`
      uniform float brightness,detail;
      varying vec2 xz;
      void main(){
        float x=xz.x,z=xz.y,depth=smoothstep(.15,4.,-z);
        float flow=zone(xz,river);
        float drift=flow*time*1.15;
        float swell=zone(xz,waves);
        float k=3.*z-2.4*time+.48*sin(1.4*x);
        float crossWave=4.6*z+2.*x+time;
        float ripple=sin(14.*z-3.*time+2.*sin(3.*x-2.*time))+sin(21.*z+5.*x-4.*time);
        float streak=sin(14.*z+1.6*sin(1.3*x-drift))+sin(4.5*(x-drift)+3.*z);
        float glint=smoothstep(1.57,2.,ripple)*(.2+.8*detail)*swell;
        vec3 c=mix(vec3(.065,.65,.59),vec3(.008,.20,.35),depth);
        c+=swell*(.045*cos(k)+.035*sin(crossWave))+vec3(.64,.74,.72)*glint;
        c+=flow*(vec3(.015,.06,.025)+vec3(.36,.52,.52)*smoothstep(1.62,2.,streak));
        float lace=-z-.17-.07*sin(2.2*time)-.066*sin(2.3*x+1.8*time)-.048*sin(5.5*x-time);
        float rim=1.-smoothstep(.008,.08,abs(lace));
        float grains=smoothstep(.86,1.7,ripple)*(1.-smoothstep(.0,.68,-z));
        float froth=zone(xz,foam)*max(rim,grains);
        c=mix(c,vec3(.87,.99,1.),froth);
        c*=mix(vec3(1.),vec3(.11,.18,.36),zone(xz,shade));
        gl_FragColor=vec4(max(c,vec3(0.))*brightness,.26+.31*depth+.4*froth);
        #include <colorspace_fragment>
      }
    `
  });
  const g=new T.PlaneGeometry(48,24,84,54).rotateX(-PI/2).translate(0,0,-12);
  const mesh=new T.Mesh(g,mat);mesh.name='Eau';mesh.renderOrder=1;root.add(mesh);
  return (time,state,brightness,light)=>{
    uniforms.time.value=time;uniforms.brightness.value=brightness;uniforms.detail.value=light?0:1;
    for(const k of ['waves','river','foam']){
      const {x,z,r,value}=state[k];uniforms[k].value.set(x,z,r,value)
    }
  }
}

function grass(root,random){
  const points=[],colors=[],tufts=[];
  const color=new T.Color();
  // One batched mesh. Only the tips move, keeping the roots planted.
  for(let i=0;i<520;i++){
    const x=random()*19-9.5,z=1.75+random()*8.5;
    if(hypot(x+4.5,z-4.5)<1.9||Math.abs(x)<.75&&z>4)continue;
    const h=(.065+random()*.17)*(z<3.6?.7:1),y=height(x,z)-.014;
    const first=points.length;
    for(let k=0;k<4;k++){
      const a=i+2.42*k,dx=cos(a),dz=sin(a),w=.009+random()*.017;
      const X=x+dx*h*.22,Z=z+dz*h*.22;
      points.push(X-dz*w,y,Z+dx*w,X+dz*w,y,Z-dx*w,X+dx*h*.41,y+h*(.6+.5*random()),Z+dz*h*.41);
      color.setHex(i%5===0?0x5e984c:0x366b43);
      color.toArray(colors,colors.length);color.toArray(colors,colors.length);
      color.setHex(i%5===0?0xf9cd73:0xbad862).toArray(colors,colors.length)
    }
    tufts.push({x,z,h,first})
  }
  const g=new T.BufferGeometry(),p=new T.Float32BufferAttribute(points,3);
  g.setAttribute('position',p.setUsage(T.DynamicDrawUsage));
  g.setAttribute('color',new T.Float32BufferAttribute(colors,3));
  g.computeVertexNormals();
  const mesh=new T.Mesh(g,new T.MeshLambertMaterial({vertexColors:true,side:T.DoubleSide}));
  mesh.receiveShadow=true;mesh.name='Herbes';root.add(mesh);
  return (time,amount,light)=>{
    const count=light?Math.floor(tufts.length*.34):tufts.length;
    g.setDrawRange(0,count*12);
    for(let i=0;i<count;i++){
      const {x,z,h,first}=tufts[i];
      const gust=amount('wind',x,z)*h*(.32+.42*sin(time*3+z-x*.91)+.17*sin(time*5+x));
      for(let k=first+6;k<first+36;k+=9){
        p.array[k]=points[k]+gust;p.array[k+2]=points[k+2]+gust*.36;
      }
    }
    p.needsUpdate=true
  }
}

function ridge(){
  const g=new T.ConeGeometry(1,1,11,5, true).toNonIndexed(),p=g.attributes.position;
  const colors=[];
  for(let i=0;i<p.count;i++){
    const x=p.getX(i),y=p.getY(i),z=p.getZ(i),t=y+.5;
    const jag=.18*sin(6.6*x+8.1*z+y*3.1)+.09*cos(11.9*z-x*3);
    p.setXYZ(i,x*(1+jag)+.26*t*t, y+jag*(1-t)*.45,z*(1+jag)-.13*t);
    const v=t>.83?1.39:t>.6?1.1:.88+jag;
    colors.push(v,v,v*(.99+.12*t))
  }
  g.setAttribute('color',new T.Float32BufferAttribute(colors,3));g.computeVertexNormals();
  return g
}

function landscape(root,random,obstacles,trees,shelter){
  const list={wood:[],rock:[],roof:[],leaf:[],peak:[]};
  const dummy=new T.Object3D();
  const place=(a,swing=0)=>{
    dummy.position.set(a.x+swing,a.y,a.z+.18*swing);
    dummy.rotation.set(0,a.angle,a.bank-.17*swing);
    dummy.scale.set(a.w,a.h,a.d);dummy.updateMatrix();
    return dummy.matrix
  };
  function add(shape,c,x,y,z,w,h,d,angle=0,bank=0){
    list[shape].push({x,y,z,w,h,d,angle,bank,c})
  }
  for(const [x,z,h] of [[-5.8,1.35,1.64],[-7.1,2.9,1.9],[-6.2,6,1.9],[-4.8,8.35,2.2],[4.66,8.34,1.8],[5.3,4.7,1.78],[6.3,2,1.9],[7.8,5.1,2.2],[7,7.6,1.82],[-8,8,2.1]]){
    const y=height(x,z),r=.13*h;
    const tree={x,z,r,tree:true,h};
    obstacles.push(tree);trees.push(tree);
    add('wood',0x88583c,x,y+h*.63,z,r*.67,h*1.28,r*.67,random());
    for(const side of [-1,1])add('wood',0x946546,x+side*h*.19,y+h*.89,z,.08,h*.61,.08,.15,side*-.74);
    for(let k=0;k<5;k++){
      const angle=k*2.4,reach=k<4?h*.41:0;
      add('leaf',[0x3e8752,0x68a848,0x297558,0x4b915a,0x90ba4f][k],
        x+cos(angle)*reach,y+h*(k<4?1.18+random()*.14:1.55),z+sin(angle)*reach,
        .46*h,.42*h,.51*h,random()*2,random()*.26)
    }
  }
  for(const [x,z,r] of [[-6.2,-.53,.81],[5.9,-1.28,.6],[7,-1.6,.72],[4.4,4.4,.51],[-2.1,4.2,.46],[-7.3,-4.8,1.17],[6.8,-5.7,1.26],[1.3,-6.8,.72]]){
    obstacles.push({x,z,r});
    add('rock',0x8b9b93,x,height(x,z)+r*.14,z,r,r*.79,r*.89,random(),random()*.23)
  }
  for(let i=0;i<96;i++){
    const x=19*random()-9.5,z=1.98*random()-.34,r=.009+.037*random();
    add('rock',i%3===0?0xffefcc:0xb59d82,x,height(x,z),z,r,.42*r,r*.74,i)
  }
  // An open-sided, pitched timber shelter. Mark each support for collision,
  // leaving the gathering point and the front of the shelter accessible.
  const {x,z}=shelter,y=height(x,z);
  for(const s of [-1,1]){
    for(const t of [-1,1]){
      add('wood',0x93603c,x+s*1.18,y+.95,z+t*.94,.092,1.93,.092);
      obstacles.push({x:x+s*1.18,z:z+t*.94,r:.12})
    }
    add('roof',0x8b5338,x+s*1.18,y+1.88,z,.18,.16,2.42);
    add('roof',0xc3673d,x+s*.74,y+2.14,z,1.67,.17,2.66,0,-s*.39);
    for(let j=-4;j<=4;j++)add('roof',0xe88e55,x+s*.74,y+2.23,z+j*.31,1.68,.04,.055,0,-s*.39);
  }
  add('roof',0x72442e,x,y+2.47,z,.15,.13,2.8);
  for(let i=0;i<22;i++){
    const x=2.14*i-22,z=-15-5*random(),h=2+5*random();
    add('peak',i%2===0?0x427b77:0x468099,x,h*.43-1,z,3+random()*4,h,4.5,random(),.09*random())
  }
  const geometry={wood:new T.CylinderGeometry(.74,1,1,7),roof:new T.BoxGeometry(),
    leaf:new T.DodecahedronGeometry(1),rock:new T.IcosahedronGeometry(1),peak:ridge()};
  const mat=new T.MeshLambertMaterial({flatShading:true});
  const meshes={};
  for(const [shape,items] of Object.entries(list)){
    const paint=shape==='peak'?new T.MeshLambertMaterial({vertexColors:true,flatShading:true}):mat;
    const mesh=meshes[shape]=new T.InstancedMesh(geometry[shape],paint,items.length);
    mesh.name=shape;mesh.castShadow=shape!=='peak';mesh.receiveShadow=true;
    items.forEach((v,i)=>{mesh.setMatrixAt(i,place(v));mesh.setColorAt(i,new T.Color(v.c))});
    mesh.computeBoundingSphere();mesh.boundingSphere.radius+=1;root.add(mesh)
  }
  meshes.leaf.instanceMatrix.setUsage(T.DynamicDrawUsage);
  return (time,amount,light)=>{
    meshes.rock.count=light?16:list.rock.length;
    list.leaf.forEach((a,i)=>{
      const gust=amount('wind',a.x,a.z)*a.h*(.16*cos(time*2.8-a.x+a.z)+.09*sin(time*3+a.x)+.05);
      meshes.leaf.setMatrixAt(i,place(a,gust))
    });
    meshes.leaf.instanceMatrix.needsUpdate=true
  }
}

export function shore(root,random,obstacles,trees,shelter){
  const shade={value:new T.Vector4()};
  beach(root,random,shade);
  const surface=water(root,shade),plants=grass(root,random),woods=landscape(root,random,obstacles,trees,shelter);
  let frame=-1,lastLight;
  return (time,state,amount,brightness,light)=>{
    const c=state.cycle;
    shade.value.set(c.x,c.z,c.r,c.localNight);
    surface(time,state,brightness,light);
    const tick=Math.floor(time*(light?12:30));
    if(tick!==frame||time===0||lastLight!==light){
      lastLight=light;
      frame=tick;
      plants(time,amount,light);woods(time,amount,light)
    }
  }
}
