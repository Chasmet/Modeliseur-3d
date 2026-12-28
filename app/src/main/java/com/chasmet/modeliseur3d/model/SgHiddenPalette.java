package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

/**
 * Symmetric, masked colour estimate for hidden SG surfaces. For upright
 * full-body subjects, extend locally pooled outer garment colours around
 * the shell and derive hair colours from the crown. Other silhouettes keep
 * the conservative, low-frequency per-span estimate.
 */
final class SgHiddenPalette {
    private static final int COLS=11, ROWS=49;
    private final float[] rgb=new float[COLS*ROWS*3];
    private static final int PANEL=96, HEIGHT=352;
    private float[] fabric;
    private SgHiddenPalette(){}

    static SgHiddenPalette create(int[] argb,int w,int h) {
        return create(argb,w,h,false);
    }

    static SgHiddenPalette forMaxBody(int[] argb,int w,int h) {
        SgHiddenPalette palette=create(argb,w,h,true);
        return palette!=null&&palette.fabric!=null?palette:null;
    }

    static SgHiddenPalette forTripoSg(int[] argb,int w,int h) {
        return create(argb,w,h,true);
    }

    private static SgHiddenPalette create(int[] argb,int w,int h,boolean extendClothing) {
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
        if(extendClothing&&body(argb,w,left,right,top,bottom))
            result.clothing(argb,w,left,right,top,bottom);
        return result;
    }

    /** A narrow crown above broader shoulders and two separated shins.
     * Keep portraits, objects, and uncertain masks on the generic path. */
    private static boolean body(int[] pixels,int w,int l,int r,int t,int b){
        int height=b-t,width=r-l;
        if(height<160||height<1.38f*width||height>4.5f*width)return false;
        int split=0;
        for(int k=86;k<=95;k++){
            int y=t+height*k/100,runs=0,n=0;
            for(int x=l;x<=r+1;x++){
                if(x<=r&&(pixels[y*w+x]>>>24)>=160)n++;
                else{if(n>height/40)runs++;n=0;}
            }
            if(runs==2)split++;
        }
        if(split<6)return false;
        int head=0,shoulder=0;
        for(int i=4;i<=9;i++)for(int x=l;x<=r;x++){
            if((pixels[(t+i*height/100)*w+x]>>>24)>=160)head++;
            if((pixels[(t+(i+15)*height/100)*w+x]>>>24)>=160)shoulder++;
        }
        return head>.30f*height&&head<1.03f*height&&shoulder>1.8f*head;
    }

