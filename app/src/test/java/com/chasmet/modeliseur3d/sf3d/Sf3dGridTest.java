package com.chasmet.modeliseur3d.sf3d;

import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class Sf3dGridTest {
    private static final Runnable CHECK=()->{};
    // Off-centre narrow shape with independent depth, width and height gradients.
    private static final float[] CENTER={-.041f,.076f,-.062f},RADII={.088f,.256f,.485f};
    private static void fill(Sf3dDetailField field,Sf3dDetailField scout){
        boolean[] mask=scout==null?null:Sf3dDetailField.candidateCells(scout,CHECK);
        float[] p=new float[3];
        for(int i=0;i<field.density.length;i++){
            field.point(i,p,0);
            float d=0;
            for(int k=0;k<3;k++){
                float t=(p[k]-CENTER[k])/RADII[k];d+=t*t;
            }
            if(mask!=null&&!field.exact(i,scout,mask)){
                field.interpolate(i,scout);
                if(Math.abs(d-1)<.1f)fail("Surface sample skipped");
            }else{
                field.density[i]=Math.max(0,20-10*d);
                field.colors[i]=rgb(p[0],p[1],p[2]);
            }
        }
    }
    private static int rgb(float x,float y,float z){
        return 0xff000000|(Math.round(128+128*x)<<16)|(Math.round(128+128*y)<<8)|Math.round(128+128*z);
    }
    private static void verifyShape(Sf3dMesh mesh,Sf3dDetailField colors){
        float[] lo={1,1,1},hi={-1,-1,-1};
        float[] p=mesh.positions;
        for(int i=0;i<p.length;i+=3){
            int actual=colors.surfaceColor(p[i+1],p[i+2],p[i]);
            int expected=rgb(p[i],p[i+1],p[i+2]);
            for(int k=0;k<3;k++){
                lo[k]=Math.min(lo[k],p[i+k]);hi[k]=Math.max(hi[k],p[i+k]);
                assertEquals((expected>>>(8*k))&255,(actual>>>(8*k))&255,2);
            }
        }
        for(int k=0;k<3;k++){
            assertEquals(CENTER[k]-RADII[k],lo[k],.009f);
            assertEquals(CENTER[k]+RADII[k],hi[k],.009f);
        }
    }
    @Test public void moreSurfaceSamplesPreserveSizeLocationAndTexture(){
        Sf3dDetailField scout=new Sf3dDetailField(64,false);
        fill(scout,null);
        Sf3dDetailField fine=new Sf3dDetailField(95,false,Sf3dGrid.focus(scout,95,CHECK));
        Sf3dDetailField uniform=new Sf3dDetailField(95,false);
        fill(fine,scout);fill(uniform,scout);
        Sf3dMesh old=uniform.meshWithinBudget(CHECK,n->{});
        Sf3dMesh improved=fine.meshWithinBudget(CHECK,n->{});
        assertTrue(improved.indices.length>1.5*old.indices.length);
        verifyShape(improved,fine);
        verifyShape(fine.resample(72,false,CHECK).meshWithinBudget(CHECK,n->{}),fine);
        // Fallback uses the uniform scout while retaining the fine colour field.
        java.util.Arrays.fill(fine.density,0);
        verifyShape(fine.recoverMax(scout,CHECK,n->assertEquals(64,n)),fine);
    }
    @Test public void allAxesCoverTheFullDomainEvenNearItsEdge(){
        Sf3dDetailField scout=new Sf3dDetailField(64,false);
        for(int z=3;z<44;z++)for(int y=16;y<21;y++)for(int x=61;x<64;x++)
            scout.density[Sf3dDetailField.idx(x,y,z,64)]=11;
        for(int n:new int[]{95,128,160}){
            Sf3dGrid g=Sf3dGrid.focus(scout,n,CHECK);
            for(int k=0;k<3;k++){
                assertTrue(g.gain(k)>1&&g.gain(k)<=1.8001f);
                assertEquals(0,g.fraction(k,0),1e-6f);
                assertEquals(1,g.fraction(k,1),1e-6f);
                float last=-1;
                for(int i=0;i<n;i++){
                    float u=g.fraction(k,i/(n-1f));
                    assertTrue(last<u);last=u;
                    assertEquals(i,g.index(k,-.87f+1.74f*u,n),.0001f);
                }
            }
        }
    }
    @Test public void unreliableScoutKeepsUniformSampling(){
        Sf3dDetailField scout=new Sf3dDetailField(64,false);
        assertSame(Sf3dGrid.UNIFORM,Sf3dGrid.focus(scout,95,CHECK));
        java.util.Arrays.fill(scout.density,11);
        assertSame(Sf3dGrid.UNIFORM,Sf3dGrid.focus(scout,95,CHECK));
    }
    @Test(expected=CancellationException.class) public void scanIsCancellable(){
        Sf3dGrid.focus(new Sf3dDetailField(64,false),95,()->{throw new CancellationException();});
    }
}
