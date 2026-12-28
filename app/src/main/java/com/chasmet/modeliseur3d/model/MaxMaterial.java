package com.chasmet.modeliseur3d.model;

import java.util.Arrays;

/**
 * Fit a bounded exposure correction on visible surface/photo pairs, then
 * apply it to the neural material in 3D space. No XY copy of eyes, digits
 * or front logos to the back. A masked upright figure can also use pooled
 * garment colours. Uncertain silhouettes keep their own learned texture.
 */
final class MaxMaterial {
    private static final int CAPACITY=2048;
    private final float[] ratios=new float[CAPACITY];
    private int count;
    private float gain=1;
    private final SgHiddenPalette garment;
    private final float weight;
    MaxMaterial(int[] photo,int width,int height,float weight){
        this.weight=weight;
        garment=weight>0?SgHiddenPalette.forMaxBody(photo,width,height):null;
    }
    boolean body(){return garment!=null;}
    float gain(){return gain;}
    private static float light(int rgb){
        return .25f*(rgb>>16&255)+.625f*(rgb>>8&255)+.125f*(rgb&255);
    }
    void observe(int neural,int photo){
        if(count==CAPACITY||(photo>>>24)<224)return;
        float a=light(neural),b=light(photo);
        // Ignore deep shadows and white cutout fringes in the fit.
        if(a>=24&&b>=10&&b<=238)ratios[count++]=b/a;
    }
    void finish(){
        if(count<32)return;
        Arrays.sort(ratios,0,count);
        float median=ratios[count/2];
        // High scatter indicates unreliable colour correspondences.
        float spread=ratios[3*count/4]-ratios[count/4];
        float confidence=1-Math.min(1,Math.max(0,spread-.45f)*1.5f);
        gain=1+(Math.min(1.16f,Math.max(.36f,median))-1)*weight*confidence;
    }
    private int channel(int col,int shift){
        return Math.min(255,Math.round((col>>shift&255)*gain))<<shift;
    }
    int shade(int neural,float u,float v,float nz){
        int corrected=gain==1?neural:0xff000000|channel(neural,16)|channel(neural,8)|channel(neural,0);
        // Retain a fraction of the learned low-frequency variation on fabric.
        return garment==null?corrected:garment.color(u,v,nz,corrected,.75f*weight);
    }
}
