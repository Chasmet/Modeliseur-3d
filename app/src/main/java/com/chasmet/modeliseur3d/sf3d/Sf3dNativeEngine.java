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
    public interface Progress {void begin(int stage);void units(int done,int total);void check();void note(String text);default void phase(String text){}default void resumed(){}}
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
            synchronized(this){check();active=ro;}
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
    private OnnxTensor makePlanes(Context ctx,Bitmap inference)throws Exception{
        float[] pixels=rgb(inference);
        Sf3dCheckpoint checkpoint=new Sf3dCheckpoint(ctx.getCacheDir(),pixels,this::check);
        FloatBuffer features=allocate(3*PLANE);
        progress.phase("Vérification du point de reprise");
        boolean restored=checkpoint.restore(features);
        if(restored)progress.resumed();
        else encode(pixels,features);
        if(!restored){
            progress.phase("Sauvegarde locale de reprise");
            if(!checkpoint.save(features))com.chasmet.modeliseur3d.diagnostics.DiagnosticLog.record("INFO","Max : cache de reprise indisponible");
        }
        progress.begin(7);
        check();
        FloatBuffer output=allocate(3*CHANNELS_OUT*OUT_STRIDE);
        try{
            tiles(ctx,features,output);
        }catch(OrtException failure){
            check();
            throw new IOException("Plans 3D : "+failure.getMessage(),failure);
        }
        return OnnxTensor.createTensor(env,output,new long[]{3,CHANNELS_OUT,WIDTH,WIDTH});
    }
    private static float[] rgb(Bitmap source){Bitmap b=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);try{Canvas canvas=new Canvas(b);canvas.drawColor(Color.rgb(128,128,128));float s=512*.85f/Math.max(source.getWidth(),source.getHeight()),w=source.getWidth()*s,h=source.getHeight()*s;canvas.drawBitmap(source,null,new RectF((512-w)/2,(512-h)/2,(512+w)/2,(512+h)/2),new Paint(Paint.FILTER_BITMAP_FLAG));int[] px=new int[512*512];b.getPixels(px,0,512,0,0,512,512);float[] rgb=new float[px.length*3];for(int i=0;i<px.length;i++)for(int k=0;k<3;k++)rgb[3*i+k]=((px[i]>>(16-8*k))&255)/255f;return rgb;}finally{b.recycle();}}
    private void copy(OrtSession.Result r,String key,float[] target,int start,int length)throws Exception{
        OnnxValue v=r.get(key).orElseThrow(()->new IOException("Sortie manquante : "+key));if(!(v instanceof OnnxTensor))throw new IOException("Tenseur invalide : "+key);FloatBuffer b=((OnnxTensor)v).getFloatBuffer();if(b==null||b.remaining()!=length)throw new IOException("Taille de sortie invalide : "+key);b.get(target,start,length);
    }
    public boolean generate(Context ctx,Bitmap photo,Bitmap inference,TripoDetailRegion region,File temp,TripoFaceRelief checkedFace)throws Exception{
        check();env=OrtEnvironment.getEnvironment();env.setTelemetry(false);
        try(OnnxTensor planes=makePlanes(ctx,inference)){
            progress.begin(8);
            progress.phase("Chargement du décodeur");
            int n=options.grid,count=n*n*n,batch=2048;float[] density=new float[count],offsets=options.fine?new float[count*3]:null;
            Sf3dMesh mesh;boolean applied=false;float[] colors;
            try(OrtSession decoder=session("decoder")){
                progress.phase("Décodage des points");for(int i=0;i<count;i+=batch){check();int k=Math.min(batch,count-i);float[] pts=new float[k*3];for(int j=0;j<k;j++)Sf3dMesh.point(i+j,n,pts,j*3);
                    try(OnnxTensor p=input(pts,k,3);OrtSession.Result r=run(decoder,feeds("triplane",planes,"points",p),offsets==null?Collections.singleton("density"):new LinkedHashSet<>(Arrays.asList("density","offset")),Collections.emptyMap())){copy(r,"density",density,i,k);if(offsets!=null)copy(r,"offset",offsets,i*3,k*3);}progress.units(i+k,count);}
                progress.begin(9);mesh=Sf3dMesh.extract(density,offsets,n,this::check);if(options.smooth)mesh.smooth();progress.units(1,1);
                progress.begin(10);
                if(options.face&&options.detail>0){
                    if(region==null){
                        progress.note("Visage non détecté. Utilise Cadrer pour placer le visage.");
                    }else{
                        TripoFaceRelief face=checkedFace;
                        if(face==null)face=TripoFaceLandmarks.optional(ctx,photo,region,new TripoSREngine.Progress(){
                            public void update(String s){progress.note(s);}
                            public void check(){Sf3dNativeEngine.this.check();}
                        });
                        if(face==null){
                            progress.note("Repères du visage non confirmés. Ajuste le cadre avec Sync Zoom.");
                        }else{
                            applied=Sf3dFaceEnhancer.fit(mesh,photo,region,face,options.detail);
                            progress.note(applied?"Relief du visage appliqué · 468 repères":
                                    "Visage reconnu, relief non appliqué au maillage. Essaie la qualité Détaillé.");
                        }
                    }
                }
                progress.units(1,1);
                progress.begin(11);colors=new float[mesh.positions.length];int vertices=mesh.positions.length/3;for(int i=0;i<vertices;i+=batch){check();int k=Math.min(batch,vertices-i);float[] pts=Arrays.copyOfRange(mesh.positions,i*3,(i+k)*3);
                    try(OnnxTensor p=input(pts,k,3);OrtSession.Result r=run(decoder,feeds("triplane",planes,"points",p),Collections.singleton("color"),Collections.emptyMap())){copy(r,"color",colors,i*3,k*3);}progress.units(i+k,vertices);}
            }
            Sf3dFaceEnhancer.photo(mesh,photo,colors,options.photo);
            progress.begin(12);check();mesh.write(temp,colors,applied,this::check);check();return applied;
        }
    }
}
