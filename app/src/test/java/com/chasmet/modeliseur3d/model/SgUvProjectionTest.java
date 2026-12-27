package com.chasmet.modeliseur3d.model;

public class SgUvProjectionTest {
    private static void check(boolean valid){if(!valid)throw new AssertionError();}
    @org.junit.Test public void aSideTriangleCannotStretchTheFrontPhoto(){
        int[] indices={0,1,2};
        float[] side={1,0,0,1,1,0,1,0,1};
        check(SgUvProjection.choose(0,side,indices,0,true)==2);
        check(SgUvProjection.choose(1,side,indices,0,false)==2);
        float[] forehead={0,0,1,1,0,1,0,1,1};
        check(SgUvProjection.choose(0,forehead,indices,0,true)==0);
        check(SgUvProjection.choose(2,forehead,indices,0,true)==1);
        check(SgUvProjection.choose(1,forehead,indices,0,false)==1);
        float[] temple={1,0,0,1,1,0,.8f,0,1};
        check(SgUvProjection.choose(0,temple,indices,0,true)==2);
        check(SgUvProjection.frontal(0f)==0f);
        check(SgUvProjection.frontal(.25f)>.1f&&SgUvProjection.frontal(.25f)<.9f);
        check(SgUvProjection.frontal(.99f)==1f);
    }

    @org.junit.Test public void opaqueFabricDoesNotBleachOnTheBack(){
        int w=240,h=400;
        int[] px=new int[w*h];
        for(int y=3;y<h-5;y++)for(int x=0;x<w;x++){
            boolean inside=y<55?Math.abs(x-120)<21:y<300?Math.abs(x-120)<70:
                    Math.abs(x-90)<16||Math.abs(x-150)<16;
            if(inside)px[y*w+x]=0xffccbcad;
        }
        SgHiddenPalette a=SgHiddenPalette.forTripoSg(px,w,h);
        check(a!=null);
        for(int i=1;i<100;i++){
            int c=a.color(.3f,i*.01f,-1,0xffa4a4a4,1);
            check((c>>>16&255)<=204&&(c>>>8&255)<=188&&(c&255)<=173);
        }
    }
}
