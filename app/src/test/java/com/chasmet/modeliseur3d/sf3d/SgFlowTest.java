package com.chasmet.modeliseur3d.sf3d;

import org.junit.Test;
import static org.junit.Assert.*;
public class SgFlowTest {
    @Test public void scheduleMatchesOfficialShiftOne(){
        assertEquals(1f,SgFlow.sigma(0,12),.00001f);
        assertEquals(1f/12,SgFlow.sigma(11,12),.00001f);
        assertEquals(.5f,SgFlow.sigma(6,12),.00001f);
        assertEquals(.5f,SgFlow.sigma(12,24),.00001f);
        assertEquals(.02f,SgFlow.sigma(49,50),.00001f);
        assertEquals(0f,SgFlow.sigma(12,12),.00001f);
        for(int i=1;i<=12;i++)assertTrue(SgFlow.sigma(i,12)<SgFlow.sigma(i-1,12));
    }
    @Test public void guidanceAndEulerAccumulateAcrossAllRealSteps(){
        float[] x={2f},u={1f},c={2f};
        for(int i=0;i<12;i++)SgFlow.advance(x,u,c,i,12);
        assertEquals(10f,x[0],.0001f);
    }
    @Test public void profilesAreNotAliasesForSf3d(){
        assertEquals(1024,SgFlow.tokens(48));assertEquals(2048,SgFlow.tokens(64));assertEquals(2048,SgFlow.tokens(128));
        assertEquals(24,SgFlow.steps(48));assertEquals(50,SgFlow.steps(64));assertEquals(50,SgFlow.steps(128));
    }
    @Test(expected=IllegalStateException.class) public void rejectsInvalidNetworkResult(){
        SgFlow.advance(new float[]{0},new float[]{Float.NaN},new float[]{0},0,12);
    }
}
