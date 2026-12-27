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
    @Test public void surfaceCorrectionIsLocalAndDoesNotMutateSgData(){
        int n=16,mid=8+n*(8+n*8);
        float[] raw=new float[n*n*n],alt=new float[raw.length];
        Arrays.fill(raw,9f);raw[mid]=11f;
        SgSurface.expand(raw,alt,n,.55f,()->{});
        assertEquals(11f,alt[mid],0f);
        assertEquals(10.1f,alt[mid+1],.0001f);
        assertEquals(9f,alt[mid+2],0f);
        assertEquals(9f,alt[mid+n+1],0f);
        assertEquals(9f,raw[mid+1],0f);
    }
    @Test public void masklessSubjectsKeepTheNeuralSurface(){
        Sf3dMesh body=humanoid();
        SgSurface.Result result=SgSurface.choose(body,new Sf3dDetailField(64,false),2f,null,()->{});
        assertTrue(body==result.mesh);
        assertEquals(0f,result.amount,0f);
    }
    @Test public void isolatedSpeckDoesNotChangeCharacter(){
        Sf3dMesh body=humanoid();float[] p=viewer(body);
        int n=p.length/3;
        float[] withDust=Arrays.copyOf(p,p.length+9);
        System.arraycopy(new float[]{.4f,0,0,.402f,0,0,.4f,.002f,0},0,withDust,p.length,9);
        int[] f=Arrays.copyOf(body.indices,body.indices.length+3);
        for(int i=0;i<3;i++)f[body.indices.length+i]=n+i;
        SgMeshQuality.Report r=SgMeshQuality.check(withDust,f,2f,()->{});
        assertEquals(2,r.components);assertNotNull(r.debris);
        for(int i=0;i<n+3;i++)assertEquals(i>=n,r.debris[i]);
        assertNull(SgMeshQuality.check(withDust,f,1f,()->{}).debris);
        Sf3dMesh kept=body.excluding(r.debris,()->{});
        assertEquals(body.indices.length,kept.indices.length);
        for(int i=0;i<body.indices.length;i++)for(int k=0;k<3;k++)
            assertEquals(body.positions[body.indices[i]*3+k],kept.positions[kept.indices[i]*3+k],0f);
    }
    @Test public void acceptsCoherentTallCompleteShape(){
        Sf3dMesh m=humanoid();SgMeshQuality.Report r=SgMeshQuality.check(viewer(m),m.indices,2f,()->{});
        assertTrue(r.triangles>256);assertEquals(1,r.components);assertTrue(r.mainAreaFraction>.99f);
    }
    @Test(expected=SgMeshQuality.Rejected.class) public void rejectsWrongVerticalShape(){
        Sf3dMesh m=humanoid();float[] p=viewer(m);
        for(int i=0;i<p.length;i+=3){float t=p[i];p[i]=p[i+1];p[i+1]=t;}
        SgMeshQuality.check(p,m.indices,3f,()->{});
    }
    @Test(expected=SgMeshQuality.Rejected.class) public void rejectsPlaneMasqueradingAsCharacter(){
        Sf3dMesh m=humanoid();float[] p=viewer(m);
        for(int i=2;i<p.length;i+=3)p[i]=0;
        SgMeshQuality.check(p,m.indices,2f,()->{});
    }
    @Test(expected=SgMeshQuality.Rejected.class) public void rejectsOneTriangleRepeated(){
        int[] f=new int[900];for(int i=0;i<f.length;i++)f[i]=i%3;
        SgMeshQuality.check(new float[]{-.4f,-.8f,0f,.4f,-.8f,.3f,0,.8f,-.1f},f,2f,()->{});
    }
    @Test(expected=SgMeshQuality.Rejected.class) public void rejectsDisjointPortraitEvenWithThousandsOfTriangles(){
        Sf3dMesh m=humanoid();float[] pos=viewer(m);int n=pos.length;
        float[] p=Arrays.copyOf(pos,2*n);int[] faces=Arrays.copyOf(m.indices,2*m.indices.length);
        for(int i=0;i<n;i++)p[n+i]=pos[i]*.45f+(i%3==0?.65f:0);
        for(int i=0;i<m.indices.length;i++)faces[m.indices.length+i]=m.indices[i]+n/3;
        SgMeshQuality.check(p,faces,2f,()->{});
    }
    @Test public void secondAttemptResetsOnlySgStages(){
        Sf3dProgress p=new Sf3dProgress(0,new long[13],Sf3dProgress.SG_STAGES);
        p.begin(9,100);p.retrySg("seconde tentative",110);
        assertEquals(2,p.snapshot(111).stage);assertEquals("seconde tentative",p.snapshot(111).phase);
        p.begin(2,112);p.units(1,1,113);p.begin(3,114);
        assertEquals(3,p.snapshot(115).stage);
    }
}
