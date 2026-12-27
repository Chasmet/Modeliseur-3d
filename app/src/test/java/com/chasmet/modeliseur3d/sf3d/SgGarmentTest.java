package com.chasmet.modeliseur3d.sf3d;

import java.util.Arrays;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class SgGarmentTest {
    private static int at(int x,int y,int z){return (y*64+x)*64+z;}
    // Two legs, a compact torso, and an SG-predicted thin back panel
    // below the normal extraction level. The panel steps away from
    // the legs in depth as it descends.
    private static float[] field(){
        float[] d=new float[64*64*64];
        Arrays.fill(d,-2.25f);
        for(int y=2;y<=61;y++)for(int x=23;x<=40;x++){
            if(y>=30||x>=25&&x<=28||x>=35&&x<=38){
                for(int z=29;z<=34;z++)d[at(x,y,z)]=16;
            }
            if(y>=12&&y<30){
                int z=28-(29-y)/5;
                d[at(x,y,z)]=9;
                d[at(x,y,z-1)]=6;
            }
        }
        return d;
    }
    private static SgSilhouette.Mask mask(){
        int[] pixels=new int[96*96];
        for(int y=0;y<96;y++)for(int x=33;x<63;x++)
            if(y<79||x<=42||x>=53)pixels[y*96+x]=0xff333333;
        return SgSilhouette.prepare(pixels,96,96,new SgInput.Bounds(0,0,96,96));
    }
    @Test public void weakPredictionFollowsCurvedLayerAndKeepsLegGap(){
        float[] d=field(),before=d.clone(),out=d.clone();
        assertTrue(SgGarment.recover(d,out,64,mask(),()->{}));
        assertTrue(Arrays.equals(before,d));
        assertTrue(out[at(31,13,25)]>10);
        assertTrue(out[at(31,23,27)]>10);
        // No guessed depth at the front of the legs.
        assertTrue(out[at(31,13,31)]<10);
        for(int z=0;z<64;z++)assertTrue(out[at(31,8,z)]<10);
        for(int i=0;i<d.length;i++)if(d[i]>=10)assertTrue(out[i]>=10);
    }
    @Test public void silhouetteAloneCannotCreateVolume(){
        float[] d=field();
        for(int i=0;i<d.length;i++)if(d[i]<10)d[i]=-2.25f;
        float[] out=d.clone();
        assertTrue(!SgGarment.recover(d,out,64,mask(),()->{}));
        assertTrue(Arrays.equals(out,d));
    }
    @Test public void neverExtendsAcrossUnobservedBackground(){
        float[] d=field();
        d[at(20,25,30)]=8;
        float[] out=d.clone();
        assertTrue(SgGarment.recover(d,out,64,mask(),()->{}));
        assertEquals(8f,out[at(20,25,30)],0f);
        assertTrue(!SgGarment.recover(d,out,64,null,()->{}));
    }
    @Test(expected=CancellationException.class) public void rejectsCancelledEvaluation(){
        float[] d=field();
        SgGarment.recover(d,d.clone(),64,mask(),()->{throw new CancellationException();});
    }
}
