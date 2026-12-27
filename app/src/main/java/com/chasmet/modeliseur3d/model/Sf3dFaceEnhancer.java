package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import com.chasmet.modeliseur3d.sf3d.Sf3dMesh;
import java.util.Arrays;

/** Projects the confirmed face crop into the visible front of the SF3D mesh, then reuses
 * the bounded real 468-landmark fitting routine from TripoSR. No hidden geometry edited. */
public final class Sf3dFaceEnhancer {
    private static final float FOV=(float)Math.tan(Math.toRadians(20)),DIST=1.6f;
    private static float u(float[] p,int i){return .5f+p[i+1]/(2*(DIST-p[i])*FOV);}
    private static float v(float[] p,int i){return .5f-p[i+2]/(2*(DIST-p[i])*FOV);}
    private static float sx(Bitmap b){return .85f*b.getWidth()/Math.max(b.getWidth(),b.getHeight());}
    private static float sy(Bitmap b){return .85f*b.getHeight()/Math.max(b.getWidth(),b.getHeight());}
    private static int cell(float u,float v){return u>=0&&u<1&&v>=0&&v<1?(int)(v*128)*128+(int)(u*128):-1;}
    private static float[] depth(Sf3dMesh m){float[] d=new float[128*128];Arrays.fill(d,Float.NEGATIVE_INFINITY);float[] p=m.positions;for(int i=0;i<p.length;i+=3){int k=cell(u(p,i),v(p,i));if(k>=0)d[k]=Math.max(d[k],p[i]);}return d;}
    public static boolean fit(Sf3dMesh mesh,Bitmap bitmap,TripoDetailRegion region,TripoFaceRelief face,float strength){
        if(region==null||face==null||strength<=0)return false;
        float[] p=mesh.positions,normal=mesh.normals(),rot=p.clone(),uv=new float[p.length/3*2];
        Arrays.fill(uv,-1);
        for(int i=0;i<p.length;i+=3){
            rot[i]=p[i+1];rot[i+1]=p[i+2];rot[i+2]=p[i];
        }
        // Use the exact same silhouette registration and visibility as bakeMax.
        // Fitting only changes depth, preserving the front chart's XY coordinates.
        MeshData front=new MeshData(rot,new float[rot.length],new float[uv.length],mesh.indices);
        TripoSRPhotoTexture.FrontProjection camera=TripoSRPhotoTexture.frontProjection(front,bitmap,region);
        float[] xy=new float[2];
        int hits=0;
        for(int i=0;i<rot.length;i+=3){
            if(normal[i]<.3f || !camera.visible(rot[i],rot[i+1],rot[i+2])
                    || !camera.source(rot[i],rot[i+1],xy) || !region.contains(xy[0],xy[1]))continue;
            uv[i/3*2]=(xy[0]-region.left)/(region.right-region.left);
            uv[i/3*2+1]=(xy[1]-region.top)/(region.bottom-region.top);
            hits++;
        }
        if(hits<24 || !face.fit(rot,mesh.indices,uv,camera.width(region),strength))return false;
        for(int i=0;i<p.length;i+=3)p[i]=rot[i+2];
        return true;
    }
    /** Optional faithful photo color only on the visible front, soft at silhouette. */
    public static void photo(Sf3dMesh mesh,Bitmap bitmap,float[] color,float weight){
        if(weight<=0)return;float[] p=mesh.positions,normal=mesh.normals(),d=depth(mesh);float xs=sx(bitmap),ys=sy(bitmap);
        for(int i=0;i<p.length;i+=3){float a=u(p,i),b=v(p,i);int c=cell(a,b);if(c<0||normal[i]<.5f||p[i]<d[c]-.025f)continue;float x=(a-.5f)/xs+.5f,y=(b-.5f)/ys+.5f;if(x<.01f||x>.99f||y<.01f||y>.99f)continue;int rgb=bitmap.getPixel(Math.round(x*(bitmap.getWidth()-1)),Math.round(y*(bitmap.getHeight()-1)));float w=weight*Math.min(1,(normal[i]-.5f)*2)*(rgb>>>24)/255f;if(w<=0)continue;
            for(int k=0;k<3;k++){float srgb=((rgb>>(16-8*k))&255)/255f,linear=srgb<=.04045f?srgb/12.92f:(float)Math.pow((srgb+.055f)/1.055f,2.4);color[i+k]=color[i+k]*(1-w)+linear*w;}}
    }
}