    /** Build the half-width material table once. The middle of a coat
     * is unobserved, so continue the outer panels through the back rather
     * than projecting the shirt, zipper, front lettering or face onto it. */
    private void clothing(int[] pixels,int w,int l,int r,int t,int b){
        int height=b-t,mid=(l+r)/2;
        float[] sum=new float[4*PANEL*HEIGHT];
        for(int y=t;y<=b;y++){
            if(Thread.currentThread().isInterrupted())throw new CancellationException();
            int j=Math.round((y-t)*(HEIGHT-1)/(float)height),x=l;
            while(x<=r){
                while(x<=r&&(pixels[y*w+x]>>>24)<180)x++;
                int start=x;
                while(x<=r&&(pixels[y*w+x]>>>24)>=180)x++;
                int width=x-start;
                if(width<3)continue;
                boolean core=start<=mid&&x>mid;
                for(int k=start;k<x;k++){
                    int edge=Math.min(k-start,x-1-k);
                    if(edge<1)continue;
                    float dist=Math.abs(2*k-l-r)/(float)(r-l);
                    int col=Math.round(dist*(PANEL-1));
                    int sample=k;
                    if(core&&j>=.125f*HEIGHT){
                        // Use the outer quarter to third of the garment, preserving
                        // the original colour at its edge and averaging both sides.
                        int extent=k<mid?mid-start:x-1-mid;
                        float u=Math.abs(k-mid)/(float)Math.max(1,extent);
                        float shift=.65f+.09f*clamp((j/(float)HEIGHT-.37f)*6);
                        int d=Math.min(Math.max(0,extent-1),Math.round((shift+(1-shift)*u)*extent));
                        sample=mid+(k<mid?-d:d);
                    }
                    int c=pixels[y*w+sample],o=(j*PANEL+col)*4;
                    // IS-Net may leave a white fringe even on otherwise clean
                    // outer panels. Keep genuinely white cloth by rejecting
                    // only isolated highlights adjacent to darker material.
                    int inside=sample<((start+x)/2)?1:-1;
                    int inner=sample+inside*Math.min(3,width/4);
                    if(inner>=start&&inner<x){
                        int q=pixels[y*w+inner];
                        if((q>>>24)>=224&&((c>>>24)<222||
                                ((c&255)>230&&(c>>>8&255)>230&&(c>>>16&255)>230&&
                                ((q&255)+(q>>>8&255)+(q>>>16&255))<570)))c=q;
                    }
                    sum[o]+=(c>>>16)&255;sum[o+1]+=(c>>>8)&255;
                    sum[o+2]+=c&255;sum[o+3]++;
                }
            }
        }
        float[] crown=new float[3];
        float count=0;
        for(int i=0;i<4*PANEL*8;i+=4){
            for(int k=0;k<3;k++)crown[k]+=sum[i+k];
            count+=sum[i+3];
        }
        if(count==0)return;
        for(int k=0;k<3;k++)crown[k]/=count;
        fabric=new float[PANEL*HEIGHT*3];
        for(int j=0;j<HEIGHT;j++){
            if(Thread.currentThread().isInterrupted())throw new CancellationException();
            float v=j/(float)(HEIGHT-1);
            for(int i=0;i<PANEL;i++){
                float u=i/(float)(PANEL-1);
                int dst=(j*PANEL+i)*3;
                float rr=0,gg=0,bb=0,total=0;
                // Keep a smooth colour across UV islands and bridge small mask gaps.
                for(int dy=-1;dy<=1;dy++)for(int dx=-2;dx<=2;dx++){
                    if(i+dx<0||i+dx>=PANEL||j+dy<0||j+dy>=HEIGHT)continue;
                    int at=((j+dy)*PANEL+i+dx)*4;
                    float a=(3-Math.abs(dx))*(2-Math.abs(dy));
                    rr+=sum[at]*a;gg+=sum[at+1]*a;bb+=sum[at+2]*a;total+=sum[at+3]*a;
                }
                int base=sample(rgb,COLS,ROWS,u,v,1,0,1);
                float trust=clamp(total/55f)*.90f;
                // Upper head uses only a pooled crown tone. At the nape fade
                // towards the generic neck tone, never sample facial coordinates.
                if(v<.125f)trust=0;
                else trust*=clamp((v-.125f)*70);
                float hair=clamp((.112f-v-u*.060f)*65);
                float tone=1f;
                // Gentle centre seam where both extrapolated panels meet.
                if(v>.16f&&v<.64f)tone-=.14f*clamp(1-u*90);
                for(int k=0;k<3;k++){
                    float a=(base>>>(16-8*k))&255,local=k==0?rr:k==1?gg:bb;
                    float c=a+trust*(local/Math.max(1,total)-a);
                    fabric[dst+k]=(c+hair*(crown[k]-c))*tone;
                }
            }
        }
    }

    private static float clamp(float x){return Math.max(0,Math.min(1,x));}
    int color(float u,float v,float normalZ,int fallback,float strength) {
        float a=Math.abs(2*clamp(u)-1),b=clamp(v);
        // Unlit material. The local surface normal brings out the folds.
        if(fabric!=null){
            // Preserve hue across the seam; do not amplify highlights on the
            // hidden side or wash dark garments into the neutral fallback.
            float shade=.81f+.135f*clamp(-normalZ);
            float material=strength*(2f-strength);
            return sample(fabric,PANEL,HEIGHT,a,b,shade,fallback,material);
        }
        return sample(rgb,COLS,ROWS,a,b,.82f+.25f*clamp(-normalZ),fallback,strength);
    }
    private static int sample(float[] values,int cols,int rows,float u,float v,float shade,int fallback,float strength){
        float x=u*(cols-1),y=v*(rows-1);
        int i=Math.min(cols-2,(int)x),j=Math.min(rows-2,(int)y);
        x-=i;y-=j;
        int c=0xff000000;
        for(int k=0;k<3;k++){
            int p=(j*cols+i)*3+k,q=p+3*cols;
            float a=values[p]*(1-x)+values[p+3]*x,b=values[q]*(1-x)+values[q+3]*x;
            float target=((1-y)*a+y*b)*shade;
            int shift=16-8*k;
            int value=Math.round(((fallback>>>shift)&255)*(1-strength)+strength*target);
            c|=Math.min(255,Math.max(0,value))<<shift;
        }
        return c;
    }
}
