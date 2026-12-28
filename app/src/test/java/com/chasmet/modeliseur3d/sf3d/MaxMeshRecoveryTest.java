package com.chasmet.modeliseur3d.sf3d;

import org.junit.Test;
import java.util.concurrent.CancellationException;
import static org.junit.Assert.*;

public class MaxMeshRecoveryTest {
    private static Sf3dDetailField ellipsoid(int n,float peak,float scale){
        Sf3dDetailField f=new Sf3dDetailField(n,false);
        for(int z=0;z<n;z++)for(int y=0;y<n;y++)for(int x=0;x<n;x++){
            float a=-.87f+1.74f*x/(n-1),b=-.87f+1.74f*y/(n-1),c=-.87f+1.74f*z/(n-1);
            f.density[Sf3dDetailField.idx(x,y,z,n)]=peak-scale*(a*a/.09f+b*b/.09f+c*c/.36f);
        }
        return f;
    }
    @Test public void sgRecoversWeakLevelSetWithoutDiffusingAgain(){
        Sf3dDetailField f=ellipsoid(48,9.99f,.08f);
        try{Sf3dMesh.extract(f.density,null,f.side,()->{});fail("No raw isosurface expected");}catch(Sf3dMesh.NoSurface expected){}
        float[] old=f.density.clone();
        SgSurface.Result result=SgSurface.choose(null,f,1f,null,()->{});
        assertTrue(result.report.triangles>=256);assertFalse(result.warning);
        assertArrayEquals(old,f.density,0f);
    }
    @Test public void sgKeepsRealMeshOnRegistrationMismatch(){
        Sf3dDetailField f=ellipsoid(48,11f,1f);
        Sf3dMesh raw=Sf3dMesh.extract(f.density,null,f.side,()->{});
        try{SgMeshQuality.check(SgSurface.viewer(raw),raw.indices,3.55f,()->{});fail("strict aspect must fail");}catch(SgMeshQuality.Rejected expected){}
        SgSurface.Result result=SgSurface.choose(raw,f,3.55f,null,()->{});
        assertTrue(result.warning);assertSame(raw,result.mesh);
        assertEquals(1,result.report.components);
    }
    @Test(expected=SgMeshQuality.Rejected.class) public void sgDoesNotInventEmptyShape(){
        SgSurface.choose(null,new Sf3dDetailField(48,false),2f,null,()->{});
    }
    @Test public void maxUsesFullCoarsePredictionWhenFineFieldFails(){
        Sf3dDetailField fine=new Sf3dDetailField(95,false),coarse=ellipsoid(64,11f,1f);
        int[] used={0};Sf3dMesh m=fine.recoverMax(coarse,()->{},n->used[0]=n);
        assertEquals(64,used[0]);assertTrue(m.indices.length>768);
        assertArrayEquals(Sf3dMesh.extract(coarse.density,null,64,()->{}).indices,m.indices);
    }
    @Test public void maxRecoversWeakDensityWithoutNeuralRerun(){
        Sf3dDetailField f=ellipsoid(48,9.8f,.3f);int[] used={0};
        Sf3dMesh m=f.recoverMax(null,()->{},n->used[0]=n);
        assertTrue(m.indices.length>=768);assertEquals(48,used[0]);
    }
    @Test(expected=CancellationException.class) public void cancellationIsNotARecovery(){
        SgSurface.choose(null,new Sf3dDetailField(48,false),2f,null,()->{throw new CancellationException();});
    }
}
