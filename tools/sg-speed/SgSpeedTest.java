package com.chasmet.modeliseur3d.sf3d;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.chasmet.modeliseur3d.model.LocalImagePreparation;
import com.chasmet.modeliseur3d.model.OfflineImageVolume;
import com.chasmet.modeliseur3d.model.TripoSREngine;
import java.io.File;
import java.io.PrintStream;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/**
 * GitHub CPU test only. Compare the first two diffusion steps before the VAE,
 * not finished meshes. No photos, digests, tensors or checkpoints in the log.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SgSpeedTest {
    private static final int GRID=64, THREADS=4;
    private static final class Boundary extends CancellationException {}
    // Reflect the actual host JVM clock to avoid the paused Android clock.
    private static long now(){try{return ((Long)System.class.getMethod("nanoTime").invoke(null))/1000000L;}catch(Exception e){throw new AssertionError(e);}}

    private static final class Timer implements Sf3dNativeEngine.Progress {
        final int target;
        boolean resumed;
        int stage=-1,last;
        long start=-1,end=-1;
        Timer(int step){target=step*43;last=target-43;}
        public void begin(int id){
            stage=id;
            if(id==3){
                assertEquals(-1L,start);
                start=now();
            }
            if(id>3)fail("Missed the checkpoint boundary");
        }
        public void units(int n,int d){
            if(stage!=3)return;
            assertTrue("Unexpected diffusion progress",d>43 && n>=last && n<=target);
            last=n;
            if(n==target){
                end=now();
                throw new Boundary();
            }
        }
        public void resumed(){resumed=true;}
        public void check(){if(Thread.currentThread().isInterrupted())throw new CancellationException();}
        public void note(String text){}
    }

    private static final class Sample {
        final float[] latent;
        final long duration;
        Sample(float[] latent,long duration){this.latent=latent;this.duration=duration;}
    }

    private static Sample measure(Context app, SgPack pack, Bitmap image, File output,
                                   SgCheckpoint checkpoint, boolean paired, int step,
                                   PrintStream log) throws Exception {
        Timer clock=new Timer(step);
        var options=new Sf3dNativeEngine.Options(GRID,THREADS,true,false,true,.8f,1f);
        String label=paired?"paired":"reference";
        long start=now();
        try {
            if(paired){
                new SgNativeEngine(pack,options,clock,true,true)
                        .generate(app,image,image,null,output,null);
            }else{
                new SgReferenceEngine(pack,options,clock,true)
                        .generate(app,image,image,null,output,null);
            }
            fail("Expected the test to stop after saving the requested step");
        }catch(Boundary expected){
            assertFalse("No GLB should be written by a partial benchmark",output.exists());
        }
        assertEquals(step>1,clock.resumed);
        assertTrue("Host time must advance",clock.start>=0 && clock.end>clock.start);
        SgCheckpoint.State state=checkpoint.read();
        assertNotNull("Checkpoint missing or unreadable",state);
        assertEquals(step,state.completed);
        assertEquals(0,state.attempt);
        assertEquals(2048*64,state.latent.length);
        long duration=clock.end-clock.start;
        log.printf(Locale.ROOT,"SG_STEP engine=%s step=%d diffusion_ms=%d setup_ms=%d resumed=%b%n",
                label,step,duration,clock.start-start,clock.resumed);
        return new Sample(state.latent,duration);
    }

    @Test public void exactPairedDiffusionAndResume() throws Exception {
        Context app=RuntimeEnvironment.getApplication();
        File root=new File(System.getenv("SG_QA_ROOT"));
        File output=new File(root,"unexpected.glb");
        int sample=Integer.parseInt(System.getenv("SAMPLE"));
        assertTrue(sample>=1 && sample<=5);
        assertEquals(2048,SgFlow.tokens(GRID));
        assertEquals(50,SgFlow.steps(GRID));
        SgPack pack=new SgPack(root);
        SgCheckpoint.clear(app.getCacheDir());
        try(PrintStream log=new PrintStream(new File(root,"metrics.txt"),"UTF-8")){
            log.printf(Locale.ROOT,"SG_START sample=%d tokens=2048 steps=50 grid=64 seed=42 threads=%d%n",sample,THREADS);
            pack.verify(new Sf3dPack.Progress(){
                public void update(String text){}
                public void check(){}
            });
            Bitmap source=BitmapFactory.decodeFile(new File(root,"input.webp").getAbsolutePath());
            assertNotNull("Input could not be decoded",source);
            try(OfflineImageVolume.Prepared cut=LocalImagePreparation.prepare(app,source,35,true,
                    new TripoSREngine.Progress(){
                        public void check(){}
                        public void update(String text){}
                    })){
                Bitmap image=cut.bitmap;
                int w=image.getWidth(),h=image.getHeight();
                int[] rgb=new int[w*h];
                image.getPixels(rgb,0,w,0,0,w,h);
                SgCheckpoint checkpoint=new SgCheckpoint(app.getCacheDir(),rgb,w,h,GRID,SgPack.QUALIFIED_DIGEST);
                float[] previous=null;
                for(int step=1;step<=2;step++){
                    // Counterbalance file cache and JIT order within each runner.
                    boolean firstPaired=(sample+step)%2==1;
                    Sample reference=null,paired=null;
                    for(int pass=0;pass<2;pass++){
                        boolean fast=pass==0?firstPaired:!firstPaired;
                        SgCheckpoint.clear(app.getCacheDir());
                        if(previous!=null)assertTrue(checkpoint.save(0,step-1,previous));
                        Sample value=measure(app,pack,image,output,checkpoint,fast,step,log);
                        if(fast)paired=value;else reference=value;
                    }
                    int differing=0;
                    for(int j=0;j<reference.latent.length;j++){
                        if(Float.floatToRawIntBits(reference.latent[j])!=Float.floatToRawIntBits(paired.latent[j]))differing++;
                    }
                    log.printf(Locale.ROOT,"SG_COMPARE sample=%d step=%d reference_ms=%d paired_ms=%d gain_pct=%.2f differing=%d count=%d%n",
                            sample,step,reference.duration,paired.duration,100.0*(1.0-(double)paired.duration/reference.duration),
                            differing,reference.latent.length);
                    log.flush();
                    assertEquals("Different floating-point values",0,differing);
                    previous=reference.latent;
                }
                log.println("SG_PASS first_two_steps_only=true reference_resume=true paired_resume=true");
            }finally{source.recycle();}
        }finally{
            SgCheckpoint.clear(app.getCacheDir());
            if(output.exists())output.delete();
        }
    }
}
