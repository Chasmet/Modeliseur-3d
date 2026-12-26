package com.chasmet.modeliseur3d.sf3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class Sf3dThermalGuardTest {
    @Test public void normalAndModerateNeverStopAcrossStages(){
        long[] time={0};int[] level={0},samples={0};
        Sf3dThermalGuard guard=new Sf3dThermalGuard(()->{samples[0]++;return level[0];},
                ()->time[0],()->{},ms->fail("No thermal wait for moderate status"),
                paused->fail("No pause for moderate status"));
        for(int i=0;i<14;i++){
            level[0]=i%3; // none, light, moderate
            time[0]=5000L*i;
            guard.check();
            guard.check(); // no additional system sample within the interval
        }
        assertEquals(14,samples[0]);
    }

    @Test public void severeAndCriticalWaitThenResumeWithoutReset(){
        long[] time={1000};int[] level={4},sleeps={0};
        Sf3dProgress progress=new Sf3dProgress(0);
        progress.begin(3,500);progress.units(3,6,900);
        List<Boolean> states=new ArrayList<>();
        int original=progress.percent();
        Sf3dThermalGuard guard=new Sf3dThermalGuard(()->level[0],()->time[0],()->{},
                ms->{
                    time[0]+=ms;sleeps[0]++;
                    Sf3dProgress.Snapshot wait=progress.snapshot(time[0]);
                    assertTrue(wait.thermalPaused);
                    assertEquals(500,wait.stepElapsed);
                    assertEquals(-1,wait.remaining);assertEquals(-1,wait.stageEta);
                    level[0]--; // critical -> severe -> moderate, resumes only after that
                },paused->{states.add(paused);progress.thermalPause(paused,time[0]);});
        guard.check();
        assertEquals(2,sleeps[0]);
        assertEquals(Arrays.asList(true,false),states);
        assertEquals(original,progress.percent());
        assertFalse(progress.snapshot(time[0]).thermalPaused);
        assertEquals(500,progress.snapshot(time[0]).stepElapsed);
        progress.units(6,6,time[0]+300);
        assertTrue(progress.percent()>original);
    }

    @Test public void manualCancellationRemainsResponsiveDuringPause(){
        long[] time={0};boolean[] cancelled={false};
        List<Boolean> states=new ArrayList<>();
        Sf3dThermalGuard guard=new Sf3dThermalGuard(()->3,()->time[0],()->{
            if(cancelled[0])throw new CancellationException();
        },ms->{time[0]+=ms;cancelled[0]=true;},states::add);
        try{guard.check();fail("Cancellation should propagate");}
        catch(CancellationException expected){}
        assertEquals(Arrays.asList(true,false),states);
    }

    @Test public void interruptionDoesNotLeavePauseActive(){
        List<Boolean> states=new ArrayList<>();
        Sf3dThermalGuard guard=new Sf3dThermalGuard(()->3,()->0L,()->{},
                ms->{throw new InterruptedException();},states::add);
        try{guard.check();fail("Interrupted wait should cancel");}
        catch(CancellationException expected){assertTrue(Thread.currentThread().isInterrupted());}
        finally{Thread.interrupted();}
        assertEquals(Arrays.asList(true,false),states);
    }
}
