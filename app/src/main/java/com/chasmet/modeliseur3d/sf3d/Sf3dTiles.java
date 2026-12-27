package com.chasmet.modeliseur3d.sf3d;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** A full 96x96 plane with one zero halo row on each end. Middle bands
 * read their true neighbours, including across boundaries. No downscaling. */
final class Sf3dTiles {
    static final int SIDE=96, CHANNELS=1024, ROW=SIDE*CHANNELS, PLANE=SIDE*ROW;
    static final int HEIGHT=16, BANDS=SIDE/HEIGHT, CHANNELS_OUT=40, WIDTH=SIDE*4;
    static final int OUT_STRIDE=WIDTH*WIDTH, OUT_BAND=HEIGHT*4*WIDTH;
    static final int STEPS=3*(1+4*BANDS);
    static FloatBuffer allocate(int count) {
        return ByteBuffer.allocateDirect(Math.multiplyExact(count,4)).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    static FloatBuffer view(FloatBuffer data,int offset,int size) {
        if(offset<0||size<0||offset>data.capacity()-size)throw new IllegalArgumentException("Plage de tenseur invalide");
        FloatBuffer f=data.duplicate();
        f.clear();f.position(offset);f.limit(offset+size);
        return f.slice();
    }
    static FloatBuffer inputBand(FloatBuffer data,int band) {
        return view(data,band*HEIGHT*ROW,(HEIGHT+2)*ROW);
    }
    static FloatBuffer outputBand(FloatBuffer data,int band) {
        return view(data,(1+band*HEIGHT)*ROW,HEIGHT*ROW);
    }
    static void collect(FloatBuffer dst,FloatBuffer strip,int plane,int band) {
        if(plane<0||plane>=3||band<0||band>=BANDS)throw new IllegalArgumentException("Bande hors plage");
        for(int channel=0;channel<CHANNELS_OUT;channel++){
            int pos=(plane*CHANNELS_OUT+channel)*OUT_STRIDE+band*OUT_BAND;
            view(dst,pos,OUT_BAND).put(view(strip,channel*OUT_BAND,OUT_BAND));
        }
    }
    private Sf3dTiles(){}
}
