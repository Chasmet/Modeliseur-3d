package com.chasmet.modeliseur3d.sf3d;

/** Dense coordinates, sparse true neural refinement. Interpolated samples are used only
 * away from the candidate surface; a one-coarse-cell halo catches narrow details. */
final class Sf3dDetailField {
    static final float RADIUS=.87f,ISO=10f;
    final int side;
    final float[] density,offset;
    final int[] colors;
    Sf3dDetailField(int n,boolean fine){
        if(n<16||n>160)throw new IllegalArgumentException("Résolution Max invalide");
        side=n;density=new float[n*n*n];offset=fine?new float[density.length*3]:null;colors=new int[density.length];
    }
    Sf3dDetailField resample(int n,boolean offsets,Runnable check){
        if(n==side&&offsets==(offset!=null))return this;
        Sf3dDetailField f=new Sf3dDetailField(n,offsets);
        for(int i=0;i<f.density.length;i++){
            if((i&4095)==0)check.run();f.interpolate(i,this);
        }
        return f;
    }
    // Keep the learned colors even if the fine field has no usable crossings.
    Sf3dMesh recoverMax(Sf3dDetailField coarse,Runnable check,java.util.function.IntConsumer onGrid){
        try{return meshWithinBudget(check,onGrid);}catch(Sf3dMesh.NoSurface|Sf3dMesh.TooComplex ex){
            if(coarse!=null&&coarse!=this)try{return coarse.meshWithinBudget(check,onGrid);}catch(Sf3dMesh.NoSurface|Sf3dMesh.TooComplex ignored){}
            Sf3dDetailField f=side>72?resample(64,false,check):this;
            float[] shifted=new float[f.density.length];
            for(float shift:new float[]{.5f,1f,2f,-.5f,-1f}){
                for(int i=0;i<shifted.length;i++){if((i&4095)==0)check.run();shifted[i]=f.density[i]+shift;}
                try{
                    Sf3dMesh mesh=Sf3dMesh.extract(shifted,null,f.side,check);
                    SgMeshQuality.check(SgSurface.viewer(mesh),mesh.indices,1f,check);
                    onGrid.accept(f.side);return mesh;
                }catch(Sf3dMesh.NoSurface|Sf3dMesh.TooComplex|SgMeshQuality.Rejected ignored){}
            }
            throw ex;
        }
    }
    // Retry only meshing, retaining full-resolution colours for the UV atlas.
    Sf3dMesh meshWithinBudget(Runnable check,java.util.function.IntConsumer onGrid){
        int n=side;
        while(true){
            check.run();
            try{
                Sf3dDetailField f=resample(n,offset!=null,check);
                Sf3dMesh mesh;
                try{mesh=Sf3dMesh.extract(f.density,f.offset,n,check);}
                catch(IllegalArgumentException ex){
                    if(f.offset==null||!"Sommet non fini".equals(ex.getMessage()))throw ex;
                    mesh=Sf3dMesh.extract(f.density,null,n,check);
                }
                onGrid.accept(n);
                return mesh;
            }catch(Sf3dMesh.TooComplex full){
                if(n<=32)throw full;
                n=n>128?128:n>95?95:n>72?72:n>48?48:n>40?40:32;
            }
        }
    }
    static int idx(int x,int y,int z,int n){return (z*n+y)*n+x;}
    static int rgb(float r,float g,float b){return 0xff000000|(srgb(r)<<16)|(srgb(g)<<8)|srgb(b);}
    private static int srgb(float v){if(!Float.isFinite(v))throw new IllegalArgumentException("Couleur IA non finie");v=Math.max(0,Math.min(1,v));return Math.max(0,Math.min(255,Math.round(255*(v<=.0031308f?12.92f*v:1.055f*(float)Math.pow(v,1/2.4)-.055f))));}
    static boolean[] candidateCells(Sf3dDetailField coarse,Runnable check){
        int n=coarse.side,m=n-1;boolean[] selected=new boolean[m*m*m],expanded=new boolean[selected.length];
        for(int z=0;z<m;z++){
            check.run();
            for(int y=0;y<m;y++)for(int x=0;x<m;x++){
                float min=Float.POSITIVE_INFINITY,max=0;
                for(int dz=0;dz<2;dz++)for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++){
                    float v=coarse.density[idx(x+dx,y+dy,z+dz,n)];min=Math.min(min,v);max=Math.max(max,v);
                }
                selected[idx(x,y,z,m)]=max>=1.5f&&min<=25f;
            }
        }
        for(int z=0;z<m;z++){
            check.run();
            for(int y=0;y<m;y++)for(int x=0;x<m;x++){
                if(!selected[idx(x,y,z,m)])continue;
                for(int zz=Math.max(0,z-1);zz<=Math.min(m-1,z+1);zz++)
                    for(int yy=Math.max(0,y-1);yy<=Math.min(m-1,y+1);yy++)
                        for(int xx=Math.max(0,x-1);xx<=Math.min(m-1,x+1);xx++)expanded[idx(xx,yy,zz,m)]=true;
            }
        }
        return expanded;
    }
    boolean exact(int i,Sf3dDetailField coarse,boolean[] mask){
        float f=(coarse.side-1f)/(side-1f);int m=coarse.side-1;
        int x=Math.min(m-1,(int)((i%side)*f)),y=Math.min(m-1,(int)(((i/side)%side)*f)),z=Math.min(m-1,(int)((i/(side*side))*f));
        return mask[idx(x,y,z,m)];
    }
    void interpolate(int i,Sf3dDetailField coarse){
        float f=(coarse.side-1f)/(side-1f),x=(i%side)*f,y=((i/side)%side)*f,z=(i/(side*side))*f;
        int n=coarse.side,ix=Math.min(n-2,(int)x),iy=Math.min(n-2,(int)y),iz=Math.min(n-2,(int)z);
        float dx=x-ix,dy=y-iy,dz=z-iz;
        float d=0,r=0,g=0,b=0;
        for(int zz=0;zz<2;zz++)for(int yy=0;yy<2;yy++)for(int xx=0;xx<2;xx++){
            int j=idx(ix+xx,iy+yy,iz+zz,n);
            float w=(xx==0?1-dx:dx)*(yy==0?1-dy:dy)*(zz==0?1-dz:dz);
            d+=w*coarse.density[j];int c=coarse.colors[j];
            r+=w*((c>>>16)&255);g+=w*((c>>>8)&255);b+=w*(c&255);
            if(offset!=null&&coarse.offset!=null)for(int k=0;k<3;k++)offset[3*i+k]+=w*coarse.offset[3*j+k];
        }
        density[i]=d;colors[i]=0xff000000|(Math.round(r)<<16)|(Math.round(g)<<8)|Math.round(b);
    }
    /** Model viewer axes are Y,Z,X from the source neural field. */
    int surfaceColor(float x,float y,float z){
        int n=side;float fx=coordinate(z,n),fy=coordinate(x,n),fz=coordinate(y,n);
        int ix=Math.min(n-2,(int)fx),iy=Math.min(n-2,(int)fy),iz=Math.min(n-2,(int)fz);
        float dx=fx-ix,dy=fy-iy,dz=fz-iz,r=0,g=0,b=0;
        for(int zz=0;zz<2;zz++)for(int yy=0;yy<2;yy++)for(int xx=0;xx<2;xx++){
            float w=(xx==0?1-dx:dx)*(yy==0?1-dy:dy)*(zz==0?1-dz:dz);
            int c=colors[idx(ix+xx,iy+yy,iz+zz,n)];
            r+=w*((c>>>16)&255);g+=w*((c>>>8)&255);b+=w*(c&255);
        }
        return 0xff000000|(Math.round(r)<<16)|(Math.round(g)<<8)|Math.round(b);
    }
    private static float coordinate(float v,int n){return Math.max(0,Math.min(n-1,(v+RADIUS)/(2*RADIUS)*(n-1)));}
}
