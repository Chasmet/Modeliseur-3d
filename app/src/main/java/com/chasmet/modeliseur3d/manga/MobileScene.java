package com.chasmet.modeliseur3d.manga;

import android.content.Context;
import android.graphics.*;
import ai.onnxruntime.*;
import java.io.*;
import java.net.*;
import java.nio.FloatBuffer;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/** ONNX graphs reference verified ranges in the original weights. No pickle deserialization. */
final class MobileScene {
    interface Progress { void update(String label,int n); }
    interface Frame { void write(Bitmap image) throws IOException; }
    private final Context context;
    private final File folder;
    private final AtomicBoolean cancel;
    private final Progress progress;
    private static final int SIZE=384, P=SIZE*SIZE, L=P/1024;
    private static final String[] files={"motion.bin","ltx.bin"};
    static final String[] paths={
        "hustvl/MobileI2V/resolve/e8988a801eed109a957457e01db2ee0b213ca14e/hybrid_371.pth",
        "Lightricks/LTX-Video/resolve/8984fa25007f376c1a299016d0957a37a2f797bb/vae/diffusion_pytorch_model.safetensors"};
    static final String[] hashes={
        "bc6a545302b342b87d83a4d78e9b74d47ca59fbf908fd8e13d9ecedbe1a37f2d",
        "265ca87cb5dff5e37f924286e957324e282fe7710a952a7dafc0df43883e2010"};
    private static final long[] lengths={1074370038L,1676798532L};
    MobileScene(Context c,AtomicBoolean flag,Progress listener){
        context=c.getApplicationContext(); cancel=flag; progress=listener;
        folder=new File(context.getNoBackupFilesDir(),"mobilei2v-v1");
    }
    private void check() throws InterruptedIOException {
        if(cancel.get()) throw new InterruptedIOException();
    }
    boolean ready(){
        for(int i=0;i<2;i++) if(new File(folder,files[i]).length()!=lengths[i])return false;
        return true;
    }
    void remove() throws IOException {
        File[] list=folder.listFiles();
        if(list!=null)for(File f:list) if(!f.delete())throw new IOException("Suppression incomplète.");
    }
    void install() throws Exception {
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Stockage indisponible.");
        byte[] buffer=new byte[131072];
        for(int i=0;i<2;i++){
            check();
            File target=new File(folder,files[i]), part=new File(folder,files[i]+".part");
            if(target.length()==lengths[i]) continue;
            if(part.length()>=lengths[i]&&!part.delete())throw new IOException("Stockage inaccessible.");
            if(folder.getUsableSpace()<lengths[i]-part.length()+200000000)throw new IOException("Libère au moins 3 Go pour le moteur.");
            long start=part.length();
            HttpURLConnection http=(HttpURLConnection)new URL("https://huggingface.co/"+paths[i]).openConnection();
            http.setConnectTimeout(25000);http.setReadTimeout(60000);
            http.setRequestProperty("Accept-Encoding","identity");
            if(start>0)http.setRequestProperty("Range","bytes="+start+"-");
            try {
                int status=http.getResponseCode();
                if(status==200)start=0;
                else if(status!=206||!("bytes "+start+"-"+(lengths[i]-1)+"/"+lengths[i]).equals(http.getHeaderField("Content-Range")))
                    throw new IOException("Téléchargement interrompu. Relance l’installation en Wi-Fi.");
                try(InputStream in=http.getInputStream();FileOutputStream out=new FileOutputStream(part,start>0)){
                    int n,last=-1; long pos=start;
                    while((n=in.read(buffer))!=-1){
                        check(); pos+=n;
                        if(pos>lengths[i]) throw new IOException("Taille du modèle incorrecte.");
                        out.write(buffer,0,n);
                        int pct=(int)(pos*100/lengths[i]);
                        if(pct!=last){progress.update("Fichier "+(i+1)+"/2 · "+pct+" %",i*100+pct);last=pct;}
                    }
                }
            } finally { http.disconnect(); }
            if(part.length()!=lengths[i])throw new IOException("Fichier incomplet. Relance l’installation.");
            progress.update("Vérification du fichier "+(i+1),100*(i+1));
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream in=new FileInputStream(part)){
                int n;while((n=in.read(buffer))!=-1){check();md.update(buffer,0,n);}
            }
            StringBuilder hash=new StringBuilder();
            for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!hashes[i].equals(hash.toString())){part.delete();throw new IOException("Le fichier ne correspond pas au modèle attendu.");}
            if(!part.renameTo(target))throw new IOException("Enregistrement du modèle impossible.");
        }
    }
    private OrtSession open(String id,OrtEnvironment env) throws Exception {
        File f=new File(folder,id+".onnx");
        try(InputStream in=new GZIPInputStream(context.getAssets().open("mobilei2v/"+id+".onnx.pack"));
            OutputStream out=new FileOutputStream(f)){
            byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
        try(OrtSession.SessionOptions opt=new OrtSession.SessionOptions()){
            opt.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            opt.setCPUArenaAllocator(false);opt.setMemoryPatternOptimization(false);
            opt.setIntraOpNumThreads(3);opt.setInterOpNumThreads(1);
            return env.createSession(f.getPath(),opt);
        }
    }
    private static OnnxTensor tensor(OrtEnvironment env,float[] a,long... shape) throws OrtException {
        return OnnxTensor.createTensor(env,FloatBuffer.wrap(a),shape);
    }
    private static FloatBuffer output(OrtSession.Result r) {
        return ((OnnxTensor)r.get(0)).getFloatBuffer();
    }
    private static int pixel(float a)throws IOException{
        if(Float.isNaN(a)||Float.isInfinite(a))throw new IOException("Rendu invalide.");
        return Math.max(0,Math.min(255,Math.round((a+1)*127.5f)));
    }
    void render(Bitmap source,float strength,Frame frame) throws Exception {
        check();
        if(!ready())throw new IOException("Installe d’abord le modèle.");
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        Bitmap input=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(input);canvas.drawColor(0xff15243b);
        float scale=(float)SIZE/Math.max(source.getWidth(),source.getHeight());
        float dx=(SIZE-source.getWidth()*scale)/2,dy=(SIZE-source.getHeight()*scale)/2;
        canvas.drawBitmap(source,null,new RectF(dx,dy,SIZE-dx,SIZE-dy),new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] rgb=new int[P];input.getPixels(rgb,0,SIZE,0,0,SIZE,SIZE);input.recycle();
        float[] image=new float[P*3],z=new float[128*3*L],ref=new float[128*L];
        for(int c=0;c<3;c++)for(int j=0;j<P;j++)image[c*P+j]=((rgb[j]>>(16-8*c))&255)/127.5f-1;
        progress.update("Analyse de la scène",0);
        try(OrtSession m=open("encoder",env);OnnxTensor x=tensor(env,image,1,3,1,SIZE,SIZE);
            OrtSession.Result r=m.run(Collections.singletonMap("image",x))){output(r).get(ref);}
        check();
        Random random=new Random();
        for(int j=0;j<z.length;j++)z[j]=(float)random.nextGaussian();
        for(int c=0;c<128;c++)System.arraycopy(ref,c*L,z,c*3*L,L);
        try(OrtSession m=open("motion",env);OnnxTensor flow=tensor(env,new float[]{strength},1)){
            for(int i=0;i<30;i++){
                check();progress.update("Mouvement · "+(i+1)+"/30",i+1);
                float t=sigma(i),dt=sigma(i+1)-t;
                try(OnnxTensor x=tensor(env,z,1,128,3,SIZE/32,SIZE/32);OnnxTensor tm=tensor(env,new float[]{t},1)){
                    Map<String,OnnxTensor> args=new HashMap<>();
                    args.put("latent",x);args.put("time",tm);args.put("flow",flow);
                    try(OrtSession.Result r=m.run(args)){
                        FloatBuffer v=output(r);
                        for(int j=0;j<z.length;j++)if(j%(3*L)>=L)z[j]+=dt*v.get(j);
                    }
                }
            }
        }
        check();progress.update("Décodage des 17 images",31);
        try(OrtSession m=open("decoder",env);OnnxTensor x=tensor(env,z,1,128,3,SIZE/32,SIZE/32);
            OrtSession.Result r=m.run(Collections.singletonMap("latent",x))){
            FloatBuffer out=output(r);
            for(int t=0;t<17;t++){
                check();
                for(int j=0;j<P;j++){
                    int k=t*P+j;
                    rgb[j]=Color.rgb(pixel(out.get(k)),pixel(out.get(k+17*P)),pixel(out.get(k+34*P)));
                }
                Bitmap b=Bitmap.createBitmap(rgb,SIZE,SIZE,Bitmap.Config.ARGB_8888);
                Bitmap result=Bitmap.createScaledBitmap(b,512,512,true);
                b.recycle();frame.write(result);
            }
        }
    }
    private static float sigma(int i){
        if(i==30)return 0;
        double a=1-(1-3.0/1002)*i/29;
        return (float)(3*a/(1+2*a));
    }
}
