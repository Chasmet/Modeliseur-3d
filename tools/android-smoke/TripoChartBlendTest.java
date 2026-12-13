package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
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
public class TripoChartBlendTest {
    private static final int[] IDS={0,1,2,3,4,5};
    private static final int[] WELD={0,1,2,1,0,3};
    @Test public void pairsOnlyOppositeSidesOfASharedEdge(){
        int[] pair=TripoChartBlend.pairs(IDS,WELD,6);
        assertArrayEquals(new int[]{3,4,1,0},pair);
        assertEquals(0,TripoChartBlend.pairs(IDS,IDS,6).length);
        assertEquals(0,TripoChartBlend.pairs(IDS,new int[]{0,1,2,1,4,5},6).length);
    }
    @Test public void frontAndDetailStayReadOnlyAndDistantPixelsStayStill(){
        for(int chart:new int[]{0,6}){
            int n=64;
            Bitmap atlas=Bitmap.createBitmap(n*4,n*2,Bitmap.Config.ARGB_8888);
            try{
                atlas.eraseColor(0xff303e4d);
                int sx=chart%4*n,sy=chart/4*n;
                for(int y=0;y<n;y++)for(int x=0;x<n;x++)atlas.setPixel(sx+x,sy+y,0xffd09078);
                float[] uv=new float[12];
                for(int i=0;i<6;i++){
                    int x=(i<3?sx:n)+(i==0||i==4?18:40);
                    int y=(i<3?sy:0)+(i==2||i==5?48:30);
                    uv[2*i]=(x+.5f)/(4*n);uv[2*i+1]=(y+.5f)/(2*n);
                }
                assertEquals(0,TripoChartBlend.correct(atlas,uv,IDS,WELD,6,0));
                assertTrue(TripoChartBlend.correct(atlas,uv,IDS,WELD,6,.9f)>0);
                assertEquals(0xffd09078,atlas.getPixel(sx+25,sy+30));
                assertTrue((atlas.getPixel(n+25,30)>>16&255)>150);
                assertEquals(0xff303e4d,atlas.getPixel(n+25,35));
                assertEquals(0xff303e4d,atlas.getPixel(2*n+25,30));
            }finally{atlas.recycle();}
        }
    }
    @Test public void cancellationAndNoHead(){
        Thread.currentThread().interrupt();
        try{assertThrows(CancellationException.class,()->TripoChartBlend.pairs(IDS,WELD,6));}
        finally{Thread.interrupted();}
        assertEquals(.19f,TripoProfileRepair.protectTop(new float[]{0,0,0},null),0);
    }
}
