package com.chasmet.modeliseur3d.model;

import java.util.Arrays;

/**
 * Refine the measured TripoSG skull in viewer axes, before the UV split.
 * Called only for a confirmed, successfully fitted human face on an upright body.
 * The hidden ear folds are anatomical estimates. Never attach separate shells.
 */
public final class SgHeadRefiner {
    private SgHeadRefiner(){}
    private static final int MAX_ADDED=16000;

    static final class Frame {
        final float cx,cy,cz,rx,ry,rz;
        Frame(float x,float y,float z,float a,float b,float c){
            cx=x;cy=y;cz=z;rx=a;ry=b;rz=c;
        }
        TripoHeadFrame toHead(){
            return new TripoHeadFrame(cx,cy+.18f*ry*.85f,cz-.08f*rz,rx,ry*.85f,rz,1,1);
        }
    }

    /** Measure width above the ears to keep colour registration independent
     * of how much ear displacement was safe. Exclude collars and shoulders. */
    static Frame frame(MeshData mesh){
        float[] p=mesh.getPositions();
        float top=-Float.MAX_VALUE,base=Float.MAX_VALUE;
        for(int i=1;i<p.length;i+=3){top=Math.max(top,p[i]);base=Math.min(base,p[i]);}
        float h=top-base;
        if(!Float.isFinite(h)||!(h>0))return null;
        float l=Float.MAX_VALUE,r=-l,back=l,front=-l,shoulderL=l,shoulderR=-l;
        int n=0;
        for(int i=0;i<p.length;i+=3){
            float d=(top-p[i+1])/h;
            if(d>.15f&&d<.26f){shoulderL=Math.min(shoulderL,p[i]);shoulderR=Math.max(shoulderR,p[i]);}
            if(d<.022f||d>.096f)continue;
            if(d<.049f){l=Math.min(l,p[i]);r=Math.max(r,p[i]);n++;}
            back=Math.min(back,p[i+2]);front=Math.max(front,p[i+2]);
        }
        float w=r-l,z=front-back,x=(l+r)*.5f;
        if(n<15||!(w>.050f*h&&w<.143f*h&&z>.68f*w&&z<1.83f*w)
                ||x-shoulderL<.78f*w||shoulderR-x<.78f*w)return null;
        return new Frame(x,top-.075f*h,back+.52f*z,w*.5f,.075f*h,.5f*z);
    }

