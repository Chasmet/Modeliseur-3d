package com.chasmet.modeliseur3d.model;

import org.junit.Test;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import static org.junit.Assert.*;

public class TripoHeadTextureTest {
    private static final int SIZE=129;
    private static final int LEFT=0xff805940, RIGHT=0xffb88f6d;
    private static final int NEURAL=0xff657783, VISIBLE=0xffdec127;

    private static int[] portrait(){
        int[] p=new int[SIZE*SIZE];
        for(int i=0;i<p.length;i++) p[i]=(i%SIZE)<64?LEFT:RIGHT;
        return p;
    }
    private static TripoHeadTexture estimate(int[] p){
        return TripoHeadTexture.estimate(p,SIZE,SIZE,64,64,54,54,1);
    }

    @Test public void visibleFaceNapeClothingAndDarkHairArePreserved(){
        TripoHeadTexture t=estimate(portrait());
        assertNotNull(t);
        assertEquals(VISIBLE,t.shade(.40f,.02f,.88f,NEURAL,VISIBLE,1));
        assertEquals(VISIBLE,t.shade(.10f,-.79f,.80f,NEURAL,VISIBLE,1));
        assertEquals(NEURAL,t.shade(.45f,-1.30f,-.55f,NEURAL,0,0));
        assertEquals(NEURAL,t.shade(1.7f,0,0,NEURAL,0,0));
        assertEquals(0xff090806,t.shade(.92f,.27f,.10f,0xff090806,0,0));
        int pit=0xff130c0a;
        assertTrue((t.shade(-.86f,-.70f,-.43f,pit,0,0)&255)>(pit&255));
        assertEquals(pit,t.shade(-.86f,-1.4f,-.43f,pit,0,0));
    }

    @Test public void eyeAndMouthPixelsCannotBeCopiedToTheProfileOrBack(){
        int[] p=portrait();
        TripoHeadTexture a=estimate(p);
        for(int y=54;y<=74;y++) Arrays.fill(p,y*SIZE+12,y*SIZE+116,0xffff0000);
        for(int y=75;y<=117;y++) Arrays.fill(p,y*SIZE+34,y*SIZE+94,0xff00ff00);
        TripoHeadTexture b=estimate(p);
        assertNotNull(b);
        for(int z=-10;z<=4;z++)for(int x=-10;x<=10;x++){
            assertEquals(a.shade(x*.1f,.02f,z*.1f,NEURAL,0,0),b.shade(x*.1f,.02f,z*.1f,NEURAL,0,0));
        }
        int left=a.shade(-1,.03f,0,NEURAL,0,0),right=a.shade(1,.03f,0,NEURAL,0,0);
        assertTrue(((left>>16)&255)>((NEURAL>>16)&255));
        assertTrue(((right>>16)&255)>((left>>16)&255));
    }

    @Test public void robustPatchAndLocalReliefRespectCoverage(){
        int[] p=portrait();
        TripoHeadTexture clean=estimate(p);
        for(int i=0;i<p.length;i+=7)p[i]=0x00ffffff;
        for(int i=0;i<p.length;i+=13)p[i]=0xffff00ff;
        TripoHeadTexture t=estimate(p);
        assertEquals(clean.shade(.88f,.1f,.12f,NEURAL,0,0),t.shade(.88f,.1f,.12f,NEURAL,0,0));
        assertEquals(RIGHT,t.ear(RIGHT,-.02f,0,-.18f,.08f));
        assertTrue((t.ear(RIGHT,-.02f,1,-.18f,.08f)&255)<(RIGHT&255));
        assertTrue((t.ear(RIGHT,.115f,1,.04f,.08f)&255)>(RIGHT&255));
        // The highlight ends before the anterior opening of the ear.
        assertEquals(RIGHT,t.ear(RIGHT,.115f,1,-.18f,.22f));
        assertNull(estimate(new int[SIZE*SIZE]));
        assertNull(TripoHeadTexture.estimate(p,SIZE,SIZE,64,64,54,54,0));
    }

    @Test public void silhouetteDoesNotStretchSourcePixelsAroundTheSkull(){
        TripoHeadTexture t=estimate(portrait());
        // The visibility test may differ by one texel between neighbouring UV islands.
        for(int side:new int[]{-1,1}){
            int hidden=t.shade(side,.04f,0,NEURAL,0,0);
            int visible=t.shade(side,.04f,0,NEURAL,VISIBLE,1);
            for(int bit=0;bit<=16;bit+=8){
                int a=(hidden>>>bit)&255,b=(visible>>>bit)&255;
                assertTrue(Math.abs(a-b)<=1);
            }
        }
        assertEquals(t.shade(0,1.02f,0,NEURAL,0,0),t.shade(0,1.02f,0,NEURAL,VISIBLE,1));
    }

    @Test public void measuredFineTextureIsRepeatableAndBounded(){
        int[] pixels=portrait();
        for(int y=26;y<42;y++)for(int x=38;x<91;x++)
            pixels[y*SIZE+x]+=((x+3*y)%7-3)*0x020202;
        TripoHeadTexture smooth=estimate(portrait()),a=estimate(pixels),b=estimate(pixels);
        int changed=0;
        for(int i=-40;i<=40;i++){
            float y=i*.01f;
            int color=a.shade(.98f,y,.02f,NEURAL,0,0);
            assertEquals(color,b.shade(.98f,y,.02f,NEURAL,0,0));
            int delta=Math.abs((color&255)-(smooth.shade(.98f,y,.02f,NEURAL,0,0)&255));
            assertTrue(delta<20);
            if(delta>0)changed++;
        }
        assertTrue(changed>12);
    }

    @Test public void cancellationIsRespected(){
        Thread.currentThread().interrupt();
        try { estimate(portrait()); fail(); }
        catch(CancellationException expected){ }
        finally { Thread.interrupted(); }
    }
}
