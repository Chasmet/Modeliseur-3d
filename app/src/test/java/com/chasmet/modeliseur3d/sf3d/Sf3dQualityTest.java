package com.chasmet.modeliseur3d.sf3d;

import java.nio.FloatBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class Sf3dQualityTest {
    @Test public void learnedPlaneSamplingHasCorrectAxesAndBilinearWeights(){
        int n=384,a=n*n;
        FloatBuffer plane=FloatBuffer.allocate(120*a);
        for(int p=0;p<3;p++)for(int c=0;c<40;c++)for(int y=0;y<n;y++)for(int x=0;x<n;x++)
            plane.put((p*40+c)*a+y*n+x,1000*p+10*c+(x+2f*y)/n);
        Sf3dSampler sampler=new Sf3dSampler(plane,()->{});
        float[] q={.1f,.2f,.3f,-.5f,.5f,-.3f},out=new float[240];
        sampler.sample(q,2,out,()->{});
        int[][] axes={{0,1},{0,2},{1,2}};
        for(int i=0;i<2;i++)for(int p=0;p<3;p++)for(int c=0;c<40;c++){
            float x=(q[3*i+axes[p][0]]+.8701171875f)/1.740234375f*383;
            float y=(q[3*i+axes[p][1]]+.8701171875f)/1.740234375f*383;
            float expected=1000*p+10*c+(x+2*y)/384;
            assertEquals(expected,out[i*120+p*40+c],.001f);
        }
    }
    @Test public void denseRefinementDoesNotQueryEmptySpaceOrMissCandidateSurface(){
        Sf3dDetailField coarse=new Sf3dDetailField(48,true);
        float[] p=new float[3];
        for(int i=0;i<coarse.density.length;i++){
            Sf3dMesh.point(i,48,p,0);
            coarse.density[i]=(float)Math.max(0,10+40*(.40-Math.sqrt(p[0]*p[0]+p[1]*p[1]+p[2]*p[2])));
            coarse.colors[i]=0xff8a6040;
        }
        Sf3dDetailField fine=new Sf3dDetailField(95,true);
        boolean[] mask=Sf3dDetailField.candidateCells(coarse,()->{});
        int exact=0;
        for(int i=0;i<fine.density.length;i++){
            fine.interpolate(i,coarse);
            if(fine.exact(i,coarse,mask))exact++;
            else assertTrue(Math.abs(fine.density[i]-10)>1.5f);
        }
        assertTrue(exact>0&&exact<fine.density.length*.8);
        assertEquals(0xff8a6040,fine.surfaceColor(.1f,.2f,-.3f));
        assertEquals(0xff000000,Sf3dDetailField.rgb(0,0,0));
        assertEquals(0xffffffff,Sf3dDetailField.rgb(1,1,1));
        Sf3dMesh a=Sf3dMesh.extract(coarse.density,null,48,()->{});
        Sf3dMesh b=Sf3dMesh.extract(fine.density,null,95,()->{});
        assertTrue(b.indices.length>a.indices.length*3);
    }
}
