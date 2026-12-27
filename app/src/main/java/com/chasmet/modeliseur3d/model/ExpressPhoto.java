package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import java.util.Arrays;

/** The volume has a measured front outline. Preserve its registration without a
 * second silhouette warp. Depth and the two UV charts use the same camera. */
public final class ExpressPhoto {
    private ExpressPhoto(){}
    private static float u(float x,int w,int h){return .5f+.5f*x*Math.max(w,h)/w;}
    private static float v(float y,int w,int h){return .5f-.5f*y*Math.max(w,h)/h;}
    private static float clamp(float x){return Math.max(0,Math.min(1,x));}

    /** Search the top of a tall cutout only as a candidate. The Face Mesh model
     * must still confirm landmarks, and a manual selection always wins. */
    public static TripoDetailRegion headCandidate(Bitmap image){
        int w=image.getWidth(),h=image.getHeight();
        if(h<1.45f*w||h<380)return null;
        int left=w,right=-1,top=h;
        int[] row=new int[w];
        for(int y=0;y<.108f*h;y++){
            image.getPixels(row,0,w,0,y,w,1);
            for(int x=0;x<w;x++)if((row[x]>>>24)>160){
                left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);
            }
        }
        float width=right-left+1,cx=(left+right)*.5f;
        if(width<.054f*h||width>.148f*h||cx<w*.23f||cx>w*.77f)return null;
        float size=Math.max(.134f*h,1.42f*width);
        return new TripoDetailRegion(Math.max(0,(cx-.5f*size)/w),top/(float)h,
                Math.min(1,(cx+.5f*size)/w),Math.min(1,(top+size)/h));
    }
    public static boolean fit(MeshData m,Bitmap image,TripoDetailRegion r,TripoFaceRelief face,float strength){
        if(face==null||r==null||strength<=0)return false;
        int w=image.getWidth(),h=image.getHeight();
        float[] p=m.getPositions(),n=m.getNormals(),uv=new float[2*m.getVertexCount()];
        Arrays.fill(uv,-1);
        for(int j=0;j<m.getVertexCount();j++){
            if(n[j*3+2]<.22f)continue;
            float x=u(p[j*3],w,h),y=v(p[j*3+1],w,h);
            if(!r.contains(x,y))continue;
            uv[2*j]=(x-r.left)/(r.right-r.left);uv[2*j+1]=(y-r.top)/(r.bottom-r.top);
        }
        if(!face.fit(p,m.getIndices(),uv,2f*w*(r.right-r.left)/Math.max(w,h),strength))return false;
        System.arraycopy(OfflineMeshFinisher.normals(p,m.getIndices()),0,n,0,n.length);
        return true;
    }
    private static int mix(int a,int b,float s){
        int out=0xff000000;
        for(int shift=0;shift<=16;shift+=8){
            int x=(a>>>shift)&255,y=(b>>>shift)&255;
            out|=Math.round(x+s*(y-x))<<shift;
        }
        return out;
    }
    public static OfflineImageVolume.Result bake(MeshData mesh,Bitmap image,float photo,boolean tint,Runnable check){
        int w=image.getWidth(),h=image.getHeight(),size=w*h;
        int[] pixels=new int[size];image.getPixels(pixels,0,w,0,0,w,h);
        SgHiddenPalette palette=tint&&photo>0?SgHiddenPalette.create(pixels,w,h):null;
        // Fill a small gutter into transparent pixels to keep bilinear filtering
        // from introducing holes or a white border along fingertips.
        int[] queue=new int[size];int end=0;
        for(int i=0;i<size;i++)if((pixels[i]>>>24)>=80){
            pixels[i]|=0xff000000;queue[end++]=i;
        }else pixels[i]=0;
        if(end==0)throw new IllegalArgumentException("Détourage vide.");
        int begin=0;
        for(int pass=0;pass<12&&begin<end;pass++){
            check.run();int until=end;
            while(begin<until){
                int k=queue[begin++];
                if(k%w!=0&&pixels[k-1]==0){pixels[k-1]=pixels[k];queue[end++]=k-1;}
                if(k%w!=w-1&&pixels[k+1]==0){pixels[k+1]=pixels[k];queue[end++]=k+1;}
                if(k>=w&&pixels[k-w]==0){pixels[k-w]=pixels[k];queue[end++]=k-w;}
                if(k+w<size&&pixels[k+w]==0){pixels[k+w]=pixels[k];queue[end++]=k+w;}
            }
        }
        int[] atlas=new int[size*2];
        final int grey=0xffa4a4a4;
        for(int y=0;y<h;y++){
            if((y&31)==0)check.run();
            for(int x=0;x<w;x++){
                int source=pixels[y*w+x],a=2*w*y+x;
                atlas[a]=source==0?grey:mix(grey,source,photo);
                atlas[a+w]=palette==null?grey:palette.color((x+.5f)/w,(y+.5f)/h,-.72f,grey,photo);
            }
        }
        // Split only the UV seam. The two sides share identical rim positions.
        float[] p=mesh.getPositions(),n=mesh.getNormals();
        int count=mesh.getVertexCount(),out=0;
        int[] ids=mesh.getIndices().clone(),remap=new int[count*2];
        float[] pos=new float[p.length*2],normal=new float[p.length*2],uv=new float[4*count];
        for(int k=0;k<ids.length;k++){
            if((k&8191)==0)check.run();
            int src=ids[k],side=(k/3)&1,slot=side*count+src;
            if(remap[slot]==0){
                int i=out++;
                remap[slot]=i+1;
                System.arraycopy(p,3*src,pos,3*i,3);System.arraycopy(n,3*src,normal,3*i,3);
                float x=clamp(u(p[3*src],w,h)),y=clamp(v(p[3*src+1],w,h));
                uv[2*i]=(side*w+Math.min(w-.5f,Math.max(.5f,x*w)))/(2*w);
                uv[2*i+1]=Math.min(h-.5f,Math.max(.5f,y*h))/h;
            }
            ids[k]=remap[slot]-1;
        }
        MeshData result=new MeshData(Arrays.copyOf(pos,out*3),Arrays.copyOf(normal,out*3),Arrays.copyOf(uv,out*2),ids);
        return new OfflineImageVolume.Result(result,Bitmap.createBitmap(atlas,2*w,h,Bitmap.Config.ARGB_8888),
                palette==null?"neutral":"estimated");
    }
}
