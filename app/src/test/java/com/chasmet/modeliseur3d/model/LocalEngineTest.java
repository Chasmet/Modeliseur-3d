package com.chasmet.modeliseur3d.model;

import org.junit.Test;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.Random;
import java.util.concurrent.*;
import static org.junit.Assert.*;

public class LocalEngineTest {
    @Test public void sampledPlanesMatchReferenceAcrossBatchAndRowBoundaries() {
        float[] scene=new float[3*40*64*64];
        Random rng=new Random(662);
        for(int i=0;i<scene.length;i++)scene[i]=rng.nextFloat()*2-1;
        float[] bounds={-1,-.855f,-.5f,.77f,.5f,1};
        int nx=13, ny=15, nz=17, batch=43;
        TripoGridSampler cached=new TripoGridSampler(scene,nx,ny,nz,bounds,batch);
        float[] expected=new float[120],actual=new float[120];
        for(int start=0;start<nx*ny*nz;start+=batch){
            int count=Math.min(batch,nx*ny*nz-start);
            FloatBuffer features=cached.sample(start,count);
            assertTrue(features.isDirect());
            assertEquals(120*count,features.remaining());
            for(int j=0;j<count;j++){
                int index=start+j;
                float x=bounds[0]+(bounds[3]-bounds[0])*(index/(ny*nz))/(nx-1);
                float y=bounds[1]+(bounds[4]-bounds[1])*(index/nz%ny)/(ny-1);
                float z=bounds[2]+(bounds[5]-bounds[2])*(index%nz)/(nz-1);
                TripoSREngine.samplePlane(scene,0,x,y,expected,0);
                TripoSREngine.samplePlane(scene,1,x,z,expected,40);
                TripoSREngine.samplePlane(scene,2,y,z,expected,80);
                features.get(actual);
                assertArrayEquals(expected,actual,0f);
            }
        }
    }

    @Test public void boundedSamplingPreservesAspectAndRespectsEachHeap() {
        for(int mb:new int[]{128,192,256,384,512,768,1024}){
            int max=LocalGridBudget.limit(mb*1048576L);
            int[] dimensions={320,160,240};
            LocalGridBudget.fit(dimensions,max);
            assertTrue(dimensions[0]*dimensions[1]*dimensions[2]<=max);
            assertEquals(.5,dimensions[1]/(double)dimensions[0],.01);
            assertEquals(.75,dimensions[2]/(double)dimensions[0],.01);
        }
        int[] small={72,48,100};
        LocalGridBudget.fit(small,1_000_000);
        assertArrayEquals(new int[]{72,48,100},small);
        TripoQualityOptions max=new TripoQualityOptions(1024,1,true,true,true);
        assertEquals(64,max.fusionResolution(0));
        assertEquals(96,max.fusionResolution(1));
        assertEquals(160,max.fusionResolution(2));
        assertEquals(112,TripoQualityOptions.defaults().fusionResolution(2));
    }

    @Test public void legacyCacheBytesRoundTripAcrossPartialBlocks() throws Exception {
        float[] f=new float[32771]; int[] c=new int[f.length];
        ByteArrayOutputStream old=new ByteArrayOutputStream(),now=new ByteArrayOutputStream();
        DataOutputStream legacy=new DataOutputStream(old), out=new DataOutputStream(now);
        for(int i=0;i<f.length;i++)legacy.writeFloat(f[i]=i*.07f-999f);
        for(int i=0;i<c.length;i++)legacy.writeInt(c[i]=0xFF123456+i);
        TripoCacheIO io=new TripoCacheIO();io.write(out,f);io.write(out,c);
        assertArrayEquals(old.toByteArray(),now.toByteArray());
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(old.toByteArray()));
        float[] ff=new float[f.length]; int[] cc=new int[c.length];
        io.read(in,ff);io.read(in,cc);
        assertArrayEquals(f,ff,0f);assertArrayEquals(c,cc);
        assertThrows(EOFException.class,()->io.read(in,cc));
    }

    @Test public void meshingLeavesCallerBoundaryUntouchedAndRejectsBadFields() {
        float[] values=new float[16*16*16];
        for(int y=4;y<12;y++)for(int x=4;x<12;x++)for(int z=4;z<12;z++)values[(y*16+x)*16+z]=.9f;
        MeshData a=OfflineHullMesher.buildField(values,16,16,16);
        values[0]=1;
        MeshData b=OfflineHullMesher.buildField(values,16,16,16);
        assertEquals(1f,values[0],0f);
        assertArrayEquals(a.getIndices(),b.getIndices());
        assertArrayEquals(a.getPositions(),b.getPositions(),0f);
        assertArrayEquals(a.getNormals(),b.getNormals(),0f);
        values[24]=Float.NaN;
        assertThrows(IllegalArgumentException.class,()->OfflineHullMesher.buildField(values,16,16,16));
    }

    @Test public void secondJobCanBeStoppedWhileWaitingForMemory() throws Exception {
        ExecutorService worker=Executors.newSingleThreadExecutor();
        CountDownLatch waiting=new CountDownLatch(1);
        try(LocalComputeSlot holder=LocalComputeSlot.acquire()){
            Future<Boolean> next=worker.submit(()->{
                waiting.countDown();
                try(LocalComputeSlot reserved=LocalComputeSlot.acquire()){return true;}
            });
            assertTrue(waiting.await(5,TimeUnit.SECONDS));
            assertTrue(LocalComputeSlot.inUse());
            assertTrue(next.cancel(true));
            worker.shutdown();
            assertTrue(worker.awaitTermination(5,TimeUnit.SECONDS));
        }finally{worker.shutdownNow();}
        assertFalse(LocalComputeSlot.inUse());
    }
}
