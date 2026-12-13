package com.chasmet.modeliseur3d.model;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.CancellationException;

public class TripoHeadShapeTest {
    private static float[] shell(float depth) {
        float[] p=new float[61*72*3];
        int i=0;
        for(int lat=-30;lat<=30;lat++) {
            double phi=lat*Math.PI/60;
            for(int lon=0;lon<72;lon++){
                double angle=lon*Math.PI/36;
                p[i++]=(float)(.65+.08*Math.cos(phi)*Math.cos(angle));
                p[i++]=(float)(.81+.105*Math.sin(phi));
                p[i++]=(float)(.11+depth*Math.cos(phi)*Math.sin(angle));
            }
        }
        return p;
    }
    @Test public void measurementsAdaptToTheRealVolume() {
        TripoHeadFrame frame=TripoHeadFrame.estimate(shell(.097f),.65f,.81f,.08f);
        assertNotNull(frame);
        assertEquals(.11f,frame.cz,.001);
        assertEquals(.08f,frame.rx,.001);
        assertEquals(.105f,frame.ry,.001);
        assertEquals(.097f,frame.rz,.001);
        assertNull(TripoHeadFrame.estimate(shell(.009f),.65f,.81f,.08f));
        assertNull(TripoHeadFrame.estimate(shell(.30f),.65f,.81f,.08f));
        assertNull(TripoHeadFrame.estimate(new float[0],.65f,.81f,.08f));
        assertNull(TripoHeadFrame.estimate(shell(.097f),.65f,.81f,Float.NaN));
    }
    @Test public void eyesNoseNeckAndAccessoriesAreExcluded() {
        assertEquals(0,TripoHeadShape.mask(.5f,0,.81f),0);
        assertEquals(0,TripoHeadShape.mask(0,-.17f,1.08f),0);
        assertEquals(0,TripoHeadShape.mask(0,-.98f,-.5f),0);
        assertEquals(0,TripoHeadShape.mask(1.7f,.25f,.2f),0);
        assertTrue(TripoHeadShape.mask(.82f,.02f,-.5f)>.8f);
    }
    @Test public void earRimIsHigherThanCavityAndStopsAtOccluders() {
        TripoHeadFrame h=new TripoHeadFrame(0,0,0,1,1,1,1,0);
        assertTrue(h.ear(-1,-.18f,.21f)>h.ear(-1,-.18f,.08f)+.05f);
        assertEquals(0,h.ear(1,-.18f,.21f),0);
        assertEquals(0,h.ear(-1,.35f,.08f),0);
        assertEquals(0,h.ear(-1,-.18f,-.25f),0);
    }
    @Test public void safetyRejectsFoldoverCollapseAndLongEdges(){
        float[] tri={0,0,0,1,0,0,0,1,0};
        float[] candidate=tri.clone();
        assertTrue(TripoHeadShape.safe(tri,candidate,0,3,6));
        candidate[7]=-.9f;assertFalse(TripoHeadShape.safe(tri,candidate,0,3,6));
        candidate[7]=0;assertFalse(TripoHeadShape.safe(tri,candidate,0,3,6));
        candidate[7]=2.2f;assertFalse(TripoHeadShape.safe(tri,candidate,0,3,6));
    }
    @Test public void cancellationIsImmediate() {
        float[] p=shell(.09f);
        Thread.currentThread().interrupt();
        try {assertThrows(CancellationException.class,()->TripoHeadFrame.estimate(p,.65f,.81f,.08f));}
        finally { Thread.interrupted(); }
    }
}
