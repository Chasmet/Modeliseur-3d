package com.chasmet.modeliseur3d.manga;

import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class SyncAction {
    private final File executable;
    final ModelFiles models;
    private final MobileScene.Progress progress;
    private final AtomicBoolean cancel;
    SyncAction(Context context,AtomicBoolean flag,MobileScene.Progress listener){
        cancel=flag;progress=listener;
        executable=new File(context.getApplicationInfo().nativeLibraryDir,"libsyncaction.so");
        models=new ModelFiles(new File(context.getNoBackupFilesDir(),"action-v1"),flag,listener,
            new String[]{"wan.gguf","text.gguf","tiny.safetensors"},
            new String[]{
                "Green-Sky/FastWan2.2-TI2V-5B-FullAttn-GGUF/resolve/3e8fe5537b1200654868aa24ea8d0f4012fb3a1e/FastWan2.2-TI2V-5B-q6_k.gguf",
                "city96/umt5-xxl-encoder-gguf/resolve/b535255bee98c2b0a59ea7c0ae2dcd0c6657b3b7/umt5-xxl-encoder-Q3_K_S.gguf",
                "https://raw.githubusercontent.com/madebyollin/taehv/main/safetensors/taew2_2.safetensors"},
            new String[]{
                "416a87e30f2328dbefd7666ac90b395ead74f443748ff31c83483ac4ac6121cc",
                "f64f8d6dc4d8a24276df69d0ccea789aae686f7417950a41e6568c30cb478a5c",
                "b84609b2a133d48434bd9636bfcb44bf05168dc436e2d3cecf26256faa1f5325"},
            new long[]{4210247200L,2858489696L,22848048L});
    }
    boolean supported(){
        return android.os.Build.VERSION.SDK_INT>=28&&android.os.Process.is64Bit()&&executable.canExecute();
    }
    private void check() throws InterruptedIOException{
        if(cancel.get())throw new InterruptedIOException();
    }
    @android.annotation.TargetApi(28)
    void render(File root,Bitmap image,String prompt,MobileScene.Frame emit)throws Exception{
        if(!supported()||!models.ready())throw new IOException("Sync Action indisponible sur cet appareil.");
        check();
        File dir=new File(root,"action-"+UUID.randomUUID());
        if(!dir.mkdir())throw new IOException("Impossible de préparer le rendu.");
        Process proc=null;
        try{
            File source=new File(dir,"source.png");
            Bitmap sq=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);
            try(FileOutputStream out=new FileOutputStream(source)){
                Canvas canvas=new Canvas(sq);
                canvas.drawColor(0xff10283d);
                float factor=320f/Math.max(image.getWidth(),image.getHeight());
                float x=(320-image.getWidth()*factor)/2,y=(320-image.getHeight()*factor)/2;
                canvas.drawBitmap(image,null,new RectF(x,y,320-x,320-y),new Paint(Paint.FILTER_BITMAP_FLAG));
                if(!sq.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Image inaccessible.");
            }finally{sq.recycle();}
            progress.update("Préparation de la scène…",1);
            // Argument vector only. Fixed local model files. No command interpreter.
            ProcessBuilder pb=new ProcessBuilder(executable.getAbsolutePath(),"-M","vid_gen","--backend","cpu",
                "--params-backend","disk","--max-ram","4.5","--mmap","-t","3",
                "--diffusion-model",new File(models.folder,"wan.gguf").getPath(),
                "--tae",new File(models.folder,"tiny.safetensors").getPath(),
                "--t5xxl",new File(models.folder,"text.gguf").getPath(),
                "-i",source.getPath(),"-p","Anime action, consistent character, continuous movement. "+prompt,
                "--sampling-method","lcm","--steps","3","--cfg-scale","1","--sigmas","1,0.757,0.522,0",
                "-W","320","-H","320","--video-frames","33","--fps","16","--flash-attn","off,diffusion=on",
                "-o","frame%03d.png","-s",String.valueOf(new Random().nextInt(9999999)));
            File log=new File(dir,"render.log");
            pb.directory(dir).redirectErrorStream(true).redirectOutput(log);
            pb.environment().put("TMPDIR",dir.getPath());
            pb.environment().put("HOME",dir.getPath());
            check();
            proc=pb.start();
            long start=android.os.SystemClock.elapsedRealtime();
            while(!proc.waitFor(1,TimeUnit.SECONDS)){
                check();
                long seconds=(android.os.SystemClock.elapsedRealtime()-start)/1000;
                if(seconds%3==0)progress.update("Calcul sur le téléphone · "+seconds+" s",1);
            }
            check();
            if(proc.exitValue()!=0)throw new IOException("Sync Action a interrompu le rendu. Ferme les autres applications et réessaie.");
            for(int i=0;i<33;i++){
                check();
                progress.update("Conversion de l’image "+(i+1)+"/33",2+i);
                File f=new File(dir,String.format(Locale.ROOT,"frame%03d.png",i));
                Bitmap b=BitmapFactory.decodeFile(f.getPath());
                if(b==null)throw new IOException("Séquence incomplète. Relance le rendu.");
                Bitmap out=Bitmap.createScaledBitmap(b,512,512,true);
                if(out!=b)b.recycle();
                emit.write(out);
            }
        }finally{
            if(proc!=null&&proc.isAlive()){proc.destroyForcibly();proc.waitFor(3,TimeUnit.SECONDS);}
            File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();
            dir.delete();
        }
    }
}
