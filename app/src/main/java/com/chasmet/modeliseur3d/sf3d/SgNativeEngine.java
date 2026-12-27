package com.chasmet.modeliseur3d.sf3d;

import ai.onnxruntime.*;
import android.content.Context;
import android.graphics.*;
import com.chasmet.modeliseur3d.model.*;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.*;
import java.util.concurrent.CancellationException;

/** TripoSG, not SF3D: DINOv2 -> 21-block rectified flow -> VAE SDF -> GLB.
 * Sessions are loaded sequentially to bound the native memory peak. */
public final class SgNativeEngine {
    private static final int C=64,WIDTH=2048,COND=257*1024,QUERY=256;
    private static final float BOUND=1.005f;
    private final SgPack pack;private final Sf3dNativeEngine.Options options;private final Sf3dNativeEngine.Progress progress;
    private OrtEnvironment env;private OrtSession.RunOptions active;private volatile boolean cancelled;
    private final boolean harmonize;
    public SgNativeEngine(SgPack pack,Sf3dNativeEngine.Options options,Sf3dNativeEngine.Progress progress){
        this(pack,options,progress,true);
    }
    public SgNativeEngine(SgPack pack,Sf3dNativeEngine.Options options,Sf3dNativeEngine.Progress progress,boolean harmonize){
        this.harmonize=harmonize;this.pack=pack;this.options=options;this.progress=progress;}
    public synchronized void cancel(){cancelled=true;if(active!=null)try{active.setTerminate(true);}catch(OrtException ignored){}}
    private void check(){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();progress.check();}
    private OrtSession session(String name)throws Exception{
        check();try(OrtSession.SessionOptions o=new OrtSession.SessionOptions()){
            o.setIntraOpNumThreads(options.threads);o.setInterOpNumThreads(1);o.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT);o.setMemoryPatternOptimization(false);o.setCPUArenaAllocator(false);
            return env.createSession(pack.graph(name).getAbsolutePath(),o);
        }
    }
    private static Map<String,OnnxTensor> feeds(Object... args){Map<String,OnnxTensor> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],(OnnxTensor)args[i+1]);return m;}
    private OnnxTensor tensor(float[] a,long... shape)throws OrtException{return OnnxTensor.createTensor(env,FloatBuffer.wrap(a),shape);}
    private float[] run(OrtSession model,int size,Map<String,OnnxTensor> feeds)throws Exception{
        check();
        try(OrtSession.RunOptions ro=new OrtSession.RunOptions()){
            synchronized(this){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();active=ro;}
            try(OrtSession.Result result=model.run(feeds,model.getOutputNames(),Collections.emptyMap(),ro)){
                if(result.size()!=1||!(result.get(0) instanceof OnnxTensor))throw new IOException("Sortie SG non valide");
                FloatBuffer data=((OnnxTensor)result.get(0)).getFloatBuffer();if(data==null||data.remaining()!=size)throw new IOException("Dimensions SG incompatibles");
                float[] out=new float[size];data.get(out);
                for(float v:out)if(!Float.isFinite(v))throw new IOException("Sortie SG non finie");
                return out;
            }finally{synchronized(this){active=null;}}
        }catch(OrtException e){check();throw e;}
    }
    private static int[] argb(Bitmap source){
        int w=source.getWidth(),h=source.getHeight();int[] argb=new int[w*h];
        source.getPixels(argb,0,w,0,0,w,h);return argb;
    }
    private static float[] pixels(Bitmap source,SgInput.Bounds b)throws IOException{
        // Official DINOv2 registration: square with 10% margin, white, 256 -> center 224.
        Bitmap canvas=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        try{
            Canvas c=new Canvas(canvas);c.drawColor(Color.WHITE);
            float scale=256f/(1.2f*Math.max(b.width(),b.height())),dw=b.width()*scale,dh=b.height()*scale;
            c.drawBitmap(source,new Rect(b.left,b.top,b.right,b.bottom),new RectF((256-dw)/2,(256-dh)/2,(256+dw)/2,(256+dh)/2),new Paint(Paint.FILTER_BITMAP_FLAG));
            int[] p=new int[224*224];canvas.getPixels(p,0,224,16,16,224,224);
            float[] rgb=new float[3*p.length],mean={.485f,.456f,.406f},std={.229f,.224f,.225f};
            for(int i=0;i<p.length;i++)for(int k=0;k<3;k++)rgb[k*p.length+i]=(((p[i]>>(16-8*k))&255)/255f-mean[k])/std[k];
            return rgb;
        }finally{canvas.recycle();}
    }
    private float[] encode(Bitmap input,SgInput.Bounds b)throws Exception{
        try(OrtSession m=session("encoder.onnx");OnnxTensor x=tensor(pixels(input,b),1,3,224,224)){return run(m,COND,Collections.singletonMap("pixels",x));}
    }
    private float[] start(float[] latent,int n,float timestep)throws Exception{
        try(OrtSession m=session("dit_in.onnx");OnnxTensor x=tensor(latent,1,n,C);OnnxTensor t=tensor(new float[]{timestep},1)){
            return run(m,(n+1)*WIDTH,feeds("latent",x,"timestep",t));
        }
    }
    private float[] block(OrtSession m,float[] h,float[] condition,float[] skip,int n)throws Exception{
        try(OnnxTensor x=tensor(h,1,n+1,WIDTH);OnnxTensor cond=tensor(condition,1,257,1024)){
            if(skip==null)return run(m,h.length,feeds("hidden",x,"condition",cond));
            try(OnnxTensor s=tensor(skip,1,n+1,WIDTH)){return run(m,h.length,feeds("hidden",x,"condition",cond,"skip",s));}
        }
    }
    private float[] finish(OrtSession m,float[] h,int n)throws Exception{
        try(OnnxTensor x=tensor(h,1,n+1,WIDTH)){return run(m,n*C,Collections.singletonMap("hidden",x));}
    }
    /** Execute each CFG branch separately for the complete 2048-token profile.
     * This preserves FP32 skip activations while halving their simultaneous Java heap use.
     * Graph sessions remain sequential; no FP16 skip approximation or silent token reduction. */
    private float[] branch(float[] x,float[] condition,int n,int step,int steps,String label,int base,int total)throws Exception{
        float[] h=start(x,n,SgFlow.sigma(step,steps)*1000);
        ArrayDeque<float[]> skips=new ArrayDeque<>();
        for(int i=0;i<21;i++){
            check();progress.phase("Diffusion SG · "+(step+1)+"/"+steps+" · "+label+" · bloc "+(i+1)+"/21");
            try(OrtSession m=session(String.format(Locale.ROOT,"dit_%02d.onnx",i))){
                h=block(m,h,condition,i>10?skips.pop():null,n);
            }
            if(i<10)skips.push(h);
            progress.units(base+i+1,total);
        }
        try(OrtSession m=session("dit_out.onnx")){return finish(m,h,n);}
    }
    private void diffusion(float[] x,float[] cond,float[] zero,int n,int steps,int first,int attempt,SgCheckpoint resume)throws Exception{
        int prev=-1;
        for(int step=first;step<steps;step++){
            check();int q=step*4/steps,a=(q*steps+3)/4,b=((q+1)*steps+3)/4;
            if(q!=prev){progress.begin(3+q);prev=q;}
            // Count the two sets of 21 completed blocks and the final flow update.
            int base=43*(step-a),total=43*(b-a);
            float[] u=branch(x,zero,n,step,steps,"sans photo",base,total);
            float[] v=branch(x,cond,n,step,steps,"avec photo",base+21,total);
            SgFlow.advance(x,u,v,step,steps);
            if(!resume.save(attempt,step+1,x))progress.note("Point de reprise indisponible · calcul poursuivi");
            progress.units(base+43,total);
        }
    }
    private float[] vae(float[] x,int n)throws Exception{
        try(OrtSession m=session("vae_prepare.onnx");OnnxTensor z=tensor(x,1,n,C)){return run(m,n*1024,Collections.singletonMap("latent",z));}
    }
    private float[] query(OrtSession model,OnnxTensor kv,float[] pts,int k)throws Exception{
        try(OnnxTensor p=tensor(Arrays.copyOf(pts,k*3),1,k,3)){return run(model,k,feeds("features",kv,"points",p));}
    }
    private void points(int index,int side,float[] xyz,int at){
        float s=2*BOUND/(side-1);
        // TripoSG mesh uses the official GLB axes. SF3D mesh helpers use z,x,y;
        // the cyclic conversion is undone before the GLB is exported.
        xyz[at]=-BOUND+((index/side)%side)*s;xyz[at+1]=-BOUND+(index/(side*side))*s;xyz[at+2]=-BOUND+(index%side)*s;
    }
    private float[] evaluate(OrtSession model,OnnxTensor kv,int side,boolean[] mask,Sf3dDetailField coarse,int completed,int total,float sign)throws Exception{
        int count=side*side*side;float[] values=new float[count],xyz=new float[QUERY*3];int[] targets=new int[QUERY];int k=0;Sf3dDetailField target=coarse==null?null:new Sf3dDetailField(side,false);
        for(int i=0;i<count;i++){
            if((i&4095)==0)check();
            if(target!=null&&!target.exact(i,coarse,mask)){
                target.interpolate(i,coarse);values[i]=target.density[i];
            }else{targets[k]=i;points(i,side,xyz,k*3);k++;}
            if(k==QUERY||(i==count-1&&k>0)){
                float[] d=query(model,kv,xyz,k);
                for(int j=0;j<k;j++)values[targets[j]]=sign==0?d[j]:10+sign*d[j];
                k=0;
            }
            if((i&4095)==4095||i==count-1)progress.units(completed+i+1,total);
        }
        return values;
    }
    private static float orientation(float[] raw,int n)throws IOException{
        int pos=0,neg=0;
        for(int z=0;z<n;z++)for(int y=0;y<n;y++)for(int x=0;x<n;x++)if(x==0||x==n-1||y==0||y==n-1||z==0||z==n-1){float d=raw[(z*n+y)*n+x];if(d>0)pos++;else if(d<0)neg++;}
        if(pos+neg==0)throw new IOException("Champ SG vide.");
        return pos>neg?-1:1;
    }
    private static boolean[] surfaceMask(Sf3dDetailField f,Runnable check){
        int n=f.side,m=n-1;boolean[] out=new boolean[m*m*m];
        for(int z=0;z<m;z++){check.run();for(int y=0;y<m;y++)for(int x=0;x<m;x++){
            float min=Float.POSITIVE_INFINITY,max=Float.NEGATIVE_INFINITY;
            for(int dz=0;dz<2;dz++)for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++){float d=f.density[Sf3dDetailField.idx(x+dx,y+dy,z+dz,n)];min=Math.min(min,d);max=Math.max(max,d);}
            // True sign change and a conservative halo around the learned SDF isosurface.
            if(min>10.75f||max<9.25f)continue;
            for(int zz=Math.max(0,z-1);zz<=Math.min(m-1,z+1);zz++)for(int yy=Math.max(0,y-1);yy<=Math.min(m-1,y+1);yy++)for(int xx=Math.max(0,x-1);xx<=Math.min(m-1,x+1);xx++)out[Sf3dDetailField.idx(xx,yy,zz,m)]=true;
        }}
        return out;
    }
    private Sf3dDetailField field(float[] features,int tokens,int grid)throws Exception{
        // Dense 48/64 base: avoid missing arms, fingers and other thin structures in a 32³ field.
        int side=Math.min(grid,64),total=side*side*side+(grid>side?grid*grid*grid:0);
        Sf3dDetailField coarse=new Sf3dDetailField(side,false);
        try(OrtSession m=session("vae_query.onnx");OnnxTensor kv=tensor(features,1,tokens,1024)){
            float[] raw=evaluate(m,kv,side,null,null,0,total,0);float sign=orientation(raw,side);
            for(int i=0;i<raw.length;i++)coarse.density[i]=10+sign*raw[i];
            if(grid==side)return coarse;
            progress.phase("Raffinement du champ SDF · "+grid+"³");
            Sf3dDetailField refined=new Sf3dDetailField(grid,false);
            float[] d=evaluate(m,kv,grid,surfaceMask(coarse,this::check),coarse,raw.length,total,sign);
            System.arraycopy(d,0,refined.density,0,d.length);return refined;
        }
    }
    private static MeshData viewer(Sf3dMesh mesh){
        float[] p=mesh.positions.clone(),n=mesh.normals();for(int i=0;i<p.length;i+=3){float x=p[i],nx=n[i];p[i]=p[i+1];p[i+1]=p[i+2];p[i+2]=x;n[i]=n[i+1];n[i+1]=n[i+2];n[i+2]=nx;}
        return new MeshData(p,n,new float[p.length/3*2],mesh.indices);
    }
    public boolean generate(Context ctx,Bitmap photo,Bitmap inference,TripoDetailRegion region,File temp,TripoFaceRelief checkedFace)throws Exception{
        check();env=OrtEnvironment.getEnvironment();env.setTelemetry(false);
        int requested=options.grid,grid=requested,tokens=SgFlow.tokens(grid),steps=SgFlow.steps(grid);
        Runtime rt=Runtime.getRuntime();long free=rt.maxMemory()-(rt.totalMemory()-rt.freeMemory());
        if(tokens==2048&&free<240L*1024*1024)throw new IOException("TripoSG complet : mémoire Java insuffisante. Ferme les autres applications ou utilise Aperçu.");
        progress.begin(1);progress.phase("Encodeur DINOv2 · sujet entier");
        SgInput.Bounds subject;
        SgSilhouette.Mask mask;
        SgCheckpoint checkpoint;
        {
            int w=inference.getWidth(),h=inference.getHeight();
            int[] colors=argb(inference);
            subject=SgInput.bounds(colors,w,h);
            checkpoint=new SgCheckpoint(ctx.getCacheDir(),colors,w,h,requested,SgPack.QUALIFIED_DIGEST);
            mask=SgSilhouette.prepare(colors,w,h,subject);
        }
        float[] cond=encode(inference,subject);progress.units(1,1);
        int[] used={grid};Sf3dMesh mesh=null;SgMeshQuality.Report report=null;long seed=42;
        SgCheckpoint.State saved=checkpoint.read();
        for(int attempt=saved==null?0:saved.attempt;attempt<2;attempt++){
            seed=42+attempt;
            if(attempt>0&&saved==null)progress.retry("Surface rejetée · seconde tentative SG (graine "+seed+")");
            progress.begin(2);
            int first=0;float[] x;
            if(saved!=null){
                first=saved.completed;x=saved.latent;saved=null;
                progress.resumed();progress.note("Reprise SG après "+first+"/"+steps+" étapes");
            }else{
                x=new float[tokens*C];Random rng=new Random(seed);
                for(int i=0;i<x.length;i++)x[i]=(float)rng.nextGaussian();
            }
            progress.units(1,1);
            diffusion(x,cond,new float[COND],tokens,steps,first,attempt,checkpoint);
            progress.begin(7);progress.phase("Décodeur VAE SG · préparation des formes");float[] features=vae(x,tokens);progress.units(1,1);
            progress.begin(8);progress.phase("Évaluation du véritable champ SDF TripoSG");Sf3dDetailField f=field(features,tokens,grid);
            progress.begin(9);progress.phase("Extraction et contrôle du maillage");
            try{
                try{mesh=f.meshWithinBudget(this::check,n->used[0]=n);}
                catch(IllegalStateException ex){
                    if(ex.getMessage()!=null&&ex.getMessage().startsWith("Aucun volume SF3D"))throw new SgMeshQuality.Rejected("aucune surface détectée.");
                    throw ex;
                }
                // Validate in final GLB axes, before face operations or texture projection.
                float[] pos=mesh.positions.clone();
                for(int i=0;i<pos.length;i+=3){float a=pos[i];pos[i]=pos[i+1];pos[i+1]=pos[i+2];pos[i+2]=a;}
                report=SgMeshQuality.check(pos,mesh.indices,subject.aspect(),mask,this::check);
                progress.note(report.summary());break;
            }catch(SgMeshQuality.Rejected bad){
                SgCheckpoint.clear(ctx.getCacheDir());
                mesh=null;report=null;progress.note(bad.getMessage());if(attempt==1)throw new IOException(bad.getMessage()+" Aucun GLB invalide enregistré.",bad);
            }
        }
        if(mesh==null||report==null)throw new IOException("TripoSG : aucune surface complète validée.");
        if(options.smooth)mesh.smooth();progress.units(1,1);
        boolean applied=false;progress.begin(10);
        if(options.face&&options.detail>0&&region!=null){
            TripoFaceRelief face=checkedFace;
            if(face==null)face=TripoFaceLandmarks.optional(ctx,photo,region,new TripoSREngine.Progress(){public void update(String s){progress.note(s);}public void check(){SgNativeEngine.this.check();}});
            if(face!=null)applied=Sf3dFaceEnhancer.fit(mesh,photo,region,face,options.detail);
            progress.note(applied?"Relief du visage appliqué · 468 repères":"Relief facial non confirmé.");
        }
        progress.units(1,1);
        progress.begin(11);progress.phase(harmonize?"Texture de face et estimation des teintes cachées":"Texture de face · dos neutre");
        // TripoSG is a geometry model, not a neural texture generator. Never claim hidden colors are learned.
        TripoQualityOptions tex=new TripoQualityOptions(grid<=32?512:grid<=64?768:1024,options.photo,options.fine,false,false);
        OfflineImageVolume.Result baked=TripoSRPhotoTexture.bakeSg(viewer(mesh),(a,b,c)->0xffa4a4a4,photo,tex,region,harmonize);
        boolean estimated=baked.method.contains("teintes cachées estimées");
        try{
            check();progress.units(1,1);progress.begin(12);progress.phase("Écriture du GLB TripoSG");
            org.json.JSONObject provenance=new org.json.JSONObject().put("engine","triposg").put("pack","sg-mobile-v3").put("modelRevision",SgPack.REVISION).put("appearance",estimated?"visible-photo-projection-estimated-hidden-palette":"visible-photo-projection-neutral-hidden").put("faceReliefApplied",applied).put("requestedGrid",requested).put("meshGrid",used[0]).put("latentTokens",tokens).put("denoisingSteps",steps).put("seed",seed).put("meshQuality",report.summary()).put("referenceProfile",tokens==2048&&steps==50);
            ExternalViewerGlbExporter.write(temp,baked.mesh,baked.texture,provenance);
            try(FileOutputStream sync=new FileOutputStream(temp,true)){sync.getFD().sync();}check();
        }finally{baked.texture.recycle();}
        return applied;
    }
}
