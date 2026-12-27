package com.chasmet.modeliseur3d.model;

import java.util.Arrays;
import java.util.concurrent.CancellationException;

/**
 * Colour continuity around a recognised head. Only robust local colour statistics
 * leave the front projection. No reflected UVs or facial features on the back.
 * The same 3D weights are used across all seven atlas charts.
 */
final class TripoHeadTexture {
    private final int[] crown,temple,cheek;
    private final float weight;
    private final float[] residuals=new float[256];

    private TripoHeadTexture(int[] crown,int[] temple,int[] cheek,float weight){
        this.crown=crown; this.temple=temple; this.cheek=cheek; this.weight=weight;
    }

    /** Source coordinates in pixels. Radius Y runs from the eyes to the crown. */
    static TripoHeadTexture estimate(int[] pixels,int w,int h,float cx,float cy,float rx,float ry,float weight){
        if(!(weight>0&&rx>=11&&ry>=11&&cx>=0&&cx<w&&cy>=0&&cy<h))return null;
        int[] crown=new int[2],temple=new int[2],cheek=new int[2];
        for(int i=0;i<2;i++){
            int side=2*i-1;
            // Keep the eye line and the central face entirely outside the samples.
            crown[i]=patch(pixels,w,h,cx+side*.31f*rx,cy-.72f*ry,.18f*rx,.10f*ry);
            temple[i]=patch(pixels,w,h,cx+side*.70f*rx,cy-.38f*ry,.095f*rx,.115f*ry);
            cheek[i]=patch(pixels,w,h,cx+side*.74f*rx,cy+.43f*ry,.10f*rx,.12f*ry);
            if(temple[i]==0||cheek[i]==0)return null;
            if(crown[i]==0)crown[i]=temple[i];
        }
        TripoHeadTexture palette=new TripoHeadTexture(crown,temple,cheek,weight);
        palette.learnGrain(pixels,w,h,cx,cy,rx,ry);
        return palette;
    }

    // Only zero-centred, high-frequency luminance residuals from the upper
    // forehead are kept. Shuffle them in object space, never copy a face patch.
    private void learnGrain(int[] pixels,int w,int h,float cx,float cy,float rx,float ry){
        int step=Math.max(1,Math.round(rx*.022f));
        for(int i=0;i<256;i++){
            int side=i<128?-1:1;
            int x=Math.round(cx+side*rx*(.07f+.37f*(i%16)/15));
            int y=Math.round(cy-ry*(.43f+.25f*((i/16)%8)/7));
            if(x<step||y<step||x>=w-step||y>=h-step)continue;
            int k=y*w+x,c=pixels[k],a=pixels[k-step],b=pixels[k+step],d=pixels[k-step*w],e=pixels[k+step*w];
            if(((c&a&b&d&e)>>>24)<224)continue;
            float mid=light(c);
            if(Math.abs(mid-light(a))>40||Math.abs(mid-light(b))>40||
                    Math.abs(mid-light(d))>40||Math.abs(mid-light(e))>40)continue;
            float delta=mid-(light(a)+light(b)+light(d)+light(e))*.25f;
            residuals[i]=Math.max(-10,Math.min(10,delta));
        }
    }

    private float sample(int a,int b,int c){
        int hash=a*73856093 ^ b*19349663 ^ c*83492791;
        return residuals[(hash^(hash>>>16))&255];
    }

    private float grain(float x,float y,float z,float scale){
        x=(x+2)*scale; y=(y+2)*scale; z=(z+2)*scale;
        int a=(int)x,b=(int)y,c=(int)z; x-=a;y-=b;z-=c;
        float u=sample(a,b,c)*(1-x)+sample(a+1,b,c)*x;
        float v=sample(a,b+1,c)*(1-x)+sample(a+1,b+1,c)*x;
        float s=sample(a,b,c+1)*(1-x)+sample(a+1,b,c+1)*x;
        float t=sample(a,b+1,c+1)*(1-x)+sample(a+1,b+1,c+1)*x;
        return ((1-y)*u+y*v)*(1-z)+((1-y)*s+y*t)*z;
    }

