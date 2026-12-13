package com.chasmet.modeliseur3d.model;

import org.junit.Test;
import java.util.concurrent.CancellationException;

import static org.junit.Assert.*;

public class TripoSurfacePolishTest {
    private static final int WIDTH=17;
    private static int[] triangles() {
        int[] f=new int[6*(WIDTH-1)*(WIDTH-1)];
        int t=0;
        for(int y=0;y<WIDTH-1;y++) for(int x=0;x<WIDTH-1;x++) {
            int v=x+WIDTH*y;
            f[t++]=v; f[t++]=v+1; f[t++]=v+WIDTH;
            f[t++]=v+WIDTH; f[t++]=v+1; f[t++]=v+WIDTH+1;
        }
        return f;
    }
    private static float[] steps(boolean slivers) {
        float[] p=new float[3*WIDTH*WIDTH];
        for(int y=0;y<WIDTH;y++) for(int x=0;x<WIDTH;x++) {
            int v=3*(x+WIDTH*y);
            p[v]=slivers&&x==7?6.0001f:x;
            p[v+1]=y;
            p[v+2]=(y%2==0?.09f:-.09f)+.03f*y;
        }
        return p;
    }
    private static double ridges(float[] p) {
        double energy=0;
        for (int y=3;y<WIDTH-3;y++) for(int x=3;x<WIDTH-3;x++) {
            int i=3*(x+WIDTH*y)+2;
            double d=p[i+3*WIDTH]+p[i-3*WIDTH]-2*p[i];
            energy+=d*d;
        }
        return energy;
    }
    @Test public void reducesStepsAndKeepsBoundariesAndIndices() {
        float[] p=steps(false),old=p.clone();
        int[] f=triangles();
        assertTrue(TripoSurfacePolish.apply(p,f,.9f)>0);
        assertTrue(ridges(p)<.12*ridges(old));
        assertArrayEquals(triangles(),f);
        for(int y=0;y<WIDTH;y++) for(int x=0;x<WIDTH;x++) {
            if(x>0 && y>0 && x<WIDTH-1 && y<WIDTH-1)continue;
            int v=3*(x+WIDTH*y);
            for(int i=v;i<v+3;i++)assertEquals(old[i],p[i],0);
        }
    }
    @Test public void narrowTrianglesCannotFlipOrCollapse() {
        float[] p=steps(true);
        int[] f=triangles();
        assertTrue(TripoSurfacePolish.apply(p,f,1f)>0);
        for(int i=0;i<f.length;i+=3) {
            int a=f[i]*3,b=f[i+1]*3,c=f[i+2]*3;
            assertTrue((p[b]-p[a])*(p[c+1]-p[a+1])-(p[b+1]-p[a+1])*(p[c]-p[a])>0);
        }
    }
    @Test public void noChangeOnSharpCornersOrDisabledFilter() {
        float[] box={-1,1,1, 1,-1,1, 1,1,-1, -1,-1,-1};
        int[] f={0,1,2, 0,3,1, 0,2,3, 1,3,2};
        float[] copy=box.clone();
        assertEquals(0,TripoSurfacePolish.apply(box,f,1f));
        assertArrayEquals(copy,box,0);
        float[] p=steps(false);
        assertEquals(0,TripoSurfacePolish.apply(p,triangles(),0));
        assertEquals(0,TripoSurfacePolish.apply(p,triangles(),Float.NaN));
        assertArrayEquals(steps(false),p,0);
    }
    @Test public void invalidMeshAndInterruptNeverCommitPartialResults() {
        float[] p=steps(false);
        int[] f=triangles();
        int[] bad=f.clone();
        bad[bad.length-1]=p.length;
        assertThrows(IllegalArgumentException.class,()->TripoSurfacePolish.apply(p,bad,1));
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class,()->TripoSurfacePolish.apply(p,f,1));
            assertThrows(CancellationException.class,()->TripoSurfacePolish.shade(p,f,p.clone(),1));
        } finally { Thread.interrupted(); }
        assertArrayEquals(steps(false),p,0);
    }
    @Test public void normalPassConservesOpposingSurfacesAndUnitLength() {
        float[] p={0,0,0,1,0,0,0,1,0};
        float[] n={0,0,1, .6f,0,.8f, 0,0,-1};
        TripoSurfacePolish.shade(p,new int[]{0,1,2},n,.9f);
        assertTrue(n[0]>0 && n[2]>0);
        assertEquals(-1,n[8],1e-6);
        for(int i=0;i<n.length;i+=3)
            assertEquals(1,n[i]*n[i]+n[i+1]*n[i+1]+n[i+2]*n[i+2],1e-5);
    }

    @Test public void regularRingNextToBoundaryIsDampedInsteadOfPinned() {
        float[] p=steps(false), original=p.clone();
        TripoSurfacePolish.apply(p,triangles(),.9f);
        // Vertex on the bottom edge stays fixed. Its immediate neighbour
        // has a complete fan, so its ridge can be relaxed conservatively.
        int edge=(WIDTH/2)*3, near=edge+3*WIDTH;
        for(int i=0;i<3;i++)assertEquals(original[edge+i],p[edge+i],0);
        double length=0;
        for(int i=0;i<3;i++)length+=Math.pow(p[near+i]-original[near+i],2);
        assertTrue(p[near+2]>original[near+2]);
        assertTrue(Math.sqrt(length)<.11);
    }
}
