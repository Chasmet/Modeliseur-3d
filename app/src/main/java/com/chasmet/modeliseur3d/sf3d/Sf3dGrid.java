package com.chasmet.modeliseur3d.sf3d;

/** Separable SF3D sampling map. The lattice still covers the full decoder cube.
 * Concentrate intervals over the occupied region, leaving both ends anchored.
 * Mesh vertices travel through the forward map and texture lookups through its inverse. */
final class Sf3dGrid {
    static final Sf3dGrid UNIFORM=new Sf3dGrid(Axis.LINEAR,Axis.LINEAR,Axis.LINEAR);
    private final Axis[] axes;
    private Sf3dGrid(Axis x,Axis y,Axis z){axes=new Axis[]{x,y,z};}

    private static final class Axis {
        static final Axis LINEAR=new Axis(0,1,1);
        final float lo,hi,left,right,outer,inner;
        Axis(float lo,float hi,float outer){
            this.lo=lo;this.hi=hi;this.outer=outer;
            left=lo*outer;right=1-(1-hi)*outer;
            inner=(right-left)/(hi-lo);
        }
        // Both directions use normalized [0,1] coordinates.
        float world(float t){
            return t<left?t/outer:t>right?1-(1-t)/outer:lo+(t-left)/inner;
        }
        float lattice(float u){
            return u<lo?u*outer:u>hi?1-(1-u)*outer:left+(u-lo)*inner;
        }
        static Axis focus(int low,int high,int intervals,int target){
            float lo=Math.max(0,low-3)/(float)intervals;
            float hi=Math.min(intervals,high+3)/(float)intervals;
            float extent=hi-lo;
            if(extent>=.90f)return LINEAR;
            // Keep at least the scout density outside. Limit concentration on thin axes
            // so that no direction gains more than 80% over uniform spacing.
            float outer=Math.max(Math.max(.60f,intervals/(float)target),1-.80f*extent/(1-extent));
            return outer>=1?LINEAR:new Axis(lo,hi,outer);
        }
    }

    static Sf3dGrid focus(Sf3dDetailField scout,int target,Runnable check){
        int n=scout.side;
        if(target<=n)return UNIFORM;
        int[] lo={n,n,n},hi={-1,-1,-1};
        int hits=0;
        for(int z=0;z<n;z++){
            check.run();
            for(int y=0;y<n;y++)for(int x=0;x<n;x++){
                float density=scout.density[Sf3dDetailField.idx(x,y,z,n)];
                if(density<.5f*Sf3dDetailField.ISO)continue;
                if(density>=Sf3dDetailField.ISO)hits++;
                lo[0]=Math.min(lo[0],x);lo[1]=Math.min(lo[1],y);lo[2]=Math.min(lo[2],z);
                hi[0]=Math.max(hi[0],x);hi[1]=Math.max(hi[1],y);hi[2]=Math.max(hi[2],z);
            }
        }
        if(hits<8)return UNIFORM;
        Axis x=Axis.focus(lo[0],hi[0],n-1,target-1),y=Axis.focus(lo[1],hi[1],n-1,target-1);
        Axis z=Axis.focus(lo[2],hi[2],n-1,target-1);
        return x==Axis.LINEAR&&y==Axis.LINEAR&&z==Axis.LINEAR?UNIFORM:new Sf3dGrid(x,y,z);
    }

    float gain(int axis){return axes[axis].inner;}
    float fraction(int axis,float t){return axes[axis].world(t);}
    float index(int axis,float position,int n){
        float u=(position+Sf3dDetailField.RADIUS)/(2*Sf3dDetailField.RADIUS);
        return Math.max(0,Math.min(n-1,axes[axis].lattice(u)*(n-1)));
    }
    private float world(int axis,float position){
        if(axes[axis]==Axis.LINEAR)return position;
        float r=Sf3dDetailField.RADIUS;
        return -r+2*r*axes[axis].world((position+r)/(2*r));
    }
    void mapPoint(float[] positions,int at){
        for(int axis=0;axis<3;axis++)positions[at+axis]=world(axis,positions[at+axis]);
    }
    Sf3dMesh mapMesh(Sf3dMesh mesh,Runnable check){
        if(this!=UNIFORM)for(int i=0;i<mesh.positions.length;i+=3){
            if((i&4095)==0)check.run();
            mapPoint(mesh.positions,i);
        }
        return mesh;
    }
}
