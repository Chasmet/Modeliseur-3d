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

    @Test public void optionalHeadRepairMustRespectTheAlreadyFittedSurface() {
        float[] face=pair(.0001f),shell=pair(-.0001f);
        TripoSurfaceCrossings.Report report=TripoDetailRefiner.verifyShell(face,shell,FACES);
        assertNotNull(report);assertEquals(3,report.original);assertEquals(0,report.remaining);
        assertArrayEquals(pair(.0001f),face,0);
        float[] extreme=face.clone();extreme[11]=-30f;
        assertNull(TripoDetailRefiner.verifyShell(face,extreme,FACES));
        assertNull(TripoDetailRefiner.verifyShell(face,shell,new int[]{0,1,2}));
        assertArrayEquals(pair(.0001f),face,0);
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

    @Test public void denseUnsafeFoldTrialRollsBackEveryMovedVertex() {
        // Four unrelated deep contacts are too large for a local normal step.
        // The neighbourhood trial must not leak any partial displacement.
        float[] original=new float[4*24];
        int[] faces=new int[4*FACES.length];
        for(int i=0;i<4;i++) {
            float[] part=pair(-.25f);
            for(int j=0;j<part.length;j+=3)part[j]+=3*i;
            System.arraycopy(part,0,original,24*i,24);
            for(int j=0;j<FACES.length;j++)faces[i*FACES.length+j]=8*i+FACES[j];
        }
        float[] out=original.clone();
        TripoSurfaceCrossings.Report report=TripoSurfaceCrossings.repair(original,out,faces);
        assertTrue(report.verified);
        assertEquals(12,report.original);
        assertEquals(12,report.remaining);
        assertArrayEquals(original,out,0);
    }

    private static int quad(int[] f,int at,int a,int b,int c,int d) {
        f[at++]=a;f[at++]=b;f[at++]=c;
        f[at++]=c;f[at++]=d;f[at++]=a;
        return at;
    }

    @Test public void separatesATinyFoldAcrossSeveralAdjacentFaces() {
        // Closed sheet with a shallow dent in the upper layer. Offset its
        // samples slightly so the intersections do not lie on grid edges.
        final int side=5,n=side*side;
        int[] f=new int[12*(side-1)*(side-1)+24*(side-1)];
        int at=0;
        float[] p=new float[6*n];
        for(int y=0;y<side;y++)for(int x=0;x<side;x++) {
            int i=y*side+x,j=i+n;
            boolean inside=x>0 && x<side-1 && y>0 && y<side-1;
            p[3*i]=x;p[3*i+1]=y;
            p[3*j]=x+(inside?.13f:0);p[3*j+1]=y+(inside?.17f:0);
            p[3*j+2]=inside?-7e-6f:1e-4f;
            if(x<side-1 && y<side-1) {
                at=quad(f,at,i,i+side,i+side+1,i+1);
                at=quad(f,at,j,j+1,j+side+1,j+side);
            }
            if(x==0 && y<side-1)at=quad(f,at,i,j,j+side,i+side);
            if(x==side-1 && y<side-1)at=quad(f,at,i,i+side,j+side,j);
            if(y==0 && x<side-1)at=quad(f,at,i,i+1,j+1,j);
            if(y==side-1 && x<side-1)at=quad(f,at,i,j,j+1,i+1);
        }
        assertEquals(f.length,at);
        float[] out=p.clone();
        TripoSurfaceCrossings.Report report=TripoSurfaceCrossings.repair(p,out,f);
        assertTrue(report.verified);
        assertEquals(40,report.original);
        assertEquals(0,report.remaining);
        assertEquals(0,TripoSurfaceCrossings.repair(out,out.clone(),f).original);
    }
}
