package com.chasmet.modeliseur3d.sf3d;

import android.content.Context;
import android.graphics.Bitmap;
import com.chasmet.modeliseur3d.model.*;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.CancellationException;

/** Short, local path for a single cutout. The mesh remains useful if the
 * optional depth network isn't available. It never needs a pack download. */
public final class ExpressEngine {
    private ExpressEngine(){}
    private static OfflineDepthField depth(Context app,Bitmap image,int threads,Runnable check)throws Exception{
        try(NeuralDepthEngine engine=new NeuralDepthEngine(app,Math.min(3,threads),false)){
            check.run();
            NeuralDepthEngine.DepthMap m=engine.estimate(image);
            check.run();
            int n=224;
            float[] values=new float[n*n];
            for(int y=0;y<n;y++)for(int x=0;x<n;x++)values[y*n+x]=m.sample(x/(float)(n-1),y/(float)(n-1));
            return new OfflineDepthField(values,n,n);
        }
    }

    public static boolean generate(Context ctx, Bitmap photo, Bitmap cut, TripoDetailRegion region,
            File temp, TripoFaceRelief checkedFace, Sf3dNativeEngine.Options options,
            Sf3dNativeEngine.Progress progress, boolean harmonize, boolean useDepth)throws Exception{
        progress.check();
        progress.begin(1);
        progress.phase("Estimation locale des distances");
        OfflineDepthField map=null;
        if(useDepth){
            try{map=depth(ctx,cut,options.threads,progress::check);}
            catch(CancellationException stop){throw stop;}
            catch(Exception|LinkageError unavailable){
                progress.check();
                progress.note("Profondeur indisponible · volume selon le contour");
            }
        }
        progress.units(1,1);
        progress.begin(2);
        progress.phase("Construction du volume et des contours");
        MeshData mesh=ExpressVolume.build(cut,map,options.fine,options.smooth,progress::check);
        progress.units(1,1);
        progress.begin(9);
        SgMeshQuality.Report report=SgMeshQuality.check(mesh.getPositions(),mesh.getIndices(),(float)cut.getHeight()/cut.getWidth(),progress::check);
        progress.note(report.summary());
        progress.units(1,1);
        progress.begin(10);
        boolean applied=false;
        if(options.face&&options.detail>0){
            TripoDetailRegion r=region!=null?region:ExpressPhoto.headCandidate(cut);
            if(r!=null){
                TripoFaceRelief face=checkedFace;
                if(face==null)face=TripoFaceLandmarks.optional(ctx,photo,r,new TripoSREngine.Progress(){
                    public void check(){progress.check();}
                    public void update(String s){progress.phase(s);}
                });
                applied=ExpressPhoto.fit(mesh,photo,r,face,options.detail);
            }
        }
        progress.units(1,1);
        progress.begin(11);
        progress.phase("Texture photo · dos estimé");
        OfflineImageVolume.Result baked=ExpressPhoto.bake(mesh,photo,options.photo,harmonize,progress::check);
        try{
            progress.units(1,1);
            progress.begin(12);
            progress.phase("Enregistrement du GLB");
            JSONObject provenance=new JSONObject().put("engine","express-volume")
                    .put("appVersion","6.38.4").put("depth",map==null?"silhouette":"depth-anything-v2-small")
                    .put("back",baked.method).put("faceReliefApplied",applied).put("meshQuality",report.summary());
            ExternalViewerGlbExporter.write(temp,baked.mesh,baked.texture,provenance);
            try(FileOutputStream file=new FileOutputStream(temp,true)){file.getFD().sync();}
            progress.check();
            progress.note("Express · "+(map==null?"volume par contour":"profondeur IA")+" · "+report.triangles+" triangles");
            return applied;
        }finally{baked.texture.recycle();}
    }
}
