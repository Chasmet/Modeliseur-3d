package com.chasmet.modeliseur3d.sf3d;

import java.nio.FloatBuffer;
import java.util.concurrent.CancellationException;
import org.junit.Test;
import static org.junit.Assert.*;

public class Sf3dSamplerTest {
    private static final Runnable CHECK=()->{};
    private static Sf3dSampler data(){
        FloatBuffer input=FloatBuffer.allocate(Sf3dSampler.AREA*Sf3dSampler.FEATURES);
        for(int i=0;i<input.capacity();i++)input.put((i*0x9e3779b9)/2147483648f);
        return new Sf3dSampler(input,CHECK);
    }

    private static void verify(Sf3dSampler sampler,Sf3dDetailField field){
        Sf3dSampler.Table table=sampler.prepare(field,CHECK);
        assertNotNull(table);
        int n=field.side;
        // A Latin square visits every pair on each of XY, XZ and YZ.
        // Also cover both endpoints, repeated indices and a short final batch.
        int[] ids=new int[257];
        float[] xyz=new float[3*ids.length];
        float[] expected=new float[ids.length*Sf3dSampler.FEATURES],actual=expected.clone();
        for(int start=0;start<n*n+2;start+=ids.length){
            int count=Math.min(ids.length,n*n+2-start);
            for(int i=0;i<count;i++){
                int k=start+i,x=k%n,y=k/n;
                ids[i]=k==n*n?0:k>n*n?n*n*n-1:Sf3dDetailField.idx(x,y,(x+y)%n,n);
                field.point(ids[i],xyz,3*i);
            }
            sampler.sample(xyz,count,expected,CHECK);
            table.sample(ids,count,actual,CHECK);
            for(int k=0;k<actual.length;k++)
                assertEquals(Float.floatToRawIntBits(expected[k]),Float.floatToRawIntBits(actual[k]));
        }
        assertThrows(IllegalArgumentException.class,()->table.sample(new int[]{n*n*n},1,actual,CHECK));
        assertThrows(CancellationException.class,()->table.sample(ids,1,actual,()->{throw new CancellationException();}));
    }

    @Test public void exactForUniformAndIndependentlyFocusedAxes(){
        Sf3dSampler sampler=data();
        Sf3dDetailField scout=new Sf3dDetailField(64,false);
        assertNull(sampler.prepare(scout,CHECK,1024));
        int[] ticks={0};
        assertThrows(CancellationException.class,()->sampler.prepare(scout,()->{
            if(++ticks[0]==4)throw new CancellationException();
        }));
        verify(sampler,scout);
        for(int z=3;z<44;z++)for(int y=16;y<21;y++)for(int x=49;x<60;x++)
            scout.density[Sf3dDetailField.idx(x,y,z,64)]=11;
        for(int n:new int[]{95,128,160}){
            Sf3dGrid grid=Sf3dGrid.focus(scout,n,CHECK);
            assertNotSame(Sf3dGrid.UNIFORM,grid);
            verify(sampler,new Sf3dDetailField(n,false,grid));
        }
    }
}
