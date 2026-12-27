package com.chasmet.modeliseur3d.sf3d;

import com.chasmet.modeliseur3d.model.MeshData;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class SgViewGuardTest {
    private static MeshData box(float d) {
        float[] p={-.3f,-.8f,-d, .3f,-.8f,-d, .3f,.8f,-d, -.3f,.8f,-d,
                   -.3f,-.8f, d, .3f,-.8f, d, .3f,.8f, d, -.3f,.8f, d};
        int[] f={0,2,1,0,3,2,4,5,6,6,7,4,0,1,5,0,5,4,1,2,6,1,6,5,
                 2,3,7,2,7,6,3,0,4,3,4,7};
        return new MeshData(p,new float[p.length],new float[16],f);
    }
    @Test public void acceptsTinyEditsButRefusesDepthCollapse(){
        MeshData body=box(.2f);
        assertTrue(SgViewGuard.accepts(body,box(.201f),()->{}));
        assertFalse(SgViewGuard.accepts(body,box(.03f),()->{}));
        assertFalse(SgViewGuard.accepts(body,box(Float.NaN),()->{}));
    }
    @Test public void cancellationPropagates(){
        try{
            SgViewGuard.accepts(box(.2f),box(.2f),()->{throw new CancellationException();});
            fail();
        }catch(CancellationException expected){}
    }
    @Test public void unsegmentedShapesRemainUnchanged(){
        int n=48;float[] d=new float[n*n*n];
        for(int z=2;z<46;z++)for(int y=15;y<33;y++)for(int x=20;x<28;x++)
            d[Sf3dDetailField.idx(x,y,z,n)]=12;
        Sf3dMesh mesh=Sf3dMesh.extract(d,null,n,()->{});
        float[] reference=mesh.positions.clone();
        int[] p=new int[192*384];java.util.Arrays.fill(p,0xff444444);
        assertFalse(SgExtremities.adjust(mesh,p,192,SgInput.bounds(p,192,384),()->{}));
        assertArrayEquals(reference,mesh.positions,0f);
    }
}
