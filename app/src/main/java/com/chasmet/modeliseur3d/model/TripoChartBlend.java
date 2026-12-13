package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

/** Match two UV charts only where their triangles share a real 3D edge.
 * Never overwrite either front chart. Work one tile at a time on mobile.
 */
final class TripoChartBlend {
    private static final int LIMIT=65536;
    private TripoChartBlend(){}
    private static void check(){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
    }

    private static int next(int i){return i%3==2?i-2:i+1;}

    // Filter on duplicated vertices before hashing. The table scales with
    // chart boundaries, not with all 1.4 million directed edges.
    static int[] pairs(int[] ids,int[] welded,int count){
        byte[] multiplicity=new byte[Math.max(ids.length,count)];
        for(int i=0;i<count;i++){
            int v=welded[i];
            if(v<0||v>=multiplicity.length)return new int[0];
            if(multiplicity[v]<2)multiplicity[v]++;
        }
        MeshEdgeMap edges=new MeshEdgeMap();
        int[] pairs=new int[1024];int n=0,live=0;
        for(int i=0;i<ids.length;i++){
            if((i&8191)==0)check();
            int a=ids[i],b=ids[next(i)],x=welded[a],y=welded[b];
            if(x==y||multiplicity[x]<2||multiplicity[y]<2)continue;
            long key=((long)Math.min(x,y)<<32)|Math.max(x,y);
            int k=edges.putIfAbsent(key,i);
            if(k<0){if(++live>4*LIMIT)return new int[0];continue;}
            int c=ids[k],d=ids[next(k)];
            if(welded[c]!=x){int sw=c;c=d;d=sw;}
            if(a==c&&b==d)continue;
            if(n>=4*LIMIT)return new int[0];
            if(n==pairs.length)pairs=Arrays.copyOf(pairs,2*n);
            pairs[n++]=a;pairs[n++]=b;pairs[n++]=c;pairs[n++]=d;
        }
        return Arrays.copyOf(pairs,n);
    }

    private static int tile(float[] uv,int i,int columns){
        return (int)(uv[2*i]*columns)+columns*(int)(uv[2*i+1]*2);
    }
    private static int mix(int a,int b,float f){return TripoHiddenTextureDenoiser.mix(a,b,f);}
    private static int sample(int[] pix,int n,float x,float y){
        int i=(int)x,j=(int)y;
        if(x<0||i>=n-1||y<0||j>=n-1)return 0;
        int k=j*n+i;
        return mix(mix(pix[k],pix[k+1],x-i),mix(pix[k+n],pix[k+n+1],x-i),y-j);
    }

    static int correct(Bitmap atlas,float[] uv,int[] ids,int[] welded,int count,float strength){
        if(!(strength>0&&strength<=1)||!atlas.isMutable())return 0;
        int n=atlas.getHeight()/2,columns=atlas.getWidth()/n;
        if(n<32||n>1024||(columns!=3&&columns!=4))return 0;
        int[] edge=pairs(ids,welded,count);
        if(edge.length==0)return 0;
        int[] source=new int[n*n],out=new int[n*n],base=new int[n*n];
        byte[] weight=new byte[n*n];
        int changed=0,charts=columns==4?7:6;
        for(int dest=1;dest<=5;dest++){
            check();
            int dx=dest%columns*n,dy=dest/columns*n;
            atlas.getPixels(base,0,n,dx,dy,n,n);
            System.arraycopy(base,0,out,0,base.length);Arrays.fill(weight,(byte)0);
            boolean dirty=false;
            for(int from=0;from<charts;from++){
                if(from==dest)continue;
                int sx=from%columns*n,sy=from/columns*n;
                boolean loaded=false;
                float gain=strength*((from==0||from==6)?.91f:from<dest?.75f:.52f);
                for(int k=0;k<edge.length;k+=4){
                    if((k&4095)==0)check();
                    int a=edge[k],b=edge[k+1],c=edge[k+2],d=edge[k+3];
                    if(tile(uv,a,columns)!=dest){int sw=a;a=c;c=sw;sw=b;b=d;d=sw;}
                    if(tile(uv,a,columns)!=dest||tile(uv,c,columns)!=from
                            ||tile(uv,b,columns)!=dest||tile(uv,d,columns)!=from)continue;
                    if(!loaded){atlas.getPixels(source,0,n,sx,sy,n,n);loaded=true;}
                    float ax=uv[2*a]*n*columns-dx-.5f,ay=uv[2*a+1]*2*n-dy-.5f;
                    float cx=uv[2*c]*n*columns-sx-.5f,cy=uv[2*c+1]*2*n-sy-.5f;
                    float bx=(uv[2*b]-uv[2*a])*n*columns,by=(uv[2*b+1]-uv[2*a+1])*2*n;
                    float ex=(uv[2*d]-uv[2*c])*n*columns,ey=(uv[2*d+1]-uv[2*c+1])*2*n;
                    int steps=(int)Math.ceil(Math.sqrt(bx*bx+by*by)*1.25);
                    if(steps>64)continue;
                    for(int i=0;i<=steps;i++){
                        float f=steps==0?.5f:i/(float)steps,x=ax+f*bx,y=ay+f*by;
                        int color=sample(source,n,cx+f*ex,cy+f*ey);
                        if(color==0||color==0xff303030)continue;
                        // Ease out over 2.5 texels. Keep only the nearest sample
                        // so the result is independent of local triangle density.
                        int x0=Math.round(x),y0=Math.round(y);
                        for(int j=Math.max(0,y0-2);j<=Math.min(n-1,y0+2);j++)
                            for(int l=Math.max(0,x0-2);l<=Math.min(n-1,x0+2);l++){
                                float r2=(x-l)*(x-l)+(y-j)*(y-j);
                                if(r2>=6.25f)continue;
                                int at=j*n+l;
                                int w=Math.round(gain*255*TripoHeadFrame.smooth(1-r2/6.25f));
                                if(w<=(weight[at]&255))continue;
                                if(weight[at]==0)changed++;
                                weight[at]=(byte)w;
                                out[at]=mix(base[at],color,w/255f);dirty=true;
                            }
                    }
                }
            }
            if(dirty)atlas.setPixels(out,0,n,dx,dy,n,n);
        }
        return changed;
    }
}