    public static MeshData refine(MeshData source,float strength,Runnable check){
        check.run();
        if(!(strength>0&&strength<=1)||source.getTriangleCount()>185000)return source;
        Frame f=frame(source);
        if(f==null)return source;
        TripoHeadFrame head=f.toHead();
        int cap=source.getTriangleCount()+MAX_ADDED;
        float[] p=source.getPositions().clone();
        int[] ids=source.getIndices();
        soften(p,ids,head,strength,check);
        // Split marked edges in both incident triangles, including coarse/fine
        // transitions. Bias the remaining budget toward the two pinnae.
        for(int pass=0;pass<4;pass++){
            check.run();
            int nv=p.length/3,added=0;
            MeshEdgeMap splits=new MeshEdgeMap();
            for(int t=0;t<ids.length;t+=3){
                if((t&8191)==0)check.run();
                for(int s=0;s<3;s++){
                    int a=ids[t+s],b=ids[t+(s+1)%3];
                    if(!marked(p,3*a,3*b,f,pass))continue;
                    if(splits.putIfAbsent(key(a,b),nv+added)<0)added++;
                }
            }
            if(added==0||ids.length/3+2*added>cap)break;
            float[] q=Arrays.copyOf(p,3*(nv+added));
            for(long e:splits.keys())if(e!=0){
                int a=3*(int)(e>>>32),b=3*(int)e,c=3*splits.get(e);
                for(int j=0;j<3;j++)q[c+j]=.5f*(p[a+j]+p[b+j]);
            }
            int[] next=new int[ids.length+added*6];int offset=0;
            for(int t=0;t<ids.length;t+=3){
                if((t&8191)==0)check.run();
                int a=ids[t],b=ids[t+1],c=ids[t+2];
                int u=splits.get(key(a,b)),v=splits.get(key(b,c)),w=splits.get(key(c,a));
                int count=(u<0?0:1)+(v<0?0:1)+(w<0?0:1);
                if(offset+3*(count+1)>next.length)return source;
                if(count==0){offset=tri(next,offset,a,b,c);continue;}
                int start=offset;
                if(count==3){
                    offset=tri(next,offset,a,u,w);offset=tri(next,offset,b,v,u);
                    offset=tri(next,offset,c,w,v);offset=tri(next,offset,u,v,w);
                }else if(count==1){
                    if(u>=0)offset=splitOne(next,offset,a,b,c,u);
                    else if(v>=0)offset=splitOne(next,offset,b,c,a,v);
                    else offset=splitOne(next,offset,c,a,b,w);
                }else{
                    if(w<0)offset=splitTwo(q,next,offset,a,b,c,u,v);
                    else if(u<0)offset=splitTwo(q,next,offset,b,c,a,v,w);
                    else offset=splitTwo(q,next,offset,c,a,b,w,u);
                }
                for(int k=start;k<offset;k+=3)
                    if(!oriented(q,a,b,c,next[k],next[k+1],next[k+2]))return source;
            }
            if(offset!=next.length)return source;
            ids=next;p=q;
        }
        check.run();
        if(!TripoHeadShape.apply(head,p,ids,strength,true,1.9f))return source;
        float[] normals=OfflineMeshFinisher.normals(p,ids);
        int[] offsets=new int[p.length/3+1],incident=new int[ids.length];
        for(int i:ids)offsets[i+1]++;
        for(int i=1;i<offsets.length;i++)offsets[i]+=offsets[i-1];
        int[] cursor=offsets.clone();
        for(int i=0;i<ids.length;i++)incident[cursor[ids[i]]++]=i-i%3;
        TripoHeadShape.shade(head,p,normals,ids,offsets,incident,strength);
        for(int i=0;i<source.getPositions().length;i+=3)
            if(p[i+1]<f.cy-f.ry)System.arraycopy(source.getNormals(),i,normals,i,3);
        check.run();
        return new MeshData(p,normals,new float[2*(p.length/3)],ids);
    }

    /** Remove polygonal steps at the back and temples before subdivision.
     * Keep the eyes, lips, nose and front of the fitted jaw untouched.
     * Use a broad, shallow foundation below each helix so that the ear
     * remains visible if the fine folds hit a local mesh safety limit. */
    private static void soften(float[] p,int[] ids,TripoHeadFrame h,float strength,Runnable check){
        int n=p.length/3;
        float[] initial=p.clone();
        int[] starts=new int[n+1],incident=new int[ids.length];
        for(int i:ids)starts[i+1]++;
        for(int i=1;i<=n;i++)starts[i]+=starts[i-1];
        int[] cursor=starts.clone();
        for(int i=0;i<ids.length;i++)incident[cursor[ids[i]]++]=i;
        for(int pass=0;pass<3;pass++){
            float[] old=p.clone();
            for(int j=0;j<n;j++){
                if((j&2047)==0)check.run();
                int i=j*3;
                float y=(old[i+1]-h.cy)/h.ry;
                if(y<-.86f||y>1.02f||starts[j]==starts[j+1])continue;
                float x=(old[i]-h.cx)/h.rx,z=(old[i+2]-h.cz)/h.rz;
                float w=strength*TripoHeadShape.mask(x,y,z);
                if(w<=0)continue;
                float dx=0,dy=0,dz=0;
                for(int at=starts[j];at<starts[j+1];at++){
                    int k=incident[at],a=3*ids[k%3==2?k-2:k+1];
                    dx+=old[a]-old[i];dy+=old[a+1]-old[i+1];dz+=old[a+2]-old[i+2];
                }
                float gain=.42f*w/(starts[j+1]-starts[j]);
                dx*=gain;dy*=gain;dz*=gain;
                float lateral=TripoHeadFrame.smooth((Math.abs(x)-.64f)/.22f)
                        *TripoHeadFrame.smooth((1.22f-Math.abs(x))/.18f);
                float oval=(y+.18f)*(y+.18f)*9f+(z-.08f)*(z-.08f)*25;
                dx+=Math.copySign(.034f*w*h.rx*lateral*TripoHeadFrame.smooth(1.45f-oval),x);
                for(float a=1;a>.01f;a*=.5f){
                    p[i]=old[i]+a*dx;p[i+1]=old[i+1]+a*dy;p[i+2]=old[i+2]+a*dz;
                    boolean safe=true;
                    for(int at=starts[j];at<starts[j+1];at++){
                        int k=incident[at]/3*3;
                        if(!TripoHeadShape.safe(initial,p,3*ids[k],3*ids[k+1],3*ids[k+2])){
                            safe=false;break;
                        }
                    }
                    if(safe)break;
                    System.arraycopy(old,i,p,i,3);
                }
            }
        }
    }

