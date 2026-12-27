package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

/**
 * Low-frequency colour estimate for hidden SG surfaces. No photographic
 * texels, image patches or landmarks survive this reduction. One colour per
 * opaque horizontal silhouette span, pooled across left and right sides.
 */
final class SgHiddenPalette {
    private static final int COLS=11, ROWS=49;
    private final float[] rgb=new float[COLS*ROWS*3];
    private SgHiddenPalette(){}

    static SgHiddenPalette create(int[] argb,int w,int h) {
        if(w<8||h<8||argb==null||argb.length!=(long)w*h)return null;
        int left=w,right=-1,top=h,bottom=-1,solid=0,clear=0,clearBorder=0;
        for(int i=0;i<argb.length;i++){
            int alpha=argb[i]>>>24;
            if(alpha<24){
                clear++;
                if(i<w||i>=argb.length-w||i%w==0||i%w==w-1)clearBorder++;
            }
            if(alpha<160)continue;
            int x=i%w,y=i/w;
            left=Math.min(left,x);right=Math.max(right,x);
            top=Math.min(top,y);bottom=Math.max(bottom,y);
            solid++;
        }
        // An unmasked photo can leak sky, floor or background into the palette.
        if(clear<Math.max(4,argb.length/100)||clearBorder<(w+h-2)*.2f||solid<64||right-left<6||bottom-top<6)return null;
        float[] sums=new float[COLS*ROWS*4];
        for(int y=top;y<=bottom;y++){
            if(Thread.currentThread().isInterrupted())throw new CancellationException();
            int row=Math.round((ROWS-1)*(y-top)/(float)(bottom-top));
            int x=left;
            while(x<=right){
                while(x<=right&&(argb[y*w+x]>>>24)<160)x++;
                int start=x;
                while(x<=right&&(argb[y*w+x]>>>24)>=160)x++;
                int width=x-start;
                if(width<3)continue;
                // Bias towards the outer fabric or hair rather than a central
                // emblem, eyes or mouth. A single average covers the whole span.
                int r=0,g=0,b=0,total=0;
                for(int k=start;k<x;k++){
                    int c=argb[y*w+k];
                    int weight=Math.min(k-start,x-1-k)*5<width?3:1;
                    r+=weight*(c>>>16&255);g+=weight*(c>>>8&255);b+=weight*(c&255);total+=weight;
                }
                float rr=r/(float)total,gg=g/(float)total,bb=b/(float)total;
                for(int k=start;k<x;k++){
                    int col=Math.round((COLS-1)*Math.abs(2*k-left-right)/(float)(right-left));
                    int at=(row*COLS+col)*4;
                    sums[at]+=rr;sums[at+1]+=gg;sums[at+2]+=bb;sums[at+3]++;
                }
            }
        }
        SgHiddenPalette result=new SgHiddenPalette();
        for(int y=0;y<ROWS;y++)for(int x=0;x<COLS;x++){
            float r=0,g=0,b=0,weight=0;
            // Smooth in object coordinates, including between neighbouring
            // atlas charts. Normalisation excludes unoccupied background.
            for(int j=0;j<ROWS;j++)for(int i=0;i<COLS;i++){
                int at=(j*COLS+i)*4;
                if(sums[at+3]==0)continue;
                float k=(float)Math.exp(-.4*(j-y)*(j-y)-.65*(i-x)*(i-x));
                r+=k*sums[at];g+=k*sums[at+1];b+=k*sums[at+2];weight+=k*sums[at+3];
            }
            if(weight<1e-20f)return null;
            int p=(y*COLS+x)*3;
            result.rgb[p]=r/weight;result.rgb[p+1]=g/weight;result.rgb[p+2]=b/weight;
        }
        return result;
    }

    private static float clamp(float x){return Math.max(0,Math.min(1,x));}
    int color(float u,float v,float normalZ,int fallback,float strength) {
        float x=Math.abs(2*clamp(u)-1)*(COLS-1),y=clamp(v)*(ROWS-1);
        int i=Math.min(COLS-2,(int)x),j=Math.min(ROWS-2,(int)y);
        x-=i;y-=j;
        // The GLB is unlit. Only a broad edge darkening follows the local
        // normal, never a copy of the source's highlights or features.
        float shade=.82f+.25f*clamp(-normalZ);
        int c=0xff000000;
        for(int k=0;k<3;k++){
            int p=(j*COLS+i)*3+k,q=p+3*COLS;
            float a=rgb[p]*(1-x)+rgb[p+3]*x,b=rgb[q]*(1-x)+rgb[q+3]*x;
            float target=((1-y)*a+y*b)*shade;
            int shift=16-8*k;
            int value=Math.round(((fallback>>>shift)&255)*(1-strength)+strength*target);
            c|=Math.min(255,Math.max(0,value))<<shift;
        }
        return c;
    }
}
