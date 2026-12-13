package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;

import org.junit.Test;

import static org.junit.Assert.*;

public class TripoSurfaceCrossingsTest {
    // Two closed tetrahedra. The lower one has an upper face at z=0.
    // The upper tetrahedron approaches this face with just one narrow tip.
    private static final int[] FACES = {
        0,1,2, 0,3,1, 1,3,2, 2,3,0,
        4,5,6, 4,7,5, 5,7,6, 6,7,4
    };

    private static float[] pair(float tip) {
        return new float[] {
            -1,-1,0, 1,-1,0, 0,1,0, 0,0,-1,
            -.1f,-.1f,1, .1f,-.1f,1, 0,.1f,1, 0,0,tip
        };
    }

    @Test public void tinyPenetrationCanBeRepairedWithoutMovingOtherVertices() {
        float[] original=pair(-.0001f), copy=original.clone();
        TripoSurfaceCrossings.Report report=TripoSurfaceCrossings.repair(original,copy,FACES);
        assertTrue(report.verified);
        assertEquals(3,report.original);
        assertEquals(0,report.detected);
        assertEquals(0,report.remaining);
        assertTrue(copy[23]>0 && copy[23]<.001f);
        assertTrue(Math.abs(copy[21])<.001f && Math.abs(copy[22])<.001f);
        for(int i=0;i<21;i++)assertEquals(original[i],copy[i],0);
        assertArrayEquals(pair(-.0001f),original,0);
        TripoSurfaceCrossings.Report check=TripoSurfaceCrossings.repair(copy,copy.clone(),FACES);
        assertEquals(0,check.original);
        assertEquals(0,check.remaining);
    }

    @Test public void newCrossingsAreRolledBackLocally() {
        float[] original=pair(.0001f), copy=pair(-.0001f);
        copy[11]=-.95f;
        TripoSurfaceCrossings.Report report=TripoSurfaceCrossings.repair(original,copy,FACES);
        assertTrue(report.verified);
        assertEquals(0,report.original);
        assertEquals(3,report.detected);
        assertEquals(0,report.remaining);
        assertEquals(original[23],copy[23],0);
        assertEquals(-.95f,copy[11],0);
        assertEquals(3,TripoSurfaceCrossings.guard(original,pair(-.0001f),FACES));
    }

    @Test public void keepDeepIntersectionsInsteadOfForcingAnUnsafeCorrection() {
        float[] original=pair(-.25f), copy=original.clone();
        TripoSurfaceCrossings.Report report=TripoSurfaceCrossings.repair(original,copy,FACES);
        assertTrue(report.verified);
        assertEquals(3,report.original);
        assertEquals(3,report.remaining);
        assertArrayEquals(original,copy,0);
    }

    @Test public void invalidMeshIsNotReportedAsClean() {
        float[] original=pair(.0001f), copy=pair(-.0001f);
        int[] reversed=FACES.clone();reversed[0]=1;reversed[1]=0;
        TripoSurfaceCrossings.Report report=TripoSurfaceCrossings.repair(original,copy,reversed);
        assertFalse(report.verified);
        assertEquals(-1,report.remaining);
        assertArrayEquals(original,copy,0);
        copy[0]=Float.NaN;
        assertFalse(TripoSurfaceCrossings.repair(original,copy,FACES).verified);
        assertArrayEquals(original,copy,0);
    }

    @Test public void cancellationIsNotSwallowed() {
        float[] original=pair(.0001f), copy=original.clone();
        Thread.currentThread().interrupt();
        try {
            TripoSurfaceCrossings.repair(original,copy,FACES);
            fail("Annulation attendue");
        } catch(CancellationException expected) {
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
