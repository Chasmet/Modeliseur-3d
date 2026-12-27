package com.chasmet.modeliseur3d.sf3d;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import org.junit.*;
import static org.junit.Assert.*;

public class SgCheckpointTest {
    private File dir;
    private static final int[] PHOTO={0xffffffff,0xffffff00,0x9900ff00,0x11000000};
    private SgCheckpoint cache(int grid){return new SgCheckpoint(dir,PHOTO,2,2,grid,"version");}
    @Before public void init()throws IOException{dir=Files.createTempDirectory("sg-resume-test").toFile();}
    @After public void cleanup(){SgCheckpoint.clear(dir);assertTrue(dir.delete());}

    @Test public void resumeProducesBitIdenticalLatent(){
        for(int grid:new int[]{48,64,128}){
            SgCheckpoint point=cache(grid);
            int steps=SgFlow.steps(grid),n=SgFlow.tokens(grid)*64;
            Random random=new Random(43);
            float[] x=new float[n],u=new float[n],v=new float[n];
            for(int i=0;i<n;i++){x[i]=(float)random.nextGaussian();u[i]=random.nextFloat();v[i]=random.nextFloat();}
            int mid=steps/2;
            for(int i=0;i<mid;i++)SgFlow.advance(x,u,v,i,steps);
            assertTrue(point.save(1,mid,x));
            SgCheckpoint.State old=cache(grid).read();assertNotNull(old);
            assertEquals(mid,old.completed);assertEquals(1,old.attempt);
            for(int i=mid;i<steps;i++){
                SgFlow.advance(x,u,v,i,steps);SgFlow.advance(old.latent,u,v,i,steps);
            }
            assertArrayEquals(x,old.latent,0f);
            assertTrue(point.save(1,steps,x));
            assertEquals(steps,cache(grid).read().completed);
            SgCheckpoint.clear(dir);assertNull(point.read());
        }
    }

    @Test public void refusesStaleOrDamagedCache()throws IOException{
        float[] x=new float[1024*64];SgCheckpoint point=cache(64);
        assertTrue(point.save(0,2,x));
        assertNull(cache(128).read());assertNull(cache(48).read());
        assertNull(new SgCheckpoint(dir,PHOTO,2,2,64,"new model").read());
        int[] changed=PHOTO.clone();changed[0]^=1;
        assertNull(new SgCheckpoint(dir,changed,2,2,64,"version").read());
        assertNull(new SgCheckpoint(dir,PHOTO,1,4,64,"version").read());
        x[0]=Float.NaN;assertFalse(point.save(1,3,x));assertNotNull(point.read());
        try(RandomAccessFile f=new RandomAccessFile(dir.listFiles()[0],"rw")){
            f.seek(96);f.writeByte(5);assertNull(point.read());
            f.setLength(28);assertNull(point.read());
        }
    }
    @Test public void progressAfterEveryPossibleRestart(){
        for(int steps:new int[]{SgFlow.steps(64),24,50})for(int first=0;first<=steps;first++){
            Sf3dProgress p=new Sf3dProgress(0,new long[13],Sf3dProgress.SG_STAGES);
            long now=0;
            for(int i=1;i<=2;i++){p.begin(i,++now);p.units(1,1,++now);}
            if(first>0)p.resumed(++now);
            int previous=-1,percent=p.percent();
            for(int step=first;step<steps;step++){
                int q=step*4/steps,a=(q*steps+3)/4,b=((q+1)*steps+3)/4;
                if(q!=previous){p.begin(3+q,++now);previous=q;}
                for(int n=1;n<=SgFlow.units(step,step+1,steps);n++){
                    p.units(SgFlow.units(a,step,steps)+n,SgFlow.units(a,b,steps),++now);
                    assertTrue(p.percent()>=percent);
                    percent=p.percent();
                }
            }
            for(int stage=7;stage<12;stage++){p.begin(stage,++now);p.units(1,1,++now);}
            p.begin(12,++now);assertTrue(p.percent()<100);
            p.committed(++now);assertEquals(100,p.percent());
        }
    }
    @Test public void rejectsImpossibleState(){
        SgCheckpoint checkpoint=cache(48);float[] x=new float[1024*64];
        assertFalse(checkpoint.save(0,0,x));assertFalse(checkpoint.save(2,1,x));
        assertFalse(checkpoint.save(0,SgFlow.steps(48)+1,x));assertFalse(checkpoint.save(0,2,new float[64]));
        assertNull(checkpoint.read());
    }
}
