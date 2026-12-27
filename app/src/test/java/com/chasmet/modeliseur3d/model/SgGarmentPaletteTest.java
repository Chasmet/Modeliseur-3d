package com.chasmet.modeliseur3d.model;

import java.util.Arrays;

public class SgGarmentPaletteTest {
    private static final int W=240,H=416;
    private static final int BASE=0xffa4a4a4;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void fill(int[] pixels,int x,int y,int width,int height,int colour){
        for(int i=y;i<y+height;i++)Arrays.fill(pixels,W*i+x,W*i+x+width,colour);
    }

    @org.junit.Test public void clothesWrapWithoutCopyingFrontMotifs(){
        int[] a=new int[W*H];
        fill(a,100,8,40,52,0xffcf9055); // head
        fill(a,100,8,40,10,0xff302826);
        fill(a,56,60,128,220,0xff2144be); // blue overcoat
        fill(a,70,60,100,220,0xff804010); // contrasting lining
        fill(a,42,66,156,40,0xff2144be);
        fill(a,20,106,28,122,0xff16aa20); // detached sleeves
        fill(a,192,106,28,122,0xff16aa20);
        fill(a,74,280,34,128,0xff242424);
        fill(a,132,280,34,128,0xff242424);
        int[] b=a.clone();
        fill(a,110,32,3,3,0xff030303);
        fill(a,127,32,3,3,0xff030303);
        fill(b,115,32,3,3,0xff030303);
        fill(b,122,32,3,3,0xff030303);
        fill(a,105,130,10,40,0xffffef00);
        fill(b,120,130,10,40,0xffffef00);
        SgHiddenPalette first=SgHiddenPalette.forTripoSg(a,W,H);
        SgHiddenPalette second=SgHiddenPalette.forTripoSg(b,W,H);
        check(first!=null&&second!=null,"missing SG palette");
        for(int y=0;y<=128;y++)for(int x=0;x<=128;x++){
            int c=first.color(x/128f,y/128f,-1,BASE,1);
            check(c==second.color(x/128f,y/128f,-1,BASE,1),"copied front motif");
            check(c==first.color(1-x/128f,y/128f,-1,BASE,1),"asymmetric side colour");
            check(first.color(x/128f,y/128f,-1,BASE,0)==BASE,"zero texture weight");
        }
        int side=first.color(.24f,.38f,-1,BASE,1);
        int sleeve=first.color(.07f,.38f,-1,BASE,1);
        int hair=first.color(.5f,.07f,-1,BASE,1);
        check((side&255)>145,"outer blue coat lost");
        check((sleeve>>>8&255)>135,"sleeve colour bled into the coat");
        check((hair>>>16&255)<70,"skin projected onto the back of the head");
        check(SgHiddenPalette.create(a,W,H).color(.24f,.38f,-1,BASE,1)!=side,
              "SG extension must stay separate from the generic palette");
        int[] object=new int[W*H];
        fill(object,56,8,128,400,0xff109abd);
        check(SgHiddenPalette.create(object,W,H).color(.5f,.4f,-1,BASE,1)
                ==SgHiddenPalette.forTripoSg(object,W,H).color(.5f,.4f,-1,BASE,1),
                "rectangular object classified as an upright figure");
    }
}
