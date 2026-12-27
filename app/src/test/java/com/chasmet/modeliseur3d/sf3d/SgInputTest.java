package com.chasmet.modeliseur3d.sf3d;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public class SgInputTest {
    @Test public void whiteBackgroundKeepsWholeTallSubject(){
        int w=100,h=150;int[] p=new int[w*h];Arrays.fill(p,0xfffcfcfc);
        for(int y=3;y<147;y++)for(int x=25;x<75;x++)p[y*w+x]=0xffc7c0b9;
        SgInput.Bounds b=SgInput.bounds(p,w,h);
        assertTrue(b.top<=3);assertTrue(b.bottom>=147);assertTrue(b.width()<60);assertTrue(b.aspect()>2f);
    }
    @Test public void alphaHaloDoesNotExpandCrop(){
        int w=100,h=150;int[] p=new int[w*h];Arrays.fill(p,0x03001122);
        for(int y=15;y<135;y++)for(int x=25;x<75;x++)p[y*w+x]=0xff777777;
        SgInput.Bounds b=SgInput.bounds(p,w,h);
        assertTrue(b.left>=23&&b.right<=77);assertTrue(b.top<=15&&b.bottom>=135);
    }
    @Test public void coloredBackgroundIsNotMisclassifiedAsWhite(){
        int[] p=new int[100];Arrays.fill(p,0xff887766);assertEquals(10,SgInput.bounds(p,10,10).width());
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsEmptyMask(){SgInput.bounds(new int[100],10,10);}
}
