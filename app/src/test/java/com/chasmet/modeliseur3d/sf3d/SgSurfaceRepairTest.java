package com.chasmet.modeliseur3d.sf3d;

import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class SgSurfaceRepairTest {
    private static int at(int x,int y,int z){return (y*64+x)*64+z;}
    private static SgSilhouette.Mask mask(){
        int[] pixels=new int[96*96];
        for(int y=0;y<96;y++)for(int x=29;x<67;x++)
            if(y<74||x<44||x>=52)pixels[y*96+x]=0xff333333;
        return SgSilhouette.prepare(pixels,96,96,new SgInput.Bounds(0,0,96,96));
    }
    private static float[] field(){
        float[] d=new float[64*64*64];
        for(int y=4;y<60;y++)for(int x=22;x<42;x++){
            if(y<16&&x>=30&&x<34)continue;
            if(y>=20&&y<=24&&x<24)continue;
            for(int z=29;z<=33;z++)d[at(x,y,z)]=12;
        }
        return d;
    }
    @Test public void repairFollowsLocalDepthAndKeepsLegGap(){
        float[] d=field(),before=d.clone();
        assertTrue(SgSurface.repair(d,64,mask(),()->{}));
        assertTrue(d[at(22,22,31)]>10);
        for(int z=0;z<64;z++){
            assertEquals(0f,d[at(31,9,z)],0);
            if(z<26||z>36)assertEquals(0f,d[at(22,22,z)],0);
        }
        for(int i=0;i<d.length;i++)if(before[i]>10)assertEquals(before[i],d[i],0);
    }
    @Test public void smallDepthCrackIsBridgedButRemoteLayerIsNot(){
        float[] d=field();
        d[at(21,27,37)]=11;
        d[at(21,41,46)]=11;
        assertTrue(SgSurface.repair(d,64,mask(),()->{}));
        assertTrue(d[at(21,27,35)]>10&&d[at(22,27,35)]>10);
        assertEquals(0f,d[at(22,41,39)],0);
        assertEquals(0f,d[at(21,41,39)],0);
    }
    @Test public void unregisteredMaskLeavesFieldAlone(){
        float[] d=field(),before=d.clone();
        int[] pixels=new int[96*96];
        for(int y=0;y<96;y++)for(int x=5;x<22;x++)pixels[y*96+x]=0xff333333;
        SgSilhouette.Mask m=SgSilhouette.prepare(pixels,96,96,new SgInput.Bounds(0,0,96,96));
        assertTrue(!SgSurface.repair(d,64,m,()->{}));
        assertTrue(java.util.Arrays.equals(d,before));
    }
    @Test(expected=CancellationException.class) public void rejectsCancelledRepair(){
        SgSurface.repair(field(),64,mask(),()->{throw new CancellationException();});
    }
}
