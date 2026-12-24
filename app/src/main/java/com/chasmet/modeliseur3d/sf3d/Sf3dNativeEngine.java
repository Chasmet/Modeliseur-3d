package com.chasmet.modeliseur3d.sf3d;

import ai.onnxruntime.*;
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
    public interface Progress {void begin(int stage);void units(int done,int total);void check();void note(String text);}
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
        try(OrtSession.SessionOptions o=new OrtSession.SessionOptions()){o.setIntraOpNumThreads(options.threads);o.setInterOpNumThreads(1);o.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT);o.setMemoryPatternOptimization(false);o.setCPUArenaAllocator(false);return env.createSession(model.getAbsolutePath(),o);}
    }
    private OnnxTensor tensor(long... dims)throws OrtException{long n=1;for(long d:dims)n*=d;return OnnxTensor.createTensor(env,ByteBuffer.allocateDirect(Math.toIntExact(n*4)).order(ByteOrder.nativeOrder()).asFloatBuffer(),dims);}
    private OnnxTensor input(float[] data,long... dims)throws OrtException{return OnnxTensor.createTensor(env,FloatBuffer.wrap(data),dims);}
    private Map<String,OnnxTensor> feeds(Object... args){Map<String,OnnxTensor> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],(OnnxTensor)args[i+1]);return m;}
    private OrtSession.Result run(OrtSession s,Map<String,OnnxTensor> inputs,Set<String> outputs,Map<String,OnnxTensor> pins)throws Exception{
        check();try(OrtSession.RunOptions ro=new OrtSession.RunOptions()){
            synchronized(this){check();active=ro;}
            try{return s.run(inputs,outputs,pins,ro);}finally{synchronized(this){active=null;}}
        }catch(OrtException e){check();throw e;}
    }
    private void stage(int id,String name,Map<String,OnnxTensor> inputs,Map<String,OnnxTensor> pins)throws Exception{
        progress.begin(id);try(OrtSession s=session(name);OrtSession.Result ignored=run(s,inputs,Collections.emptySet(),pins)){check();}progress.units(1,1);
    }
    private static float[] rgb(Bitmap source){Bitmap b=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);try{Canvas canvas=new Canvas(b);canvas.drawColor(Color.rgb(128,128,128));float s=512*.85f/Math.max(source.getWidth(),source.getHeight()),w=source.getWidth()*s,h=source.getHeight()*s;canvas.drawBitmap(source,null,new RectF((512-w)/2,(512-h)/2,(512+w)/2,(512+h)/2),new Paint(Paint.FILTER_BITMAP_FLAG));int[] px=new int[512*512];b.getPixels(px,0,512,0,0,512,512);float[] rgb=new float[px.length*3];for(int i=0;i<px.length;i++)for(int k=0;k<3;k++)rgb[3*i+k]=((px[i]>>(16-8*k))&255)/255f;return rgb;}finally{b.recycle();}}
    private void copy(OrtSession.Result r,String key,float[] target,int start,int length)throws Exception{
        OnnxValue v=r.get(key).orElseThrow(()->new IOException("Sortie manquante : "+key));if(!(v instanceof OnnxTensor))throw new IOException("Tenseur invalide : "+key);FloatBuffer b=((OnnxTensor)v).getFloatBuffer();if(b==null||b.remaining()!=length)throw new IOException("Taille de sortie invalide : "+key);b.get(target,start,length);
    }
    public boolean generate(Context ctx,Bitmap photo,Bitmap inference,TripoDetailRegion region,File temp)throws Exception{
        check();env=OrtEnvironment.getEnvironment();env.setTelemetry(false);
        try(OnnxTensor planes=tensor(3,40,384,384)){
            try(OnnxTensor tokens=tensor(1,1297,1024);OnnxTensor la=tensor(1,3089,1024);OnnxTensor ta=tensor(1,27648,1024);OnnxTensor lb=tensor(1,3089,1024);OnnxTensor tb=tensor(1,27648,1024)){
                try(OnnxTensor image=input(rgb(inference),1,512,512,3)){stage(1,"look",feeds("rgb",image),feeds("tokens",tokens));}
                stage(2,"shape_prep",feeds("tokens",tokens),feeds("latent",la,"triplane",ta));
                for(int i=0;i<4;i++){boolean flip=(i&1)==0;stage(3+i,"shape_block"+i,feeds("latent",flip?la:lb,"triplane",flip?ta:tb,"tokens",tokens),feeds("latent_out",flip?lb:la,"triplane_out",flip?tb:ta));}
                stage(7,"shape_out",feeds("triplane",ta),feeds("planes",planes));
            }
            int n=options.grid,count=n*n*n,batch=2048;float[] density=new float[count],offsets=options.fine?new float[count*3]:null;
            Sf3dMesh mesh;boolean applied=false;float[] colors;
            try(OrtSession decoder=session("decoder")){
                progress.begin(8);for(int i=0;i<count;i+=batch){check();int k=Math.min(batch,count-i);float[] pts=new float[k*3];for(int j=0;j<k;j++)Sf3dMesh.point(i+j,n,pts,j*3);
                    try(OnnxTensor p=input(pts,k,3);OrtSession.Result r=run(decoder,feeds("triplane",planes,"points",p),offsets==null?Collections.singleton("density"):new LinkedHashSet<>(Arrays.asList("density","offset")),Collections.emptyMap())){copy(r,"density",density,i,k);if(offsets!=null)copy(r,"offset",offsets,i*3,k*3);}progress.units(i+k,count);}
                progress.begin(9);mesh=Sf3dMesh.extract(density,offsets,n,this::check);if(options.smooth)mesh.smooth();progress.units(1,1);
                progress.begin(10);if(options.face&&region!=null){TripoFaceRelief face=TripoFaceLandmarks.optional(ctx,photo,region,new TripoSREngine.Progress(){public void update(String s){progress.note(s);}public void check(){Sf3dNativeEngine.this.check();}});if(face!=null)applied=Sf3dFaceEnhancer.fit(mesh,photo,region,face,options.detail);progress.note(applied?"Relief du visage appliqué · 468 repères":"Visage non confirmé sur le maillage ; détail photo conservé.");}progress.units(1,1);
                progress.begin(11);colors=new float[mesh.positions.length];int vertices=mesh.positions.length/3;for(int i=0;i<vertices;i+=batch){check();int k=Math.min(batch,vertices-i);float[] pts=Arrays.copyOfRange(mesh.positions,i*3,(i+k)*3);
                    try(OnnxTensor p=input(pts,k,3);OrtSession.Result r=run(decoder,feeds("triplane",planes,"points",p),Collections.singleton("color"),Collections.emptyMap())){copy(r,"color",colors,i*3,k*3);}progress.units(i+k,vertices);}
            }
            Sf3dFaceEnhancer.photo(mesh,photo,colors,options.photo);
            progress.begin(12);check();mesh.write(temp,colors,applied,this::check);check();return applied;
        }
    }
}
