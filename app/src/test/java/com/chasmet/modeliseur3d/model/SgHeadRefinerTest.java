package com.chasmet.modeliseur3d.model;

import org.junit.Test;
import java.util.concurrent.CancellationException;
import static org.junit.Assert.*;

public class SgHeadRefinerTest {
    // Closed low-resolution shell, tapered head and broader shoulders.
    private static MeshData shell(float headScale){
        float[] y={.99f,.975f,.96f,.945f,.935f,.925f,.915f,.905f,.892f,.875f,.82f,.72f,.24f};
        float[] radius={.021f,.038f,.045f,.046f,.046f,.046f,.045f,.042f,.037f,.031f,.117f,.124f,.09f};
        int sides=32,rings=y.length,base=1+sides*rings;
        float[] p=new float[3*(base+1)];
        p[1]=1;
        int[] f=new int[6*rings*sides];
        int t=0;
        for(int i=0;i<rings;i++)for(int j=0;j<sides;j++){
            double theta=j*2*Math.PI/sides;
            int a=1+i*sides+j,b=1+i*sides+(j+1)%sides;
            float r=radius[i]*(i<10?headScale:1);
            p[3*a]=(float)(r*Math.cos(theta));p[3*a+1]=y[i];p[3*a+2]=(float)(r*1.14*Math.sin(theta));
            if(i==0){f[t++]=0;f[t++]=b;f[t++]=a;}
            else{
                f[t++]=a-sides;f[t++]=b;f[t++]=a;
                f[t++]=a-sides;f[t++]=b-sides;f[t++]=b;
            }
            if(i==rings-1){f[t++]=a;f[t++]=b;f[t++]=base;}
        }
        return new MeshData(p,OfflineMeshFinisher.normals(p,f),new float[2*(base+1)],f);
    }

    @Test public void refinedEarsStayAttachedAndProtectFrontAndBody(){
        MeshData original=shell(1);
        float[] before=original.getPositions().clone();
        MeshData next=SgHeadRefiner.refine(original,.8f,()->{});
        assertArrayEquals(before,original.getPositions(),0f);
        assertTrue(next.getTriangleCount()>original.getTriangleCount());
        assertTrue(next.getTriangleCount()<=original.getTriangleCount()+16000);
        OfflineMeshFinisher.Result valid=OfflineMeshFinisher.finish(next,false,0);
        assertEquals(1,valid.components);
        assertEquals(0,valid.boundaryEdges);
        assertEquals(0,valid.repairedTriangles);
        float[] p=next.getPositions();
        boolean left=false,right=false;
        for(int i=0;i<p.length;i+=3){
            assertTrue(Float.isFinite(p[i]+p[i+1]+p[i+2]));
            if(Math.abs(p[i+1]-.925f)<.015f&&Math.abs(p[i+2])<.009f){
                left|=p[i]<-.046f;right|=p[i]>.046f;
            }
            if(i<before.length&&(before[i+1]<.84f||before[i+2]>.044f)){
                for(int j=i;j<i+3;j++)assertEquals(before[j],p[j],0f);
            }
        }
        assertTrue(left&&right);
    }

    @Test public void unsupportedShapesAndDisabledReliefStayUntouched(){
        MeshData tooBroad=shell(2);
        assertSame(tooBroad,SgHeadRefiner.refine(tooBroad,1,()->{}));
        MeshData model=shell(1);
        assertSame(model,SgHeadRefiner.refine(model,0,()->{}));
    }
    @Test(expected=CancellationException.class) public void cancellationIsObserved(){
        SgHeadRefiner.refine(shell(1),1,()->{throw new CancellationException();});
    }
}
