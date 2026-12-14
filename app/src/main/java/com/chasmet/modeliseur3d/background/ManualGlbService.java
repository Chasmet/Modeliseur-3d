package com.chasmet.modeliseur3d.background;

import android.app.*;
import android.content.*;
import android.os.*;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import com.chasmet.modeliseur3d.CloudModelViewerActivity;
import com.chasmet.modeliseur3d.Offline3DActivity;
import com.chasmet.modeliseur3d.StudioHubActivity;
import com.chasmet.modeliseur3d.R;
import com.chasmet.modeliseur3d.model.LocalComputeSlot;
import com.chasmet.modeliseur3d.model.TripoSREngine;
import com.chasmet.modeliseur3d.performance.ProcessingPowerLock;
import com.chasmet.modeliseur3d.diagnostics.DiagnosticLog;
import org.json.JSONObject;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only an explicit manual generation starts this service. No boot receiver or network. */
public final class ManualGlbService extends Service {
    private static final String SETTINGS="manual_glb_background";
    private static final String CHANNEL="manual_glb_calculation", CANCEL="manual_glb_cancel";
    private static final int RUNNING_NOTIFICATION=814, FINISHED_NOTIFICATION=815;
    private static volatile String activeId="";
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private volatile Thread runningThread;
    private volatile long lastUpdate;
    private volatile boolean completed;
    private String job="";
    public static boolean enabled(Context c){return settings(c).getBoolean("enabled",false);}
    public static void setEnabled(Context c,boolean value){settings(c).edit().putBoolean("enabled",value).apply();}
    public static boolean active(){return !activeId.isEmpty();}
    public static SharedPreferences settings(Context c){return c.getSharedPreferences(SETTINGS,Context.MODE_PRIVATE);}
    public static String status(Context c){
        SharedPreferences p=settings(c);
        String state=p.getString("state","");
        if(!active()&&("queued".equals(state)||"running".equals(state))){
            p.edit().putString("state","interrupted").putString("message","Calcul interrompu par Android. Photos et modèles précédents conservés.").apply();
        }
        return p.getString("message","");
    }
    private static File folder(Context c,String id){return new File(c.getNoBackupFilesDir(),"manual_glb_jobs/"+id);}
    private static String key(String name,int i){return name+(i==0?"":"_"+i);}
    private static void snapshot(File src,File dst)throws IOException{
        if(!src.isFile())throw new IOException("Image de travail manquante.");
        // Workshop writes replace files atomically. A hard link isolates this snapshot
        // from later replacements, without copying a large PNG on the main thread.
        try{
            android.system.Os.link(src.getAbsolutePath(),dst.getAbsolutePath());
            if(dst.isFile())return;
        }catch(android.system.ErrnoException | UnsupportedOperationException | LinkageError failure){
            // Old filesystem or Android test runtime without hard-link support.
        }
        try(InputStream in=new FileInputStream(src);FileOutputStream out=new FileOutputStream(dst)){
            byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();
        }
        if(!dst.setLastModified(src.lastModified()))throw new IOException("Date du snapshot non conservée.");
    }
    public static synchronized String submit(Context c,JSONObject config,File[] photos,File[] cutouts,
                                               SharedPreferences original)throws Exception{
        if(!enabled(c))throw new IOException("Mode arrière-plan désactivé.");
        if(active())throw new IOException("Une génération arrière-plan est déjà en cours.");
        // A killed process leaves only private scratch files; clean them before a new job.
        File jobs=new File(c.getNoBackupFilesDir(),"manual_glb_jobs");File[] stale=jobs.listFiles();
        if(stale!=null)for(File old:stale)if(old.isDirectory()&&old.getName().matches("[a-f0-9]{32}"))cleanup(c,old.getName());
        if(photos.length!=cutouts.length||photos.length!=(config.getBoolean("multiple")?4:1))
            throw new IOException("Nombre de vues incohérent.");
        String id=UUID.randomUUID().toString().replace("-","");
        File dir=folder(c,id);
        if(!dir.mkdirs())throw new IOException("Stockage du calcul indisponible.");
        SharedPreferences jobPrefs=c.getSharedPreferences("manual_glb_job",MODE_PRIVATE);
        try {
            SharedPreferences.Editor copy=jobPrefs.edit();
            for(int i=0;i<photos.length;i++){
                File src=new File(dir,"image-"+i+".png");snapshot(photos[i],src);
                String actual="v3-soft-alpha:"+config.getInt("inputLimit")+":"+src.lastModified()+":"+src.length()+":"+config.getInt("t")+":"+config.getBoolean("useAi");
                String known=original.getString(key("cutoutKey",i),"");
                if(cutouts[i].isFile()&&actual.equals(known)){
                    snapshot(cutouts[i],new File(dir,"cutout-"+i+".png"));
                    copy.putString(key("cutoutKey",i),known).putString(key("cutoutMethod",i),original.getString(key("cutoutMethod",i),"Détourage local"));
                }else if(i==0&&config.optJSONArray("requestedRegion")!=null){
                    throw new IOException("Le cadrage du visage doit être recalculé avec les réglages actuels avant le lancement arrière-plan.");
                }
            }
            if(config.optJSONArray("requestedRegion")!=null){
                String faceKey=original.getString("detailCutoutKey","");
                if(faceKey.isEmpty()||!faceKey.equals(original.getString("cutoutKey","")))
                    throw new IOException("Le cadrage du visage n'est plus associé à cette photo.");
                copy.putString("detailCutoutKey",faceKey);
            }
            if(!copy.commit())throw new IOException("Réglages du calcul non sauvegardés.");
            try(FileOutputStream out=new FileOutputStream(new File(dir,"job.json"))){
                out.write(config.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));out.getFD().sync();
            }
            activeId=id;
            if(!settings(c).edit().putString("state","queued").putString("message","Calcul arrière-plan préparé…").putString("job",id).commit())
                throw new IOException("État du calcul non sauvegardé.");
            ContextCompat.startForegroundService(c,new Intent(c,ManualGlbService.class).putExtra("job",id));
            return id;
        }catch(Exception e){
            activeId="";cleanup(c,id);settings(c).edit().putString("state","error").putString("message","Impossible de démarrer le calcul.").apply();throw e;
        }
    }
    public static void cancel(Context c){
        if(!active())return;
        c.startService(new Intent(c,ManualGlbService.class).setAction(CANCEL).putExtra("job",activeId));
    }
    private static void deleteScratch(File file){
        // The job directory contains only locally-created scratch files and hard links.
        if(file.isDirectory()){File[] children=file.listFiles();if(children!=null)for(File child:children)deleteScratch(child);}
        file.delete();
    }
    private static void cleanup(Context c,String id){
        if(!id.matches("[a-f0-9]{32}"))return;
        deleteScratch(folder(c,id));
        c.getSharedPreferences("manual_glb_job",MODE_PRIVATE).edit().clear().commit();
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onCreate(){
        super.onCreate();
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel channel=new NotificationChannel(CHANNEL,"Sync3D · Calcul GLB",NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Progression des générations lancées manuellement.");
            ((NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        String id=intent==null?"":intent.getStringExtra("job");
        if(intent!=null&&CANCEL.equals(intent.getAction())){
            if(id!=null&&id.equals(job)){cancelled.set(true);Thread t=runningThread;if(t!=null)t.interrupt();}
            else if(job.isEmpty())stopSelf();
            return START_NOT_STICKY;
        }
        if(id==null||!id.matches("[a-f0-9]{32}")||!id.equals(activeId)){stopSelf();return START_NOT_STICKY;}
        if(!job.isEmpty())return START_NOT_STICKY;
        job=id;
        try {
            startForeground(RUNNING_NOTIFICATION,notification("Préparation du calcul…",false,false));
            worker.execute(()->runJob(id));
        }catch(RuntimeException failure){
            cleanup(this,id);settings(this).edit().putString("state","error").putString("message","Impossible de démarrer le service Android.").apply();
            completed=true;stopSelf();
        }
        return START_NOT_STICKY;
    }
    private Notification notification(String message,boolean finished,boolean success){
        Intent open=success?new Intent(this,CloudModelViewerActivity.class).putExtra("job",job):new Intent(this,StudioHubActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent target=PendingIntent.getActivity(this,job.hashCode(),open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder=new NotificationCompat.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle(finished?(success?"Sync3D · GLB terminé":"Sync3D · Calcul arrêté"):"Sync3D · Génération en arrière-plan")
            .setContentText(message).setStyle(new NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(target).setOnlyAlertOnce(true).setOngoing(!finished).setAutoCancel(finished);
        if(!finished){
            Intent stop=new Intent(this,ManualGlbService.class).setAction(CANCEL).putExtra("job",job);
            PendingIntent action=PendingIntent.getService(this,job.hashCode(),stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            builder.setProgress(0,0,true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"Arrêter",action);
        }
        return builder.build();
    }
    private void runJob(String id){
        runningThread=Thread.currentThread();
        boolean success=false;
        String terminal="error", message="Calcul impossible.";
        try(LocalComputeSlot slot=LocalComputeSlot.acquire();ProcessingPowerLock lock=ProcessingPowerLock.acquire(this,"manuel-arriere-plan")){
            TripoSREngine.Progress progress=new TripoSREngine.Progress(){
                public void check(){if(cancelled.get()||Thread.currentThread().isInterrupted())throw new CancellationException();}
                public void update(String value){
                    check();long now=SystemClock.elapsedRealtime();
                    if(now-lastUpdate<1000)return;lastUpdate=now;
                    settings(ManualGlbService.this).edit().putString("state","running").putString("message",value).apply();
                    try{((NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE)).notify(RUNNING_NOTIFICATION,notification(value,false,false));}catch(RuntimeException ignored){}
                }
            };
            progress.check();
            settings(this).edit().putString("state","running").putString("message","Calcul local en cours…").apply();
            JSONObject config;
            try(InputStream in=new FileInputStream(new File(folder(this,id),"job.json"));ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("Réglages invalides");out.write(b,0,n);}
                config=new JSONObject(out.toString("UTF-8"));
            }
            File result=new ManualGlbPipeline(this,folder(this,id),id,config.getInt("inputLimit"),progress).generate(config);
            success=result.isFile();terminal=success?"done":"error";message=success?"GLB enregistré. Appuie pour ouvrir le modèle.":"GLB introuvable.";
            if(success){String notice=getSharedPreferences("manual_glb_job",MODE_PRIVATE).getString("finishNotice","");if(!notice.isEmpty())message+=" "+notice.trim();}
        }catch(CancellationException e){terminal="cancelled";message="Calcul arrêté. Modèles précédents conservés.";}
        catch(OutOfMemoryError e){message="Mémoire insuffisante. Réessaie avec un détail plus léger.";DiagnosticLog.record("ERREUR",message,e);}
        catch(Exception e){message=e.getMessage()==null?"Calcul impossible.":e.getMessage();DiagnosticLog.record("ERREUR","Calcul arrière-plan",e);}
        finally{
            runningThread=null;
            cleanup(this,id);
            settings(this).edit().putString("state",terminal).putString("message",message).putString("job",id).apply();
            final String resultMessage=message; final boolean resultSuccess=success;
            completed=true;
            new Handler(Looper.getMainLooper()).post(()->{
                stopForeground(true);
                try{((NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE)).notify(FINISHED_NOTIFICATION,notification(resultMessage,true,resultSuccess));}catch(RuntimeException ignored){}
                stopSelf();
            });
        }
    }
    @Override public void onDestroy(){
        cancelled.set(true);
        Thread t=runningThread;if(t!=null)t.interrupt();
        worker.shutdownNow();
        if(completed||t==null){
            synchronized(ManualGlbService.class){if(job.equals(activeId))activeId="";}
        }else{
            // A system stop may interrupt inference; no restart and no new job until the worker exits.
            new Thread(()->{
                try{worker.awaitTermination(Long.MAX_VALUE,TimeUnit.MILLISECONDS);}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
                synchronized(ManualGlbService.class){if(job.equals(activeId))activeId="";}
            },"GLB-stop-cleanup").start();
        }
        super.onDestroy();
    }
}
