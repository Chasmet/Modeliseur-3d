package com.chasmet.modeliseur3d.model;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import static org.junit.Assert.*;

public class TripoFaceReliefTest {
    private static void point(float[] p,int i,float x,float y,float z) {
        p[3*i]=x;p[3*i+1]=y;p[3*i+2]=z;
    }
    private static float[] points() {
        float[] p=new float[468*3];
        point(p,33,.25f,.37f,0);point(p,263,.75f,.37f,0);
        point(p,234,.09f,.48f,0);point(p,454,.91f,.48f,0);
        point(p,10,.5f,.08f,0);point(p,152,.5f,.92f,0);
        point(p,1,.5f,.5f,.22f);
        return p;
    }
    private static byte[] triangles() {
        ByteBuffer data=ByteBuffer.allocate(898*6);
        int[] ring={10,454,152,234};
        for(int i=0;i<898;i++) data.putShort((short)1).putShort((short)ring[i%4]).putShort((short)ring[(i+1)%4]);
        return data.array();
    }
    @Test public void frontalSurfaceMovesOnlyVisibleZAndRespectsCap(){
        TripoFaceRelief face=TripoFaceRelief.create(points(),triangles());assertNotNull(face);
        int side=41,n=side*side;
        float[] p=new float[3*n*2],uv=new float[2*n*2];
        Arrays.fill(uv,-1);
        int[] ids=new int[6*(side-1)*(side-1)];int at=0;
        for(int y=0;y<side;y++)for(int x=0;x<side;x++){
            int i=y*side+x;float u=x/40f,v=y/40f;
            point(p,i,u,v,0);point(p,i+n,u,v,-1);
            uv[2*i]=u;uv[2*i+1]=v;
            if(x<40&&y<40)for(int k:new int[]{0,1,side,1,side+1,side})ids[at++]=i+k;
        }
        float[] old=p.clone();
        assertFalse(face.fit(p,ids,uv,1,0));assertArrayEquals(old,p,0);
        assertTrue(face.fit(p,ids,uv,1,.7f));
        assertTrue(p[3*(n/2)+2]>.025f);
        for(int i=0;i<2*n;i++){
            assertEquals(old[3*i],p[3*i],0);assertEquals(old[3*i+1],p[3*i+1],0);
            if(i>=n||i%side==0)assertEquals(old[3*i+2],p[3*i+2],0);
            assertTrue(Math.abs(p[3*i+2]-old[3*i+2])<=.22f*.82f*.7f+1e-6f);
        }
    }
    @Test public void invalidPredictionsAndCorruptTopologyAreRejected(){
        float[] bad=points();bad[0]=Float.NaN;
        assertNull(TripoFaceRelief.create(bad,triangles()));
        bad=points();bad[3]=.1f;
        assertNull(TripoFaceRelief.create(bad,triangles()));
        assertNull(TripoFaceRelief.create(points(),new byte[2]));
        byte[] corrupt=triangles();corrupt[0]=127;
        assertNull(TripoFaceRelief.create(points(),corrupt));
    }
    @Test public void cancellationIsNotConvertedToAFallback(){
        Thread.currentThread().interrupt();
        try {TripoFaceRelief.create(points(),triangles());fail();}
        catch(CancellationException expected){assertTrue(Thread.currentThread().isInterrupted());}
        finally{Thread.interrupted();}
    }
    @Test public void filteringKeepsThinStructuresAndEmptyBoundaries(){
        int w=11,h=9,d=7;
        float[] a=new float[w*h*d];
        for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++)for(int z=1;z<d-1;z++)
            a[(y*w+x)*d+z]=x==4&&y!=5?.63f:.37f;
        float[] old=a.clone();
        TripoAdaptiveMesher.filter(a,w,h,d);
        for(int i=0;i<a.length;i++){
            assertEquals(old[i]>=.5f,a[i]>=.5f);
            if(old[i]==0)assertEquals(0,a[i],0);
        }
        assertFalse(Arrays.equals(old,a));
    }
}
