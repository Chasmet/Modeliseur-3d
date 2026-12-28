package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Native marching tetrahedra on SF3D learned density; vertex-colour GLB, no fabricated geometry. */
public final class Sf3dMesh {
    public final float[] positions; public final int[] indices;
    private static final int[][] TETS={{0,1,3,7},{0,3,2,7},{0,2,6,7},{0,6,4,7},{0,4,5,7},{0,5,1,7}};
    private static final float RADIUS=.87f, ISO=10;
    private Sf3dMesh(float[] p,int[] i){positions=p;indices=i;}
    /** Remove complete, disconnected components only. Retained positions are exact. */
    Sf3dMesh excluding(boolean[] drop,Runnable check){
        if(drop==null)return this;
        int[] ids=new int[indices.length],remap=new int[positions.length/3];
        int used=0,n=0;
        for(int i=0;i<indices.length;i+=3){
            if((i&4095)==0)check.run();
            if(drop[indices[i]])continue;
            for(int j=i;j<i+3;j++){
                int k=indices[j];
                if(drop[k])throw new IllegalStateException("Fragment SG relié à la surface");
                if(remap[k]==0)remap[k]=++n;
                ids[used++]=remap[k]-1;
            }
        }
        float[] p=new float[n*3];
        for(int j=0;j<remap.length;j++)if(remap[j]!=0)
            System.arraycopy(positions,3*j,p,3*(remap[j]-1),3);
        return new Sf3dMesh(p,Arrays.copyOf(ids,used));
    }
    public static void point(int i,int n,float[] p,int at){float s=2*RADIUS/(n-1);p[at]=-RADIUS+i%n*s;p[at+1]=-RADIUS+(i/n)%n*s;p[at+2]=-RADIUS+i/(n*n)*s;}
    public static Sf3dMesh extract(float[] density,float[] offsets,int n,Runnable check){
        if(n<16||n>160||density.length!=n*n*n||(offsets!=null&&offsets.length!=3*density.length))throw new IllegalArgumentException("Grille SF3D invalide");
        for(float d:density)if(!Float.isFinite(d))throw new IllegalArgumentException("Densité non finie");
        Builder m=new Builder(density,offsets,n);
        int stride=n*n;int[] cube=new int[8],inside=new int[4],outside=new int[4];
        for(int z=0;z<n-1;z++){check.run();for(int y=0;y<n-1;y++)for(int x=0;x<n-1;x++){
            int b=x+y*n+z*stride,c=0;for(int k=0;k<8;k++){cube[k]=b+(k&1)+((k>>1)&1)*n+((k>>2)&1)*stride;if(density[cube[k]]>=ISO)c++;}
            if(c==0||c==8)continue;
            for(int[] tet:TETS){int ni=0,no=0;for(int k:tet){int q=cube[k];if(density[q]>=ISO)inside[ni++]=q;else outside[no++]=q;}if(ni==0||no==0)continue;
                float[] dir=new float[3],tmp=new float[3];for(int j=0;j<no;j++){point(outside[j],n,tmp,0);for(int k=0;k<3;k++)dir[k]+=tmp[k]/no;}for(int j=0;j<ni;j++){point(inside[j],n,tmp,0);for(int k=0;k<3;k++)dir[k]-=tmp[k]/ni;}
                if(ni==1)m.tri(m.vertex(inside[0],outside[0]),m.vertex(inside[0],outside[1]),m.vertex(inside[0],outside[2]),dir);
                else if(no==1)m.tri(m.vertex(outside[0],inside[0]),m.vertex(outside[0],inside[1]),m.vertex(outside[0],inside[2]),dir);
                else{int ac=m.vertex(inside[0],outside[0]),ad=m.vertex(inside[0],outside[1]),bc=m.vertex(inside[1],outside[0]),bd=m.vertex(inside[1],outside[1]);m.tri(ac,ad,bd,dir);m.tri(ac,bd,bc,dir);}
            }
        }}
        if(m.ic<12)throw new NoSurface();
        m.applyOffsets(check);
        int[] remap=new int[m.pc/3];Arrays.fill(remap,-1);float[] compact=new float[m.pc];int next=0;
        for(int i=0;i<m.ic;i++){int v=m.i[i];if(remap[v]<0){remap[v]=next;System.arraycopy(m.p,3*v,compact,3*next++,3);}m.i[i]=remap[v];}
        return new Sf3dMesh(Arrays.copyOf(compact,3*next),Arrays.copyOf(m.i,m.ic));
    }
    static final class NoSurface extends IllegalStateException {
        NoSurface(){super("Aucun volume IA exploitable dans ce champ.");}
    }
    static final class TooComplex extends IllegalStateException {
        TooComplex(){super("Maillage trop complexe : réduis la qualité");}
    }
    private static final class Builder{
        float[] delta;
        // Orient on the original lattice. Apply learned offsets only after checking
        // all faces so that neighbouring tetrahedra keep a consistent winding.
        void applyOffsets(Runnable check){
            if(delta==null)return;
            float[] candidate=new float[pc];
            for(float gain=1;gain>=.0625f;gain*=.5f){
                check.run();
                for(int j=0;j<pc;j++)candidate[j]=p[j]+gain*delta[j];
                boolean ok=true;
                for(int t=0;t<ic;t+=3){
                    if((t&16383)==0)check.run();
                    int a=i[t],b=i[t+1],c=i[t+2];
                    float[] before=cross(p,a,b,c),after=cross(candidate,a,b,c);
                    if(!(dot(before,after)>.05f*dot(before,before))){ok=false;break;}
                }
                if(ok){p=candidate;return;}
            }
        }
        final float[] d,o; final int n;final Map<Long,Integer> edges=new HashMap<>();
        float[] p=new float[3072];int[] i=new int[3072];int pc,ic;
        Builder(float[] d,float[] o,int n){this.d=d;this.o=o;this.n=n;}
        int vertex(int a,int b){
            // A sample exactly on the isosurface belongs to all adjacent tetrahedra.
            // Share the endpoint instead of emitting coincident disconnected copies.
            if(d[a]==ISO)b=a;
            else if(d[b]==ISO)a=b;
            long key=((long)Math.min(a,b))*d.length+Math.max(a,b);Integer found=edges.get(key);if(found!=null)return found;
            int id=pc/3;if(id>=180000)throw new TooComplex();
            if(pc+3>p.length)p=Arrays.copyOf(p,Math.min(540000,p.length*2));float[] x=new float[3],y=new float[3];point(a,n,x,0);point(b,n,y,0);
            // Keep crossings distinct at float precision. The bound is 1/10000 of a cell edge.
            float t=a==b?0f:Math.max(.0001f,Math.min(.9999f,(ISO-d[a])/(d[b]-d[a]))),step=2*RADIUS/(n-1);
            if(o!=null && (delta==null||delta.length<p.length))
                delta=delta==null?new float[p.length]:Arrays.copyOf(delta,p.length);
            for(int k=0;k<3;k++){float v=x[k]*(1-t)+y[k]*t;if(o!=null)delta[pc]=(float)(Math.tanh(o[3*a+k])*(1-t)+Math.tanh(o[3*b+k])*t)*step*.25f;if(!Float.isFinite(v)||(o!=null&&!Float.isFinite(delta[pc])))throw new IllegalArgumentException("Sommet non fini");p[pc++]=v;}
            edges.put(key,id);return id;}
        void tri(int a,int b,int c,float[] dir){if(a==b||b==c||a==c)return;float[] normal=cross(p,a,b,c);if(dot(normal,normal)==0f)return;if(ic>=1080000)throw new TooComplex();if(ic+3>i.length)i=Arrays.copyOf(i,Math.min(1080000,i.length*2));i[ic++]=a;if(dot(normal,dir)<0){i[ic++]=c;i[ic++]=b;}else{i[ic++]=b;i[ic++]=c;}}
    }
    private static float dot(float[] a,float[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
    private static float[] cross(float[] p,int a,int b,int c){a*=3;b*=3;c*=3;float x=p[b]-p[a],y=p[b+1]-p[a+1],z=p[b+2]-p[a+2],u=p[c]-p[a],v=p[c+1]-p[a+1],w=p[c+2]-p[a+2];return new float[]{y*w-z*v,z*u-x*w,x*v-y*u};}
    public float[] normals(){float[] n=new float[positions.length];for(int i=0;i<indices.length;i+=3){int a=indices[i],b=indices[i+1],c=indices[i+2];float[] t=cross(positions,a,b,c);for(int k=0;k<3;k++){n[3*a+k]+=t[k];n[3*b+k]+=t[k];n[3*c+k]+=t[k];}}for(int i=0;i<n.length;i+=3){float l=(float)Math.sqrt(n[i]*n[i]+n[i+1]*n[i+1]+n[i+2]*n[i+2]);if(l>0f){n[i]/=l;n[i+1]/=l;n[i+2]/=l;}else n[i+2]=1;}return n;}
    public void smooth(){float[] sums=new float[positions.length];int[] counts=new int[positions.length/3];for(int i=0;i<indices.length;i+=3)for(int j=0;j<3;j++){int a=indices[i+j],b=indices[i+(j+1)%3];counts[a]++;for(int k=0;k<3;k++)sums[3*a+k]+=positions[3*b+k];}for(int i=0;i<counts.length;i++)if(counts[i]>0)for(int k=0;k<3;k++)positions[3*i+k]=positions[3*i+k]*.9f+.1f*sums[3*i+k]/counts[i];}
    private static JSONObject obj(Object... a)throws JSONException{JSONObject j=new JSONObject();for(int i=0;i<a.length;i+=2)j.put((String)a[i],a[i+1]);return j;}
    private static JSONArray arr(Object... a){JSONArray j=new JSONArray();for(Object o:a)j.put(o);return j;}
    private static void writeInt(DataOutputStream d,int v)throws IOException{d.writeInt(Integer.reverseBytes(v));}
    public void write(File file,float[] color,boolean faceApplied,Runnable check)throws Exception{
        if(color.length!=positions.length)throw new IOException("Couleurs incomplètes");
        float[] p=positions.clone(),norm=normals(),min={Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY},max={Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY};
        for(int i=0;i<p.length;i+=3){float x=p[i],nx=norm[i];p[i]=p[i+1];p[i+1]=p[i+2];p[i+2]=x;norm[i]=norm[i+1];norm[i+1]=norm[i+2];norm[i+2]=nx;for(int k=0;k<3;k++){if(!Float.isFinite(p[i+k])||!Float.isFinite(color[i+k]))throw new IOException("Attribut non fini");min[k]=Math.min(min[k],p[i+k]);max[k]=Math.max(max[k],p[i+k]);color[i+k]=Math.max(0,Math.min(1,color[i+k]));}}
        int len=p.length*4,bin=len*3+indices.length*4,count=p.length/3;
        JSONArray views=new JSONArray(),acc=new JSONArray();for(int k=0;k<4;k++){views.put(obj("buffer",0,"byteOffset",k*len,"byteLength",k==3?indices.length*4:len,"target",k==3?34963:34962));JSONObject a=obj("bufferView",k,"componentType",k==3?5125:5126,"count",k==3?indices.length:count,"type",k==3?"SCALAR":"VEC3");if(k==0)a.put("min",arr(min[0],min[1],min[2])).put("max",arr(max[0],max[1],max[2]));acc.put(a);}
        JSONObject tree=obj("asset",obj("version","2.0","generator","Sync 3D Max · SF3D native CPU beta","extras",obj("engine","stable-fast-3d","appearance","vertex-colors","faceReliefApplied",faceApplied)),"scene",0,"scenes",arr(obj("nodes",arr(0))),"nodes",arr(obj("mesh",0)),"meshes",arr(obj("primitives",arr(obj("attributes",obj("POSITION",0,"NORMAL",1,"COLOR_0",2),"indices",3,"material",0)))),"materials",arr(obj("pbrMetallicRoughness",obj("baseColorFactor",arr(1,1,1,1),"metallicFactor",0,"roughnessFactor",.8))),"buffers",arr(obj("byteLength",bin)),"bufferViews",views,"accessors",acc);
        byte[] json=tree.toString().getBytes(StandardCharsets.UTF_8);int jl=(json.length+3)&~3,total=28+jl+bin;
        try(FileOutputStream fileOut=new FileOutputStream(file);DataOutputStream out=new DataOutputStream(new BufferedOutputStream(fileOut))){writeInt(out,0x46546c67);writeInt(out,2);writeInt(out,total);writeInt(out,jl);writeInt(out,0x4e4f534a);out.write(json);for(int i=json.length;i<jl;i++)out.writeByte(32);writeInt(out,bin);writeInt(out,0x004e4942);
            for(float[] a:new float[][]{p,norm,color})for(int i=0;i<a.length;i++){if((i&8191)==0)check.run();writeInt(out,Float.floatToIntBits(a[i]));}for(int i:indices){if(i<0||i>=count)throw new IOException("Indice invalide");writeInt(out,i);}out.flush();fileOut.getFD().sync();}
        if(file.length()!=total)throw new IOException("GLB incomplet");
    }
}
