package com.chasmet.modeliseur3d;

import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;
import ai.onnxruntime.OrtEnvironment;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.chasmet.modeliseur3d.model.*;
import com.chasmet.modeliseur3d.sf3d.*;
import com.chasmet.modeliseur3d.util.OfflineImageImporter;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import com.chasmet.modeliseur3d.diagnostics.DiagnosticLog;

/** Sync 3D Max: independent local SF3D engine. Classic TripoSR remains available. */
public final class Sf3dActivity extends AppCompatActivity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private volatile boolean busy,cancelled,closed,ready;
    private volatile Sf3dNativeEngine engine;
    private volatile Thread running;
    private File input,prepared;private Sf3dPack pack;private String last="",cutKey="";
    private TripoDetailRegion region;private Bitmap displayed;
    private SyncDesign ui;private LinearLayout body,advanced,actions;
    private TextView packState,status,percent,eta,faceStatus,diagnostic,qualityLabel;
    private ProgressBar bar;private ImageView preview;
    private Button generate,cancel,choose,manage,open,export,selectFace,autoFace,advancedToggle;
    private Switch ai,boost,face,smooth,fine,power;private SeekBar tolerance,strength,fidelity;
    private RadioGroup quality;private int grid=48;
    private volatile Sf3dProgress tracker;
    private String detailNote="";
    private long cpuSampleAt,cpuBefore;
    private String cpuLabel="";
    private static long now(){return SystemClock.elapsedRealtime();}
    private final ActivityResultLauncher<String[]> picker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),this::importPhoto);
    private final ActivityResultLauncher<String> saver=registerForActivityResult(new ActivityResultContracts.CreateDocument("model/gltf-binary"),this::exportTo);
    @Override public void onCreate(Bundle b){super.onCreate(b);ui=new SyncDesign(this);pack=new Sf3dPack(getNoBackupFilesDir());File dir=new File(getNoBackupFilesDir(),"sf3d_workspace");dir.mkdirs();input=new File(dir,"input.png");prepared=new File(dir,"prepared.png");last=getSharedPreferences("sf3d",0).getString("last","");
        LinearLayout root=ui.column();root.setBackgroundColor(SyncDesign.BG);getWindow().setStatusBarColor(SyncDesign.NAVY);getWindow().setNavigationBarColor(SyncDesign.NAVY);
        LinearLayout head=ui.row();head.setBackgroundColor(SyncDesign.NAVY);ui.pad(head,12,10);Button back=ui.action("‹",SyncDesign.NAVY,SyncDesign.WHITE,this::onBackPressed);back.setContentDescription("Retour");head.addView(back,new LinearLayout.LayoutParams(ui.dp(42),ui.dp(48)));LinearLayout titles=ui.column();titles.addView(ui.text("Sync 3D Max",23,SyncDesign.WHITE,true));titles.addView(ui.text("Stable Fast 3D · Calcul local",12,0xffc7e4ea,false));head.addView(titles,new LinearLayout.LayoutParams(0,-2,1));head.addView(ui.badge("BÊTA",0xff5d3c91,0xffeee5fc));root.addView(head);
        body=ui.column();ui.pad(body,14,12);root.addView(ui.scroll(body),new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout kit=ui.card();LinearLayout kr=ui.row();LinearLayout labels=ui.column();labels.addView(ui.text("Moteur Max",16,SyncDesign.INK,true));packState=ui.text("",13,SyncDesign.MUTED,false);labels.addView(packState);kr.addView(labels,new LinearLayout.LayoutParams(0,-2,1));manage=ui.action("Gérer",0xffe6edf2,SyncDesign.NAVY,this::managePack);kr.addView(manage);kit.addView(kr);ui.add(body,kit,0);
        LinearLayout pic=ui.card();LinearLayout pr=ui.row();pr.addView(ui.text("Photo source",17,SyncDesign.INK,true),new LinearLayout.LayoutParams(0,-2,1));choose=ui.action("Choisir",0xffe0f6ed,SyncDesign.TEAL,()->picker.launch(new String[]{"image/*"}));pr.addView(choose);pic.addView(pr);preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setBackground(ui.bg(0xffe9eef4,12,0));preview.setContentDescription("Photo source");LinearLayout.LayoutParams im=new LinearLayout.LayoutParams(-1,ui.dp(170));im.topMargin=ui.dp(8);pic.addView(preview,im);ai=toggle(pic,"Détourage IA · IS-Net",true);tolerance=slider(pic,"Tolérance du fond",92,27);faceStatus=ui.text("Visage : aucun cadrage",13,SyncDesign.MUTED,false);ui.add(pic,faceStatus,6);LinearLayout fr=ui.row();autoFace=ui.action("Détecter",0xffe6edf2,SyncDesign.NAVY,()->frameFace(false));selectFace=ui.action("Sync Zoom",0xffe6edf2,SyncDesign.NAVY,()->frameFace(true));ui.weight(fr,autoFace,0);ui.weight(fr,selectFace,8);ui.add(pic,fr,6);ui.add(body,pic,10);
        LinearLayout q=ui.card();q.addView(ui.text("Qualité du modèle",17,SyncDesign.INK,true));quality=new RadioGroup(this);quality.setOrientation(RadioGroup.HORIZONTAL);quality.setGravity(Gravity.CENTER);String[] names={"Aperçu","Équilibré","Détaillé"};int[] grids={48,64,80};int[] ids={R.id.sf3d_quality_preview,R.id.sf3d_quality_balanced,R.id.sf3d_quality_detailed};for(int i=0;i<3;i++){RadioButton r=new RadioButton(this);r.setId(ids[i]);r.setText(names[i]);r.setTextSize(12);r.setTextColor(SyncDesign.INK);r.setButtonTintList(ColorStateList.valueOf(SyncDesign.TEAL));quality.addView(r,new RadioGroup.LayoutParams(0,ui.dp(48),1));}quality.check(R.id.sf3d_quality_preview);q.addView(quality);qualityLabel=ui.text("48³ · conseillé pour le premier essai",13,SyncDesign.MUTED,false);q.addView(qualityLabel);quality.setOnCheckedChangeListener((g,id)->{int i=id==R.id.sf3d_quality_preview?0:id==R.id.sf3d_quality_balanced?1:id==R.id.sf3d_quality_detailed?2:-1;if(i>=0&&i<3){grid=grids[i];qualityLabel.setText(grid+"³ · "+(i==0?"premier essai":i==1?"plus de détail":"calcul et mémoire importants"));}});ui.add(body,q,10);
        LinearLayout settings=ui.card();advancedToggle=ui.action("Options avancées  ▾",0xffe6edf2,SyncDesign.NAVY,()->{boolean show=advanced.getVisibility()!=View.VISIBLE;advanced.setVisibility(show?View.VISIBLE:View.GONE);advancedToggle.setText(show?"Options avancées  ▴":"Options avancées  ▾");});settings.addView(advancedToggle);advanced=ui.column();boost=toggle(advanced,"Renforcer les détails de la photo",true);face=toggle(advanced,"Relief du visage · 468 repères",true);strength=slider(advanced,"Intensité visage et détails",100,80);fine=toggle(advanced,"Détails fins du maillage",true);smooth=toggle(advanced,"Lissage léger",false);fidelity=slider(advanced,"Fidélité photo visible",100,65);power=toggle(advanced,"Puissance maximale (4 threads)",true);ui.add(advanced,ui.text("Max utilise les couleurs des sommets. Texture UV/PBR et complétion de tête restent propres à d’autres pipelines.",12,SyncDesign.MUTED,false),6);settings.addView(advanced);advanced.setVisibility(View.GONE);ui.add(body,settings,10);
        LinearLayout progress=ui.card();LinearLayout sr=ui.row();sr.addView(ui.text("Suivi du calcul",17,SyncDesign.INK,true),new LinearLayout.LayoutParams(0,-2,1));percent=ui.text("0 %",22,SyncDesign.TEAL,true);sr.addView(percent);progress.addView(sr);bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgressTintList(ColorStateList.valueOf(SyncDesign.TEAL));ui.add(progress,bar,8);status=ui.text("Prêt à choisir une photo.",14,SyncDesign.INK,false);ui.add(progress,status,6);eta=ui.text("Temps restant : —",13,SyncDesign.MUTED,false);ui.add(progress,eta,4);diagnostic=ui.text("Le suivi indique les étapes terminées et le temps de calcul.",12,SyncDesign.MUTED,false);ui.add(progress,diagnostic,6);ui.add(body,progress,10);
        LinearLayout previous=ui.card();previous.addView(ui.text("Dernier modèle Max",16,SyncDesign.INK,true));LinearLayout ar=ui.row();open=ui.action("Ouvrir",0xffe0f6ed,SyncDesign.TEAL,()->startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",last)));export=ui.action("Exporter GLB",0xffe6edf2,SyncDesign.NAVY,()->saver.launch("sync-max-"+last.substring(0,8)+".glb"));ui.weight(ar,open,0);ui.weight(ar,export,8);ui.add(previous,ar,6);ui.add(body,previous,10);
        actions=ui.column();ui.pad(actions,14,8);actions.setBackgroundColor(SyncDesign.NAVY);generate=ui.action("Générer le GLB",SyncDesign.TEAL,SyncDesign.WHITE,()->{if(ready)generate();else installPack();});cancel=ui.action("Annuler le calcul",0xff36495c,SyncDesign.WHITE,this::cancel);actions.addView(generate);ui.add(actions,cancel,4);root.addView(actions);setContentView(root);
        ai.setOnCheckedChangeListener((v,a)->invalidateFrame());
        ready=pack.present();showPhoto();refresh();
    }
    private Switch toggle(LinearLayout p,String label,boolean checked){Switch s=new Switch(this);s.setText(label);s.setTextSize(14);s.setTextColor(SyncDesign.INK);s.setChecked(checked);s.setMinHeight(ui.dp(48));s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{SyncDesign.TEAL,0xff8c9aaa}));p.addView(s);return s;}
    private SeekBar slider(LinearLayout p,String label,int max,int value){boolean isTolerance=label.startsWith("Tolérance");TextView l=ui.text(label+" · "+(isTolerance?value+8:value),13,SyncDesign.MUTED,false);ui.add(p,l,3);SeekBar s=new SeekBar(this);s.setMax(max);s.setProgress(value);s.setProgressTintList(ColorStateList.valueOf(SyncDesign.TEAL));s.setThumbTintList(ColorStateList.valueOf(SyncDesign.TEAL));p.addView(s);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar a,int v,boolean from){l.setText(label+" · "+(isTolerance?v+8:v));if(isTolerance&&from)invalidateFrame();}public void onStartTrackingTouch(SeekBar a){}public void onStopTrackingTouch(SeekBar a){}});return s;}
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(closed||cancelled||!busy)return;
            Sf3dProgress p=tracker;
            if(p!=null){
                long clock=now();
                Sf3dProgress.Snapshot v=p.snapshot(clock);
                // Process time covers every thread of the app. It is not a model progress signal.
                if(clock-cpuSampleAt>=3000){
                    long cpu=android.os.Process.getElapsedCpuTime();
                    double cores=(double)Math.max(0,cpu-cpuBefore)/Math.max(1,clock-cpuSampleAt);
                    cpuLabel=String.format(Locale.FRANCE,"CPU de l’appli · %.1f %s en moyenne",cores,cores>=2?"cœurs":"cœur");
                    cpuBefore=cpu;cpuSampleAt=clock;
                }
                showProgress(v.permille);
                status.setText(v.taskLabel());
                String remaining=v.remaining>=1000?"Restant estimé · ~"+duration(v.remaining)
                        :v.stageEta>=1000?"Reste pour cette étape · ~"+duration(v.stageEta):"";
                eta.setText("Total "+duration(v.elapsed)+" · Étape "+duration(v.stepElapsed)
                        +(remaining.isEmpty()?"":"\n"+remaining));
                String phase=v.phase.isEmpty()?"Calcul local en cours":v.phase;
                if(v.resumed)phase="Reprise locale · "+phase;
                if(!cpuLabel.isEmpty())phase+="\n"+cpuLabel;
                if(v.silent>=60000)phase+="\nAucun nouveau résultat depuis "+duration(v.silent)
                        +". Le calcul peut encore tourner. Tu peux attendre ou annuler.";
                diagnostic.setText(phase);
            }
            timer.postDelayed(this,500);
        }
    };
    private void showProgress(int permille){
        bar.setProgress(permille);
        percent.setText(permille%10==0?(permille/10)+" %":(permille/10)+","+(permille%10)+" %");
    }
    private static String duration(long ms){long s=ms/1000;return s>=60?(s/60)+" min "+(s%60)+" s":s+" s";}
    private void refresh(){
        packState.setText((ready?"Installé · ":"À installer · ")+Math.round(Sf3dPack.bytes()/1e6)+" Mo");
        for(View v:new View[]{manage,choose,ai,tolerance,autoFace,selectFace,boost,face,strength,fine,smooth,fidelity,power,quality})v.setEnabled(!busy);
        for(int i=0;i<quality.getChildCount();i++)quality.getChildAt(i).setEnabled(!busy);
        autoFace.setEnabled(!busy&&input.isFile());selectFace.setEnabled(!busy&&input.isFile());
        generate.setEnabled(!busy&&(!ready||input.isFile()));
        generate.setText(busy?"Opération en cours":ready?"Générer le GLB":"Installer le moteur Max");
        cancel.setVisibility(busy?View.VISIBLE:View.GONE);cancel.setEnabled(!cancelled);
        boolean has=last.matches("[a-f0-9]{32}")&&result(last).isFile();
        open.setEnabled(!busy&&has);export.setEnabled(!busy&&has);
    }
    private void note(String s){
        Sf3dProgress p=tracker;
        if(p!=null){p.phase(s,now());return;}
        runOnUiThread(()->{if(!closed&&!cancelled){status.setText(s);diagnostic.setText("");}});
    }
    private void check(){if(closed||cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();}
    private interface Job{void run()throws Exception;}
    private void launch(Job j){
        if(busy||closed)return;
        busy=true;cancelled=false;tracker=null;
        showProgress(0);status.setText(LocalComputeSlot.inUse()?"Attente du moteur local…":"Préparation…");
        diagnostic.setText("");eta.setText("");refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        worker.submit(()->{
            running=Thread.currentThread();
            String failure=null;
            try{check();j.run();}
            catch(CancellationException e){
                failure=e.getMessage()==null?"Opération annulée. Les modèles précédents sont conservés."
                        :"Arrêt · "+e.getMessage()+". Les modèles précédents sont conservés.";
            }catch(Exception|LinkageError|OutOfMemoryError e){
                Sf3dProgress p=tracker;
                String at=p==null?"":" · "+p.label();
                String reason=e instanceof OutOfMemoryError?"Mémoire insuffisante. Ferme les autres applications."
                        :e.getMessage()==null?e.getClass().getSimpleName():DiagnosticLog.sanitize(e.getMessage());
                failure=cancelled?"Opération annulée.":"Échec"+at+" · "+reason;
                DiagnosticLog.record("ERREUR","Max"+at+" · "+e.getClass().getSimpleName());
            }finally{
                Sf3dProgress p=tracker;
                Sf3dProgress.Snapshot lastStep=p==null?null:p.snapshot(now());
                final String error=failure;
                tracker=null;engine=null;running=null;Thread.interrupted();
                runOnUiThread(()->{
                    timer.removeCallbacks(tick);
                    if(closed)return;
                    busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    if(error!=null){
                        status.setText(error);
                        eta.setText(lastStep==null?"":"Durée · "+duration(lastStep.elapsed));
                        diagnostic.setText(lastStep==null?"":lastStep.phase);
                        if(lastStep!=null)showProgress(lastStep.permille);
                    }
                    refresh();
                });
            }
        });
    }
    private void cancel(){
        cancelled=true;timer.removeCallbacks(tick);cancel.setEnabled(false);
        status.setText("Arrêt demandé…");diagnostic.setText("En attente de la fin de l’opération en cours.");eta.setText("");
        Sf3dNativeEngine e=engine;if(e!=null)e.cancel();Thread t=running;if(t!=null)t.interrupt();
    }
    private Sf3dPack.Progress packProgress(){return new Sf3dPack.Progress(){
        public void update(String s){note(s);}
        public void check(){Sf3dActivity.this.check();}
        public void bytes(long n,long all){
            if(all<=0||tracker!=null)return;
            int value=(int)Math.max(0,Math.min(1000,1000d*n/all));
            runOnUiThread(()->{if(!closed&&!cancelled&&tracker==null)showProgress(value);});
        }
    };}
    private String license(){try(InputStream in=getAssets().open("sf3d/LICENSE.md");ByteArrayOutputStream o=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)o.write(b,0,n);return o.toString("UTF-8");}catch(IOException e){return "";}}
    private void managePack(){
        new AlertDialog.Builder(this).setTitle("Moteur Sync 3D Max")
                .setItems(new String[]{ready?"Vérifier l’intégrité du pack":"Installer le pack",
                        "Lire la licence","Supprimer uniquement le pack"},(d,i)->{
                    if(i==1){
                        new AlertDialog.Builder(this).setTitle("Stability AI Community License")
                                .setMessage(license()).setPositiveButton("Fermer",null).show();
                    }else if(i==2){
                        new AlertDialog.Builder(this).setTitle("Supprimer le pack Max ?")
                                .setMessage("Les photos, GLB et le moteur classique seront conservés. Le point de reprise Max sera effacé.")
                                .setNegativeButton("Annuler",null).setPositiveButton("Supprimer",(x,y)->launch(()->{
                                    try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                                        check();ready=false;Sf3dCheckpoint.clear(getCacheDir());pack.remove();
                                        note("Pack Max supprimé.");
                                    }
                                })).show();
                    }else if(ready){
                        launch(()->{
                            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                                check();pack.verify(packProgress());note("Pack vérifié SHA-256.");
                            }catch(IOException damaged){ready=false;throw damaged;}
                        });
                    }else installPack();
                }).show();
    }
    private void installPack(){
        String terms=license();
        if(terms.isEmpty()){note("Licence indisponible. Installation bloquée.");return;}
        new AlertDialog.Builder(this).setTitle("Installation expérimentale")
                .setMessage("Environ "+Math.round(Sf3dPack.bytes()/1e6)+" Mo à télécharger. Wi-Fi conseillé. Usage commercial soumis aux conditions de Stability AI.\n\n"+terms)
                .setNegativeButton("Annuler",null).setPositiveButton("J’accepte pour le test",(x,y)->launch(()->{
                    try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                        check();ready=false;pack.install(packProgress());ready=true;
                        note("Pack installé et vérifié. Utilisable hors connexion.");
                    }
                })).show();
    }
    private void invalidateFrame(){region=null;cutKey="";faceStatus.setText("Visage : aucun cadrage");}
    private void importPhoto(Uri uri){
        if(uri==null)return;
        launch(()->{
            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                check();Bitmap b=OfflineImageImporter.decode(getContentResolver(),uri,1024);
                try{check();save(b,input);}finally{b.recycle();}
                Sf3dCheckpoint.clear(getCacheDir());
                runOnUiThread(()->{if(!closed){invalidateFrame();showPhoto();}});
                note("Photo enregistrée sur le téléphone.");
            }
        });
    }
    private void showPhoto(){Bitmap old=displayed;displayed=input.isFile()?BitmapFactory.decodeFile(input.getPath()):null;preview.setImageBitmap(displayed);preview.setVisibility(displayed==null?View.GONE:View.VISIBLE);if(old!=null)old.recycle();}
    private static void save(Bitmap b,File dst)throws IOException{File part=new File(dst.getPath()+".part");try{try(FileOutputStream f=new FileOutputStream(part)){if(!b.compress(Bitmap.CompressFormat.PNG,100,f))throw new IOException("PNG invalide");f.getFD().sync();}if(!part.renameTo(dst))throw new IOException("Photo non enregistrée");}finally{part.delete();}}
    private String key(int t,boolean a){return input.lastModified()+":"+input.length()+":"+t+":"+a;}
    private Bitmap prepare(int t,boolean a)throws Exception{Bitmap source=BitmapFactory.decodeFile(input.getPath());if(source==null)throw new IOException("Photo illisible");try(OfflineImageVolume.Prepared cut=LocalImagePreparation.prepare(this,source,t,a,new TripoSREngine.Progress(){public void update(String s){note(s);}public void check(){Sf3dActivity.this.check();}})){save(cut.bitmap,prepared);}finally{source.recycle();}Bitmap b=BitmapFactory.decodeFile(prepared.getPath());if(b==null)throw new IOException("Photo préparée illisible");return b;}
    private void frameFace(boolean manual){final int t=tolerance.getProgress()+8;final boolean a=ai.isChecked();launch(()->{try(LocalComputeSlot slot=LocalComputeSlot.acquire()){OrtEnvironment.getEnvironment().setTelemetry(false);Bitmap image=prepare(t,a);TripoDetailRegion detected=TripoFaceLocator.locate(image);check();runOnUiThread(()->{if(closed){image.recycle();return;}if(manual){TripoDetailEditor.show(this,image,region!=null&&key(t,a).equals(cutKey)?region:detected,worker,(r,isFace)->{region=r;cutKey=key(t,a);face.setChecked(isFace);faceStatus.setText(isFace?"Visage cadré · repères à vérifier":"Zone de détail cadrée");});}else{image.recycle();region=detected;cutKey=key(t,a);faceStatus.setText(detected==null?"Visage non détecté · utilise Sync Zoom":"Visage détecté · repères à vérifier");}});}});}
    private File result(String id){return new File(getFilesDir(),"cloud_models/"+id+".glb");}
    private void exportTo(Uri uri){if(uri==null||!last.matches("[a-f0-9]{32}"))return;File file=result(last);launch(()->{try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException("Destination indisponible");byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){check();out.write(b,0,n);}}note("GLB exporté.");});}
    private void generate(){if(!ready||!input.isFile())return;ActivityManager manager=(ActivityManager)getSystemService(ACTIVITY_SERVICE);if(manager!=null){ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();manager.getMemoryInfo(m);if(m.lowMemory||m.availMem<3L*1024*1024*1024){note("Max demande au moins 3 Gio libres au départ. Ferme les autres applications ou utilise Sync 3D.");return;}}
        if(TripoComputePolicy.conservePower(this)){note("Économie d’énergie ou température élevée : laisse refroidir le téléphone.");return;}
        final int n=grid,t=tolerance.getProgress()+8;final boolean a=ai.isChecked(),enhance=boost.isChecked(),fit=face.isChecked(),preserve=fine.isChecked(),smoothing=smooth.isChecked();final float s=strength.getProgress()/100f,photo=fidelity.getProgress()/100f;final int threads=power.isChecked()?Math.min(4,TripoComputePolicy.threads(this)):2;final TripoDetailRegion requested=key(t,a).equals(cutKey)?region:null;
        launch(()->{try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
            // Before IS-Net, landmark detection or SF3D, refuse execution if opt-out fails.
            OrtEnvironment.getEnvironment().setTelemetry(false);
            long start=now();
            long[] history=new long[Sf3dProgress.STAGES.length];
            android.content.SharedPreferences prefs=getSharedPreferences("sf3d_eta_v2",0);
            String key=n+":"+threads+":";
            for(int i=0;i<history.length;i++)history[i]=prefs.getLong(key+i,0);
            Sf3dProgress p=new Sf3dProgress(start,history);
            tracker=p;detailNote="";
            runOnUiThread(()->{
                if(closed||cancelled||tracker!=p)return;
                cpuSampleAt=now();cpuBefore=android.os.Process.getElapsedCpuTime();cpuLabel="";
                timer.removeCallbacks(tick);timer.post(tick);
            });
            File dst=result(UUID.randomUUID().toString().replace("-",""));
            File parent=dst.getParentFile();
            if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Stockage indisponible");
            File temp=new File(dst.getPath()+".part");
            try{
                try{pack.verify(packProgress());}catch(IOException damaged){ready=false;throw damaged;}
                check();p.phase("Préparation du fond",now());
                Bitmap b=prepare(t,a);Bitmap inference=b;
                try{
                    p.phase("Préparation des détails de la photo",now());
                    TripoDetailRegion r=requested;
                    if(r==null&&fit)r=TripoFaceLocator.locate(b);
                    if(enhance)inference=TripoInputDetailBoost.enhance(b,r,s);
                    p.units(1,1,now());
                    Sf3dNativeEngine.Progress callback=new Sf3dNativeEngine.Progress(){
                        @Override public void begin(int id){
                            check();
                            if(TripoComputePolicy.conservePower(Sf3dActivity.this))
                                throw new CancellationException("Température élevée ou économie d’énergie");
                            p.begin(id,now());
                            DiagnosticLog.record("INFO","Max · "+p.label()+" · "+p.elapsed(now())+" ms");
                        }
                        @Override public void units(int done,int total){check();p.units(done,total,now());}
                        @Override public void check(){Sf3dActivity.this.check();}
                        @Override public void note(String v){detailNote=v;p.phase(v,now());}
                        @Override public void phase(String text){
                            check();p.phase(text,now());
                            DiagnosticLog.record("INFO","Max · "+p.label()+" · "+text);
                        }
                        @Override public void resumed(){
                            check();p.resumed(now());
                            DiagnosticLog.record("INFO","Max · reprise d’un calcul compatible");
                        }
                    };
                    engine=new Sf3dNativeEngine(pack,new Sf3dNativeEngine.Options(n,threads,preserve,smoothing,fit,s,photo),callback);
                    boolean applied=engine.generate(this,b,inference,r,temp);
                    check();
                    if(!temp.renameTo(dst))throw new IOException("Enregistrement GLB impossible");
                    String id=dst.getName().replace(".glb","");last=id;
                    getSharedPreferences("sf3d",0).edit().putString("last",id).apply();
                    getSharedPreferences("offline_workshop",0).edit().putString("last",id)
                            .putString("lastQualityReport","Stable Fast 3D CPU bêta · couleurs de sommets").apply();
                    p.committed(now());
                    long[] durations=p.successfulDurations();
                    if(durations!=null){
                        android.content.SharedPreferences.Editor e=prefs.edit();
                        for(int i=0;i<durations.length;i++)e.putLong(key+i,durations[i]);
                        e.apply();
                    }
                    long elapsed=p.elapsed(now());
                    String summary=applied?"Relief du visage appliqué.":detailNote.isEmpty()?"Modèle Max prêt.":detailNote;
                    DiagnosticLog.record("INFO","Max · GLB enregistré · "+elapsed+" ms");
                    runOnUiThread(()->{
                        if(closed)return;
                        timer.removeCallbacks(tick);
                        showProgress(1000);eta.setText("Terminé · "+duration(elapsed));
                        status.setText("GLB enregistré · "+(dst.length()/1024)+" Ko");
                        diagnostic.setText(summary);
                    });
                }finally{if(inference!=b)inference.recycle();b.recycle();}
            }finally{temp.delete();}
        }});
    }
    @Override public void onBackPressed(){if(busy){new AlertDialog.Builder(this).setTitle("Calcul en cours").setMessage("Annuler et revenir à l’accueil ?").setNegativeButton("Continuer",null).setPositiveButton("Annuler",(d,w)->{cancel();finish();}).show();}else super.onBackPressed();}
    @Override protected void onDestroy(){closed=true;timer.removeCallbacksAndMessages(null);Sf3dNativeEngine e=engine;if(e!=null)e.cancel();Thread t=running;if(t!=null)t.interrupt();worker.shutdownNow();if(displayed!=null)displayed.recycle();super.onDestroy();}
}
