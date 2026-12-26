package com.chasmet.modeliseur3d.sf3d;

import static com.chasmet.modeliseur3d.sf3d.Sf3dTiles.*;
import static org.junit.Assert.*;
import java.nio.*;
import java.io.*;
import org.junit.Test;

public class Sf3dTilesTest {
    @Test public void tileBoundariesShareNeighboursWithoutWritingHalo(){
        FloatBuffer plane=allocate((SIDE+2)*ROW);
        for(int band=0;band<BANDS;band++){
            FloatBuffer out=outputBand(plane,band);
            assertEquals(HEIGHT*ROW,out.remaining());
            for(int j=0;j<HEIGHT;j++){
                out.put(j*ROW,band*HEIGHT+j+1);
                out.put((j+1)*ROW-1,-(band*HEIGHT+j+1));
            }
        }
        for(int band=0;band<BANDS;band++){
            FloatBuffer in=inputBand(plane,band);
            assertEquals(ByteOrder.nativeOrder(),in.order());
            assertEquals((HEIGHT+2)*ROW,in.remaining());
            for(int j=0;j<HEIGHT+2;j++){
                int r=band*HEIGHT+j;
                int value=r>96?0:r;
                assertEquals(value,in.get(j*ROW),0);
                assertEquals(-value,in.get((j+1)*ROW-1),0);
            }
        }
        assertEquals(0,plane.position());assertEquals(75,STEPS);
    }
    @Test public void outputIsChannelMajorWithNoBandOrPlaneOverlap(){
        FloatBuffer all=allocate(3*CHANNELS_OUT*OUT_STRIDE);
        FloatBuffer tile=allocate(CHANNELS_OUT*OUT_BAND);
        for(int p=0;p<3;p++)for(int b=0;b<BANDS;b++){
            for(int c=0;c<CHANNELS_OUT;c++){
                int key=10000*p+100*b+c+1;
                tile.put(c*OUT_BAND,key);tile.put((c+1)*OUT_BAND-1,-key);
            }
            collect(all,tile,p,b);
        }
        for(int p=0;p<3;p++)for(int c=0;c<CHANNELS_OUT;c++)for(int b=0;b<BANDS;b++){
            int index=(p*40+c)*384*384+b*64*384;
            int key=10000*p+100*b+c+1;
            assertEquals(key,all.get(index),0);
            assertEquals(-key,all.get(index+64*384-1),0);
        }
        assertEquals(0,all.position());
    }
    @Test public void oldPackCleanupKeepsUnrelatedData()throws Exception{
        File tmp=java.nio.file.Files.createTempDirectory("sf3d-pack-").toFile();
        File models=new File(tmp,Sf3dPack.VERSION+"/models");
        File runtime=new File(tmp,Sf3dPack.VERSION+"/runtime");
        assertTrue(models.mkdirs());assertTrue(runtime.mkdirs());
        File unrelated=new File(tmp,"example.glb"),old=new File(runtime,"ort.all.min.js"),newTile=new File(models,"sync34_tile0.onnx");
        try{
            assertTrue(unrelated.createNewFile());assertTrue(old.createNewFile());assertTrue(newTile.createNewFile());
            new Sf3dPack(tmp).remove();
            assertTrue(unrelated.isFile());assertFalse(old.exists());assertFalse(newTile.exists());
            assertEquals(609125559L+62398010L+4*193444416L+127213480L+127912L,Sf3dPack.bytes());
        }finally{unrelated.delete();old.delete();newTile.delete();models.delete();runtime.delete();models.getParentFile().delete();tmp.delete();}
    }
}
