package com.chasmet.modeliseur3d.sf3d;

import ai.onnxruntime.*;
import static com.chasmet.modeliseur3d.sf3d.Sf3dTiles.*;
import android.content.Context;
import android.graphics.*;
import com.chasmet.modeliseur3d.model.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.CancellationException;

/** Genuine SF3D graphs, sequentially loaded using the embedded native CPU provider.
 * Native inference never requires an outbound connection; opt out of ORT telemetry before sessions.
 * The decoder runs in bounded batches and all output files are committed by the caller. */
public final class Sf3dNativeEngine {
    public interface Progress {void begin(int stage);void units(int done,int total);void check();void note(String text);default void phase(String text){}default void resumed(){}default void retry(String reason){throw new IllegalStateException(reason);}}
    public static final class Options {
        public final int grid,threads; public final boolean fine,smooth,face;public final float detail,photo;
        public Options(int grid,int threads,boolean fine,boolean smooth,boolean face,float detail,float photo){this.grid=grid;this.threads=Math.max(1,Math.min(4,threads));this.fine=fine;this.smooth=smooth;this.face=face;this.detail=detail;this.photo=photo;}
    }
    private final Sf3dPack pack;private final Options options;private final Progress progress;private OrtEnvironment env;
    private OrtSession.RunOptions active;private volatile boolean cancelled;
    public Sf3dNativeEngine(Sf3dPack pack,Options options,Progress progress){this.pack=pack;this.options=options;this.progress=progress;}
    public synchronized void cancel(){cancelled=true;if(active!=null)try{active.setTerminate(true);}catch(OrtException ignored){}}
    private void check(){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();progress.check();}
    private OrtSession session(String name)throws Exception{
        check();File model=pack.allowed("models/"+name+"_fp16.onnx");if(model==null)throw new IOException("Pack incomplet : "+name);
        return session(model);
    }
    private OrtSession session(File model)throws Exception{
        check();
        try(OrtSession.SessionOptions o=new OrtSession.SessionOptions()){o.setIntraOpNumThreads(options.threads);o.setInterOpNumThreads(1);o.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT);o.setMemoryPatternOptimization(false);o.setCPUArenaAllocator(false);return env.createSession(model.getAbsolutePath(),o);}
    }
    private OnnxTensor input(float[] data,long... dims)throws OrtException{return OnnxTensor.createTensor(env,FloatBuffer.wrap(data),dims);}
    private Map<String,OnnxTensor> feeds(Object... args){Map<String,OnnxTensor> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],(OnnxTensor)args[i+1]);return m;}
    private OrtSession.Result run(OrtSession s,Map<String,OnnxTensor> inputs,Set<String> outputs,Map<String,OnnxTensor> pins)throws Exception{
        check();try(OrtSession.RunOptions ro=new OrtSession.RunOptions()){
            // A thermal pause must never hold this lock: cancel() also needs it.
            synchronized(this){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();active=ro;}
            try{return s.run(inputs,outputs,pins,ro);}finally{synchronized(this){active=null;}}
        }catch(OrtException e){check();throw e;}
    }
    /** An unpinned Result owns native CPU memory. Keep it through the next call only.
     * Closing it immediately releases the previous block, independently of Java GC. */
    private OrtSession.Result stage(int id,String name,Map<String,OnnxTensor> inputs,
                                    Set<String> outputs,Map<String,OnnxTensor> pinned)throws Exception{
        progress.begin(id);
        progress.phase("Chargement du réseau");
        OrtSession.Result result=null;
        try{
            try(OrtSession s=session(name)){
                progress.phase("Calcul sur le processeur");
                result=run(s,inputs,outputs,pinned);
                check();
            }
            progress.units(1,1);
            return result;
        }catch(Exception|Error failure){
            if(result!=null)result.close();
            throw failure;
        }
    }
    private static OnnxTensor value(OrtSession.Result result,String name)throws IOException{
        OnnxValue v=result.get(name).orElseThrow(()->new IOException("Sortie manquante : "+name));
        if(!(v instanceof OnnxTensor))throw new IOException("Tenseur invalide : "+name);
        return (OnnxTensor)v;
    }
    private void encode(float[] rgb,FloatBuffer features)throws Exception{
        try(OnnxTensor image=input(rgb,1,512,512,3);
            OrtSession.Result look=stage(1,"look",feeds("rgb",image),Collections.singleton("tokens"),Collections.emptyMap())){
            OnnxTensor tokens=value(look,"tokens");
            OrtSession.Result prev=stage(2,"shape_prep",feeds("tokens",tokens),
                new LinkedHashSet<>(Arrays.asList("latent","triplane")),Collections.emptyMap());
            try{
                for(int i=0;i<4;i++){
                    String suffix=i==0?"":"_out";
                    Map<String,OnnxTensor> in=feeds("latent",value(prev,"latent"+suffix),
                            "triplane",value(prev,"triplane"+suffix),"tokens",tokens);
                    if(i==3){
                        // No latent_out consumer remains. Pin only the final 108 MiB features.
                        try(OnnxTensor target=OnnxTensor.createTensor(env,features,new long[]{1,27648,1024});
                            OrtSession.Result result=stage(6,"shape_block3",in,Collections.emptySet(),feeds("triplane_out",target))){
                            check();
                        }
                    }else{
                        OrtSession.Result next=stage(3+i,"shape_block"+i,in,
                            new LinkedHashSet<>(Arrays.asList("latent_out","triplane_out")),Collections.emptyMap());
                        prev.close();prev=next;
                    }
                }
            }finally{prev.close();}
        }
    }

    private void pinned(OrtSession session,Map<String,OnnxTensor> in,FloatBuffer dst,long... shape)throws Exception{
        try(OnnxTensor y=OnnxTensor.createTensor(env,dst,shape);
            OrtSession.Result result=run(session,in,Collections.emptySet(),feeds("y",y))){check();}
    }
    /** Three projections and 72 full-resolution horizontal bands. Two alternating
     * halo buffers keep all 4 layers continuous across band edges. */
    private void tiles(Context ctx,FloatBuffer features,FloatBuffer output)throws Exception{
        File[] files=Sf3dTileModels.prepare(ctx,pack);
        FloatBuffer first=allocate((SIDE+2)*ROW),second=allocate((SIDE+2)*ROW);
        FloatBuffer strip=allocate(CHANNELS_OUT*OUT_BAND);
        int done=0;
        for(int plane=0;plane<3;plane++){
            String title="Plan "+(plane+1)+"/3";
            progress.phase(title+" · projection");
            try(OrtSession project=session(files[0]);
                OnnxTensor x=OnnxTensor.createTensor(env,view(features,plane*PLANE,PLANE),new long[]{9216,1024});
                OnnxTensor index=OnnxTensor.createTensor(env,LongBuffer.wrap(new long[]{plane}),new long[0])){
                pinned(project,feeds("x",x,"plane",index),view(first,ROW,PLANE),9216,1024);
            }
            progress.units(++done,STEPS);
            for(int layer=0;layer<4;layer++){
                String label=title+" · couche "+(layer+1)+"/4";
                progress.phase(label+" · préparation");
                FloatBuffer src=(layer&1)==0?first:second,dst=(layer&1)==0?second:first;
                try(OrtSession model=session(files[layer+1])){
                    for(int band=0;band<BANDS;band++){
                        check();
                        progress.phase(label+" · bande "+(band+1)+"/"+BANDS);
                        try(OnnxTensor x=OnnxTensor.createTensor(env,inputBand(src,band),new long[]{1,HEIGHT+2,SIDE,CHANNELS})){
                            if(layer==3){
                                pinned(model,feeds("x",x),strip,1,CHANNELS_OUT,HEIGHT*4,WIDTH);
                                collect(output,strip,plane,band);
                            }else{
                                pinned(model,feeds("x",x),outputBand(dst,band),1,HEIGHT,SIDE,CHANNELS);
                            }
                        }
                        progress.units(++done,STEPS);
                    }
                }
            }
        }
        if(done!=STEPS)throw new IOException("Plans 3D incomplets");
    }
    private FloatBuffer makePlanes(Context ctx,Bitmap inference)throws Exception{
        float[] pixels=rgb(inference);
        Sf3dCheckpoint complete=Sf3dCheckpoint.planes(ctx.getCacheDir(),pixels,this::check);
        FloatBuffer output=null;
        if(complete.matchesInput()){
            progress.phase("Vérification des plans 3D conservés");
            output=allocate(3*CHANNELS_OUT*OUT_STRIDE);
            if(complete.restore(output)){
                progress.resumed();progress.begin(7);progress.phase("Plans 3D réutilisés");progress.units(1,1);
                return output;
            }
        }
        Sf3dCheckpoint checkpoint=new Sf3dCheckpoint(ctx.getCacheDir(),pixels,this::check);
        FloatBuffer features=allocate(3*PLANE);
        progress.phase("Vérification du point de reprise");
        boolean restored=checkpoint.restore(features);
        if(restored){progress.resumed();progress.phase("Forme IA restaurée · reconstruction des plans");}
        else encode(pixels,features);
        if(!restored){
            progress.phase("Sauvegarde locale de reprise");
            if(!checkpoint.save(features))com.chasmet.modeliseur3d.diagnostics.DiagnosticLog.record("INFO","Max : cache de reprise indisponible");
        }
        progress.begin(7);
        check();
        // On a checksum miss, tiles overwrites every channel before any sample is read.
        if(output==null)output=allocate(3*CHANNELS_OUT*OUT_STRIDE);
        try{
            tiles(ctx,features,output);
            progress.phase("Sauvegarde des plans pour les prochains réglages");
            if(!complete.save(output))com.chasmet.modeliseur3d.diagnostics.DiagnosticLog.record("INFO","Max : plans non conservés en cache");
        }catch(OrtException failure){
            check();
            throw new IOException("Plans 3D : "+failure.getMessage(),failure);
        }
        return output;
    }
    private static float[] rgb(Bitmap source){Bitmap b=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);try{Canvas canvas=new Canvas(b);canvas.drawColor(Color.rgb(128,128,128));float s=512*.85f/Math.max(source.getWidth(),source.getHeight()),w=source.getWidth()*s,h=source.getHeight()*s;canvas.drawBitmap(source,null,new RectF((512-w)/2,(512-h)/2,(512+w)/2,(512+h)/2),new Paint(Paint.FILTER_BITMAP_FLAG));int[] px=new int[512*512];b.getPixels(px,0,512,0,0,512,512);float[] rgb=new float[px.length*3];for(int i=0;i<px.length;i++)for(int k=0;k<3;k++)rgb[3*i+k]=((px[i]>>(16-8*k))&255)/255f;return rgb;}finally{b.recycle();}}
    private void copy(OrtSession.Result r,String key,float[] target,int start,int length)throws Exception{
        OnnxValue v=r.get(key).orElseThrow(()->new IOException("Sortie manquante : "+key));if(!(v instanceof OnnxTensor))throw new IOException("Tenseur invalide : "+key);FloatBuffer b=((OnnxTensor)v).getFloatBuffer();if(b==null||b.remaining()!=length)throw new IOException("Taille de sortie invalide : "+key);b.get(target,start,length);
    }
    private static final int DECODE_BATCH=4096;
    /** Reuse one direct input buffer for the whole grid. ORT otherwise allocates a
     * temporary direct copy for every batch. A partial batch always has its exact shape. */
    private static final class Scratch {
        final int[] targets=new int[DECODE_BATCH];
        final float[] xyz=new float[DECODE_BATCH*3],features=new float[DECODE_BATCH*Sf3dSampler.FEATURES];
        final FloatBuffer tensor=allocate(features.length);
        final float[] density=new float[DECODE_BATCH],color=new float[DECODE_BATCH*3];
        final float[] offsets;
        final Set<String> outputs=new LinkedHashSet<>(Arrays.asList("density","color"));
        Scratch(boolean fine){
            offsets=fine?new float[DECODE_BATCH*3]:null;
            if(fine)outputs.add("offset");
        }
    }
    private void batch(OrtSession decoder,Sf3dSampler sampler,Sf3dDetailField field,
            Sf3dSampler.Table table,Scratch buffers,int k)throws Exception{
        if(k==0)return;
        if(table==null)sampler.sample(buffers.xyz,k,buffers.features,this::check);
        else table.sample(buffers.targets,k,buffers.features,this::check);
        FloatBuffer f=buffers.tensor;
        f.clear(); f.put(buffers.features,0,k*Sf3dSampler.FEATURES); f.flip();
        try(OnnxTensor samples=OnnxTensor.createTensor(env,f,new long[]{k,Sf3dSampler.FEATURES});
                OrtSession.Result result=run(decoder,feeds("samples",samples),buffers.outputs,Collections.emptyMap())){
            float[] d=buffers.density,c=buffers.color,o=buffers.offsets;
            copy(result,"density",d,0,k);copy(result,"color",c,0,k*3);
            if(o!=null)copy(result,"offset",o,0,k*3);
            for(int i=0;i<k;i++){
                int at=buffers.targets[i];if(!Float.isFinite(d[i]))throw new IOException("Densité non finie.");
                field.density[at]=d[i];field.colors[at]=Sf3dDetailField.rgb(c[3*i],c[3*i+1],c[3*i+2]);
                if(o!=null)System.arraycopy(o,3*i,field.offset,3*at,3);
            }
        }
    }
    private Sf3dDetailField decode(OrtSession decoder,Sf3dSampler sampler,int n,Sf3dDetailField coarse,
            int completed,int total)throws Exception{
        Sf3dGrid grid=coarse==null?Sf3dGrid.UNIFORM:Sf3dGrid.focus(coarse,n,this::check);
        Sf3dDetailField field=new Sf3dDetailField(n,options.fine,grid);
        // Keep detailed mode fully neural. Balanced and reduced-memory modes
        // interpolate only outside the expanded candidate region.
        boolean[] mask=coarse==null||n==160?null:Sf3dDetailField.candidateCells(coarse,this::check);
        Scratch buffers=new Scratch(options.fine);
        Sf3dSampler.Table table=sampler.prepare(field,this::check);
        int k=0;
        for(int i=0;i<field.density.length;i++){
            if((i&4095)==0)check();
            if(mask!=null&&!field.exact(i,coarse,mask)){
                field.interpolate(i,coarse);
            }else{
                buffers.targets[k]=i;if(table==null)field.point(i,buffers.xyz,k*3);k++;
            }
            if(k==DECODE_BATCH||i==field.density.length-1||(i&16383)==16383){
                batch(decoder,sampler,field,table,buffers,k);k=0;
                progress.units(completed+i+1,total);
            }
        }
        return field;
    }
    private Sf3dSampler buildSampler(Context ctx,Bitmap inference)throws Exception{
        return new Sf3dSampler(makePlanes(ctx,inference),this::check);
    }
    private static MeshData viewer(Sf3dMesh mesh){
        float[] p=mesh.positions.clone(),n=mesh.normals();
        for(int i=0;i<p.length;i+=3){float x=p[i],nx=n[i];p[i]=p[i+1];p[i+1]=p[i+2];p[i+2]=x;n[i]=n[i+1];n[i+1]=n[i+2];n[i+2]=nx;}
        return new MeshData(p,n,new float[p.length/3*2],mesh.indices);
    }
    /** Only consider contours of a masked, upright person with a confirmed face.
     * Retain the depth edit if the optional limb correction fails any guard. */
    private MeshData alignExtremities(Bitmap photo,Sf3dMesh mesh,MeshData fitted,float[] scores){
        int w=photo.getWidth(),h=photo.getHeight();
        Runtime rt=Runtime.getRuntime();
        if(h<1.45f*w||h<380||!photo.hasAlpha()||mesh.positions.length>300000
                ||rt.maxMemory()-rt.totalMemory()+rt.freeMemory()<96L*1024*1024)return fitted;
        try{
            int[] argb=new int[w*h];
            photo.getPixels(argb,0,w,0,0,w,h);
            SgInput.Bounds bounds=SgInput.bounds(argb,w,h);
            SgSilhouette.Mask mask=SgSilhouette.prepare(argb,w,h,bounds);
            if(mask==null)return fitted;
            SgSilhouette.Report original=SgSilhouette.evaluate(fitted.getPositions(),mesh.indices,mask,this::check);
            if(!original.measured||original.iou<.68f)return fitted;
            scores[0]=scores[1]=original.iou;
            if(!SgExtremities.adjust(mesh,argb,w,bounds,this::check))return fitted;
            MeshData adjusted=viewer(mesh);
            SgSilhouette.Report after=SgSilhouette.evaluate(adjusted.getPositions(),mesh.indices,mask,this::check);
            if(!after.measured||after.iou<original.iou+.002f||after.bottom<original.bottom-.015f
                    ||!SgViewGuard.accepts(fitted,adjusted,this::check))return fitted;
            scores[1]=after.iou;
            return adjusted;
        }catch(CancellationException stop){throw stop;}
        catch(IllegalArgumentException|IllegalStateException unavailable){return fitted;}
    }
    public boolean generate(Context ctx,Bitmap photo,Bitmap inference,TripoDetailRegion region,File temp,TripoFaceRelief checkedFace)throws Exception{
        check();env=OrtEnvironment.getEnvironment();env.setTelemetry(false);
        Sf3dDetailField field,coarse=null;
        progress.phase("Préparation du décodeur");
        Sf3dSampler sampler=buildSampler(ctx,inference);
        progress.begin(8);
        int n=options.grid;
        Runtime runtime=Runtime.getRuntime();
        long freeHeap=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory());
        if(n==160 && freeHeap<320L*1024*1024){
            n=freeHeap>=208L*1024*1024?128:95;
            progress.note("Mémoire limitée · grille adaptée à "+n+"³");
        }
        // First pass also supplies a complete fallback when fine meshing fails.
        int base=Math.min(n,64);
        int total=base*base*base+(n>base?n*n*n:0);
        try(OrtSession decoder=session(Sf3dTileModels.decoder(ctx,pack))){
            progress.phase("Analyse de la surface 3D");
            field=decode(decoder,sampler,base,null,0,total);
            coarse=field;
            if(n>base){
                progress.phase("Détails de surface · grille adaptative "+n+"³");
                field=decode(decoder,sampler,n,field,base*base*base,total);
            }
        }
        sampler=null; // No more access to the 68 MiB planes during mesh and atlas creation.
        progress.begin(9);progress.phase("Construction du maillage");
        int[] meshGrid={n};
        Sf3dMesh mesh=field.recoverMax(coarse,this::check,side->meshGrid[0]=side);
        coarse=null;
        if(meshGrid[0]!=n)progress.note("Maillage adapté à "+meshGrid[0]+"³ · couleurs conservées");
        if(options.smooth)mesh.smooth();progress.units(1,1);
        MeshData original=viewer(mesh);
        boolean recovered=false;
        boolean applied=false,confirmed=checkedFace!=null;
        int moved=0;float maxDepthDelta=0;
        progress.begin(10);
        try{
        if(options.face&&options.detail>0){
            if(region==null)progress.note("Visage non détecté. Utilise Cadrer pour placer le visage.");
            else{
                TripoFaceRelief face=checkedFace;
                if(face==null)face=TripoFaceLandmarks.optional(ctx,photo,region,new TripoSREngine.Progress(){
                    public void update(String s){progress.note(s);}
                    public void check(){Sf3dNativeEngine.this.check();}
                });
                if(face==null)progress.note("Repères du visage non confirmés. Ajuste le cadre avec Sync Zoom.");
                else{
                    confirmed=true;
                    if(Sf3dFaceEnhancer.fit(mesh,photo,region,face,options.detail)){
                        float[] before=original.getPositions();
                        // viewer() rotates decoder XYZ into YZX. Only depth is edited.
                        for(int i=0;i<mesh.positions.length;i+=3){
                            float delta=Math.abs(mesh.positions[i]-before[i+2]);
                            if(!Float.isFinite(delta))throw new IllegalArgumentException("Relief non fini");
                            if(delta>1e-7f){moved++;maxDepthDelta=Math.max(maxDepthDelta,delta);}
                        }
                        applied=moved>0;
                    }
                    progress.note(applied?"Relief du visage appliqué · 468 repères":"Visage reconnu, relief non appliqué au maillage.");
                }
            }
        }
        }catch(CancellationException stop){throw stop;}
        catch(IllegalArgumentException|IllegalStateException bad){
            // Optional face fitting must not discard the decoded surface.
            recovered=true;applied=false;progress.note("Relief facultatif écarté · forme Max conservée");
        }
        progress.units(1,1);
        MeshData fitted=applied&&!recovered?viewer(mesh):original;
        float[] silhouette={-1,-1};
        MeshData finalShape=fitted;
        if(applied&&options.fine&&options.grid>=95){
            progress.phase("Vérification du contour des mains et des chaussures");
            finalShape=alignExtremities(photo,mesh,fitted,silhouette);
        }
        progress.begin(11);progress.phase("Création des UV et de la texture HD");
        int cell=n<=48?512:n<=95?768:1024;
        TripoQualityOptions texture=new TripoQualityOptions(cell,options.photo,options.fine,false,false);
        TripoSRPhotoTexture.MaxTextureReport report=new TripoSRPhotoTexture.MaxTextureReport();
        OfflineImageVolume.Result baked;
        try{baked=TripoSRPhotoTexture.bakeMax(finalShape,field::surfaceColor,photo,texture,region,report);}
        catch(CancellationException stop){throw stop;}
        catch(IllegalArgumentException|IllegalStateException bad){
            check();recovered=true;applied=false;
            progress.note("Reprise texture Max sur le maillage IA d’origine");
            report=new TripoSRPhotoTexture.MaxTextureReport();
            baked=TripoSRPhotoTexture.bakeMax(original,field::surfaceColor,photo,texture,null,report);
        }
        // An unusual contrast may be genuine (e.g. a jersey stripe). Keep a
        // readable export, record the measurement and flag it for inspection.
        boolean review=report.legacyAtlas||report.seamEdges>0&&report.strongSeams>report.seamEdges*.05f;
        try{
            check();progress.units(1,1);progress.begin(12);progress.phase("Écriture du GLB avec texture PNG");
            org.json.JSONObject provenance=new org.json.JSONObject()
                    .put("engine","stable-fast-3d").put("appVersion",com.chasmet.modeliseur3d.BuildConfig.VERSION_NAME)
                    .put("photoWidth",photo.getWidth()).put("photoHeight",photo.getHeight())
                    .put("pack",Sf3dPack.VERSION).put("cpuThreads",options.threads)
                    .put("extremitiesAdjusted",!recovered&&finalShape!=fitted)
                    .put("silhouetteBefore",silhouette[0]).put("silhouetteAfter",recovered?silhouette[0]:silhouette[1])
                    .put("faceLandmarksConfirmed",confirmed).put("faceVerticesMoved",applied?moved:0)
                    .put("faceMaxDepthDelta",applied?maxDepthDelta:0)
                    .put("faceStatus",!options.face||options.detail<=0?"disabled":applied?"applied":recovered?"recovered":
                            region==null?"not_detected":confirmed?"unchanged":"unconfirmed")
                    .put("appearance","uv-photo-atlas").put("faceReliefApplied",applied)
                    .put("textureWidth",baked.texture.getWidth()).put("textureHeight",baked.texture.getHeight())
                    .put("postprocessRecovered",recovered).put("meshGrid",meshGrid[0]).put("requestedGrid",options.grid).put("surfaceGrid",n).put("initialGrid",base)
                    .put("hiddenMaterialGain",report.materialGain).put("bodyPalette",report.bodyPalette)
                    .put("uvIsolatedTriangles",report.isolatedTriangles).put("uvFallback",report.legacyAtlas)
                    .put("uvSeamEdges",report.seamEdges).put("uvStrongSeams",report.strongSeams)
                    .put("uvContrastThreshold",50).put("textureReviewRequired",review)
                    .put("adaptiveGrid",field.grid!=Sf3dGrid.UNIFORM)
                    .put("gridGainWidth",field.grid.gain(1)).put("gridGainHeight",field.grid.gain(2))
                    .put("gridGainDepth",field.grid.gain(0));
            ExternalViewerGlbExporter.write(temp,baked.mesh,baked.texture,provenance);
            // The caller only publishes a fully committed file.
            try(FileOutputStream sync=new FileOutputStream(temp,true)){sync.getFD().sync();}
            check();
        }finally{baked.texture.recycle();}
        String quality="GLB Max enregistré · grille "+meshGrid[0]+"³"
                +(meshGrid[0]==options.grid?"":" (demandée "+options.grid+"³)")
                +(applied?" · relief du visage appliqué ("+moved+" sommets)":options.face?
                    confirmed?" · visage reconnu sans modification du relief":" · visage non confirmé":"");
        if(recovered)quality+=" · finition de secours";
        if(review)quality+=report.legacyAtlas?" · texture de secours à vérifier"
                :" · raccords à vérifier ("+report.strongSeams+"/"+report.seamEdges+")";
        progress.note(quality);
        return applied;
    }
}
