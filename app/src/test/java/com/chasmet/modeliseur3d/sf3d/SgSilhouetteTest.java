package com.chasmet.modeliseur3d.sf3d;

import java.util.Arrays;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class SgSilhouetteTest {
    private static final int W=74,H=130;
    // A front-view test mask with a head, shoulders, body, arms and two legs.
    private static boolean inside(int x,int y){
        int dx=Math.abs(x-W/2);
        return (y>=4&&y<24&&dx<=8)||(y>=24&&y<=71&&dx<=14)||
            (y>=25&&y<=58&&Math.abs(dx-(13+(y-25)/2))<=4)||
            (y>=70&&y<126&&Math.abs(dx-8)<=5);
    }
    private static SgSilhouette.Mask mask(boolean white){
        int[] pixels=new int[W*H];
        if(white)Arrays.fill(pixels,0xfffcfcfc);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)if(inside(x,y))pixels[y*W+x]=0xff452531;
        return SgSilhouette.prepare(pixels,W,H,SgInput.bounds(pixels,W,H));
    }
    private static SgSilhouette.Report sample(SgSilhouette.Mask source,boolean arms,boolean detached,float width,Runnable cancel){
        float[] p=new float[3*(W+1)*(H+1)];int[] f=new int[6*W*H];int n=0;
        for(int y=0;y<=H;y++)for(int x=0;x<=W;x++){
            int a=y*(W+1)+x;p[3*a]=(x-27)*width;p[3*a+1]=65-y;
            if(y==H||x==W||!inside(x,y))continue;
            if(!arms&&Math.abs(x-W/2)>14)continue;
            if(detached&&y>=22&&y<24)continue;
            f[n++]=a;f[n++]=a+1;f[n++]=a+1+W;
            f[n++]=a+1+W;f[n++]=a+2+W;f[n++]=a+1;
        }
        return SgSilhouette.evaluate(p,Arrays.copyOf(f,n),source,cancel);
    }
    @Test public void acceptsCoherentSilhouetteWithModestDeviation(){
        for(boolean white:new boolean[]{false,true}){
            SgSilhouette.Report r=sample(mask(white),true,false,.93f,()->{});
            assertTrue(r.measured);assertTrue(r.iou>.75f);assertFalse(r.rejected());
        }
    }
    @Test public void catchesMissingArmsEvenWithHigherOverallOverlap(){
        SgSilhouette.Report r=sample(mask(false),false,false,1,()->{});
        assertTrue(r.iou>.50f);assertTrue(r.rejected());
    }
    @Test public void rejectsDetachedHead(){
        SgSilhouette.Report r=sample(mask(false),true,true,1,()->{});
        assertTrue(r.top<.2f);assertTrue(r.rejected());
    }
    @Test public void ignoresUnreliableOpaqueBackdrop(){
        int[] p=new int[W*H];Arrays.fill(p,0xff445566);
        SgSilhouette.Mask m=SgSilhouette.prepare(p,W,H,SgInput.bounds(p,W,H));
        assertNull(m);SgSilhouette.Report r=sample(m,true,false,1,()->{});
        assertFalse(r.measured);assertFalse(r.rejected());
    }
    @Test(expected=CancellationException.class) public void respectsCancel(){
        sample(mask(false),true,false,1,()->{throw new CancellationException();});
    }
}
