package com.chasmet.modeliseur3d.model;

import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TripoHiddenMaterialTest {
    private static final int N=144,BASE=0xff82465c;
    private static int[] plain(int color){
        int[] p=new int[N*N];
        Arrays.fill(p,color);
        return p;
    }
    private static int[] fabric(){
        Random r=new Random(412);
        int[] p=plain(BASE);
        for(int i=0;i<p.length;i++)p[i]+=0x010101*(r.nextInt(13)-6);
        return p;
    }
    private static TripoHiddenMaterial.Bank bank(){
        return new TripoHiddenMaterial.Bank(fabric(),N,N/4);
    }

    @Test public void visibleAndDetailChartsStayIdentical(){
        int[] before=fabric(),p=before.clone();
        for(int v:new int[]{0,4,5,6,7})
            assertEquals(0,TripoHiddenMaterial.finish(p,N,bank(),v,1,0));
        assertArrayEquals(before,p);
    }

    @Test public void matchedFabricGetsOnlySmallRepeatableLightnessResiduals(){
        TripoHiddenMaterial.Bank b=bank();
        assertTrue(b.size>0);
        for(int view=1;view<=3;view++){
            int[] p=plain(BASE);
            Arrays.fill(p,70*N,77*N,0xff303030);
            p[92*N+46]=0;
            int[] before=p.clone(),copy=p.clone();
            int skip=N/4;
            int n=TripoHiddenMaterial.finish(p,N,b,view,.9f,skip);
            assertTrue(n>1000);
            assertEquals(n,TripoHiddenMaterial.finish(copy,N,b,view,.9f,skip));
            assertArrayEquals(p,copy);
            int sum=0,count=0;
            for(int i=0;i<p.length;i++){
                if(i<N*skip||before[i]!=BASE)assertEquals(before[i],p[i]);
                if(before[i]==p[i])continue;
                int delta=(p[i]&255)-(BASE&255);
                assertTrue(Math.abs(delta)<=18);
                assertEquals(BASE+delta*0x010101,p[i]);
                sum+=delta;count++;
            }
            assertEquals(n,count);
            assertTrue(Math.abs(sum)<count);
        }
    }

    @Test public void noDonorFromTheHeadNoGrainOnAnUnrelatedMaterial(){
        int[] front=fabric();
        Arrays.fill(front,N*N/4,front.length,BASE);
        assertEquals(0,new TripoHiddenMaterial.Bank(front,N,N/4).size);
        int[] green=plain(0xff00f022);
        assertEquals(0,TripoHiddenMaterial.finish(green,N,bank(),1,1,0));
        assertArrayEquals(plain(0xff00f022),green);
    }

    @Test public void streaksOnSidesAreReducedOnlyBetweenSimilarSurfaces(){
        int[] p=plain(0xff455667);
        Arrays.fill(p,N*70,N*71,0xff68798a);
        Arrays.fill(p,N*101,N*102,0xff68798a);
        Arrays.fill(p,N*102,N*144,0xffe6f4f4);
        TripoHiddenMaterial.Bank b=new TripoHiddenMaterial.Bank(plain(BASE),N,0);
        assertTrue(TripoHiddenMaterial.finish(p,N,b,2,1,0)>0);
        int out=p[70*N+60]&255;
        assertTrue(out>0x67&&out<0x8a);
        assertEquals(0xff68798a,p[101*N+60]);
    }

    @Test public void zeroStrengthAndCancellationNeverTouchInput(){
        int[] before=fabric(),p=before.clone();
        TripoHiddenMaterial.Bank b=bank();
        assertEquals(0,TripoHiddenMaterial.finish(p,N,b,3,0,20));
        try{
            Thread.currentThread().interrupt();
            assertThrows(CancellationException.class,()->TripoHiddenMaterial.finish(p,N,b,2,.8f,20));
        } finally {Thread.interrupted();}
        assertArrayEquals(before,p);
    }
}
