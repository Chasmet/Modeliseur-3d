package com.chasmet.modeliseur3d.sf3d;

import com.chasmet.modeliseur3d.model.MeshData;
import java.util.Arrays;

/** Checks edits against the accepted SG mesh under eight orthographic cameras.
 * It measures regressions, not fidelity to an unseen photograph. */
final class SgViewGuard {
    private static final int N=128;
    private static void raster(MeshData mesh,double angle,float scale,float cy,float[] out,Runnable check){
        Arrays.fill(out,Float.NEGATIVE_INFINITY);
        float[] p=mesh.getPositions(),v=new float[p.length];int[] ids=mesh.getIndices();
        float co=(float)Math.cos(angle),si=(float)Math.sin(angle);
        for(int i=0;i<p.length;i+=3){
            v[i]=(p[i]*co-p[i+2]*si)*scale+N*.5f;
            v[i+1]=(p[i+1]-cy)*scale+N*.5f;
            v[i+2]=(p[i]*si+p[i+2]*co)*scale;
        }
        for(int i=0;i<ids.length;i+=3){
            if((i&8191)==0)check.run();
            int a=3*ids[i],b=3*ids[i+1],c=3*ids[i+2];
            float x=v[a],y=v[a+1],u=v[b]-x,w=v[b+1]-y,s=v[c]-x,t=v[c+1]-y,det=u*t-w*s;
            if(det<=1e-8f)continue;
            int lo=Math.max(0,(int)Math.min(x,Math.min(v[b],v[c])));
            int hi=Math.min(N-1,(int)Math.max(x,Math.max(v[b],v[c])));
            int end=Math.min(N-1,(int)Math.max(y,Math.max(v[b+1],v[c+1])));
            for(int j=Math.max(0,(int)Math.min(y,Math.min(v[b+1],v[c+1])));j<=end;j++){
                for(int k=lo;k<=hi;k++){
                    float dx=k+.5f-x,dy=j+.5f-y,h=(dx*t-dy*s)/det,l=(dy*u-dx*w)/det;
                    if(h>=0&&l>=0&&h+l<=1){
                        float z=v[a+2]+(v[b+2]-v[a+2])*h+(v[c+2]-v[a+2])*l;
                        out[j*N+k]=Math.max(out[j*N+k],z);
                    }
                }
            }
        }
    }
    static boolean accepts(MeshData raw,MeshData edit,Runnable check){
        float low=Float.POSITIVE_INFINITY,high=-low,max=0;
        float[] p=raw.getPositions();
        for(int i=0;i<p.length;i+=3){
            low=Math.min(low,p[i+1]);high=Math.max(high,p[i+1]);
            max=Math.max(max,Math.max(Math.abs(p[i]),Math.abs(p[i+2])));
        }
        float scale=(N-8)/Math.max(high-low,max*2.85f),cy=(high+low)*.5f;
        if(!Float.isFinite(scale))return false;
        for(float f:edit.getPositions())if(!Float.isFinite(f)||Math.abs(f)>1.2f)return false;
        float[] a=new float[N*N],b=new float[N*N];
        for(int i=0;i<8;i++){
            double angle=i*Math.PI/4;
            raster(raw,angle,scale,cy,a,check);raster(edit,angle,scale,cy,b,check);
            int size=0,lost=0,added=0,jumps=0;
            for(int j=0;j<a.length;j++){
                boolean before=Float.isFinite(a[j]),after=Float.isFinite(b[j]);
                if(before)size++;
                if(before&&!after)lost++;
                if(!before&&after)added++;
                if(before&&after&&Math.abs(a[j]-b[j])>5)jumps++;
            }
            if(size<24||lost>size*.065f||added>size*.10f||jumps>size*.075f)return false;
        }
        return true;
    }
}