    private static boolean marked(float[] p,int a,int b,Frame f,int pass){
        float y=(.5f*(p[a+1]+p[b+1])-f.cy)/f.ry;
        if(y<-.61f||y>1.01f)return false;
        float x=Math.abs((.5f*(p[a]+p[b])-f.cx)/f.rx);
        float z=(.5f*(p[a+2]+p[b+2])-f.cz)/f.rz;
        if(x>1.34f||Math.abs(z)>1.21f)return false;
        boolean ear=x>.57f&&Math.abs(z)<.32f&&Math.abs(y)<.39f;
        if(pass>0&&!ear)return false;
        if(!ear&&z>.68f)return false;
        float threshold=f.rx*(ear?.041f:.20f);
        return dist(p,a,b)>threshold*threshold;
    }
    private static long key(int a,int b){return ((long)Math.min(a,b)<<32)|Math.max(a,b);}
    private static float dist(float[] p,int a,int b){
        float x=p[a]-p[b],y=p[a+1]-p[b+1],z=p[a+2]-p[b+2];
        return x*x+y*y+z*z;
    }
    private static int tri(int[] ids,int i,int a,int b,int c){
        ids[i++]=a;ids[i++]=b;ids[i++]=c;return i;
    }
    private static int splitOne(int[] ids,int i,int a,int b,int c,int u){
        i=tri(ids,i,a,u,c);return tri(ids,i,u,b,c);
    }
    private static int splitTwo(float[] p,int[] ids,int i,int a,int b,int c,int u,int v){
        i=tri(ids,i,u,b,v);
        if(dist(p,3*a,3*v)<dist(p,3*u,3*c)){
            i=tri(ids,i,a,u,v);return tri(ids,i,a,v,c);
        }
        i=tri(ids,i,a,u,c);return tri(ids,i,u,v,c);
    }
    private static boolean oriented(float[] p,int a,int b,int c,int i,int j,int k){
        a*=3;b*=3;c*=3;i*=3;j*=3;k*=3;
        double x=p[b]-p[a],y=p[b+1]-p[a+1],z=p[b+2]-p[a+2];
        double u=p[c]-p[a],v=p[c+1]-p[a+1],w=p[c+2]-p[a+2];
        double r=p[j]-p[i],s=p[j+1]-p[i+1],t=p[j+2]-p[i+2];
        double h=p[k]-p[i],l=p[k+1]-p[i+1],m=p[k+2]-p[i+2];
        return (y*w-z*v)*(s*m-t*l)+(z*u-x*w)*(t*h-r*m)+(x*v-y*u)*(r*l-s*h)>0;
    }
}