    private static int patch(int[] pixels,int w,int h,float cx,float cy,float rx,float ry){
        if(Thread.currentThread().isInterrupted())throw new CancellationException();
        int[] r=new int[121],g=new int[121],b=new int[121];
        int n=0;
        for(int j=-5;j<=5;j++)for(int i=-5;i<=5;i++){
            int x=Math.round(cx+i*rx/5),y=Math.round(cy+j*ry/5);
            if(x<0||x>=w||y<0||y>=h)continue;
            int c=pixels[y*w+x];
            if((c>>>24)<224)continue;
            r[n]=(c>>>16)&255;g[n]=(c>>>8)&255;b[n++]=c&255;
        }
        if(n<50)return 0;
        Arrays.sort(r,0,n); Arrays.sort(g,0,n); Arrays.sort(b,0,n);
        return 0xff000000|(r[n/2]<<16)|(g[n/2]<<8)|b[n/2];
    }

    private static float smooth(float a,float b,float value){
        float t=Math.max(0,Math.min(1,(value-a)/(b-a)));
        return t*t*(3-2*t);
    }

    private static float light(int c){
        return (.25f*((c>>>16)&255)+.625f*((c>>>8)&255)+.125f*(c&255));
    }

    private static int mix(int a,int b,float f){
        return TripoHiddenTextureDenoiser.mix(a,b,f);
    }

    private static int shift(int c,float delta){
        int out=0xff000000;
        for(int shift=0;shift<=16;shift+=8)
            out|=Math.max(0,Math.min(255,Math.round(((c>>>shift)&255)+delta)))<<shift;
        return out;
    }

    private static float oval(float x,float y,float a,float b){
        x/=a;y/=b;
        return 1-smooth(.03f,1,x*x+y*y);
    }

    /** Soft, open helix and the folds surrounding the concha. +Z points toward
     * the tragus. Keep the lobule and anterior opening out of the rim light. */
    int ear(int rgb,float relief,float presence,float y,float z){
        if(presence<=0)return rgb;
        float h=(y+.18f)/.29f;
        float w=(z-.08f+.030f*h)/(.16f+.026f*h);
        float d=(float)Math.sqrt(h*h+w*w);
        float upper=smooth(-.51f,.11f,h);
        float back=1-smooth(-.62f,.09f,w);
        float arc=Math.max(upper*.41f*back,upper*(1-smooth(.05f,.66f,w-.53f*h)));
        float rim=(1-smooth(.02f,.24f,Math.abs(d-.855f)))*arc;
        float under=(1-smooth(.025f,.23f,Math.abs(d-.63f)))*arc;
        // A slightly inclined Y, tapering into two crura above the concha.
        float stem=oval(w+.29f+.28f*h,h+.20f,.22f,.50f);
        float fork=oval(w+.29f-.78f*(h-.10f),h-.27f,.16f,.40f);
        float ridge=oval(w+.31f+.46f*(h-.10f),h-.24f,.15f,.36f);
        float concha=oval(w-.12f+.17f*h,h+.09f,.58f,.73f);
        float canal=oval(w-.26f,h+.17f,.31f,.29f);
        float tragus=oval(w-.51f,h+.20f,.26f,.32f);
        float lobe=oval(w-.04f,h+.68f,.50f,.38f);
        float shape=.115f*rim-.195f*under+.098f*Math.max(stem,Math.max(fork,ridge))
                -.22f*concha-.12f*canal+.13f*tragus+.045f*lobe;
        float shade=shape+.032f*smooth(.05f,.11f,relief)*arc
                -.045f*(1-smooth(-.025f,.042f,relief))*concha;
        return shift(rgb,shade*Math.min(170,light(rgb)+12)*presence*weight);
    }

    /** SG has no predicted RGB. Reconstruct only the confirmed side ear in
     * the adjacent measured skin tone instead of retaining the dark crown.
     * The taper avoids an abrupt ellipse or painting the unseen front face. */
    int sgEar(int rgb,float x,float y,float z,float presence,float relief,float facing){
        if(presence<=0||Math.abs(x)<.68f||z>.42f)return rgb;
        int side=x<0?0:1;
        float skinWeight=smooth(.04f,.78f,presence)*(1-smooth(.20f,.72f,facing));
        if(skinWeight<=0)return rgb;
        int skin=mix(cheek[side],temple[side],.12f);
        skin=shift(skin,-Math.min(22,light(skin)*.10f)+
                grain(x,y,z,24)*.8f);
        int color=ear(skin,relief,1,y,z);
        return mix(rgb,color,skinWeight*.96f);
    }

