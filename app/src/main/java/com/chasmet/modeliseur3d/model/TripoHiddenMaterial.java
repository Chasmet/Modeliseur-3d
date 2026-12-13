package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.concurrent.CancellationException;

/**
 * Single-view material completion on the back and the two side charts.
 * Transfer only bounded high-frequency luminance from matching materials.
 * The decoder owns the large shapes, colours and illumination. No UV changes.
 */
final class TripoHiddenMaterial {
    private static final int EMPTY = 0xff303030;
    private static final int STEP = 12;
    private TripoHiddenMaterial() {}

    private static void check(){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
    }

    /** protectTop is the fraction of the full-height chart occupied by the head. */
    static int improve(Bitmap atlas,float strength,float protectTop){
        if(atlas==null||atlas.isRecycled()||!atlas.isMutable()||!(strength>0&&strength<=1)
                ||!(protectTop>=0&&protectTop<1))return 0;
        int n=atlas.getHeight()/2;
        if(n<64||n>1024||atlas.getHeight()!=n*2||
                (atlas.getWidth()!=n*3&&atlas.getWidth()!=n*4))return 0;
        check();
        int columns=atlas.getWidth()/n,skip=(int)Math.ceil(protectTop*n);
        int[] pixels=new int[n*n];
        atlas.getPixels(pixels,0,n,0,0,n,n);
        // Keep the entire upper band out of the donor set, even when there
        // was no landmark detection. Never read the face detail chart.
        Bank bank=new Bank(pixels,n,Math.max(skip,n/4));
        int changed=0;
        for(int v=1;v<=3;v++){
            check();
            int x=v%columns*n,y=v/columns*n;
            atlas.getPixels(pixels,0,n,x,y,n,n);
            int count=finish(pixels,n,bank,v,strength,skip);
            if(count>0)atlas.setPixels(pixels,0,n,x,y,n,n);
            changed+=count;
        }
        return changed;
    }

    private static int light(int c){
        return (2*(c>>16&255)+5*(c>>8&255)+(c&255)+4)>>3;
    }
    private static int dist(int a,int b){
        return Math.abs((a>>16&255)-(b>>16&255))+Math.abs((a>>8&255)-(b>>8&255))
                +Math.abs((a&255)-(b&255));
    }
    private static int rgb(int r,int g,int b){
        return 0xff000000|Math.min(255,Math.max(0,r))<<16
                |Math.min(255,Math.max(0,g))<<8|Math.min(255,Math.max(0,b));
    }
    private static boolean valid(int a){return a!=EMPTY&&(a>>>24)==255;}

    /**
     * A small dictionary of texture windows. Reject outline, text and high
     * contrast patches. Store only a local high pass, never RGB or motifs.
     */
    static final class Bank {
        final int[] means;
        final byte[][] residual;
        int size;
        Bank(int[] pixels,int n,int first){
            int stride=Math.max(STEP,n/60),count=1+n/stride;
            means=new int[count*count];
            residual=new byte[means.length][];
            for(int y=first+STEP+2;y+STEP+2<n;y+=stride){
                check();
                for(int x=STEP+2;x+STEP+2<n;x+=stride)
                    learn(pixels,n,y*n+x);
            }
        }

        private void learn(int[] src,int n,int center){
            int r=0,g=0,b=0,count=0;
            for(int j=-STEP;j<STEP;j+=3)for(int i=-STEP;i<STEP;i+=3){
                int c=src[center+j*n+i];
                if(!valid(c))return;
                r+=c>>16&255;g+=c>>8&255;b+=c&255;count++;
            }
            int mean=rgb(r/count,g/count,b/count);
            int limit=44+light(mean)/3;
            byte[] residuals=new byte[STEP*STEP*4];
            int energy=0,at=0;
            for(int j=-STEP;j<STEP;j++)for(int i=-STEP;i<STEP;i++){
                int k=center+j*n+i,c=src[k];
                if(!valid(c)||dist(mean,c)>limit||!valid(src[k-2])||!valid(src[k+2])
                        ||!valid(src[k-2*n])||!valid(src[k+2*n]))return;
                int value=light(c)-((light(src[k-2])+light(src[k+2])+
                        light(src[k-2*n])+light(src[k+2*n])+2)>>2);
                energy+=Math.abs(value);
                residuals[at++]=(byte)Math.max(-18,Math.min(18,value));
            }
            if(energy<at||energy>at*10)return;
            means[size]=mean;
            residual[size++]=residuals;
        }

        // Pick a close match with deterministic variation to avoid repeating
        // a single block across a large expanse of cloth.
        int match(int c,int seed){
            int winner=-1,best=54;
            for(int i=0;i<size;i++){
                int d=dist(c,means[i]);
                if(d>=best)continue;
                int hash=seed ^ i*0x85ebca6b;
                hash=(hash^(hash>>>16))*0x7feb352d;
                d+=hash>>>27;
                if(d<best){best=d;winner=i;}
            }
            return winner;
        }
    }

    private static float clamp(float a){return Math.max(0,Math.min(1,a));}

