import * as T from 'three';
const {clamp}=T.MathUtils;

// Training branches live in the scene only. Position the grips using the
// bind-frame offsets of the current character, including off-centre imports.
export function canopy(scene,m,scale,anchor){
  const tree=new T.Group();
  scene.add(tree);tree.visible=false;tree.rotation.y=Math.PI;
  const wood=new T.MeshLambertMaterial({color:0x945333,flatShading:true});
  const bark=new T.MeshLambertMaterial({color:0x6a412d,flatShading:true});
  const leaf=new T.MeshLambertMaterial({color:0x318665,flatShading:true});
  const fresh=new T.MeshLambertMaterial({color:0x8ebe55,flatShading:true});
  const cylinder=new T.CylinderGeometry(1,1,1,10);
  const crown=new T.DodecahedronGeometry(1);
  function piece(mat,x,y,z,w,h,d,geo=cylinder){
    const part=new T.Mesh(geo,mat);
    part.position.set(x,y,z);part.scale.set(w,h,d);tree.add(part);
    return part
  }
  const gripY=anchor.position.y+scale*m.branchY,gripX=m.branchX*scale;
  const gripZ=anchor.position.z+scale*m.branchZ;
  const travel=scale*m.brachiate,step=scale*m.climb;
  const front=1.42*travel,back=-3.7*travel,top=step*4.25;
  const r=clamp(step*.5,.23,.47),z=anchor.position.z+scale*m.trunkZ+r;
  const x=anchor.position.x+(m.centerX||0)*scale;
  const topY=gripY+top+1.25;
  for(const end of [front+z,back+gripZ-.94]){
    piece(wood,x,topY*.5,end,r,topY,r);
    for(let i=0;i<5;i++){
      const a=i*2.4;
      piece(i%2?leaf:fresh,x+Math.cos(a),topY+.3*Math.cos(a*2),end+Math.sin(a),1.4,.85,1.3,crown)
    }
    for(let i=0;i<6;i++)piece(bark,x,(i+.57)*topY/6,end,r*1.04,.04,r*1.04);
    piece(bark,x,gripY,end,.105,gripX*2+.48,.105).rotation.z=Math.PI/2
  }
  for(const sign of [-1,1]){
    const length=front+z-back-gripZ+.94;
    const px=x+sign*gripX;
    piece(wood,px,gripY,front+z-length*.5,.068,length,.068).rotation.x=Math.PI/2;
    for(let i=0;i<6;i++){
      const p=front+z-length*(i+.35)/6;
      piece(bark,px,gripY,p,.074,.079,.074).rotation.x=Math.PI/2;
      if(i%2)piece(fresh,px+sign*.115,gripY+.055,p,.111,.04,.155,crown).rotation.z=sign*.4
    }
  }
  let along=0,height=0,goal='hang',stage='grab';
  function enter(pos){
    tree.visible=true;tree.position.set(pos.x,0,pos.z);
    along=height=0;goal='hang';stage='grab'
  }
  function choose(id){
    if(stage==='drop')return;
    if(id==='grab'){goal='hang';return}
    goal=id===goal&&['climb','swing','brachiate'].includes(id)?'hang':id
  }
  function update(dt,axis,read,play,pos){
    const old=along,h0=height;
    if(stage==='grab'||stage==='drop'){
      if(read().time+1e-5<read().getClip().duration)return {height:0,speed:0};
      if(stage==='drop')return {done:true};
      stage='hang'
    }
    const manual=Math.abs(axis)>.16?axis:0;
    function advance(id,value,distance,dir,lo,hi){
      play(id);
      const action=read();
      action.timeScale=dir;
      return clamp(value+dt*distance/action.getClip().duration*dir,lo,hi)
    }
    if(goal==='climb'&&along<front){
      along=advance('brachiate',along,travel,1.25,back,front);
      stage='brachiate'
    }else if(goal==='climb'||height>0){
      const dir=goal==='climb'?1.32:goal!=='hang'?-1.65:manual*1.3;
      height=advance('climb',height,step,dir,0,top);
      if(height===top||height===0&&goal==='down'){goal='hang';read().timeScale=0}
      stage='climb'
    }else if(goal==='drop'){
      play('drop',true);stage='drop'
    }else{
      const dir=manual||(goal==='brachiate'?1:0);
      if(dir&&!(dir>0&&along>=front||dir<0&&along<=back)){
        along=advance('brachiate',along,travel,dir,back,front);
        stage='brachiate'
      }else{
        stage=goal==='swing'?'swing':'hang';play(stage);
        if(goal!=='swing')goal='hang'
      }
    }
    pos.z=tree.position.z-along;
    return {height,near:T.MathUtils.smoothstep(along,0,front),speed:dt?Math.hypot(along-old,height-h0)/dt:0}
  }
  return {enter,choose,update,hide(){tree.visible=false}}
}
