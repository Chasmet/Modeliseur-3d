package com.chasmet.modeliseur3d.sf3d;

import ai.onnxruntime.*;
import android.content.Context;
import android.app.ActivityManager;
import android.graphics.*;
import com.chasmet.modeliseur3d.model.*;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.*;
import java.util.concurrent.CancellationException;

/** TripoSG, not SF3D: DINOv2 -> 21-block rectified flow -> VAE SDF -> GLB.
 * At most one extra graph may be prepared, within an explicit RAM budget. */
public final class SgNativeEngine {
    private static final int C=64,WIDTH=2048,COND=257*1024,QUERY=1024;
    private static final float BOUND=1.005f;
    private final SgPack pack;private final Sf3dNativeEngine.Options options;private final Sf3dNativeEngine.Progress progress;
    private OrtEnvironment env;private OrtSession.RunOptions active;private volatile boolean cancelled;
    private final boolean harmonize;
    private final boolean forcePair;
    public SgNativeEngine(SgPack pack,Sf3dNativeEngine.Options options,Sf3dNativeEngine.Progress progress){
        this(pack,options,progress,true);
    }
    public SgNativeEngine(SgPack pack,Sf3dNativeEngine.Options options,Sf3dNativeEngine.Progress progress,boolean harmonize){
        this(pack, options, progress, harmonize, false);
    }
    // Package-private override for the desktop Android equivalence benchmark.
    SgNativeEngine(SgPack pack,Sf3dNativeEngine.Options options,Sf3dNativeEngine.Progress progress,boolean harmonize,boolean forcePair){
        this.forcePair=forcePair;
        this.harmonize=harmonize;this.pack=pack;this.options=options;this.progress=progress;}
    public synchronized void cancel(){cancelled=true;if(active!=null)try{active.setTerminate(true);}catch(OrtException ignored){}}
    private void check(){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();progress.check();}
    private OrtSession session(String name)throws Exception{
        check();return openSession(name);
    }
    private OrtSession openSession(String name)throws Exception{
        if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();
        try(OrtSession.SessionOptions o=new OrtSession.SessionOptions()){
            o.addConfigEntry("session.intra_op.allow_spinning","0");
            o.setIntraOpNumThreads(options.threads);o.setInterOpNumThreads(1);o.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.EXTENDED_OPT);o.setMemoryPatternOptimization(false);o.setCPUArenaAllocator(false);
            return env.createSession(pack.graph(name).getAbsolutePath(),o);
        }
    }
    private static Map<String,OnnxTensor> feeds(Object... args){Map<String,OnnxTensor> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],(OnnxTensor)args[i+1]);return m;}
    private OnnxTensor tensor(float[] a,long... shape)throws OrtException{return OnnxTensor.createTensor(env,FloatBuffer.wrap(a),shape);}
    /** The caller owns the returned result. The CPU arena is off, so the default
     * allocator owns the activation even after its originating session closes. */
    private OrtSession.Result infer(OrtSession model,Map<String,OnnxTensor> feeds)throws Exception{
        check();
        try(OrtSession.RunOptions ro=new OrtSession.RunOptions()){
            synchronized(this){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();active=ro;}
            try{return model.run(feeds,model.getOutputNames(),Collections.emptyMap(),ro);}
            finally{synchronized(this){active=null;}}
        }catch(OrtException e){check();throw e;}
    }
    private static OnnxTensor output(OrtSession.Result result,int size)throws IOException{
        if(result.size()!=1||!(result.get(0) instanceof OnnxTensor))throw new IOException("Sortie SG non valide");
        OnnxTensor t=(OnnxTensor)result.get(0);
        if(t.getInfo().type!=OnnxJavaType.FLOAT||t.getInfo().getNumElements()!=size)
            throw new IOException("Dimensions SG incompatibles");
        return t;
    }
    private float[] run(OrtSession model,int size,Map<String,OnnxTensor> feeds)throws Exception{
        try(OrtSession.Result result=infer(model,feeds)){
            FloatBuffer data=output(result,size).getFloatBuffer();
            if(data==null||data.remaining()!=size)throw new IOException("Dimensions SG incompatibles");
            float[] out=new float[size];data.get(out);
            for(float v:out)if(!Float.isFinite(v))throw new IOException("Sortie SG non finie");
            return out;
        }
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
    /** Keep native activations, never duplicate them in Java arrays. Each live
     * output has exactly one owner, including at a cancellation or a failed run. */
    private final class Stream implements AutoCloseable {
        final OnnxTensor condition;
        final OrtSession.Result[] stack=new OrtSession.Result[10];
        OrtSession.Result current;
        Stream(OnnxTensor condition){this.condition=condition;}
        void advance(OrtSession m,OnnxTensor common,int i,int count)throws Exception{
            OnnxTensor h=current==null?common:output(current,count);
            Map<String,OnnxTensor> in=feeds("hidden",h,"condition",condition);
            int pop=20-i;
            if(i>10)in.put("skip",output(stack[pop],count));
            OrtSession.Result next=infer(m,in);
            OrtSession.Result prev=current;
            current=next;
            if(i>0&&i<=10)stack[i-1]=prev;
            else if(prev!=null)prev.close();
            if(i>10){stack[pop].close();stack[pop]=null;}
            OnnxTensor t=output(current,count);
            if(!Arrays.equals(t.getInfo().getShape(),new long[]{1,count/WIDTH,WIDTH}))
                throw new IOException("Forme interne TripoSG incorrecte");
        }
        float[] finish(OrtSession model,int n)throws Exception{
            return run(model,n*C,Collections.singletonMap("hidden",output(current,(n+1)*WIDTH)));
        }
        @Override public void close(){
            if(current!=null)current.close();
            for(OrtSession.Result r:stack)if(r!=null)r.close();
        }
    }
    private OrtSession.Result start(float[] x,int n,float timestep)throws Exception{
        try(OrtSession m=session("dit_in.onnx");OnnxTensor z=tensor(x,1,n,C);OnnxTensor t=tensor(new float[]{timestep},1)){
            return infer(m,feeds("latent",z,"timestep",t));
        }
    }
    /** Both streams traverse identical blocks. A paired pass shares each loaded
     * graph, not its activations. On low-memory devices keep only one stack. */
    private void pass(SgBlockPipeline<OrtSession> blocks,float[] x,OnnxTensor[] conditions,float[][] predictions,int first,int end,
                      int n,int step,int steps,int base,int total)throws Exception{
        int count=(n+1)*WIDTH;
        String phase="Diffusion SG · "+(step+1)+"/"+steps+" · ";
        try(Stream a=new Stream(conditions[first]);Stream b=end-first==2?new Stream(conditions[1]):null){
            OrtSession.Result common=start(x,n,SgFlow.sigma(step,steps)*1000);
            try{
                int unit=base;
                for(int i=0;i<21;i++){
                    check();
                    String block=" · bloc "+(i+1)+"/21";
                    progress.phase(phase+(first==0?"sans photo":"avec photo")+block);
                    try(OrtSession m=blocks.take(i)){
                        check();
                        blocks.prepare(i+1);
                        OnnxTensor initial=i==0?output(common,count):null;
                        a.advance(m,initial,i,count);
                        progress.units(++unit,total);
                        if(b!=null){
                            progress.phase(phase+"avec photo"+block);
                            b.advance(m,initial,i,count);
                            progress.units(++unit,total);
                        }
                    }
                    if(i==0){common.close();common=null;}
                }
            }finally{if(common!=null)common.close();}
            try(OrtSession m=session("dit_out.onnx")){
                predictions[first]=a.finish(m,n);
                if(b!=null)predictions[1]=b.finish(m,n);
            }
        }
    }
    private boolean paired(Context ctx,int n){
        if(forcePair)return true;
        ActivityManager am=(ActivityManager)ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if(am==null||am.isLowRamDevice())return false;
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return SgMemory.canPair(n,info.availMem,info.threshold,info.lowMemory);
    }
    private boolean preload(Context ctx,int n){
        if(n!=1024||options.threads<3)return false;
        if(forcePair)return true;
        ActivityManager manager=(ActivityManager)ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if(manager==null||manager.isLowRamDevice())return false;
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return SgMemory.canPreload(n,info.availMem,info.threshold,info.lowMemory);
    }
    private void diffusion(Context ctx,float[] x,float[] cond,int n,int steps,int first,int attempt,SgCheckpoint resume)throws Exception{
        int prev=-1;
        try(OnnxTensor zero=tensor(new float[COND],1,257,1024);OnnxTensor image=tensor(cond,1,257,1024)){
            OnnxTensor[] conditions={zero,image};
            for(int step=first;step<steps;step++){
                check();int q=step*4/steps,a=(q*steps+3)/4,b=((q+1)*steps+3)/4;
                if(q!=prev){progress.begin(3+q);prev=q;}
                int base=SgFlow.units(a,step,steps),total=SgFlow.units(a,b,steps);
                float[][] predictions=new float[2][];
                boolean guide=SgFlow.guided(step,steps);
                try(SgBlockPipeline<OrtSession> blocks=new SgBlockPipeline<>(
                        i->openSession(String.format(Locale.ROOT,"dit_%02d.onnx",i)),preload(ctx,n))){
                    if(!guide){
                        pass(blocks,x,conditions,predictions,1,2,n,step,steps,base,total);
                        predictions[0]=predictions[1];
                    }else if(paired(ctx,n))pass(blocks,x,conditions,predictions,0,2,n,step,steps,base,total);
                    else{
                        pass(blocks,x,conditions,predictions,0,1,n,step,steps,base,total);
                        pass(blocks,x,conditions,predictions,1,2,n,step,steps,base+21,total);
                    }
                }
                check();
                SgFlow.advance(x,predictions[0],predictions[1],step,steps);
                if(!resume.save(attempt,step+1,x))progress.note("Point de reprise indisponible · calcul poursuivi");
                progress.units(base+(guide?43:22),total);
            }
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
        // Keep the maximum attention matrix bounded even on the reference profile.
        int batch=options.grid==64?QUERY:256;
        int count=side*side*side;float[] values=new float[count],xyz=new float[batch*3];int[] targets=new int[batch];int k=0;Sf3dDetailField target=coarse==null?null:new Sf3dDetailField(side,false);
        for(int i=0;i<count;i++){
            if((i&4095)==0)check();
            if(target!=null&&!target.exact(i,coarse,mask)){
                target.interpolate(i,coarse);values[i]=target.density[i];
            }else{targets[k]=i;points(i,side,xyz,k*3);k++;}
            if(k==batch||(i==count-1&&k>0)){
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
        // Query every near-surface cell plus its halo at full resolution.
        int side=grid==64?40:Math.min(grid,64),total=side*side*side+(grid>side?grid*grid*grid:0);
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
    // A tall cutout can have a face too small for Android's detector.
    // Use this crop only if both landmark projections confirm it.
    private static TripoDetailRegion headCandidate(Bitmap image){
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
        SgCheckpoint.State saved=checkpoint.read();
        if(saved==null)saved=checkpoint.completedSibling();
        float[] cond=null;
        if(saved==null||saved.completed!=steps)cond=encode(inference,subject);
        else progress.phase("Calcul SG déjà terminé · réutilisation");
        progress.units(1,1);
        int[] used={grid};Sf3dMesh mesh=null;SgMeshQuality.Report report=null;long seed=42;float refinement=0;boolean meshWarning=false;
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
            if(first<steps){
                if(cond==null)cond=encode(inference,subject);
                diffusion(ctx,x,cond,tokens,steps,first,attempt,checkpoint);
            }
            progress.begin(7);
            SgFieldCache fields=new SgFieldCache(ctx.getCacheDir(),x,grid,SgPack.QUALIFIED_DIGEST);
            Sf3dDetailField f=first==steps?fields.read():null;
            boolean computed=f==null;
            if(computed){
                progress.phase("Décodeur VAE SG · préparation des formes");
                float[] features=vae(x,tokens);progress.units(1,1);
                progress.begin(8);progress.phase("Évaluation du champ SDF TripoSG");
                f=field(features,tokens,grid);
            }else{
                progress.phase("Forme SG réutilisée");progress.units(1,1);
                progress.begin(8);progress.units(1,1);
            }
            progress.begin(9);progress.phase("Extraction et contrôle du maillage");
            try{
                if(computed){check();fields.save(f);}
                try{mesh=f.meshWithinBudget(this::check,n->used[0]=n);}
                catch(Sf3dMesh.NoSurface|Sf3dMesh.TooComplex ex){
                    mesh=null;progress.note("Récupération du champ SG · sans relancer la diffusion");
                }
                // Do noisy recovery at a bounded resolution. Normal high-detail meshes
                // still pass unchanged. For smaller budget meshes, use matching samples.
                int recoveryGrid=mesh==null?Math.min(64,f.side):used[0];
                Sf3dDetailField recoveryField=f.resample(recoveryGrid,false,this::check);
                SgSurface.Result surface;
                try{surface=SgSurface.choose(mesh,recoveryField,subject.aspect(),mask,this::check);}
                catch(SgMeshQuality.Rejected rejected){
                    if(recoveryGrid<=96)throw rejected;
                    recoveryGrid=64;Sf3dDetailField bounded=f.resample(64,false,this::check);
                    Sf3dMesh reduced=null;
                    try{reduced=Sf3dMesh.extract(bounded.density,null,64,this::check);}catch(Sf3dMesh.NoSurface|Sf3dMesh.TooComplex ignored){}
                    surface=SgSurface.choose(reduced,bounded,subject.aspect(),mask,this::check);
                }
                used[0]=recoveryGrid;
                mesh=surface.mesh;report=surface.report;refinement=surface.amount;meshWarning=surface.warning;
                progress.note("Surface SG · correction "+refinement+" · score "+surface.score);
                progress.note(meshWarning?"Maillage récupéré · fidélité à vérifier":report.summary());break;
            }catch(SgMeshQuality.Rejected bad){
                mesh=null;report=null;progress.note(bad.getMessage());if(attempt==1)throw new IOException(bad.getMessage()+" Calcul conservé pour un nouvel essai.",bad);
                SgCheckpoint.clear(ctx.getCacheDir());
            }
        }
        if(mesh==null||report==null)throw new IOException("TripoSG : aucune surface complète validée.");
        if(options.smooth)mesh.smooth();progress.units(1,1);
        MeshData original=viewer(mesh);
        boolean applied=false,extremities=false,head=false,validated=false,postprocessRecovered=false;
        MeshData body=original,adjusted=original;progress.begin(10);
        try{
        if(options.face&&options.detail>0){
            TripoDetailRegion candidate=region!=null?region:headCandidate(inference);
            if(candidate!=null){
                TripoFaceRelief face=checkedFace;
                if(face==null)face=TripoFaceLandmarks.optional(ctx,photo,candidate,new TripoSREngine.Progress(){
                    public void update(String s){progress.note(s);}
                    public void check(){SgNativeEngine.this.check();}
                });
                if(face!=null){
                    region=candidate;
                    applied=Sf3dFaceEnhancer.fit(mesh,photo,candidate,face,options.detail);
                }
                progress.note(applied?"Relief du visage appliqué · 468 repères":"Relief facial non confirmé.");
            }
        }
        if(applied&&mask!=null&&requested==64){
            progress.phase("Ajustement des mains et des chaussures");
            extremities=SgExtremities.adjust(mesh,argb(inference),inference.getWidth(),subject,this::check);
        }
        adjusted=viewer(mesh);
        body=applied?SgHeadRefiner.refine(adjusted,options.detail,this::check):adjusted;
        head=body!=adjusted;
        progress.phase("Contrôle de la forme sous huit angles");
        validated=SgViewGuard.accepts(original,body,this::check);
        if(!validated){
            body=original;applied=false;extremities=false;head=false;
            progress.note("Déformation écartée · forme SG conservée");
        }
        }catch(CancellationException stop){throw stop;}
        catch(IllegalArgumentException|IllegalStateException bad){
            check();body=original;adjusted=original;applied=false;extremities=false;head=false;validated=false;postprocessRecovered=true;
            progress.note("Finition du maillage écartée · forme TripoSG conservée");
        }
        progress.units(1,1);
        progress.begin(11);progress.phase(harmonize?"Texture de face et estimation des teintes cachées":"Texture de face · dos neutre");
        // TripoSG is a geometry model, not a neural texture generator. Never claim hidden colors are learned.
        TripoQualityOptions tex=new TripoQualityOptions(grid<=32?512:grid<=48?768:1024,options.photo,options.fine,false,false);
        OfflineImageVolume.Result baked;
        try{baked=TripoSRPhotoTexture.bakeSg(body,(a,b,c)->0xffa4a4a4,photo,tex,region,harmonize,applied,applied?adjusted:null);}
        catch(CancellationException stop){throw stop;}
        catch(IllegalArgumentException|IllegalStateException bad){
            check();postprocessRecovered=true;applied=false;head=false;extremities=false;validated=false;
            progress.note("Reprise texture SG sur le maillage IA d’origine");
            baked=TripoSRPhotoTexture.bakeSg(original,(a,b,c)->0xffa4a4a4,photo,tex,null,harmonize,false,null);
        }
        boolean estimated=baked.method.contains("teintes cachées estimées");
        // ViewGuard only compares the post-processing against the initial mesh.
        // Also check the exported result for already detached vertical segments.
        float gap=SgVerticalGap.largest(baked.mesh.getPositions(),baked.mesh.getIndices());
        boolean disconnected=subject.aspect()>=1.45f && gap>=.01f;
        meshWarning|=disconnected;
        try{
            check();progress.units(1,1);progress.begin(12);progress.phase("Écriture du GLB TripoSG");
            org.json.JSONObject provenance=new org.json.JSONObject().put("engine","triposg").put("appVersion",com.chasmet.modeliseur3d.BuildConfig.VERSION_NAME).put("verticalGapFraction",gap).put("pack","sg-mobile-v3").put("modelRevision",SgPack.REVISION).put("appearance",estimated?"visible-photo-projection-estimated-hidden-palette":"visible-photo-projection-neutral-hidden").put("faceReliefApplied",applied).put("headRefined",head).put("extremitiesAdjusted",extremities).put("viewGuardPassed",validated).put("requestedGrid",requested).put("meshGrid",used[0]).put("latentTokens",tokens).put("denoisingSteps",steps).put("guidedSteps",steps==10?6:steps).put("seed",seed).put("meshQuality",report.summary()).put("meshReviewRequired",meshWarning).put("postprocessRecovered",postprocessRecovered).put("surfaceRefinement",refinement).put("referenceProfile",tokens==2048&&steps==50).put("lighting","matte-pbr-estimate").put("profilePalette","skin-tone-ear-and-stable-front");
            ExternalViewerGlbExporter.write(temp,baked.mesh,baked.texture,provenance);
            try(FileOutputStream sync=new FileOutputStream(temp,true)){sync.getFD().sync();}check();
        }finally{baked.texture.recycle();}
        if(disconnected)progress.note("GLB SG enregistré · parties séparées. Vérifie la silhouette avant utilisation.");
        else if(meshWarning)progress.note("GLB récupéré · maillage à vérifier visuellement.");
        else if(postprocessRecovered)progress.note("GLB SG enregistré · finition facultative récupérée.");
        return applied;
    }
}
