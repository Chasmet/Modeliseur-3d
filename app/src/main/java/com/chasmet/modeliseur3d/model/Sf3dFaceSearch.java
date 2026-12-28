package com.chasmet.modeliseur3d.model;

import android.content.Context;
import android.graphics.Bitmap;

/** The silhouette only proposes a crop. It never authorizes a facial edit.
 * Both detection paths must pass the same existing local 468-point check. */
public final class Sf3dFaceSearch {
    public final TripoDetailRegion region;
    public final TripoFaceRelief landmarks;
    private Sf3dFaceSearch(TripoDetailRegion region,TripoFaceRelief landmarks){
        this.region=region;this.landmarks=landmarks;
    }

    public static Sf3dFaceSearch detect(Context context,Bitmap cut,TripoSREngine.Progress progress){
        progress.check();
        TripoDetailRegion nativeCrop=TripoFaceLocator.locate(cut);
        if(nativeCrop!=null){
            TripoFaceRelief points=TripoFaceLandmarks.optional(context,cut,nativeCrop,progress);
            if(points!=null)return new Sf3dFaceSearch(nativeCrop,points);
        }
        progress.check();
        TripoDetailRegion proposal=upperSilhouette(cut);
        if(proposal!=null){
            progress.update("Vérification du visage sur le personnage en pied…");
            TripoFaceRelief points=TripoFaceLandmarks.optional(context,cut,proposal,progress);
            if(points!=null)return new Sf3dFaceSearch(proposal,points);
        }
        return null;
    }

    static TripoDetailRegion upperSilhouette(Bitmap cut){
        int w=cut.getWidth(),h=cut.getHeight();
        if(h<380||h<1.10f*w||w<64)return null;
        int left=w,right=-1,top=h,rows=0;
        int[] line=new int[w];
        for(int y=0;y<.106f*h;y++){
            cut.getPixels(line,0,w,0,y,w,1);
            int l=w,r=-1;
            for(int x=0;x<w;x++)if((line[x]>>>24)>160){l=Math.min(l,x);r=x;}
            if(r-l<.025f*h)continue;
            rows++;left=Math.min(left,l);right=Math.max(right,r);top=Math.min(top,y);
        }
        float width=right-left+1,cx=(left+right)*.5f;
        if(rows<.04f*h||width<.048f*h||width>.155f*h||cx<w*.18f||cx>w*.82f)return null;
        float size=Math.max(.132f*h,1.40f*width);
        float cy=top+.074f*h;
        return new TripoDetailRegion(Math.max(0,(cx-.5f*size)/w),Math.max(0,(cy-.5f*size)/h),
                Math.min(1,(cx+.5f*size)/w),Math.min(1,(cy+.5f*size)/h));
    }
}
