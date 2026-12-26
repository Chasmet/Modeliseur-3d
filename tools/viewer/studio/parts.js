// Merge geometry for fitting only. Drawing and export keep a primitive per
// material, including each part's own UVs, colors and texture coordinates.
import {Matrix3,Matrix4,Quaternion,Vector3} from 'three';

export function nodeTransform(node,parent){
  const local=node.matrix?new Matrix4().fromArray(node.matrix):new Matrix4().compose(
    new Vector3().fromArray(node.translation??[0,0,0]),
    new Quaternion().fromArray(node.rotation??[0,0,0,1]).normalize(),
    new Vector3().fromArray(node.scale??[1,1,1]));
  return parent?local.premultiply(parent):local
}

export function triangleCount(mode,n){
  if(mode===4&&n%3===0)return n;
  if(mode===5||mode===6)return (n-2)*3;
  return 0
}

export function triangles(mode,source,count,mirror){
  if(mode===4&&source&&!mirror)return source;
  const n=source?.length??count;
  const Type=count<65536?Uint16Array:Uint32Array;
  const out=new Type(triangleCount(mode,n));
  for(let k=0;k<out.length;k+=3){
    const i=mode===4?k:k/3;
    const a=mode===6?0:i,flip=mirror!==(mode===5&&!!(i%2));
    out[k]=source?source[a]:a;
    out[k+(flip?2:1)]=source?source[i+1]:i+1;
    out[k+(flip?1:2)]=source?source[i+2]:i+2;
  }
  return out
}

export function bounds(data,size=3){
  const min=Array(size).fill(Infinity),max=Array(size).fill(-Infinity);
  for(let k=0;k<data.length;k++){
    const c=k%size;
    min[c]=Math.min(min[c],data[k]);max[c]=Math.max(max[c],data[k]);
  }
  return {min,max}
}

// Bake static instances into the same bind space before fitting. Every
// changed accessor gets independent storage, including interleaved inputs.
export function flatten(doc,bin,arrays,sections){
  const chunks=doc.bufferViews.map(v=>bin.subarray(v.byteOffset??0,(v.byteOffset??0)+v.byteLength));
  function append(data,type,target){
    const componentType=data instanceof Float32Array?5126:data instanceof Uint16Array?5123:5125;
    const bufferView=doc.bufferViews.push({buffer:0,byteLength:data.byteLength,target})-1;
    chunks.push(new Uint8Array(data.buffer,data.byteOffset,data.byteLength));
    const size=type==='SCALAR'?1:type==='VEC4'?4:3;
    return doc.accessors.push({bufferView,componentType,type,count:data.length/size,...bounds(data,size)})-1;
  }
  const v=new Vector3(),primitives=[];
  for(const {primitive,world,indices,count} of sections){
    const attributes={...primitive.attributes};
    const normal=new Matrix3().getNormalMatrix(world),mirror=world.determinant()<0;
    for(const key of ['POSITION','NORMAL','TANGENT']){
      if(!(key in attributes))continue;
      const data=arrays[attributes[key]].slice(),width=key==='TANGENT'?4:3;
      for(let j=0;j<data.length;j+=width){
        v.fromArray(data,j);
        if(key==='POSITION')v.applyMatrix4(world);
        else if(key==='NORMAL')v.applyNormalMatrix(normal);
        else{
          v.transformDirection(world);
          if(mirror)data[j+3]*=-1;
        }
        v.toArray(data,j);
      }
      attributes[key]=append(data,'VEC'+width,34962);
    }
    const mode=primitive.mode??4;
    const faces=triangles(mode,indices,count,mirror);
    const id=faces===indices?primitive.indices:append(faces,'SCALAR',34963);
    primitives.push({...primitive,attributes,indices:id,mode:4});
  }
  doc.meshes=[{primitives}];
  doc.nodes=[{mesh:0,name:'Studio_Body'}];
  doc.scenes[0].nodes=[0];
  delete doc.animations;
  return chunks
}

export function combine(sections,vertices,faces){
  if(sections.length===1)return {pos:sections[0].position,index:sections[0].triangles};
  const pos=new Float32Array(vertices*3),index=new Uint32Array(faces);
  let base=0,k=0;
  for(const part of sections){
    pos.set(part.position,base*3);
    for(const i of part.triangles)index[k++]=i+base;
    base+=part.count;
  }
  return {pos,index}
}
