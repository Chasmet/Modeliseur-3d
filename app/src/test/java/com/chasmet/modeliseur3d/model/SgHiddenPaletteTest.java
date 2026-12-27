package com.chasmet.modeliseur3d.model;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

public class SgHiddenPaletteTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    @org.junit.Test public void tintIsMaskedAndDoesNotCopyDetails() {
        final int w=128,h=160;
        int[] a=new int[w*h];
        check(SgHiddenPalette.create(null,w,h)==null,"no pixels");
        check(SgHiddenPalette.create(new int[2],w,h)==null,"wrong buffer size");
        check(SgHiddenPalette.create(a,w,h)==null,"transparent");
        Arrays.fill(a,0xff808080);
        check(SgHiddenPalette.create(a,w,h)==null,"opaque photo without a mask");
        for(int i=40;i<50;i++)Arrays.fill(a,i*w+30,i*w+70,0);
        check(SgHiddenPalette.create(a,w,h)==null,"internal transparent holes are not a cutout");
        Arrays.fill(a,0);
        for(int y=4;y<156;y++)for(int x=12;x<116;x++)a[y*w+x]=y<56?0xffbe8258:y<100?0xff527894:0xff272e34;
        // Move two eye-like dots, a mouth and an emblem without changing a row's
        // chromatic proportions. None of their coordinates can reach the back.
        int[] b=a.clone();
        for(int y=18;y<25;y++)for(int x=0;x<8;x++){
            a[y*w+44+x]=a[y*w+76+x]=0xff060606;
            b[y*w+56+x]=b[y*w+64+x]=0xff060606;
        }
        for(int y=36;y<39;y++)for(int x=0;x<22;x++){
            a[y*w+53+x]=0xffaa3333;b[y*w+38+x]=0xffaa3333;
        }
        for(int y=65;y<93;y++)for(int x=0;x<9;x++){
            a[y*w+58+x]=0xff16c8ef;b[y*w+40+x]=0xff16c8ef;
        }
        var first=SgHiddenPalette.create(a,w,h);
        var second=SgHiddenPalette.create(b,w,h);
        check(first!=null&&second!=null,"missing palette");
        int base=0xffa4a4a4;
        for(int y=0;y<129;y++)for(int x=0;x<129;x++){
            int c=first.color(x/128f,y/128f,-.5f,base,1);
            check(c==second.color(x/128f,y/128f,-.5f,base,1),"motif or facial coordinates copied");
            check(c==first.color(1-x/128f,y/128f,-.5f,base,1),"asymmetric imprint");
            check((c>>>24)==255,"missing opacity");
            check(first.color(x/128f,y/128f,-.5f,base,0)==base,"weight zero");
        }
        check(first.color(.5f,.2f,-1,base,1)!=first.color(.5f,.8f,-1,base,1),"no clothing colour");
        Thread.currentThread().interrupt();
        try{SgHiddenPalette.create(a,w,h);throw new AssertionError("ignored cancellation");}
        catch(CancellationException expected){Thread.interrupted();}
        System.out.println("PASS missing mask, palette, 16641 motif invariance probes, opacity, cancellation");
    }
}
