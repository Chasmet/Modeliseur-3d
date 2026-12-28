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
    public static final String EXTRA_SG="triposg_mode";
    private boolean sg;
    private SgPack sgPack;
    private volatile Runnable stopEngine;
    private String title(){return sg?"Sync SG Max":"Sync 3D Max";}
    private String key(){return sg?"triposg":"sf3d";}
    private boolean packPresent(){return sg?sgPack.present():pack.present();}
    private long packBytes(){return sg?sgPack.bytes():Sf3dPack.bytes();}
    private void verifyPack()throws Exception{if(sg)sgPack.verify(packProgress());else pack.verify(packProgress());}
    private void removePack()throws IOException{if(sg){sgPack.remove();SgCheckpoint.clear(getCacheDir());}else{Sf3dCheckpoint.clear(getCacheDir());pack.remove();}}
    private void installEnginePack()throws Exception{if(sg)sgPack.install(packProgress());else pack.install(packProgress());}
    private volatile Thread running;
    private File input,prepared;private Sf3dPack pack;private String last="",cutKey="";
    private TripoDetailRegion region;private Bitmap displayed;
    private SyncDesign ui;private LinearLayout body,advanced,actions;
    private TextView packState,status,percent,eta,faceStatus,diagnostic,qualityLabel;
    private ProgressBar bar;private Sf3dPreview preview;
    private static final int CUT=0,DETECT=1,FRAME=2;
    private android.content.SharedPreferences preferences;
    private Sf3dPhotoCache photoCache;
    private android.app.Dialog popup;
    private Button inspect,compare,clearRegion;
    private TextView cutStatus,modeHint;
    private LinearLayout toleranceBox,faceControls,boostControls;
    private SeekBar sharpness;
    private boolean showingCut,transparent,faceRegion;
    private TripoFaceRelief confirmed;
    private ScrollView scroll;
    private LinearLayout progressCard;
    private Button generate,cancel,choose,manage,open,export,selectFace,autoFace,advancedToggle;
    private Switch ai,boost,face,smooth,fine,power,harmonize;private SeekBar tolerance,strength,fidelity;
    private RadioGroup quality;private int grid=95;
    private volatile Sf3dProgress tracker;
    private String detailNote="";
    private long cpuSampleAt,cpuBefore;
    private String cpuLabel="";
    private static long now(){return SystemClock.elapsedRealtime();}
    private final ActivityResultLauncher<String[]> picker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),this::importPhoto);
    private String pendingExport;
    private final ActivityResultLauncher<String> saver=registerForActivityResult(new ActivityResultContracts.CreateDocument("model/gltf-binary"),this::exportTo);
    @Override public void onCreate(Bundle b){super.onCreate(b);sg=getIntent().getBooleanExtra(EXTRA_SG,false);ui=new SyncDesign(this);pack=new Sf3dPack(getNoBackupFilesDir());if(sg){sgPack=new SgPack(getNoBackupFilesDir());grid=64;}File dir=new File(getNoBackupFilesDir(),key()+"_workspace");dir.mkdirs();input=new File(dir,"input.png");prepared=new File(dir,"prepared.png");last=getSharedPreferences(key(),0).getString("last","");
        pendingExport=b==null?null:b.getString("pendingExport");
        preferences=getSharedPreferences(key()+"_photo",0);
        photoCache=new Sf3dPhotoCache(input,prepared);
        LinearLayout root=ui.column();root.setBackgroundColor(SyncDesign.BG);getWindow().setStatusBarColor(SyncDesign.NAVY);getWindow().setNavigationBarColor(SyncDesign.NAVY);
        LinearLayout head=ui.row();head.setBackgroundColor(SyncDesign.NAVY);ui.pad(head,12,10);Button back=ui.action("‹",SyncDesign.NAVY,SyncDesign.WHITE,this::onBackPressed);back.setContentDescription("Retour");head.addView(back,new LinearLayout.LayoutParams(ui.dp(42),ui.dp(48)));LinearLayout titles=ui.column();titles.addView(ui.text(title(),23,SyncDesign.WHITE,true));titles.addView(ui.text(sg?"TripoSG · Calcul local expérimental":"Stable Fast 3D · Calcul local",12,0xffc7e4ea,false));head.addView(titles,new LinearLayout.LayoutParams(0,-2,1));head.addView(ui.badge("BÊTA",0xff5d3c91,0xffeee5fc));root.addView(head);
        body=ui.column();ui.pad(body,14,12);scroll=ui.scroll(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout kit=ui.card();LinearLayout kr=ui.row();LinearLayout labels=ui.column();labels.addView(ui.text(sg?"Moteur SG":"Moteur Max",16,SyncDesign.INK,true));packState=ui.text("",13,SyncDesign.MUTED,false);labels.addView(packState);kr.addView(labels,new LinearLayout.LayoutParams(0,-2,1));manage=ui.action("Gérer",0xffe6edf2,SyncDesign.NAVY,this::managePack);kr.addView(manage);kit.addView(kr);ui.add(body,kit,0);
        photoTools();
        LinearLayout q=ui.card();q.addView(ui.text("Qualité du modèle",17,SyncDesign.INK,true));quality=new RadioGroup(this);quality.setOrientation(RadioGroup.HORIZONTAL);quality.setGravity(Gravity.CENTER);String[] names={"Aperçu","Équilibré","Détaillé"};int[] grids=sg?new int[]{48,64,128}:new int[]{48,95,160};int[] ids={R.id.sf3d_quality_preview,R.id.sf3d_quality_balanced,R.id.sf3d_quality_detailed};for(int i=0;i<3;i++){RadioButton r=new RadioButton(this);r.setId(ids[i]);r.setText(names[i]);r.setTextSize(12);r.setTextColor(SyncDesign.INK);r.setButtonTintList(ColorStateList.valueOf(SyncDesign.TEAL));quality.addView(r,new RadioGroup.LayoutParams(0,ui.dp(48),1));}q.addView(quality);qualityLabel=ui.text(sg?sgQuality(grid):"95³ · recommandé · texture HD",13,SyncDesign.MUTED,false);q.addView(qualityLabel);quality.setOnCheckedChangeListener((g,id)->{int i=id==R.id.sf3d_quality_preview?0:id==R.id.sf3d_quality_balanced?1:id==R.id.sf3d_quality_detailed?2:-1;if(i>=0&&i<3){grid=grids[i];preferences.edit().putInt("qualityIndex",i).apply();qualityLabel.setText(sg?sgQuality(grid):grid+"³ · "+(i==0?"essai rapide":i==1?"recommandé · texture HD":"détails adaptatifs · 128³ ou 95³ si mémoire limitée"));}});
        int savedIndex=preferences.getInt("qualityIndex",1);
        quality.check(ids[savedIndex>=0&&savedIndex<ids.length?savedIndex:1]);
        ui.add(body,q,10);
        LinearLayout settings=ui.card();advancedToggle=ui.action("Options avancées  ▾",0xffe6edf2,SyncDesign.NAVY,()->{boolean show=advanced.getVisibility()!=View.VISIBLE;advanced.setVisibility(show?View.VISIBLE:View.GONE);advancedToggle.setText(show?"Options avancées  ▴":"Options avancées  ▾");});settings.addView(advancedToggle);advanced=ui.column();fine=savedToggle(advanced,"Détails fins du maillage","fine",true);
        smooth=savedToggle(advanced,"Lissage léger","smooth",false);
        fidelity=slider(advanced,"Fidélité photo visible",100,preferences.getInt("fidelity",100));if(sg){
            harmonize=toggle(advanced,"Harmoniser les côtés et le dos",getSharedPreferences(key(),0).getBoolean("harmonize",true));
            harmonize.setOnCheckedChangeListener((button,enabled)->getSharedPreferences(key(),0).edit().putBoolean("harmonize",enabled).apply());
        }
        power=savedToggle(advanced,"Puissance maximale (4 threads)","power",true);ui.add(advanced,ui.text(sg?"TripoSG calcule la forme. La photo colore la face visible. Sur un sujet détouré, les couleurs des côtés et du dos sont estimées. À détourage identique, la dernière forme peut être réutilisée pour les retouches. Désactive l’option pour un dos gris. Calcul long. En cas d’interruption, relance avec la même photo et la même qualité pour reprendre si le cache est disponible.":"Texture HD et UV sur le modèle. Le dos et les surfaces cachées sont estimés par Max.",12,SyncDesign.MUTED,false),6);settings.addView(advanced);advanced.setVisibility(View.GONE);ui.add(body,settings,10);
        LinearLayout progress=ui.card();progressCard=progress;LinearLayout sr=ui.row();sr.addView(ui.text("Suivi du calcul",17,SyncDesign.INK,true),new LinearLayout.LayoutParams(0,-2,1));percent=ui.text("0 %",22,SyncDesign.TEAL,true);sr.addView(percent);progress.addView(sr);bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgressTintList(ColorStateList.valueOf(SyncDesign.TEAL));ui.add(progress,bar,8);status=ui.text("Prêt à choisir une photo.",14,SyncDesign.INK,false);ui.add(progress,status,6);eta=ui.text("Temps restant : —",13,SyncDesign.MUTED,false);ui.add(progress,eta,4);diagnostic=ui.text("La progression estime le poids des étapes terminées. Le temps est mesuré sur ce téléphone.",12,SyncDesign.MUTED,false);ui.add(progress,diagnostic,6);ui.add(body,progress,10);
        LinearLayout previous=ui.card();previous.addView(ui.text(sg?"Dernier modèle SG":"Dernier modèle Max",16,SyncDesign.INK,true));LinearLayout ar=ui.row();open=ui.action("Ouvrir",0xffe0f6ed,SyncDesign.TEAL,()->startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",last)));export=ui.action("Exporter GLB",0xffe6edf2,SyncDesign.NAVY,this::beginExport);ui.weight(ar,open,0);ui.weight(ar,export,8);ui.add(previous,ar,6);ui.add(body,previous,10);
        actions=ui.column();ui.pad(actions,14,8);actions.setBackgroundColor(SyncDesign.NAVY);generate=ui.action("Générer le GLB",SyncDesign.TEAL,SyncDesign.WHITE,()->{if(ready)generate();else installPack();});cancel=ui.action("Annuler le calcul",0xff36495c,SyncDesign.WHITE,this::cancel);actions.addView(generate);ui.add(actions,cancel,4);root.addView(actions);setContentView(root);
        bindPhotoTools();
    }
    private static String sgQuality(int grid){return SgFlow.tokens(grid)+" jetons · "+SgFlow.steps(grid)+" étapes · "+grid+"³ · "+(grid<=48?"aperçu":grid==64?"TripoSG optimisé":"calcul complet (lent)");}
    private Switch toggle(LinearLayout p,String label,boolean checked){Switch s=new Switch(this);s.setText(label);s.setTextSize(14);s.setTextColor(SyncDesign.INK);s.setChecked(checked);s.setMinHeight(ui.dp(48));s.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{SyncDesign.TEAL,0xff8c9aaa}));p.addView(s);return s;}
    private void photoTools(){
        LinearLayout pic=ui.card();
        LinearLayout pr=ui.row();
        pr.addView(ui.text("Photo et détourage",17,SyncDesign.INK,true),new LinearLayout.LayoutParams(0,-2,1));
        choose=ui.action("Choisir",0xffe0f6ed,SyncDesign.TEAL,()->picker.launch(new String[]{"image/*"}));
        pr.addView(choose);
        pic.addView(pr);
        preview=new Sf3dPreview(this);
        preview.setBackground(ui.bg(0xffedf2f8,12,0));
        preview.setContentDescription("Photo source");
        LinearLayout.LayoutParams im=new LinearLayout.LayoutParams(-1,ui.dp(205));
        im.topMargin=ui.dp(8);
        pic.addView(preview,im);
        cutStatus=ui.text("Choisis une photo pour vérifier ses contours.",13,SyncDesign.MUTED,false);
        ui.add(pic,cutStatus,6);
        ai=toggle(pic,"Détourage IA",preferences.getBoolean("cutAI",true));
        modeHint=ui.text("",13,SyncDesign.MUTED,false);
        pic.addView(modeHint);
        toleranceBox=ui.column();
        tolerance=slider(toleranceBox,"Tolérance du fond",92,preferences.getInt("cutTolerance",27));
        pic.addView(toleranceBox);
        inspect=ui.action("Détourer et vérifier",SyncDesign.TEAL,SyncDesign.WHITE,()->preparePreview(CUT));
        ui.add(pic,inspect,8);
        compare=ui.action("Voir l’original",0xffe6edf2,SyncDesign.NAVY,()->showVariant(!showingCut));
        ui.add(pic,compare,6);
        ui.add(body,pic,10);

        LinearLayout portraits=ui.card();
        portraits.addView(ui.text("Visage et détails",17,SyncDesign.INK,true));
        face=toggle(portraits,"Améliorer le visage",preferences.getBoolean("relief",true));
        faceStatus=ui.text("",13,SyncDesign.MUTED,false);
        portraits.addView(faceStatus);
        LinearLayout fr=ui.row();
        autoFace=ui.action("Détecter",0xffe0f6ed,SyncDesign.TEAL,()->preparePreview(DETECT));
        selectFace=ui.action("Cadrer",0xffe6edf2,SyncDesign.NAVY,()->preparePreview(FRAME));
        selectFace.setContentDescription("Cadrer le visage ou un détail avec Sync Zoom");
        ui.weight(fr,autoFace,0);ui.weight(fr,selectFace,8);
        ui.add(portraits,fr,6);
        clearRegion=ui.action("Effacer le cadre",0xffe6edf2,SyncDesign.NAVY,()->{
            setRegion(null,false,null);
            face.setChecked(false);
            renderFace();
        });
        ui.add(portraits,clearRegion,6);
        faceControls=ui.column();
        strength=slider(faceControls,"Intensité du relief",100,preferences.getInt("strength",80));
        ui.add(portraits,faceControls,6);
        boost=toggle(portraits,sg?"Renforcer la texture visible":"Accentuer les détails avant la reconstruction",preferences.getBoolean("boost",true));
        boostControls=ui.column();
        sharpness=slider(boostControls,"Netteté",100,preferences.getInt("sharpness",80));
        portraits.addView(boostControls);
        ui.add(body,portraits,10);
    }

    private void bindPhotoTools(){
        ai.setOnCheckedChangeListener((v,a)->{
            preferences.edit().putBoolean("cutAI",a).apply();
            invalidateFrame();
        });
        face.setOnCheckedChangeListener((v,a)->{
            preferences.edit().putBoolean("relief",a).apply();
            if(a&&region!=null&&!faceRegion){
                faceRegion=true;
                persistRegion();
            }
            renderFace();
        });
        boost.setOnCheckedChangeListener((v,a)->{
            preferences.edit().putBoolean("boost",a).apply();
            renderFace();
        });
        ready=packPresent();
        showPhoto();
        refresh();
        if(input.isFile()&&photoCache.ready(tol(),ai.isChecked()))showVariant(true);
    }

    private Switch savedToggle(LinearLayout parent,String label,String name,boolean fallback){
        Switch item=toggle(parent,label,preferences.getBoolean(name,fallback));
        item.setOnCheckedChangeListener((button,enabled)->preferences.edit().putBoolean(name,enabled).apply());
        return item;
    }

    private SeekBar slider(LinearLayout parent,String label,int max,int value){
        boolean background=label.equals("Tolérance du fond");
        TextView caption=ui.text("",13,SyncDesign.MUTED,false);
        ui.add(parent,caption,3);
        SeekBar s=new SeekBar(this);
        s.setMax(max);s.setProgress(value);
        s.setContentDescription(label);
        s.setProgressTintList(ColorStateList.valueOf(SyncDesign.TEAL));
        s.setThumbTintList(ColorStateList.valueOf(SyncDesign.TEAL));
        s.setMinimumHeight(ui.dp(42));
        parent.addView(s);
        caption.setText(label+" · "+(background?s.getProgress()+8:s.getProgress()+" %"));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int v,boolean from){
                caption.setText(label+" · "+(background?v+8:v+" %"));
                if(bar==tolerance){
                    preferences.edit().putInt("cutTolerance",v).apply();
                    invalidateFrame();
                }else if(bar==fidelity){
                    preferences.edit().putInt("fidelity",v).apply();
                }else if(bar==strength||bar==sharpness){
                    preferences.edit().putInt(bar==strength?"strength":"sharpness",v).apply();
                }
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        return s;
    }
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
                status.setText(v.thermalPaused?"Pause thermique · reprise automatique":v.taskLabel());
                String remaining=v.thermalPaused?"":v.remaining>=1000?"Restant estimé · ~"+duration(v.remaining)
                        :v.stageEta>=1000?"Reste pour cette étape · ~"+duration(v.stageEta):"";
                eta.setText("Total "+duration(v.elapsed)+" · Étape "+duration(v.stepElapsed)
                        +(remaining.isEmpty()?"":"\n"+remaining));
                String phase=v.phase.isEmpty()?"Calcul local en cours":v.phase;
                if(v.resumed)phase="Reprise locale · "+phase;
                if(!cpuLabel.isEmpty())phase+="\n"+cpuLabel;
                if(v.thermalPaused)phase="Android signale une température élevée. Le calcul est conservé et reprendra automatiquement.\n"+v.taskLabel();
                else if(v.silent>=60000)phase+="\nAucun nouveau résultat depuis "+duration(v.silent)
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
        packState.setText(sg&&!ready?(sgPack.upgrading()?"Mise à niveau du pack SG disponible":"À installer · 5,02 Go · gratuit"):(ready?"Installé · ":"À installer · ")+Math.round(packBytes()/1e6)+" Mo");
        if(harmonize!=null)harmonize.setEnabled(!busy);
        for(View v:new View[]{manage,choose,ai,tolerance,autoFace,selectFace,boost,face,strength,fine,smooth,fidelity,power,quality})v.setEnabled(!busy);
        for(int i=0;i<quality.getChildCount();i++)quality.getChildAt(i).setEnabled(!busy);
        autoFace.setEnabled(!busy&&input.isFile());selectFace.setEnabled(!busy&&input.isFile());
        generate.setEnabled(!busy&&(!ready||input.isFile()));
        generate.setText(busy?"Opération en cours":ready?"Générer le GLB":sg?(sgPack.upgrading()?"Mettre à jour le moteur SG":"Installer le moteur SG"):"Installer le moteur Max");
        cancel.setVisibility(busy?View.VISIBLE:View.GONE);cancel.setEnabled(!cancelled);
        updateCutControls();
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
                DiagnosticLog.record("ERREUR",title()+at+" · "+e.getClass().getSimpleName());
            }finally{
                Sf3dProgress p=tracker;
                Sf3dProgress.Snapshot lastStep=p==null?null:p.snapshot(now());
                final String error=failure;
                tracker=null;stopEngine=null;running=null;Thread.interrupted();
                runOnUiThread(()->{
                    timer.removeCallbacks(tick);
                    if(closed)return;
                    busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    if(error!=null){
                        if(lastStep==null){
                            cutStatus.setText(showingCut?photoCache.method():input.isFile()?"Photo originale":"Choisis une photo pour vérifier ses contours.");
                            renderFace();
                            Toast.makeText(this,error,Toast.LENGTH_LONG).show();
                        }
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
        Runnable e=stopEngine;if(e!=null)e.run();Thread t=running;if(t!=null)t.interrupt();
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
    private String license(){if(sg)return "TripoSG : code et poids MIT ; DINOv2 et portions Diffusers Apache 2.0. Conversion locale indépendante, détourage IS-Net existant. Source : https://github.com/VAST-AI-Research/TripoSG";try(InputStream in=getAssets().open("sf3d/LICENSE.md");ByteArrayOutputStream o=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)o.write(b,0,n);return o.toString("UTF-8");}catch(IOException e){return "";}}
    private void managePack(){
        new AlertDialog.Builder(this).setTitle("Moteur "+title())
                .setItems(new String[]{ready?"Vérifier l’intégrité du pack":"Installer le pack",
                        "Lire la licence","Supprimer uniquement le pack"},(d,i)->{
                    if(i==1){
                        new AlertDialog.Builder(this).setTitle(sg?"Licence MIT / Apache 2.0":"Stability AI Community License")
                                .setMessage(license()).setPositiveButton("Fermer",null).show();
                    }else if(i==2){
                        new AlertDialog.Builder(this).setTitle(sg?"Supprimer le pack SG ?":"Supprimer le pack Max ?")
                                .setMessage(sg?"Le cache de calcul SG sera effacé. Les photos, GLB et les deux autres moteurs seront conservés.":"Les photos, GLB et le moteur classique seront conservés. Le point de reprise Max sera effacé.")
                                .setNegativeButton("Annuler",null).setPositiveButton("Supprimer",(x,y)->launch(()->{
                                    try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                                        check();ready=false;removePack();
                                        note(sg?"Pack SG supprimé.":"Pack Max supprimé.");
                                    }
                                })).show();
                    }else if(ready){
                        launch(()->{
                            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                                check();verifyPack();note("Pack vérifié SHA-256.");
                            }catch(IOException damaged){ready=false;throw damaged;}
                        });
                    }else installPack();
                }).show();
    }
    private void installPack(){
        String terms=license();
        if(terms.isEmpty()){note("Licence indisponible. Installation bloquée.");return;}
        new AlertDialog.Builder(this).setTitle("Installation expérimentale")
                .setMessage((sg?"Pack TripoSG de 5,02 Go. Prévois 5,6 Go libres et une connexion Wi-Fi. Les fichiers identiques seront réutilisés si possible. L’ancien pack SG sera remplacé après vérification. Tes photos et tes GLB sont conservés.":"Environ "+Math.round(packBytes()/1e6)+" Mo à télécharger. Wi-Fi conseillé. Usage commercial soumis aux conditions de Stability AI.")+"\n\n"+terms)
                .setNegativeButton("Annuler",null).setPositiveButton("J’accepte pour le test",(x,y)->launch(()->{
                    try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                        check();ready=false;installEnginePack();ready=true;
                        note("Pack installé et vérifié. Utilisable hors connexion.");
                    }
                })).show();
    }
    private int tol(){return tolerance.getProgress()+8;}

    private void updateCutControls(){
        boolean exists=input.isFile(),usesAi=ai.isChecked();
        modeHint.setText(transparent?"PNG transparent · le fond est déjà retiré."
                :usesAi?"Sur le téléphone avec IS-Net. Désactive l’IA pour un fond uni."
                :"Fond uni · augmente la tolérance pour retirer davantage de fond.");
        toleranceBox.setVisibility(usesAi||transparent?View.GONE:View.VISIBLE);
        ai.setEnabled(!busy&&!transparent);
        inspect.setEnabled(!busy&&exists);
        compare.setEnabled(!busy&&exists);
        compare.setVisibility(photoCache.ready(tol(),usesAi)?View.VISIBLE:View.GONE);
        compare.setText(showingCut?"Voir l’original":"Voir le détourage");
        inspect.setText(showingCut?"Agrandir le détourage":"Détourer et vérifier");
        clearRegion.setEnabled(!busy);
        sharpness.setEnabled(!busy);
    }

    private void invalidateFrame(){
        setRegion(null,false,null);
        if(showingCut)showPhoto();
        updateCutControls();
    }

    private void persistRegion(){
        android.content.SharedPreferences.Editor e=preferences.edit();
        if(region==null)e.remove("region").remove("regionKey").remove("faceRegion");
        else e.putString("region",region.json().toString()).putString("regionKey",cutKey).putBoolean("faceRegion",faceRegion);
        e.apply();
    }

    private void setRegion(TripoDetailRegion r,boolean portrait,TripoFaceRelief relief){
        region=r;faceRegion=r!=null&&portrait;confirmed=faceRegion?relief:null;
        cutKey=r==null?"":photoCache.key(tol(),ai.isChecked());
        persistRegion();
        renderFace();
    }

    private void restoreRegion(){
        String key=photoCache.key(tol(),ai.isChecked());
        if(key.equals(cutKey)&&region!=null)return;
        region=null;confirmed=null;cutKey="";faceRegion=false;
        if(!key.equals(preferences.getString("regionKey","")))return;
        try{
            region=TripoDetailRegion.fromJson(new org.json.JSONArray(preferences.getString("region","")));
            faceRegion=preferences.getBoolean("faceRegion",true);cutKey=key;
        }catch(Exception invalid){setRegion(null,false,null);}
    }

    private void renderFace(){
        boolean active=face.isChecked();
        faceControls.setVisibility(active?View.VISIBLE:View.GONE);
        boostControls.setVisibility(boost.isChecked()?View.VISIBLE:View.GONE);
        clearRegion.setVisibility(region==null?View.GONE:View.VISIBLE);
        preview.region(showingCut?region:null);
        preview.guides(showingCut&&confirmed!=null&&active?confirmed.previewPoints():null);
        String msg=active?"Détection automatique ou cadrage manuel avec Sync Zoom.":"Relief du visage désactivé.";
        if(region!=null){
            if(!faceRegion)msg=boost.isChecked()?"Netteté limitée au détail cadré.":"Détail cadré · netteté désactivée.";
            else if(active)msg=confirmed!=null?"468 repères confirmés · points clés en jaune.":"Cadre choisi · repères à vérifier.";
            else msg=boost.isChecked()?"Relief coupé · netteté limitée au cadre.":"Cadre conservé · effets désactivés.";
        }
        faceStatus.setText(msg);
    }

    private void display(Bitmap image,boolean cut){
        Bitmap old=displayed;
        showingCut=cut&&image!=null;
        displayed=image;
        preview.setImageBitmap(image);
        preview.setVisibility(image!=null?View.VISIBLE:View.GONE);
        preview.cutout(showingCut);
        preview.setContentDescription(showingCut?"Détourage sur damier":"Photo source");
        cutStatus.setText(image==null?"Choisis une photo pour vérifier ses contours."
                :showingCut?photoCache.method()+" · "+image.getWidth()+" × "+image.getHeight()+" px":"Photo originale");
        if(old!=null&&old!=image)old.recycle();
        updateCutControls();renderFace();
    }
    private void showPhoto(){
        Bitmap image=input.isFile()?BitmapFactory.decodeFile(input.getPath()):null;
        transparent=image!=null&&OfflineImageVolume.hasUsefulTransparency(image);
        display(image,false);
        if(image!=null)status.setText("Photo prête. Vérifie le détourage ou lance le calcul.");
    }
    private void showVariant(boolean cut){
        if(!cut){showPhoto();return;}
        int t=tol();boolean a=ai.isChecked();
        launch(()->{
            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                check();
                Bitmap image=photoCache.current(t,a);
                runOnUiThread(()->{
                    if(closed||cancelled){if(image!=null)image.recycle();return;}
                    if(image!=null){
                        restoreRegion();display(image,true);
                        status.setText("Détourage prêt pour la génération.");
                    }else{
                        setRegion(null,false,null);showPhoto();
                        status.setText("Détourage à refaire. Appuie sur Détourer et vérifier.");
                    }
                });
            }
        });
    }

    private void enlarge(){
        if(!showingCut||displayed==null)return;
        Sf3dPreview large=new Sf3dPreview(this);
        large.setImageBitmap(displayed);
        large.cutout(true);large.region(region);
        if(confirmed!=null&&face.isChecked())large.guides(confirmed.previewPoints());
        android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
        frame.addView(large,new android.widget.FrameLayout.LayoutParams(-1,Math.round(getResources().getDisplayMetrics().heightPixels*.60f)));
        popup=new AlertDialog.Builder(this).setTitle("Vérifier les contours").setView(frame)
                .setPositiveButton("Fermer",null).setNeutralButton("Cadrer",(d,w)->preparePreview(FRAME)).show();
    }

    private TripoSREngine.Progress feedback(){
        return new TripoSREngine.Progress(){
            public void update(String s){note(s);}
            public void check(){Sf3dActivity.this.check();}
        };
    }

    private void preparePreview(int action){
        if(!input.isFile()||busy)return;
        if(action==CUT&&showingCut){enlarge();return;}
        int t=tol();boolean a=ai.isChecked();
        TripoDetailRegion previous=photoCache.key(t,a).equals(cutKey)?region:null;
        cutStatus.setText(action==CUT?"Préparation des contours…":action==FRAME?"Préparation du cadre…":"Recherche du visage…");
        launch(()->{
            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                check();
                Bitmap image=photoCache.load(this,t,a,feedback());
                boolean sent=false;
                try{
                    check();
                    if(action==FRAME)OrtEnvironment.getEnvironment().setTelemetry(false);
                    final TripoDetailRegion found;
                    TripoFaceRelief points=null;
                    if(action==DETECT&&!sg){
                        OrtEnvironment.getEnvironment().setTelemetry(false);
                        Sf3dFaceSearch match=Sf3dFaceSearch.detect(this,image,feedback());
                        found=match==null?null:match.region;
                        if(match!=null)points=match.landmarks;
                    }else{
                        found=action==CUT?null:action==FRAME&&previous!=null?previous:TripoFaceLocator.locate(image);
                        if(action==DETECT&&found!=null){
                            OrtEnvironment.getEnvironment().setTelemetry(false);
                            points=TripoFaceLandmarks.optional(this,image,found,feedback());
                        }
                    }
                    check();
                    final TripoFaceRelief landmarks=points;
                    final Bitmap editor=action==FRAME?image.copy(Bitmap.Config.ARGB_8888,false):null;
                    if(action==FRAME&&editor==null)throw new IOException("Image indisponible pour le cadrage.");
                    runOnUiThread(()->{
                        if(closed||cancelled||isFinishing()){
                            if(editor!=null)editor.recycle();
                            image.recycle();return;
                        }
                        restoreRegion();
                        display(image,true);
                        status.setText("Détourage prêt. Il sera réutilisé pour le GLB.");
                        if(action==FRAME){
                            popup=TripoDetailEditor.show(this,editor,found,worker,(r,isFace)->{
                                if(closed)return;
                                setRegion(r,isFace,null);
                                face.setChecked(isFace);
                                if(!isFace)boost.setChecked(true);
                                renderFace();
                                if(isFace)verifySelection(r);
                            });
                        }else if(action==DETECT){
                            if(found==null||(landmarks==null&&previous!=null)){
                                faceStatus.setText(previous==null?"Aucun visage reconnu. Appuie sur Cadrer.":"Détection incertaine · cadre précédent conservé.");
                            }else{
                                setRegion(found,true,landmarks);face.setChecked(true);
                                renderFace();
                                if(landmarks==null)faceStatus.setText("Visage possible. Ajuste le cadre pour vérifier les repères.");
                            }
                        }
                    });
                    sent=true;
                }finally{if(!sent)image.recycle();}
            }
        });
    }

    private void verifySelection(TripoDetailRegion r){
        int t=tol();boolean a=ai.isChecked();
        faceStatus.setText("Vérification du visage sur le téléphone…");
        launch(()->{
            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                check();
                Bitmap image=photoCache.load(this,t,a,feedback());
                try{
                    OrtEnvironment.getEnvironment().setTelemetry(false);
                    TripoFaceRelief result=TripoFaceLandmarks.optional(this,image,r,feedback());
                    check();
                    runOnUiThread(()->{
                        if(closed||cancelled||r!=region)return;
                        confirmed=result;renderFace();
                        if(result==null)faceStatus.setText("Repères non confirmés. Ajuste le cadre ou garde la netteté du détail.");
                        status.setText(result==null?"Cadrage conservé sans relief confirmé.":"Visage vérifié. Tu peux lancer le calcul.");
                    });
                }finally{image.recycle();}
            }
        });
    }
    private void importPhoto(Uri uri){
        if(uri==null)return;
        launch(()->{
            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                long importStart=now();
                check();Bitmap b=OfflineImageImporter.decode(getContentResolver(),uri,sg?1024:TripoComputePolicy.imageLimit());
                final boolean changed;
                try{check();changed=photoCache.importBitmap(b,this::check);}finally{b.recycle();}
                if(changed&&!sg)Sf3dCheckpoint.clear(getCacheDir());
                DiagnosticLog.record("INFO",title()+" · import local · "+(now()-importStart)+" ms · photo "+(changed?"nouvelle":"identique"));
                runOnUiThread(()->{
                    if(!closed){
                        if(changed)setRegion(null,false,null);
                        showPhoto();
                    }
                });
                note(changed?"Photo enregistrée sur le téléphone.":"Photo identique · calculs compatibles conservés.");
            }
        });
    }
    private File result(String id){return new File(getFilesDir(),"cloud_models/"+id+".glb");}
    private void beginExport(){
        if(!last.matches("[a-f0-9]{32}"))return;
        pendingExport=last;
        try{saver.launch((sg?"sync-sg-":"sync-max-")+last.substring(0,8)+".glb");}
        catch(RuntimeException e){pendingExport=null;note("Sélecteur de fichiers indisponible.");}
    }
    @Override protected void onSaveInstanceState(Bundle state){
        state.putString("pendingExport",pendingExport);
        super.onSaveInstanceState(state);
    }
    private void exportTo(Uri uri){
        String id=pendingExport;pendingExport=null;
        if(uri==null||id==null||!id.matches("[a-f0-9]{32}"))return;
        launch(()->{
            note("Export et vérification du GLB…");
            long begin=now();
            GlbDocumentExport.save(this,result(id),uri,this::check);
            DiagnosticLog.record("INFO",title()+" · export et relecture · "+(now()-begin)+" ms");
            note("GLB exporté et vérifié.");
        });
    }
    private void generate(){if(!ready||!input.isFile())return;ActivityManager manager=(ActivityManager)getSystemService(ACTIVITY_SERVICE);if(manager!=null){ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();manager.getMemoryInfo(m);if(m.lowMemory||m.availMem<3L*1024*1024*1024){note(title()+" demande au moins 3 Gio libres au départ. Ferme les autres applications ou utilise Sync 3D.");return;}}
        final int n=grid,t=tol();
        final float s=strength.getProgress()/100f,sharpen=sharpness.getProgress()/100f,photo=fidelity.getProgress()/100f;
        final boolean a=ai.isChecked(),enhance=boost.isChecked()&&sharpen>0,fit=face.isChecked()&&s>0,
                preserve=fine.isChecked(),smoothing=smooth.isChecked(),estimateBack=sg&&harmonize.isChecked();
        final int threads=power.isChecked()?Math.min(4,TripoComputePolicy.threads(this)):2;
        final TripoDetailRegion requested=photoCache.key(t,a).equals(cutKey)?region:null;
        final TripoFaceRelief landmarks=fit&&requested!=null&&faceRegion?confirmed:null;
        scroll.post(()->{if(!closed)scroll.smoothScrollTo(0,progressCard.getTop());});
        launch(()->{try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
            // Before IS-Net, landmark detection or SF3D, refuse execution if opt-out fails.
            OrtEnvironment.getEnvironment().setTelemetry(false);
            long start=now();
            long[] history=new long[Sf3dProgress.STAGES.length];
            android.content.SharedPreferences prefs=getSharedPreferences(key()+"_eta_v4",0);
            String key=(sg?"sg-v3-6385:":"max-6388:")+n+":"+threads+":";
            for(int i=0;i<history.length;i++)history[i]=prefs.getLong(key+i,0);
            Sf3dProgress p=new Sf3dProgress(start,history,sg?Sf3dProgress.SG_STAGES:Sf3dProgress.STAGES,n);
            tracker=p;detailNote="";
            DiagnosticLog.record("INFO",title()+" · grille demandée "+n+" · "+threads+" threads CPU · tas disponible "
                    +((Runtime.getRuntime().maxMemory()-Runtime.getRuntime().totalMemory()+Runtime.getRuntime().freeMemory())/1048576)+" Mio");
            // Battery saver and moderate thermal status must never cancel a user-requested Max job.
            PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
            Sf3dThermalGuard thermal=new Sf3dThermalGuard(
                    ()->pm!=null&&Build.VERSION.SDK_INT>=29?pm.getCurrentThermalStatus():0,
                    Sf3dActivity::now,Sf3dActivity.this::check,Thread::sleep,paused->{
                        p.thermalPause(paused,now());
                        DiagnosticLog.record("INFO",paused?title()+" · pause thermique Android":title()+" · reprise thermique automatique");
                    });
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
                thermal.check();
                try{if(sg)sgPack.verify(packProgress());else pack.verifyForGeneration(packProgress());}catch(IOException damaged){ready=false;throw damaged;}
                long verified=now();
                DiagnosticLog.record("INFO",title()+" · vérification du pack · "+(verified-start)+" ms");
                thermal.check();p.phase("Préparation du fond",now());
                Bitmap b=photoCache.load(this,t,a,feedback());Bitmap inference=b;
                try{
                    p.phase("Préparation des détails de la photo",now());
                    TripoDetailRegion r=requested;
                    TripoFaceRelief maxFace=landmarks;
                    if(r==null&&fit){
                        if(sg)r=TripoFaceLocator.locate(b);
                        else{
                            Sf3dFaceSearch match=Sf3dFaceSearch.detect(this,b,feedback());
                            if(match!=null){r=match.region;maxFace=match.landmarks;}
                        }
                    }
                    if(enhance)inference=sg?TripoInputDetailBoost.enhanceTexture(b,r,sharpen):TripoInputDetailBoost.enhance(b,r,sharpen);
                    p.units(1,1,now());
                    Sf3dNativeEngine.Progress callback=new Sf3dNativeEngine.Progress(){
                        @Override public void begin(int id){
                            check();
                            p.begin(id,now());
                            DiagnosticLog.record("INFO",title()+" · "+p.label()+" · "+p.elapsed(now())+" ms");
                        }
                        @Override public void units(int done,int total){check();p.units(done,total,now());}
                        @Override public void check(){thermal.check();}
                        @Override public void note(String v){detailNote=v;p.phase(v,now());}
                        @Override public void phase(String text){
                            check();p.phase(text,now());
                            DiagnosticLog.record("INFO",title()+" · "+p.label()+" · "+text);
                        }
                        @Override public void retry(String reason){
                            check();detailNote=reason;p.retrySg(reason,now());DiagnosticLog.record("INFO",title()+" · "+reason);
                        }
                        @Override public void resumed(){
                            check();p.resumed(now());
                            DiagnosticLog.record("INFO",title()+" · reprise d’un calcul compatible");
                        }
                    };
                    Sf3dNativeEngine.Options opts=new Sf3dNativeEngine.Options(n,threads,preserve,smoothing,fit,s,photo);
                    boolean applied;
                    if(sg){
                        SgNativeEngine active=new SgNativeEngine(sgPack,opts,callback,estimateBack);stopEngine=active::cancel;
                        applied=active.generate(this,inference,b,r,temp,landmarks);
                    }else{
                        Sf3dNativeEngine active=new Sf3dNativeEngine(pack,opts,callback);stopEngine=active::cancel;
                        applied=active.generate(this,b,inference,r,temp,maxFace);
                    }
                    check();
                    GlbAlbum.header(temp); // GLB 2.0, complete binary and embedded assets before publishing.
                    check();
                    if(!temp.renameTo(dst))throw new IOException("Enregistrement GLB impossible");
                    String id=dst.getName().replace(".glb","");last=id;
                    getSharedPreferences(key(),0).edit().putString("last",id).apply();
                    getSharedPreferences("offline_workshop",0).edit().putString("last",id)
                            .putString("lastQualityReport",sg?"TripoSG CPU expérimental · géométrie IA, texture photo":"Stable Fast 3D CPU bêta · texture UV HD").apply();
                    p.committed(now());
                    // Keep the last SG latent privately for same-image edits.
                    long[] durations=p.successfulDurations();
                    if(durations!=null){
                        android.content.SharedPreferences.Editor e=prefs.edit();
                        for(int i=0;i<durations.length;i++){
                            long prior=history[i];
                            e.putLong(key+i,sg||prior<=0||prior>86400000L?durations[i]:(prior*2+durations[i]+1)/3);
                        }
                        e.apply();
                    }
                    long elapsed=p.elapsed(now());
                    String summary=(detailNote.startsWith("GLB ")?detailNote:applied?"Relief du visage appliqué.":detailNote.isEmpty()?"Modèle "+title()+" prêt.":detailNote)
                            +(sg?"":"\n"+threads+" threads · "+(p.snapshot(now()).resumed?"Reprise locale":"Nouveau calcul")+" · contrôle du pack "+duration(verified-start));
                    DiagnosticLog.record("INFO",title()+" · GLB enregistré · "+elapsed+" ms · "+summary);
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
    @Override protected void onDestroy(){closed=true;if(popup!=null)popup.dismiss();timer.removeCallbacksAndMessages(null);Runnable e=stopEngine;if(e!=null)e.run();Thread t=running;if(t!=null)t.interrupt();worker.shutdownNow();if(displayed!=null)displayed.recycle();super.onDestroy();}
}
