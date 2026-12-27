package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.nio.file.Files;
import java.util.Random;
import org.junit.*;
import static org.junit.Assert.*;

public class SgReuseTest {
    private File dir;
    private static final long MIB=1024L*1024;
    private static final int[] pixels={0xff0000ff,0xffffffff,0xffff0000,0xff00ff00};
    private SgCheckpoint checkpoint(int grid){return new SgCheckpoint(dir,pixels,2,2,grid,"pack-v3");}
    @Before public void init()throws IOException{dir=Files.createTempDirectory("sg-fast").toFile();}
    @After public void cleanup(){SgCheckpoint.clear(dir);assertTrue(dir.delete());}
    @Test public void onlyShareCompatibleFinalFlow(){
        float[] x=new float[2048*64];x[1234]=1.75f;
        for(int grid:new int[]{64,128}){
            SgCheckpoint point=checkpoint(grid),other=checkpoint(grid==64?128:64);
            assertTrue(point.save(0,49,x));
            assertNull(other.completedSibling());
            assertTrue(point.save(1,50,x));
            assertNull(other.completedSibling());
            assertTrue(point.save(0,50,x));
            assertNull(other.read());
            assertArrayEquals(x,other.completedSibling().latent,0f);
            assertNull(checkpoint(48).completedSibling());
            int[] changed=pixels.clone();changed[0]^=1;
            assertNull(new SgCheckpoint(dir,changed,2,2,grid==64?128:64,"pack-v3").completedSibling());
            assertNull(new SgCheckpoint(dir,pixels,2,2,grid==64?128:64,"new-pack").completedSibling());
        }
    }
    @Test public void cachedFieldExactAndDisposable()throws IOException{
        float[] x=new float[2048*64];
        for(int n:new int[]{48,64,128}){
            SgFieldCache cache=new SgFieldCache(dir,x,n,"v3");
            Sf3dDetailField field=new Sf3dDetailField(n,false);
            Random rng=new Random(42);
            for(int i=0;i<field.density.length;i++)field.density[i]=rng.nextFloat()*20f;
            assertTrue(cache.save(field));
            Sf3dDetailField restored=cache.read();
            assertNotNull(restored);
            assertArrayEquals(field.density,restored.density,0f);
            assertNull(new SgFieldCache(dir,x,n,"different").read());
            assertNull(new SgFieldCache(dir,x,n==64?128:64,"v3").read());
            float[] other=x.clone();other[1]=Math.nextUp(0f);
            assertNull(new SgFieldCache(dir,other,n,"v3").read());
            field.density[5]=Float.NaN;
            assertFalse(cache.save(field));
            assertNotNull(cache.read());
            assertEquals(1,dir.listFiles().length);
            try(RandomAccessFile r=new RandomAccessFile(dir.listFiles()[0],"rw")){
                r.seek(4096);int b=r.read();r.seek(4096);r.writeByte(b^1);
                assertNull(cache.read());
                r.setLength(133);assertNull(cache.read());
            }
            SgCheckpoint.clear(dir);assertNull(cache.read());
        }
    }
    @Test public void insufficientRamKeepsSequentialExecution(){
        assertFalse(SgMemory.canPair(2048,2048*MIB,512*MIB,false));
        assertFalse(SgMemory.canPair(2048,4096*MIB,256*MIB,true));
        assertFalse(SgMemory.canPair(1024,0,0,false));
        assertFalse(SgMemory.canPair(1024,100*MIB,256*MIB,false));
        assertTrue(SgMemory.canPair(2048,4096*MIB,256*MIB,false));
        assertTrue(SgMemory.canPair(1024,2048*MIB,512*MIB,false));
    }
}
