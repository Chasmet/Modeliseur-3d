package com.chasmet.modeliseur3d.manga;

import android.graphics.Bitmap;

/** Three neural expressions of the same portrait, with a tapered neckline. */
final class FightPortrait {
    static float[] pose(int kind) {
        float[] p=new float[45];
        p[40]=-.95f; p[42]=-.50f; p[37]=-.6f; p[2]=p[3]=.9f;
        if(kind==1) { p[26]=1; p[39]=.20f; }
        if(kind==2) { p[12]=p[13]=1; p[40]=-.4f; p[39]=-.3f; }
        return p;
    }
    static Bitmap head(Bitmap portrait) {
        int[] pixels=new int[256*222];
        portrait.getPixels(pixels,0,256,128,0,256,222);
        for(int y=155;y<222;y++) {
            for(int x=0;x<256;x++) {
                float edge=Math.min(222-y,Math.max(31,104-2.1f*(y-155))-Math.abs(x-132));
                int i=y*256+x;
                int a=(int)((pixels[i]>>>24)*Math.min(1,Math.max(0,edge/6)));
                pixels[i]=(a<<24)|(pixels[i]&0xffffff);
            }
        }
        return Bitmap.createBitmap(pixels,256,222,Bitmap.Config.ARGB_8888);
    }
    private FightPortrait() {}
}