    // Match before filtering so a previously enhanced row cannot become
    // a source for the next one. Cache one index per overlapping window.
    private static int[] select(Bank bank,int[] pixels,int n,int chart,int skip){
        int stride=(n+STEP-1)/STEP;
        int[] grid=new int[stride*stride];
        java.util.Arrays.fill(grid,-1);
        for(int cy=0;cy<n;cy+=STEP){
            check();
            if(cy<skip)continue;
            for(int cx=STEP;cx<n;cx+=STEP){
                int c=pixels[cy*n+cx];
                if(!valid(c))continue;
                int seed=cx*73856093^cy*19349663^chart*83492791;
                grid[(cy/STEP)*stride+cx/STEP]=bank.match(c,seed);
            }
        }
        return grid;
    }

    // Two rows of overlapping windows at a time. Taper both axes so there
    // are no hard transitions where the selected material changes.
    private static void grainRow(Bank bank,int[] pixels,int n,int y,int[] grid,float[] sum){
        java.util.Arrays.fill(sum,0);
        int stride=(n+STEP-1)/STEP;
        for(int cy=(y/STEP)*STEP;cy<y+STEP&&cy<n;cy+=STEP){
            int j=y-cy;
            float wy=1-Math.abs(j)/(float)STEP;
            for(int cx=STEP;cx<n;cx+=STEP){
                int id=grid[(cy/STEP)*stride+cx/STEP];
                if(id<0)continue;
                byte[] pattern=bank.residual[id];
                int row=(j+STEP)*2*STEP;
                for(int dx=1-STEP;dx<STEP&&cx+dx<n;dx++){
                    float a=clamp(1.6f-dist(bank.means[id],pixels[y*n+cx+dx])*.026f);
                    float wx=1-Math.abs(dx)/(float)STEP;
                    sum[cx+dx]+=pattern[row+STEP+dx]*wx*wy*a;
                }
            }
        }
    }

    // Suppress a thin stretched stripe only where both vertical neighbours
    // agree and the same colour extends horizontally. Do not mix silhouettes.
    private static int stripe(int c,int left,int right,int up,int down){
        float agreement=clamp(1.5f-dist(up,down)/32f)
                *clamp(1.5f-(dist(c,left)+dist(c,right))/36f);
        if(agreement==0)return c;
        int mid=(up&down)+(((up^down)&0xfefefe)>>>1);
        int d=dist(mid,c);
        if(d<=14||d>=190)return c;
        float gain=agreement*clamp((d-14)/15f)*clamp((190-d)/42f)*Math.min(.55f,45f/d);
        return TripoHiddenTextureDenoiser.mix(c,mid,gain);
    }

    static int finish(int[] p,int n,Bank bank,int chart,float strength,int skip){
        if(chart<1||chart>3||!(strength>0&&strength<=1)||skip<0||skip>=n)return 0;
        int radius=Math.max(2,n/128);
        int count=0;
        // Ring buffer: source neighbours must be read before any modification.
        int[] rows=new int[n*(radius+1)];
        float[] grain=new float[n];
        int[] grid=select(bank,p,n,chart,skip);
        for(int y=skip+radius;y<n-radius;y++){
            check();
            int out=y%(radius+1)*n,start=y*n;
            System.arraycopy(p,start,rows,out,n);
            grainRow(bank,p,n,y,grid,grain);
            float gain=strength*clamp((y-skip-radius)/(float)STEP);
            for(int x=radius;x<n-radius;x++){
                int k=start+x,c=p[k];
                if(!valid(c))continue;
                int left=p[k-radius],right=p[k+radius],up=p[k-radius*n],down=p[k+radius*n];
                if(!valid(left)||!valid(right)||!valid(up)||!valid(down))continue;
                int base=chart==1?c:stripe(c,left,right,up,down);
                // Emphasise soft folds while ignoring high-contrast boundaries.
                int l=light(base);
                int contrast=4*l-light(left)-light(right)-light(up)-light(down);
                int edge=Math.max(Math.abs(light(left)-light(right)),Math.abs(light(up)-light(down)));
                float shape=Math.max(-7,Math.min(7,.19f*contrast))*clamp(1.4f-edge/38f);
                // Never sharpen across a hard boundary even when both sides
                // have the same colour, e.g. a thin bright seam on fabric.
                shape*=clamp(1.4f-Math.abs(contrast)/105f);
                if(base!=c)shape=0;
                int near=Math.abs(l-light(p[k-1]))+Math.abs(l-light(p[k+1]))
                        +Math.abs(l-light(p[k-n]))+Math.abs(l-light(p[k+n]));
                float weight=clamp(1.35f-near*.047f);
                shape*=weight;
                float g=chart==1?gain:gain*.78f;
                int d=Math.round((shape+grain[x]*.96f*weight)*g);
                if(c!=base)base=TripoHiddenTextureDenoiser.mix(c,base,g);
                int outColor=rgb((base>>16&255)+d,(base>>8&255)+d,(base&255)+d);
                if(outColor!=c){rows[out+x]=outColor;count++;}
            }
            if(y>=skip+radius*2)System.arraycopy(rows,(y-radius)%(radius+1)*n,p,(y-radius)*n,n);
        }
        for(int y=Math.max(skip+radius,n-radius*2);y<n-radius;y++)
            System.arraycopy(rows,y%(radius+1)*n,p,y*n,n);
        return count;
    }
}