    // Coordinates in head radii. +Z points forward. The ordinary projected
    // colour is returned unchanged outside the fitted volume and on the face.
    int shade(float x,float y,float z,int neural,int observed,float facing){
        float coverage=(observed>>>24)>128?weight*facing:0;
        int base=coverage==0?neural:mix(neural,observed,coverage);
        if(y<=-1.34f||y>=1.35f||Math.abs(x)>1.35f||Math.abs(z)>1.35f)return base;
        float radius=x*x+y*y+z*z;
        float mask=smooth(-1.22f,-.60f,y)*(1-smooth(1.53f,2.06f,radius));
        // Extend just behind the cheek, without tinting the lower neck or collar.
        float jaw=smooth(-1.34f,-.82f,y)*(1-smooth(-.62f,-.36f,y))
                *smooth(-.72f,-.09f,z)*(1-smooth(.34f,.65f,z))
                *smooth(.52f,.82f,Math.abs(x))*(1-smooth(1.03f,1.26f,Math.abs(x)));
        mask=Math.max(mask,jaw);
        if(mask<=0)return base;
        float lateral=Math.abs(x);
        // Keep observed frontal detail intact. Taper along grazing camera rays
        // before the one-pixel silhouette fringe can stretch across the profile.
        float upper=Math.max(0,y);
        float edge=smooth(.74f*.74f,1.01f*1.01f,x*x+upper*upper);
        float profile=Math.max(1-smooth(.10f,.66f,z),edge*(1-smooth(.55f,.89f,z)));
        if(profile==0)return base;
        float right=smooth(-.84f,.84f,x);
        float back=1-smooth(-.82f,.12f,z);
        float cheekWeight=(1-smooth(-.52f,.25f,y))*(1-back)*(.40f+.6f*smooth(.05f,.64f,z));
        int target=mix(mix(temple[0],temple[1],right),mix(cheek[0],cheek[1],right),cheekWeight);
        float cap=smooth(.20f,.75f,y);
        cap+=back*.38f*(1-cap);
        target=mix(target,mix(crown[0],crown[1],right),cap);

        // Dark hair and beard must keep their own material. Retain the local
        // neural shading and gradually favour the neural estimate at the nape.
        float l=light(neural),reference=light(target);
        float affinity=smooth(.17f,.44f,(l+4)/(reference+4));
        // A red garment can bleed into a bare scalp. Pick the skin tone from
        // the adjacent temples, not the garment. Gate the upper-neck correction
        // on the colour observed above the forehead so dark hair stays dark.
        float scalp=light(mix(crown[0],crown[1],right));
        float uncovered=smooth(.56f,.90f,(scalp+5)/(reference+5));
        float neck=smooth(-1.22f,-.79f,y)*(1-smooth(-.52f,-.24f,y))
                *(1-smooth(-.04f,.32f,z))*uncovered;
        mask=Math.max(mask,neck*(1-smooth(1.81f,2.4f,radius)));
        affinity=Math.max(affinity,.99f*neck);
        float side=smooth(.68f,.94f,lateral)*(1-smooth(.34f,.74f,z));
        profile=Math.max(profile,side);
        // Suppress a second ear stretched out of the front photograph.
        // Never sample the opposite ear or paint over the central features.
        float rim=smooth(.68f,.86f,lateral)*(1-smooth(.40f,.69f,z))
                *smooth(-.94f,-.54f,y)*(1-smooth(.30f,.64f,y));
        mask=Math.max(mask,rim);
        profile=Math.max(profile,rim);
        float fill=weight+weight*(1-weight)*Math.max(rim,neck);
        float tint=fill*mask*profile*(.985f+.015f*back)*affinity;
        float detail=grain(x,y,z,23)*1.12f+grain(x,y,z,9)*.58f;
        float nape=(1-smooth(-1.22f,-.36f,y))*(1-smooth(.06f,.62f,z));
        float exposure=Math.max(-28,Math.min(18,(l-reference)*(.21f-.18f*Math.max(neck,rim))));
        target=shift(target,exposure+detail-reference*(nape*.28f+back*.05f));
        int estimated=mix(neural,target,tint);
        if(coverage==0)return estimated;
        float photo=coverage*(1-mask*profile*Math.max(rim,Math.max(edge,smooth(.70f,.97f,lateral))));
        return mix(estimated,observed,photo);
    }
}
