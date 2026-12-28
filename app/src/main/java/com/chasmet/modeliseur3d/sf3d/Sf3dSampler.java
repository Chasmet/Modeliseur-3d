package com.chasmet.modeliseur3d.sf3d;

import java.nio.FloatBuffer;

/** Exact separable bilinear sampling of the three learned 384x384 planes.
 * Transpose to texel-major order once. Each query visits twelve contiguous 40-float blocks. */
final class Sf3dSampler {
    static final int SIDE=384,CHANNELS=40,AREA=SIDE*SIDE,FEATURES=3*CHANNELS;
    final float[] data;
    Sf3dSampler(FloatBuffer planes,Runnable check){
        if(planes.capacity()!=3*CHANNELS*AREA)throw new IllegalArgumentException("Plans 3D invalides");
        data=new float[planes.capacity()];
        float[] channel=new float[AREA];
        for(int p=0;p<3;p++)for(int c=0;c<CHANNELS;c++){
            check.run();
            FloatBuffer f=planes.duplicate();f.clear();f.position((p*CHANNELS+c)*AREA);f.get(channel);
            for(int i=0;i<AREA;i++)data[(p*AREA+i)*CHANNELS+c]=channel[i];
        }
    }
    void sample(float[] xyz,int count,float[] samples,Runnable check){
        if(count<0||xyz.length<3*count||samples.length<FEATURES*count)throw new IllegalArgumentException("Taille du lot invalide");
        for(int i=0;i<count;i++){
            if((i&255)==0)check.run();
            // The original graph concatenates XY, XZ, YZ in this order.
            float x=xyz[3*i],y=xyz[3*i+1],z=xyz[3*i+2];
            plane(x,y,0,samples,i*FEATURES);
            plane(x,z,1,samples,i*FEATURES+CHANNELS);
            plane(y,z,2,samples,i*FEATURES+2*CHANNELS);
        }
    }
    /** Each decoder plane depends on two axes only. Cache its n*n exact
     * interpolations for one lattice, including nonuniform SF3D coordinates.
     * No reference to the original 384² planes or the field is retained. */
    static final class Table {
        private final int n;
        private final float[] xy,xz,yz;
        private Table(int n){
            this.n=n;
            int size=n*n*CHANNELS;
            xy=new float[size];xz=new float[size];yz=new float[size];
        }
        void sample(int[] targets,int count,float[] samples,Runnable check){
            if(count<0||count>targets.length||count>samples.length/FEATURES)
                throw new IllegalArgumentException("Taille du lot invalide");
            int area=n*n;
            for(int i=0;i<count;i++){
                if((i&255)==0)check.run();
                int id=targets[i];
                if(id<0||id>=area*n)throw new IllegalArgumentException("Position hors grille");
                int z=id/area,yzIndex=id/n,x=id-yzIndex*n,dest=i*FEATURES;
                System.arraycopy(xy,(id-z*area)*CHANNELS,samples,dest,CHANNELS);
                System.arraycopy(xz,(z*n+x)*CHANNELS,samples,dest+CHANNELS,CHANNELS);
                System.arraycopy(yz,yzIndex*CHANNELS,samples,dest+2*CHANNELS,CHANNELS);
            }
        }
    }

    Table prepare(Sf3dDetailField field,Runnable check){
        Runtime r=Runtime.getRuntime();
        return prepare(field,check,r.maxMemory()-(r.totalMemory()-r.freeMemory()));
    }
    Table prepare(Sf3dDetailField field,Runnable check,long available){
        check.run();
        int n=field.side;
        // The field has already been allocated. Keep headroom for the decoder
        // and fall back to direct sampling if the optional tables don't fit.
        if(available<64L*1024*1024+4L*n*n*FEATURES)return null;
        Table table;
        try{table=new Table(n);}catch(OutOfMemoryError fragmented){return null;}
        float[] axis=new float[n*3];
        for(int i=0;i<n;i++)field.point(i*(n*n+n+1),axis,i*3);
        for(int j=0;j<n;j++){
            check.run();
            for(int i=0;i<n;i++){
                int dst=(j*n+i)*CHANNELS;
                plane(axis[3*i],axis[3*j+1],0,table.xy,dst);
                plane(axis[3*i],axis[3*j+2],1,table.xz,dst);
                plane(axis[3*i+1],axis[3*j+2],2,table.yz,dst);
            }
        }
        return table;
    }
    private void plane(float a,float b,int plane,float[] out,int dest){
        // Use the same FP16 constants as in the pinned model, promoted to float32 on CPU.
        // 0.8701171875 is float16(0.87); 1.740234375 is float16(1.74).
        float u=((a+.8701171875f)/1.740234375f)*(SIDE-1),
              v=((b+.8701171875f)/1.740234375f)*(SIDE-1);
        int x=(int)Math.floor(u),y=(int)Math.floor(v);
        float dx=u-x,dy=v-y;
        int a00=at(plane,x,y),a10=at(plane,x+1,y),a01=at(plane,x,y+1),a11=at(plane,x+1,y+1);
        float w00=(1-dx)*(1-dy),w10=dx*(1-dy),w01=(1-dx)*dy,w11=dx*dy;
        if(a00>=0&&a10>=0&&a01>=0&&a11>=0){
            for(int c=0;c<CHANNELS;c++)out[dest+c]=data[a00+c]*w00+data[a10+c]*w10+data[a01+c]*w01+data[a11+c]*w11;
        }else for(int c=0;c<CHANNELS;c++)out[dest+c]=(a00>=0?data[a00+c]*w00:0)+(a10>=0?data[a10+c]*w10:0)+(a01>=0?data[a01+c]*w01:0)+(a11>=0?data[a11+c]*w11:0);
    }
    private int at(int p,int x,int y){return x<0||y<0||x>=SIDE||y>=SIDE?-1:(p*AREA+y*SIDE+x)*CHANNELS;}
}
