package com.chasmet.modeliseur3d.model;

/**
 * Check the geometry of the triangle itself after smooth-normal visibility
 * selection. A smooth normal cannot tell if a chart collapses an edge.
 * Never redirect an occluded triangle to a photographic chart.
 */
final class SgUvProjection {
    private SgUvProjection(){}

    static int choose(int chart,float[] p,int[] ids,int i,boolean head){
        int a=3*ids[i],b=3*ids[i+1],c=3*ids[i+2];
        double ux=(double)p[b]-p[a],uy=(double)p[b+1]-p[a+1],uz=(double)p[b+2]-p[a+2];
        double vx=(double)p[c]-p[a],vy=(double)p[c+1]-p[a+1],vz=(double)p[c+2]-p[a+2];
        double x=uy*vz-uz*vy,y=uz*vx-ux*vz,z=ux*vy-uy*vx;
        double ax=Math.abs(x),ay=Math.abs(y),az=Math.abs(z);
        double length=Math.sqrt(x*x+y*y+z*z);
        if(!(length>0))return chart;
        if(chart==0){
            // A grazing/front occlusion would pull an eye or ear across the temple.
            if(z>=(head?.32:.12)*length)return 0;
        }else if((chart<2?az:chart<4?ax:ay)>=.16*length)return chart;
        if(az>=Math.max(ax,ay))return 1;
        if(ax>=ay)return x>0?2:3;
        return y>0?4:5;
    }

    /** At the change of chart, taper smoothly to the same material as the side. */
    static float frontal(float nz){
        float t=Math.min(1f,Math.max(0f,(nz-.10f)/.31f));
        return t*t*(3-2*t);
    }

    static boolean collapsed(float[] uv,int[] ids,int i) {
        int a=2*ids[i],b=2*ids[i+1],c=2*ids[i+2];
        double u=(double)uv[b]-uv[a],v=(double)uv[b+1]-uv[a+1];
        return u*((double)uv[c+1]-uv[a+1])==v*((double)uv[c]-uv[a]);
    }
}
