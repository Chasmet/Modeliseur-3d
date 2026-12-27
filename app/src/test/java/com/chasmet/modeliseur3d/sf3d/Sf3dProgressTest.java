package com.chasmet.modeliseur3d.sf3d;

import org.junit.Test;
import static org.junit.Assert.*;

public class Sf3dProgressTest {
    @Test public void showsTheActualPlanAndNeverInventsUnits(){
        Sf3dProgress p=new Sf3dProgress(0);
        p.phase("Détourage IS-Net",10);
        p.begin(7,100);
        assertEquals(58,p.percent());
        assertFalse(p.snapshot(200).taskLabel().contains("0 %"));
        assertTrue(p.snapshot(200).phase.isEmpty());
        p.phase("Plan 1/3",300);
        assertEquals(60000,p.snapshot(60300).silent);
        assertEquals(58,p.percent());
        int previous=580;
        for(int i=1;i<=75;i++){
            p.units(i,75,61000+i);
            Sf3dProgress.Snapshot v=p.snapshot(61000+i);
            assertEquals(i,v.done);assertEquals(75,v.total);
            assertTrue(v.permille>=previous&&v.permille<=640);
            assertEquals(0,v.silent);
            previous=v.permille;
        }
        assertEquals(64,p.percent());
        assertEquals(100,p.stagePercent());
        assertEquals(-1,p.snapshot(122000).remaining);
    }

    @Test public void acceptsOnlyFullNonResumedRunsForTimingHistory(){
        long[] history=new long[13];
        java.util.Arrays.fill(history,2000);
        Sf3dProgress p=new Sf3dProgress(10,history);
        history[0]=0;
        assertEquals(26000,p.snapshot(10).remaining);
        assertEquals(-1,p.snapshot(60100).remaining);
        for(int i=0;i<12;i++){
            p.begin(i,i*1000+10);p.units(1,1,i*1000+900);
        }
        p.begin(12,12010);
        assertEquals(97,p.percent());assertNull(p.successfulDurations());
        p.committed(13010);
        assertEquals(100,p.percent());assertEquals(1000,p.successfulDurations()[12]);
        for(int jump:new int[]{7,8}){
            Sf3dProgress retry=new Sf3dProgress(0,p.successfulDurations());
            retry.resumed(10);
            assertEquals(-1,retry.snapshot(11).remaining);
            for(int i=jump;i<=12;i++)retry.begin(i,i*10);
            retry.committed(200);
            assertEquals(100,retry.percent());assertNull(retry.successfulDurations());
        }
    }

    @Test public void sgWeightsReflectRealPassesAndFinishAtCommit(){
        for(int grid:new int[]{48,64,128}){
            Sf3dProgress p=new Sf3dProgress(0,new long[13],Sf3dProgress.SG_STAGES,grid);
            p.begin(3,10);assertEquals(8,p.percent());
            int n=SgFlow.steps(grid);
            for(int q=1;q<=4;q++){
                p.begin(3+q,10+q);
                int done=SgFlow.units(0,(q*n+3)/4,n),total=SgFlow.units(0,n,n);
                assertEquals(8+Math.round(80f*done/total),p.percent());
            }
            assertEquals(88,p.percent());
            p.begin(12,100);assertEquals(99,p.percent());
            p.committed(200);assertEquals(100,p.percent());
        }
    }
}
