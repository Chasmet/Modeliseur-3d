package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ExpressVolumeTest {
    private static void box(int[] pixels,int w,int left,int top,int right,int bottom){
        for(int y=top;y<bottom;y++)Arrays.fill(pixels,w*y+left,w*y+right,0xff884421);
    }
    private static void closed(MeshData m){
        OfflineMeshFinisher.Result report=OfflineMeshFinisher.finish(m,false,0);
        assertEquals(1,report.components);
        assertEquals(0,report.boundaryEdges);
        assertEquals(0,report.repairedTriangles);
        for(float n:m.getNormals())assertTrue(Float.isFinite(n));
        float[] p=m.getPositions();
        for(float f:p)assertTrue(Float.isFinite(f));
        int[] ids=m.getIndices();
        for(int k=0;k<ids.length;k+=3){
            int a=3*ids[k],b=3*ids[k+1],c=3*ids[k+2];
            float projected=(p[b]-p[a])*(p[c+1]-p[a+1])-(p[c]-p[a])*(p[b+1]-p[a+1]);
            assertTrue(Math.abs(projected)>1e-10f);
        }
    }

    @Test public void keepsThinFingersCoatAndLegGap(){
        int w=128,h=224;int[] pixels=new int[w*h];
        box(pixels,w,54,3,74,40);
        box(pixels,w,44,32,84,172);
        box(pixels,w,17,40,111,50);
        box(pixels,w,13,48,21,106);
        box(pixels,w,107,48,115,106);
        box(pixels,w,13,106,14,118);
        box(pixels,w,18,106,19,116);
        box(pixels,w,50,154,60,220);
        box(pixels,w,68,154,78,220);
        box(pixels,w,1,1,4,4);
        Bitmap photo=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
        try{
            MeshData m=ExpressVolume.build(photo,null,true,true,()->{});
            closed(m);
            float[] p=m.getPositions();
            boolean fingertip=false,hem=false;
            for(int i=0;i<p.length;i+=3){
                float x=(p[i]+(float)w/h)*h/2, y=(1-p[i+1])*h/2;
                assertTrue(x>10);
                if(x<14 && y>117)fingertip=true;
                if(x<46 && y>168)hem=true;
                assertFalse(x>61 && x<67 && y>178);
            }
            assertTrue(fingertip && hem);
        }finally{photo.recycle();}
    }

    @Test public void diagonalBridgeAndCroppedBorderAreClosed(){
        int[] pixels=new int[32*32];
        box(pixels,32,0,0,16,16);
        box(pixels,32,16,16,32,32);
        Bitmap photo=Bitmap.createBitmap(pixels,32,32,Bitmap.Config.ARGB_8888);
        try{
            OfflineDepthField d=new OfflineDepthField(new float[]{0,1,0,1},2,2);
            MeshData m=ExpressVolume.build(photo,d,false,false,()->{});
            closed(m);
            float[] p=m.getPositions();
            float left=0,right=0;
            for(int i=0;i<p.length;i+=3) {
                if(p[i]<-.15f)left+=p[i+2];
                if(p[i]> .15f)right+=p[i+2];
            }
            assertTrue(left<0 && right>0);
        }finally{photo.recycle();}
    }

    @Test public void denseImageFitsBudgetAndCanBeCancelled(){
        Bitmap photo=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888);
        try{
            photo.eraseColor(0xff112233);
            MeshData m=ExpressVolume.build(photo,null,true,false,()->{});
            assertTrue(m.getTriangleCount()>1000 && m.getTriangleCount()<=156000);
            closed(m);
            int[] n={0};
            assertThrows(CancellationException.class,()->ExpressVolume.build(photo,null,true,false,
                    ()->{if(++n[0]==4)throw new CancellationException();}));
            photo.eraseColor(0);
            assertThrows(IllegalArgumentException.class,()->ExpressVolume.build(photo,null,false,true,()->{}));
        }finally{photo.recycle();}
    }
}
