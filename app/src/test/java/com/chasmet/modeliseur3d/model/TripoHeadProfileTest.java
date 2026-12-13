package com.chasmet.modeliseur3d.model;

import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class TripoHeadProfileTest {
    private static final int RINGS=17, LONGITUDES=48;
    private static final TripoHeadFrame FRAME=new TripoHeadFrame(0,0,0,1,1,1,1,1);

    // Closed ellipsoid with a raised patch on the back of the head. No UV seams.
    private static final class Skull {
        final int top=RINGS*LONGITUDES, bottom=top+1;
        final float[] p=new float[3*(bottom+1)];
        final int[] tri=new int[6*top];
        final int[] offsets=new int[bottom+2], incident=new int[tri.length];
        int at;
        Skull(){
            p[top*3+1]=1;p[bottom*3+1]=-1;
            for(int j=0;j<RINGS;j++) {
                double phi=Math.PI*((j+1.)/(RINGS+1)-.5);
                for(int i=0;i<LONGITUDES;i++){
                    int a=j*LONGITUDES+i,b=j*LONGITUDES+(i+1)%LONGITUDES;
                    double angle=2*Math.PI*i/LONGITUDES;
                    float x=(float)(Math.sin(angle)*Math.cos(phi)),y=(float)Math.sin(phi);
                    float z=(float)(Math.cos(angle)*Math.cos(phi));
                    if(z<0)z-=.12f*Math.exp(-10*(x*x+y*y));
                    p[3*a]=x;p[3*a+1]=y;p[3*a+2]=z;
                    if(j==0)add(bottom,b,a);
                    if(j==RINGS-1)add(a,b,top);
                    else{
                        add(a,b,a+LONGITUDES);
                        add(a+LONGITUDES,b,b+LONGITUDES);
                    }
                }
            }
            for(int v:tri)offsets[v+1]++;
            for(int j=1;j<offsets.length;j++)offsets[j]+=offsets[j-1];
            int[] cursor=offsets.clone();
            for(int j=0;j<tri.length;j++)incident[cursor[tri[j]]++]=j-j%3;
        }
        void add(int a,int b,int c){tri[at++]=a;tri[at++]=b;tri[at++]=c;}
        boolean fit(float strength){
            return TripoHeadShape.apply(FRAME,p,tri,strength,true);
        }
    }

    @Test public void successiveTiltsMustAlsoRespectTheInputNormal(){
        int[] ids={0,1,2};
        float[] original={0,0,0,1,0,0,0,1,0};
        float[] tilted={0,0,0,1,0,0,0,.5f,.866f};
        float[] finalTilt={0,0,0,1,0,0,0,-.5f,.866f};
        assertTrue(TripoHeadShape.safe(original,tilted,0,3,6));
        assertTrue(TripoHeadShape.safe(tilted,finalTilt,0,3,6));
        assertFalse(TripoProfileRepair.aligned(original,finalTilt,ids));
        assertTrue(TripoProfileRepair.aligned(original,tilted,ids));
    }

    @Test public void centreOfTheBackIsNotMistakenForTheFace(){
        assertEquals(1,TripoHeadShape.mask(0,0,-1),0);
        assertEquals(0,TripoHeadShape.mask(0,0,1),0);
        assertEquals(0,TripoHeadShape.mask(0,-.90f,-.5f),0);
        assertEquals(0,TripoHeadShape.mask(0,0,-1.6f),0);
    }

    @Test public void roundsTheBackWithoutMovingTheVisibleFaceOrFlippingTriangles(){
        Skull s=new Skull();
        float[] before=s.p.clone();
        assertTrue(s.fit(.90f));
        int centre=3*((RINGS/2)*LONGITUDES+LONGITUDES/2);
        assertTrue(s.p[centre+2]>before[centre+2]+.025f);
        assertTrue(s.p[centre+2]<-1);
        for(int i=0;i<before.length;i+=3)
            if(before[i+2]>=.76f||before[i+1]<-.87f)
                for(int d=i;d<i+3;d++)assertEquals(before[d],s.p[d],0);
        for(int t=0;t<s.tri.length;t+=3)
            assertTrue(TripoHeadShape.safe(before,s.p,3*s.tri[t],3*s.tri[t+1],3*s.tri[t+2]));
        TripoSurfaceCrossings.Report scan=TripoSurfaceCrossings.repairShell(before,s.p,s.tri);
        assertTrue(scan.verified);
        assertEquals(0,scan.original);
        assertEquals(0,scan.remaining);
    }

    @Test public void unsafeInputAndCancellationDoNotPartiallyWriteTheHead(){
        Skull s=new Skull();float[] original=s.p.clone();
        assertFalse(s.fit(Float.NaN));
        Thread.currentThread().interrupt();
        try {assertThrows(CancellationException.class,()->s.fit(.8f));}
        finally{Thread.interrupted();}
        // Collapse a triangle at the middle of the affected rear patch.
        int vertex=(RINGS/2)*LONGITUDES+LONGITUDES/2;
        int t=s.incident[s.offsets[vertex]];
        s.tri[t]=s.tri[t+1];
        assertFalse(s.fit(1));
        assertArrayEquals(original,s.p,0);
    }
}
