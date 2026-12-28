package com.chasmet.modeliseur3d.model;

import java.util.Arrays;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class MaxTextureAtlasTest {
    private static final float[] BOUNDS={-1,-1,-1,1,1,1};
    private static MeshData body(float[] p,int... faces){
        float[] normals=new float[p.length];
        for(int i=2;i<p.length;i+=3)normals[i]=1;
        return new MeshData(p,normals,new float[p.length/3*2],faces);
    }

    @Test public void touchingTrianglesShareAChartButSuperposedLayersDoNot(){
        MeshData original=body(new float[]{
                -.8f,-.8f,.3f, .8f,-.8f,.3f, .8f,.8f,.3f, -.8f,.8f,.3f,
                -.8f,-.8f,-.3f, .8f,-.8f,-.3f, .8f,.8f,-.3f, -.8f,.8f,-.3f},
                0,1,2, 0,2,3, 4,5,6, 4,6,7);
        MaxTextureAtlas atlas=new MaxTextureAtlas(original,BOUNDS,64,null);
        assertEquals(2,atlas.isolated);
        assertArrayEquals(new byte[]{0,0,7,7},atlas.charts);
        int[] ids=atlas.mesh.getIndices();
        float[] uv=atlas.mesh.getTexCoords(),flat=new float[ids.length*2];
        for(int i=0;i<ids.length;i++){
            assertEquals(original.getIndices()[i],atlas.source[ids[i]]);
            System.arraycopy(uv,2*ids[i],flat,2*i,2);
        }
        for(int i=0;i<flat.length;i+=6)for(int j=0;j<i;j+=6)
            assertFalse(MaxTextureAtlas.overlap(flat,i,j));
        int[] pixels=new int[64*64];
        for(int tile:new int[]{0,5}){
            atlas.paint(tile,pixels,new byte[pixels.length],(x,y,z,nz)->z>0?0xffff0000:0xff0000ff);
            for(int t=tile==0?0:12;t<(tile==0?12:24);t+=6){
                int x=(int)((flat[t]+flat[t+2]+flat[t+4])*64)-tile%3*64;
                int y=(int)((flat[t+1]+flat[t+3]+flat[t+5])*128/3)-tile/3*64;
                assertEquals(tile==0?0xffff0000:0xff0000ff,pixels[64*y+x]);
            }
        }
    }

    @Test public void geometricPlaneOverridesMisleadingSmoothNormalAndSeamUsesLinearRgb(){
        MeshData input=body(new float[]{0,0,0, .8f,0,0, 0,.8f,0, 0,0,.8f},0,1,2, 0,2,3);
        MaxTextureAtlas atlas=new MaxTextureAtlas(input,BOUNDS,64,null);
        assertArrayEquals(new byte[]{0,2},atlas.charts);
        int[] ids=atlas.mesh.getIndices();
        int[] pair={ids[0],ids[2],ids[3],ids[4]};
        int[] tile=new int[64*64];
        for(int delta:new int[]{0,50,51}){
            MaxTextureAtlas.Seams seams=new MaxTextureAtlas.Seams(atlas,pair);
            Arrays.fill(tile,0xff264381);seams.sample(0,tile);
            Arrays.fill(tile,0xff264381+delta);seams.sample(2,tile);
            assertEquals(delta>50?1:0,seams.strong());
        }
    }

    @Test public void degenerateDetailProjectionGetsANonzeroPrivateChart(){
        MeshData input=body(new float[]{0,0,0, .8f,0,0, 0,.8f,0},0,1,2);
        MaxTextureAtlas atlas=new MaxTextureAtlas(input,BOUNDS,64,(x,y,z,uv)->{uv[0]=uv[1]=.5f;return true;});
        assertEquals(1,atlas.isolated);
        float[] uv=atlas.mesh.getTexCoords();
        assertTrue(uv[0]<uv[2]&&uv[1]<uv[5]);
        for(float c:uv)assertTrue(c>0&&c<1);
    }

    @Test public void interruptionIsNeverTreatedAsAnAtlasFallback(){
        Thread.currentThread().interrupt();
        try{
            new MaxTextureAtlas(body(new float[]{0,0,0, .8f,0,0, 0,.8f,0},0,1,2),BOUNDS,64,null);
            fail("Cancellation ignored");
        }catch(CancellationException expected){assertTrue(Thread.currentThread().isInterrupted());}
        finally{Thread.interrupted();}
    }
}
