package com.chasmet.modeliseur3d.background;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.chasmet.modeliseur3d.model.*;
import com.chasmet.modeliseur3d.diagnostics.DiagnosticLog;
import com.chasmet.modeliseur3d.update.UpdateManager;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.CancellationException;

/** Manual workshop pipeline using isolated job inputs and application context only. */
final class ManualGlbPipeline {
    private static final String[] VIEWS={"Face","Dos","Profil droit","Profil gauche"};
    private final Context context;
    private final File folder;
    private final String jobId;
    private final SharedPreferences prefs;
    private final TripoSREngine.Progress progress;
    private final int inputLimit;
    ManualGlbPipeline(Context context,File folder,String jobId,int inputLimit,TripoSREngine.Progress progress){
        this.context=context.getApplicationContext();this.folder=folder;this.jobId=jobId;
        this.inputLimit=inputLimit;this.progress=progress;
        this.prefs=this.context.getSharedPreferences("manual_glb_job",Context.MODE_PRIVATE);
    }
    private File source(int i){return new File(folder,"image-"+i+".png");}
    private File cutout(int i){return new File(folder,"cutout-"+i+".png");}
    private File depthCache(int i){return new File(folder,"depth-"+i+".bin");}
    private File learnedCache(int i){return new File(folder,"triposr-"+i+".bin");}
    private String key(String name,int i){return name+(i==0?"":"_"+i);}
    private File model(String id){return new File(context.getFilesDir(),"cloud_models/"+id+".glb");}
    private void checkpoint(){progress.check();if(Thread.currentThread().isInterrupted())throw new CancellationException();}
    private void message(String value){progress.update(value);}
    private void saveBitmap(Bitmap bitmap,File target)throws IOException{
        File part=new File(target.getPath()+".part");
        try {
            try(FileOutputStream out=new FileOutputStream(part)){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Image non enregistrée");out.getFD().sync();}
            checkpoint();if(!part.renameTo(target))throw new IOException("Image non enregistrée");
        }finally{part.delete();}
    }
    private File prepareCutout(int slot,int tolerance,boolean useAi)throws Exception{
        String cache="v3-soft-alpha:"+inputLimit+":"+source(slot).lastModified()+":"+source(slot).length()+":"+tolerance+":"+useAi;
        if(cutout(slot).isFile()&&cache.equals(prefs.getString(key("cutoutKey",slot),"")))return cutout(slot);
        checkpoint();Bitmap bitmap=BitmapFactory.decodeFile(source(slot).getAbsolutePath());
        if(bitmap==null)throw new IOException("Photo "+VIEWS[slot]+" illisible.");
        if(inputLimit==1024&&Math.max(bitmap.getWidth(),bitmap.getHeight())>1024){
            int max=Math.max(bitmap.getWidth(),bitmap.getHeight());
            Bitmap scaled=Bitmap.createScaledBitmap(bitmap,Math.max(3,bitmap.getWidth()*1024/max),Math.max(3,bitmap.getHeight()*1024/max),true);
            if(scaled!=bitmap){bitmap.recycle();bitmap=scaled;}
        }
        try(OfflineImageVolume.Prepared prepared=LocalImagePreparation.prepare(context,bitmap,tolerance,useAi,progress)){
            saveBitmap(prepared.bitmap,cutout(slot));
            prefs.edit().putString(key("cutoutKey",slot),cache).putString(key("cutoutMethod",slot),prepared.method).apply();
        }finally{bitmap.recycle();}
        return cutout(slot);
    }
    private OfflineDepthField prepareDepth(Bitmap bitmap,int slot)throws Exception{
        String cache="depth-v1:"+prefs.getString(key("cutoutKey",slot),"");
        if(depthCache(slot).isFile()&&cache.equals(prefs.getString(key("depthKey",slot),""))){
            try{return OfflineDepthField.read(depthCache(slot));}catch(IOException e){depthCache(slot).delete();}
        }
        message(VIEWS[slot]+" : profondeur IA locale…");checkpoint();
        float[] samples=new float[128*128];
        try(NeuralDepthEngine engine=new NeuralDepthEngine(context,2,false)){
            checkpoint();NeuralDepthEngine.DepthMap map=engine.estimate(bitmap);
            for(int y=0;y<128;y++)for(int x=0;x<128;x++)samples[y*128+x]=map.sample(x/127f,y/127f);
        }
        checkpoint();OfflineDepthField field=new OfflineDepthField(samples,128,128);File part=new File(depthCache(slot).getPath()+".part");
        try{field.write(part);checkpoint();if(!part.renameTo(depthCache(slot)))throw new IOException("Profondeur locale non enregistrée.");
            prefs.edit().putString(key("depthKey",slot),cache).apply();return field;
        }finally{part.delete();}
    }

    File generate(JSONObject config)throws Exception{
        int requested=config.getInt("requested"),selected=config.getInt("selected"),kind=config.getInt("kind"),t=config.getInt("t");
        boolean single=config.getBoolean("single"),learned=config.getBoolean("learned"),multiple=config.getBoolean("multiple"),
            useAi=config.getBoolean("useAi"),useDepth=config.getBoolean("useDepth"),fusion360=config.getBoolean("fusion360"),
            smooth=config.getBoolean("smooth"),useFusionDepth=config.getBoolean("useFusionDepth"),boostInput=config.getBoolean("boostInput"),
            fitFace=config.getBoolean("fitFace"),completeHead=config.getBoolean("completeHead");
        float profileScale=(float)config.getDouble("profileScale"),thickness=(float)config.getDouble("thickness"),requestedStrength=(float)config.getDouble("requestedStrength");
        TripoDetailRegion requestedRegion=TripoDetailRegion.fromJson(config.optJSONArray("requestedRegion"));
        TripoQualityOptions finishOptions=new TripoQualityOptions(config.getInt("texture"),(float)config.getDouble("photoWeight"),
            config.getBoolean("fineDetail"),config.getBoolean("maximumPower"),config.getBoolean("adaptiveMeshing"));
        String savedProject=config.getString("project");
        if(requestedRegion!=null&&!prefs.getString("detailCutoutKey","").equals(prefs.getString("cutoutKey","")))
            throw new IOException("Le cadrage du visage n'est plus associé au détourage. Reviens dans l'atelier pour le sélectionner.");
            long started=android.os.SystemClock.elapsedRealtime();
            Bitmap[] bitmaps=new Bitmap[multiple?4:1];Bitmap[] inferenceBitmaps=new Bitmap[bitmaps.length];OfflineImageVolume.Result result=null;
            TripoDetailRegion appliedRegion=null;
            String id=jobId;File output=model(id),part=new File(output.getPath()+".part");
            try{
                OfflineDepthField[] fields=(useDepth||useFusionDepth)?new OfflineDepthField[bitmaps.length]:null;
                for(int slot=0;slot<bitmaps.length;slot++) {
                    checkpoint();message(VIEWS[slot]+" · "+(slot+1)+" / "+bitmaps.length);
                    File ready=prepareCutout(slot,t,useAi);checkpoint();
                    BitmapFactory.Options read=new BitmapFactory.Options();
                    if(selected==0&&!learned){
                        read.inJustDecodeBounds=true;
                        BitmapFactory.decodeFile(ready.getPath(),read);
                        read.inJustDecodeBounds=false;read.inSampleSize=1;
                        while(Math.max(read.outWidth,read.outHeight)/read.inSampleSize>1024)read.inSampleSize*=2;
                    }
                    bitmaps[slot]=BitmapFactory.decodeFile(ready.getAbsolutePath(),read);
                    if(bitmaps[slot]==null)throw new IOException("Détourage "+VIEWS[slot]+" illisible.");
                    if(fields!=null){
                        try{fields[slot]=prepareDepth(bitmaps[slot],slot);}
                        catch(Exception error){
                            checkpoint();if(!useFusionDepth)throw error;
                            DiagnosticLog.record("ERREUR","Depth Anything V2 multivue indisponible",error);
                            fields=null;message("Profondeur IA indisponible sur cette vue : fusion sans relief supplémentaire.");
                        }
                    }checkpoint();
                }
                TripoDetailRegion boostRegion=single&&requestedRegion!=null
                        &&prefs.getString("detailCutoutKey","").equals(prefs.getString(key("cutoutKey",0),""))
                        ?requestedRegion:null;
                for(int slot=0;slot<bitmaps.length;slot++){
                    checkpoint();
                    if(boostInput){
                        message(VIEWS[slot]+" · renforcement local des contours avant le calcul…");
                        inferenceBitmaps[slot]=TripoInputDetailBoost.enhance(bitmaps[slot],single?boostRegion:null,.8f);
                    }else inferenceBitmaps[slot]=bitmaps[slot];
                }
                String boostCacheTag=TripoInputDetailBoost.cacheTag(boostInput,boostRegion);
                if(single){
                    int neuralDetail=finishOptions.neuralResolution(selected);
                    TripoSRRefinedField learnedField=TripoSREngine.reconstructSingleDetailed(context,inferenceBitmaps[0],learnedCache(0),TripoSREngine.CACHE_VERSION+":"+prefs.getString(key("cutoutKey",0),"")+boostCacheTag,neuralDetail,new TripoSREngine.Progress(){
                        public void update(String value){message(value);}public void check(){checkpoint();}
                    });checkpoint();message("Maillage détaillé et texture photo sur les surfaces visibles…");
                    OfflineDepthField detailDepth=null;
                    if(requestedRegion!=null){
                        if(prefs.getString("detailCutoutKey","").equals(prefs.getString(key("cutoutKey",0),""))){
                            appliedRegion=requestedRegion;
                            if(requestedStrength>0)detailDepth=TripoDetailDepth.estimate(context,bitmaps[0],appliedRegion,new File(folder,"detail-depth.bin"),prefs.getString(key("cutoutKey",0),""),new TripoSREngine.Progress(){public void update(String value){message(value);}public void check(){checkpoint();}});
                        }else message("Le détourage a changé : sélectionne à nouveau le gros plan. Génération Sync Photo standard pour cette image.");
                    }
                    TripoFaceRelief face=fitFace&&detailDepth!=null
                            ?TripoFaceLandmarks.optional(context,bitmaps[0],appliedRegion,new TripoSREngine.Progress(){
                                public void update(String value){message(value);}
                                public void check(){checkpoint();}
                            }):null;
                    checkpoint();message("Affinage du détail et texture dédiée…");
                    result=TripoSRSingleViewVolume.buildDetailed(learnedField,bitmaps[0],smooth,finishOptions,
                            appliedRegion,detailDepth,requestedStrength,face,completeHead&&face!=null);
                }else if(learned){
                    File[] caches=new File[4];String[] keys=new String[4];for(int slot=0;slot<4;slot++){caches[slot]=learnedCache(slot);keys[slot]=TripoSREngine.CACHE_VERSION+":"+prefs.getString(key("cutoutKey",slot),"")+boostCacheTag;}
                    int neuralDetail=new int[]{64,88,112}[selected];
                    TripoSRField[] learnedFields=TripoSREngine.reconstruct(context,inferenceBitmaps,caches,keys,neuralDetail,new TripoSREngine.Progress(){
                        public void update(String value){message(value);}public void check(){checkpoint();}
                    });checkpoint();message((fusion360?"Sync Fusion":"Sync Volume")+" · maillage texturé HD…");
                    int meshResolution=fusion360?finishOptions.fusionResolution(selected):neuralDetail;
                    result=fusion360?TripoSRFourViewVolume.buildFusion(bitmaps,learnedFields,meshResolution,profileScale,smooth,finishOptions,useFusionDepth?fields:null):
                        TripoSRFourViewVolume.build(bitmaps,learnedFields,neuralDetail,profileScale,smooth,finishOptions);
                }else{
                message("Construction locale du maillage et des textures…");
                result=multiple?OfflineFourViewVolume.build(bitmaps,new int[]{64,88,112}[selected],profileScale,fields)
                    :OfflineImageVolume.buildPrepared(bitmaps[0],new int[]{80,112,144}[selected],thickness,kind,prefs.getString("cutoutMethod","Détourage local"),useDepth?fields[0]:null);
                }checkpoint();
                if(!output.getParentFile().isDirectory()&&!output.getParentFile().mkdirs())throw new IOException("Stockage du modèle indisponible.");
                org.json.JSONObject provenance=new org.json.JSONObject().put("appVersion",UpdateManager.currentVersion(context))
                    .put("reconstructionMode",fusion360?"tripo-fusion-360":single?"single-image":multiple?"four-view":"silhouette-single").put("hiddenSurfacesEstimated",single||fusion360)
                    .put("engine",learned?"TripoSR":multiple?"Silhouettes":"Volume local").put("method",result.method)
                    .put("projectName",savedProject).put("localOnly",true).put("inputViews",bitmaps.length)
                    .put("fusion360",fusion360).put("fusionSilhouetteAnchor","signed-contour-v2").put("fusionDepthRequested",useFusionDepth).put("fusionDepthUsed",useFusionDepth&&fields!=null).put("textureMode",single?"visible-photo-neural-hidden":"existing").put("localTripoInputBoost",boostInput).put("adaptiveMeshing",finishOptions.adaptiveMeshing).put("tripoInputBoostRevision",boostInput?TripoInputDetailBoost.CACHE_REVISION:"disabled").put("detail",selected).put("smoothing",learned&&smooth).put("profileScale",multiple?profileScale:1f).put("generatedAt",System.currentTimeMillis());
                checkpoint();
                message("Vérification du maillage et écriture du GLB…");
                MeshQualityReport measurement=MeshQualityReport.inspect(result.mesh);
                String measured=measurement.summary()+" · texture "+result.texture.getWidth()+" × "+result.texture.getHeight()+"\n"+result.method;
                provenance.put("detailRegion",appliedRegion==null?org.json.JSONObject.NULL:appliedRegion.json()).put("detailStrength",requestedStrength).put("computeThreads",TripoComputePolicy.threads(context)).put("qualityReport",measurement.summary()).put("textureWidth",result.texture.getWidth()).put("textureHeight",result.texture.getHeight()).put("photoFidelity",finishOptions.photoWeight).put("fineDetail",finishOptions.preserveFineDetail).put("maximumPower",finishOptions.maximumPower).put("triangleBudget",finishOptions.triangleBudget());
                provenance.put("faceReliefRequested",fitFace)
                        .put("faceReliefUsed",result.method.contains(TripoFaceRelief.METHOD))
                        .put("headCompletionRequested",completeHead)
                        .put("headCompletionUsed",result.method.contains(TripoSRSingleViewVolume.HEAD_METHOD))
                        .put("headColorUsed",result.method.contains(TripoSRSingleViewVolume.COLOR_METHOD))
                        .put("hiddenMaterialUsed",result.method.contains(TripoSRSingleViewVolume.MATERIAL_METHOD))
                        .put("seamsAdjusted",result.method.contains(TripoSRSingleViewVolume.SEAM_METHOD));
                provenance.put("requestedQuality",requested).put("effectiveQuality",selected)
                        .put("preExportMs",android.os.SystemClock.elapsedRealtime()-started);
                ExternalViewerGlbExporter.write(part,result.mesh,result.texture,provenance);
                if(part.length()>64L*1024*1024)throw new IOException("Le modèle dépasse la limite mobile de 64 Mo.");
                checkpoint();if(!part.renameTo(output))throw new IOException("Modèle non enregistré.");
                // Sidecar is optional: a full disk must never invalidate an already saved GLB.
                try(Writer info=new OutputStreamWriter(new FileOutputStream(new File(output.getPath()+".json")),java.nio.charset.StandardCharsets.UTF_8)){info.write(provenance.toString());}catch(IOException ignored){}
                context.getSharedPreferences("offline_workshop",Context.MODE_PRIVATE).edit().putString("lastQualityReport",measured).putString("last",id).apply();
                DiagnosticLog.record("OK",measured+" · durée totale "+(android.os.SystemClock.elapsedRealtime()-started)+" ms");
                int triangles=result.mesh.getTriangleCount();
                String notice="";
                if(fitFace&&!result.method.contains(TripoFaceRelief.METHOD))
                    notice="Relief du visage non appliqué. Vérifie le cadrage et la force du détail.\n";
                else if(completeHead&&!result.method.contains(TripoSRSingleViewVolume.HEAD_METHOD))
                    notice="Relief du visage conservé. La forme du crâne est restée inchangée.\n";
                String method=notice+result.method;
                long seconds=(android.os.SystemClock.elapsedRealtime()-started)/1000;
                prefs.edit().putString("finishNotice",notice).apply();
                return output;
            }finally{part.delete();for(int i=0;i<bitmaps.length;i++){if(inferenceBitmaps[i]!=null&&inferenceBitmaps[i]!=bitmaps[i])inferenceBitmaps[i].recycle();if(bitmaps[i]!=null)bitmaps[i].recycle();}if(result!=null)result.texture.recycle();}
    }
}
