package com.chasmet.modeliseur3d.sf3d;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
public class SgMeshQualityTest {
    /** Each cube is a separate connected piece; no synthetic repair should make it pass. */
    @Test(expected=SgMeshQuality.Rejected.class) public void rejectsActualFailureSize(){
        SgMeshQuality.check(new float[68*3],new int[120*3],2f,()->{});
    }
    private static Sf3dMesh humanoid(){
        int n=48;float[] d=new float[n*n*n];
        for(int z=0;z<n;z++)for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            float a=-.87f+1.74f*x/(n-1),b=-.87f+1.74f*y/(n-1),c=-.87f+1.74f*z/(n-1);
            d[Sf3dDetailField.idx(x,y,z,n)]=10+1-(a*a/.09f+b*b/.09f+c*c/.36f);
        }
        return Sf3dMesh.extract(d,null,n,()->{});
    }
    private static float[] viewer(Sf3dMesh m){float[] p=m.positions.clone();for(int i=0;i<p.length;i+=3){float a=p[i];p[i]=p[i+1];p[i+1]=p[i+2];p[i+2]=a;}return p;}
    @Test public void acceptsCoherentTallCompleteShape(){
        Sf3dMesh m=humanoid();SgMeshQuality.Report r=SgMeshQuality.check(viewer(m),m.indices,2f,()->{});
        assertTrue(r.triangles>256);assertEquals(1,r.components);assertTrue(r.mainAreaFraction>.99f);
    }
    @Test(expected=SgMeshQuality.Rejected.class) public void rejectsWrongVerticalShape(){
        Sf3dMesh m=humanoid();float[] p=viewer(m);
        for(int i=0;i<p.length;i+=3){float t=p[i];p[i]=p[i+1];p[i+1]=t;}
        SgMeshQuality.check(p,m.indices,3f,()->{});
    }
    @Test public void secondAttemptResetsOnlySgStages(){
        Sf3dProgress p=new Sf3dProgress(0,new long[13],Sf3dProgress.SG_STAGES);
        p.begin(9,100);p.retrySg("seconde tentative",110);
        assertEquals(2,p.snapshot(111).stage);assertEquals("seconde tentative",p.snapshot(111).phase);
        p.begin(2,112);p.units(1,1,113);p.begin(3,114);
        assertEquals(3,p.snapshot(115).stage);
    }
}
