package com.chasmet.modeliseur3d;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.chasmet.modeliseur3d.model.*;
import com.chasmet.modeliseur3d.util.OfflineImageImporter;
import com.chasmet.modeliseur3d.util.OfflinePhotoSet;
import com.chasmet.modeliseur3d.performance.ProcessingPowerLock;
import com.chasmet.modeliseur3d.update.UpdateManager;
import com.chasmet.modeliseur3d.diagnostics.DiagnosticLog;
import com.chasmet.modeliseur3d.mcp.McpBridgeSession;
import com.chasmet.modeliseur3d.background.ManualGlbService;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Local workspace: no HTTP client, no server registration, no model downloads. */
public final class Offline3DActivity extends AppCompatActivity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    public static final String EXTRA_SINGLE_IMAGE="triposr_single_image";
    public static final String EXTRA_CONTOUR="sync_contour";
    public static final String EXTRA_FUSION_360="triposr_fusion_360";
    public static final String EXTRA_MCP_COMMAND_ID="mcp_command_id";
    public static final String EXTRA_MCP_MODE="mcp_mode";
    public static final String EXTRA_MCP_QUALITY="mcp_quality";
    public static final String EXTRA_MCP_SMOOTHING="mcp_smoothing";
    private LinearLayout advanced;
    private Button batch, showAdvanced,retouchGlb,animateGlb;
    private TextView elapsed, powerHint, finishTitle;
    private long startedAt;
    private int inputLimit;
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            if(!busy || isDestroyed()) return;
            long seconds=(android.os.SystemClock.elapsedRealtime()-startedAt)/1000;
            elapsed.setText(String.format(Locale.FRANCE,"Calcul local     %02d min %02d s",seconds/60,seconds%60));
            elapsed.postDelayed(this,1000);
        }
    };
    private final ActivityResultLauncher<String[]> batchPicker=registerForActivityResult(
            new ActivityResultContracts.OpenMultipleDocuments(),this::reviewPhotos);
    private TextView modeHelp,status,depthLabel;private ImageView preview;private SeekBar depth,tolerance;
    private Button selectDetail,detectFaceDetail;private CheckBox assistDetail,faceRelief;private SeekBar detailStrength;private TextView detailLabel;private TripoDetailRegion detailRegion;
    private CheckBox headCompletion;
    private TextView headHelp;
    private Spinner textureQuality;private SeekBar photoFidelity;private TextView photoFidelityLabel;private CheckBox fineDetail,maximumPower,tripoInputBoost,adaptiveMesh;private Button photoCheck;
    private Spinner quality,shape,engine;private Button inspect,compare,cancel;private CheckBox ai,depthAi,smoothing;private Button generate,open,export,choose,rotate,gallery;
    private final ImageView[] previews=new ImageView[4];
    private final Button[] choices=new Button[4],rotations=new Button[4];
    private final Button[] mirrors=new Button[4];
    private EditText projectName;private volatile Thread runningThread;
    private final LinearLayout[] cards=new LinearLayout[4];
    private static final String[] VIEWS={"Face","Dos","Profil droit","Profil gauche"};
    private CheckBox fourViews,fusionDepth;private TextView countLabel;private int selectedSlot;private boolean fusion360;
    private ProgressBar progress;private volatile boolean busy;private volatile boolean cancelled;private String lastId="";
    private String mcpCommandId="",mcpMode="",mcpQuality="precise";private boolean mcpSmoothing=true;private volatile boolean mcpGenerating;
    private android.content.SharedPreferences prefs(){return getSharedPreferences("offline_workshop",MODE_PRIVATE);}
    private boolean isMcp(){return mcpCommandId.matches("[a-f0-9]{32}");}
    private File mcpFolder(){return new File(getFilesDir(),"mcp_inputs/"+mcpCommandId);}
    private File source(){return source(0);}
    private File source(int slot){return isMcp()?new File(mcpFolder(),"image-"+slot+".png"):new File(getFilesDir(),"offline-workshop-image"+(slot==0?"":"-"+slot)+".png");}
    private File cutout(){return cutout(0);}
    private File cutout(int slot){return isMcp()?new File(mcpFolder(),"cutout-"+slot+".png"):new File(getFilesDir(),"offline-workshop-cutout"+(slot==0?"":"-"+slot)+".png");}
    private File depthCache(){return depthCache(0);}
    private File depthCache(int slot){return isMcp()?new File(mcpFolder(),"depth-"+slot+".bin"):new File(getFilesDir(),"offline-workshop-depth"+(slot==0?"":"-"+slot)+".bin");}
    private String key(String name,int slot){return (isMcp()?"mcp_"+mcpCommandId+"_":"")+name+(slot==0?"":"_"+slot);}
    private File learnedCache(int slot){return isMcp()?new File(mcpFolder(),"triposr-"+slot+".bin"):new File(getFilesDir(),"offline-workshop-triposr-"+slot+".bin");}
    private File model(String id){return new File(getFilesDir(),"cloud_models/"+id+".glb");}
    private final ActivityResultLauncher<String[]> picker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),this::importImage);
    private String pendingExport;
    private void beginExport(String id){
        if(!id.matches("[a-f0-9]{32}"))return;
        pendingExport=id;
        try{exporter.launch("volume-local-"+id.substring(0,8)+".glb");}
        catch(RuntimeException e){pendingExport=null;message("Sélecteur de fichiers indisponible.");}
    }
    private final ActivityResultLauncher<String> exporter=registerForActivityResult(new ActivityResultContracts.CreateDocument("model/gltf-binary"),uri->{
        String id=pendingExport;pendingExport=null;
        if(uri==null||id==null||!id.matches("[a-f0-9]{32}"))return;
        work(()->{
            GlbDocumentExport.save(this,model(id),uri,this::checkpoint);
            message("GLB exporté et vérifié.");
        });
    });
    private void ui(Runnable action){runOnUiThread(()->{if(!isDestroyed())action.run();});}
    private TextView toolTitle;
    private void updateToolTitle() {
        int position=engine.getSelectedItemPosition();
        String name=fusion360?"Sync Fusion":position==2?"Sync 3D":position==1?"Sync Contour":"Sync Volume";
        if (!name.contentEquals(toolTitle.getText())) {
            toolTitle.setText(name);
            SyncUi.icon(toolTitle,fusion360?R.drawable.sync_fusion:position==2?R.drawable.sync_photo:
                    position==1?R.drawable.sync_contour:R.drawable.sync_volume,false);
        }
    }
    private void message(String value){
        if(!value.endsWith("%…"))DiagnosticLog.record("INFO",value);
        ui(()->{if(!cancelled)status.setText(SyncUi.progress(value, toolTitle.getText().toString()));});
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private int photoLimit(){return fusion360||engine.getSelectedItemPosition()==2?TripoComputePolicy.imageLimit():1024;}
    private void stopWork(){
        if(!busy&&!isMcp()&&ManualGlbService.active()){ManualGlbService.cancel(this);status.setText("Arrêt du calcul arrière-plan demandé…");return;}
        cancelled=true;
        Thread thread=runningThread;
        if(thread!=null)thread.interrupt();
        status.setText("Arrêt demandé. Les modèles enregistrés sont conservés.");
        cancel.setEnabled(false);
    }
    private OfflinePhotoSet photoSet(){
        return new OfflinePhotoSet(new File[]{source(0),source(1),source(2),source(3)});
    }
    private void details(String title,String content){
        if(isFinishing()||isDestroyed())return;
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(title).setMessage(content)
                .setPositiveButton("Fermer",null).show();
    }
    private interface Task{void run()throws Exception;}
    private void reportMcpFailure(String value){
        if(mcpGenerating&&isMcp()){
            mcpGenerating=false;
            McpBridgeSession.reportError(this,mcpCommandId,value);
        }
    }
    private void work(Task action){
        if(busy||isDestroyed()||isFinishing())return;
        busy=true;cancelled=false;inputLimit=photoLimit();
        startedAt=android.os.SystemClock.elapsedRealtime();clock.run();
        if(LocalComputeSlot.inUse())status.setText("En attente du calcul local en cours…");
        prefs().edit().putBoolean("interruptedWork",true).apply();getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);buttons();worker.execute(()->{
            runningThread=Thread.currentThread();
            try(LocalComputeSlot slot=LocalComputeSlot.acquire();
                ProcessingPowerLock lock=ProcessingPowerLock.acquire(this,"atelier-local")){
                checkpoint();
                if(!isMcp())photoSet().recover();
                action.run();
            }catch(CancellationException e){
                reportMcpFailure("Calcul local arrêté sur le téléphone.");
                ui(()->status.setText("Opération arrêtée. Les modèles précédents sont conservés."));
            }catch(OutOfMemoryError e){
                DiagnosticLog.record("ERREUR","Mémoire insuffisante dans l’atelier",e);
                reportMcpFailure("Mémoire Android insuffisante pendant la reconstruction locale.");
                message("Mémoire de l’application insuffisante. Choisis Sync Contour et le détail Rapide pour un calcul plus léger.");
            }catch(Exception e){
                DiagnosticLog.record("ERREUR","Opération atelier",e);
                String value=e.getMessage()==null?"Opération locale impossible.":e.getMessage();
                reportMcpFailure(value);
                message(value);
            }finally{
                runningThread=null;prefs().edit().putBoolean("interruptedWork",false).apply();
                ui(()->{busy=false;elapsed.removeCallbacks(clock);getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);buttons();});
            }
        });
    }
    private void checkpoint(){if(cancelled||Thread.currentThread().isInterrupted())throw new CancellationException();}
    private TextView text(LinearLayout p,String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(0xFF121722);t.setPadding(0,12,0,8);p.addView(t);return t;}
    private Button button(LinearLayout p,String value,Runnable action){
        Button b=new Button(this);
        b.setText(value);b.setAllCaps(false);b.setMinHeight(dp(48));b.setTextSize(15);
        styleButton(b,0xFFE0E7EF,0xFF142538);
        p.addView(b);b.setOnClickListener(v->action.run());return b;
    }
    private void styleButton(Button b,int background,int foreground){
        int[][] states={{-android.R.attr.state_enabled},{android.R.attr.state_pressed},{}};
        b.setTextColor(new android.content.res.ColorStateList(states,new int[]{0xFF58677A,0xFFFFFFFF,foreground}));
        android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(dp(12));
        shape.setColor(new android.content.res.ColorStateList(states,new int[]{0xFFE6EBF0,0xFF395878,background}));
        b.setBackgroundTintList(null);b.setBackground(shape);b.setPadding(dp(8),dp(10),dp(8),dp(10));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(6);
        b.setLayoutParams(params);
    }
    private LinearLayout column(LinearLayout parent){
        LinearLayout section=new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        parent.addView(section,new LinearLayout.LayoutParams(-1,-2));
        return section;
    }
    private Spinner spinner(LinearLayout p,String... choices){Spinner s=new Spinner(this);s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices));p.addView(s);return s;}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);DiagnosticLog.initialize(this);
        fusion360=getIntent().getBooleanExtra(EXTRA_FUSION_360,false);
        String incoming=getIntent().getStringExtra(EXTRA_MCP_COMMAND_ID);
        if(incoming!=null&&incoming.matches("[a-f0-9]{32}")){
            fusion360=false; // Existing MCP commands keep their original, isolated mode.
            mcpCommandId=incoming;
            mcpMode=getIntent().getStringExtra(EXTRA_MCP_MODE);
            if(mcpMode==null)mcpMode="triposr_single";
            mcpQuality=getIntent().getStringExtra(EXTRA_MCP_QUALITY);
            if(mcpQuality==null)mcpQuality="precise";
            mcpSmoothing=getIntent().getBooleanExtra(EXTRA_MCP_SMOOTHING,true);
        }
        pendingExport=state==null?null:state.getString("pendingExport");
        selectedSlot=state==null?prefs().getInt("selectedSlot",0):state.getInt("selectedSlot",0);
        if(selectedSlot<0||selectedSlot>3)selectedSlot=0;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF4F6FA);
        if(android.os.Build.VERSION.SDK_INT>=29)root.setForceDarkAllowed(false);
        ScrollView scroll=new ScrollView(this);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);
        int pad=dp(16);p.setPadding(pad,pad,pad,pad);scroll.addView(p);setContentView(root);
        TextView tag=text(p,"SYNC ATELIER   /   HORS LIGNE",12);
        tag.setTextColor(0xFF006658);tag.setLetterSpacing(.08f);
        toolTitle=text(p,"",26);
        toolTitle.setTypeface(Typeface.DEFAULT_BOLD);
        projectName=new EditText(this);projectName.setSingleLine(true);projectName.setHint("Nom du projet (facultatif)");projectName.setText(isMcp()?"ChatGPT "+mcpCommandId.substring(0,8):prefs().getString("projectName",""));p.addView(projectName);
        modeHelp=text(p,"",15);
        engine=spinner(p,"Sync Volume · 4 vues","Sync Contour · rapide","Sync 3D · 1 image");
        int requestedEngine=fusion360?0:getIntent().getBooleanExtra(EXTRA_CONTOUR,false)?1:getIntent().getBooleanExtra(EXTRA_SINGLE_IMAGE,false)?2:Math.max(0,Math.min(2,prefs().getInt("engine",0)));
        if(isMcp())requestedEngine=mcpMode.startsWith("silhouettes")?1:(mcpMode.endsWith("_single")?2:0);
        engine.setSelection(requestedEngine);
        updateToolTitle();
        fourViews=new CheckBox(this);fourViews.setText("Reconstruction avec les 4 vues (recommandé)");
        fourViews.setChecked(fusion360||(isMcp()?mcpMode.endsWith("_four"):(engine.getSelectedItemPosition()==0||(engine.getSelectedItemPosition()==1&&prefs().getBoolean("fourViews",true)))));p.addView(fourViews);
        countLabel=text(p,"",15);
        batch=button(p,"Choisir les 4 photos ensemble",()->batchPicker.launch(new String[]{"image/*"}));
        styleButton(batch,0xFF122539,Color.WHITE);
        for(int row=0;row<2;row++) {
            LinearLayout line=new LinearLayout(this);line.setOrientation(LinearLayout.HORIZONTAL);p.addView(line);
            for(int col=0;col<2;col++) {
                final int slot=row*2+col;LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(4,4,4,4);line.addView(card,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));cards[slot]=card;
                TextView viewTitle=text(card,VIEWS[slot],16);
                viewTitle.setTypeface(Typeface.DEFAULT_BOLD);

                ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xFFE2E6EC);
                image.setContentDescription("Choisir une photo · "+VIEWS[slot]);card.addView(image,new LinearLayout.LayoutParams(-1,pad*7));previews[slot]=image;
                choices[slot]=button(card,"Choisir · "+VIEWS[slot],()->{selectedSlot=slot;prefs().edit().putInt("selectedSlot",slot).apply();picker.launch(new String[]{"image/*"});});
                image.setOnClickListener(v->{if(choices[slot].isEnabled())choices[slot].performClick();});
                LinearLayout tools=new LinearLayout(this);card.addView(tools);

                rotations[slot]=button(tools,"↻ 90°",()->rotateImage(slot));
                mirrors[slot]=button(tools,"Miroir",()->mirrorImage(slot));
                for(Button control:new Button[]{rotations[slot],mirrors[slot]}){
                    control.setTextSize(13);control.setPadding(0,0,0,0);
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                    lp.setMargins(dp(1),dp(4),dp(1),0);control.setLayoutParams(lp);
                }
                rotations[slot].setContentDescription("Tourner 90° · "+VIEWS[slot]);
                mirrors[slot].setContentDescription("Miroir horizontal · "+VIEWS[slot]);
                if(source(slot).isFile())image.setImageResource(android.R.drawable.ic_menu_gallery);
            }
        }
        choose=choices[0];rotate=rotations[0];preview=previews[0];
        text(p,"Qualité du modèle",18).setTypeface(Typeface.DEFAULT_BOLD);
        quality=spinner(p,"Rapide · aperçu","Équilibré · conseillé","Précis · plus lent");
        int requestedQuality="fast".equals(mcpQuality)?0:"precise".equals(mcpQuality)?2:1;
        quality.setSelection(fusion360?prefs().getInt("fusionQuality",1):isMcp()?requestedQuality:prefs().getInt("quality",1));
        powerHint=text(p,"",14); powerHint.setTextColor(0xFF42566E);
        quality.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> v,View row,int pos,long id){updatePowerHint();}
            public void onNothingSelected(AdapterView<?> v){}
        });
        selectDetail=button(p,"Sync Zoom · Cadrer un détail",this::selectDetail);
        styleButton(selectDetail,0xFF00645E,0xFFFFFFFF);
        showAdvanced=button(p,"Afficher les réglages avancés",()->{
            boolean expand=advanced.getVisibility()!=View.VISIBLE;
            advanced.setVisibility(expand?View.VISIBLE:View.GONE);
            showAdvanced.setText(expand?"Masquer les réglages avancés":"Afficher les réglages avancés");
        });
        advanced=column(p);advanced.setVisibility(View.GONE);
        LinearLayout options=advanced;
        shape=spinner(options,"Volume arrondi","Relief fin","Objet rond à 360° · vase / bouteille");shape.setSelection(prefs().getInt("shape",0));
        depthLabel=text(options,"",18);depth=new SeekBar(this);depth.setMax(100);depth.setProgress(prefs().getInt("depth",40));options.addView(depth);
        depth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int value,boolean user){updateDepthLabel();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        depthLabel.setText("Réglage de l’épaisseur : "+depth.getProgress()+" / 100");
        text(options,"Tolérance du fond uni",18);tolerance=new SeekBar(this);tolerance.setMax(100);tolerance.setProgress(prefs().getInt("tolerance",35));options.addView(tolerance);
        ai=new CheckBox(this);ai.setText("Sync Découpe · Détourage IA local");ai.setChecked(isMcp()||prefs().getBoolean(fusion360?"fusionAi":"ai",fusion360));options.addView(ai);
        depthAi=new CheckBox(this);depthAi.setText("Sync Profondeur · Estimer le relief");depthAi.setChecked(isMcp()||prefs().getBoolean("depthAi",true));options.addView(depthAi);
        fusionDepth=new CheckBox(this);fusionDepth.setText("Sync Profondeur · Relief sur 4 vues (expérimental)");fusionDepth.setChecked(prefs().getBoolean("fusionDepthSafeV2",false));options.addView(fusionDepth);
        if(fusion360)text(options,"Option désactivée par défaut : la profondeur monoculaire n’est pas métrique et peut déformer les vêtements ou le visage. Teste d’abord le scan sans cette option. Si tu l’actives, les corrections sont limitées et contrôlées.",14);
        if(!fusion360)text(options,"Option une image uniquement — Objet rond à 360° : photographie un objet vertical et symétrique. Sa forme tourne autour de son axe ; cette méthode convient aux vases et bouteilles, pas aux personnages. Choisis Sync Contour pour utiliser cette option.",14);
        smoothing=new CheckBox(this);smoothing.setText("Lissage léger du maillage IA");smoothing.setChecked(isMcp()?mcpSmoothing:prefs().getBoolean("smoothing",true));options.addView(smoothing);
        finishTitle=text(options,"Sync Finition",20);
        textureQuality=spinner(options,"Texture légère · 512 pixels par face","Texture HD · 768 pixels par face","Texture maximale · 1 024 pixels par face");textureQuality.setSelection(Math.max(0,Math.min(2,prefs().getInt(fusion360?"fusionTexture":"textureQuality",2))));
        textureQuality.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> v,View row,int pos,long id){updatePowerHint();}
            public void onNothingSelected(AdapterView<?> v){}
        });
        fineDetail=new CheckBox(this);fineDetail.setText(fusion360?"Préserver les détails fins · fusion 4 vues":"Préserver le détail fin · Sync 3D");fineDetail.setChecked(prefs().getBoolean(fusion360?"fusionFine":"fineDetail",true));options.addView(fineDetail);
        maximumPower=new CheckBox(this);maximumPower.setText("Puissance maximale · calcul plus long");maximumPower.setChecked(prefs().getBoolean("maximumPower",true));options.addView(maximumPower);
        tripoInputBoost=new CheckBox(this);tripoInputBoost.setText("Renforcer les détails avant le calcul local");tripoInputBoost.setChecked(fusion360?prefs().getBoolean("fusionBoostSafeV2",false):prefs().getBoolean("tripoInputBoost",true));options.addView(tripoInputBoost);
        adaptiveMesh=new CheckBox(this);adaptiveMesh.setText(fusion360?"Maillage HD adaptatif des quatre silhouettes · calcul plus long":"Précision 3D adaptative + finition des faces cachées · 100 % locale");adaptiveMesh.setChecked(prefs().getBoolean(fusion360?"fusionAdaptive":"adaptiveMesh",true));options.addView(adaptiveMesh);
        maximumPower.setOnCheckedChangeListener((button,checked)->{
            if(!isMcp())prefs().edit().putBoolean("maximumPower",checked).apply();
            updatePowerHint();
        });
        photoFidelityLabel=text(options,"Fidélité de la photo visible : "+prefs().getInt("photoFidelity",100)+" %",16);
        photoFidelity=new SeekBar(this);photoFidelity.setMax(100);photoFidelity.setProgress(Math.max(0,Math.min(100,prefs().getInt("photoFidelity",100))));options.addView(photoFidelity);
        photoFidelity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int value,boolean user){photoFidelityLabel.setText("Fidélité de la photo visible : "+value+" % · une image");}public void onStartTrackingTouch(SeekBar bar){}public void onStopTrackingTouch(SeekBar bar){}});
        detectFaceDetail=button(options,"Sync Visage · Détecter le visage",this::detectFaceDetail);
        assistDetail=new CheckBox(this);assistDetail.setText("Sync Zoom · Activer le gros plan");assistDetail.setChecked(prefs().getBoolean("assistDetail",false));options.addView(assistDetail);
        try{String saved=prefs().getString("detailRegion","");if(!saved.isEmpty())detailRegion=TripoDetailRegion.fromJson(new org.json.JSONArray(saved));}catch(Exception ignored){assistDetail.setChecked(false);}
        faceRelief=new CheckBox(this);
        faceRelief.setText("Relief du visage · 468 repères hors ligne");
        faceRelief.setChecked(prefs().getBoolean("faceRelief",true));
        options.addView(faceRelief);
        headCompletion=new CheckBox(this);
        headCompletion.setText("Côtés et dos · crâne, nuque et textures");
        headCompletion.setChecked(prefs().getBoolean("headCompletion",true));
        options.addView(headCompletion);
        headHelp=text(options,"Ajuste les profils et les matières visibles de côté ou de dos. Les oreilles et la nuque sont estimées. Avec des photos des deux profils et du dos, utilise Sync Fusion.",14);
        headCompletion.setOnCheckedChangeListener((box,checked)->{
            if(!isMcp())prefs().edit().putBoolean("headCompletion",checked).apply();
        });
        faceRelief.setOnClickListener(v->updateHeadOption());
        assistDetail.setOnClickListener(v->buttons());
        detailLabel=text(options,"Relief du détail : "+prefs().getInt("detailStrength",70)+" %",16);
        detailStrength=new SeekBar(this);detailStrength.setMax(100);detailStrength.setProgress(prefs().getInt("detailStrength",70));options.addView(detailStrength);
        detailStrength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean user){
                detailLabel.setText("Relief du détail : "+value+" % · 0 % conserve uniquement la texture du gros plan");
                updateHeadOption();
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        photoCheck=button(p,"Sync Contrôle · Vérifier les photos",this::diagnosePhotos);
        compare=button(p,"Sync Comparaison · Superposer les vues",this::compareSilhouettes);
        inspect=button(p,"Sync Découpe · Vérifier les contours",this::inspectCutout);
        text(p,"Mes créations",19).setTypeface(Typeface.DEFAULT_BOLD);
        open=button(p,"Sync Vue · Ouvrir le modèle",()->openModel(lastId));
        animateGlb=button(p,"Sync Motion · Animer ce modèle",()->{
            if(lastId!=null&&lastId.matches("[a-f0-9]{32}")&&model(lastId).isFile())
                startActivity(new Intent(this,AnimationStudioActivity.class).putExtra("job",lastId));
        });
        animateGlb.setVisibility(isMcp()?View.GONE:View.VISIBLE);
        export=button(p,"Sync Export · Enregistrer le GLB",()->beginExport(lastId));
        retouchGlb=button(p,"Sync Retouche · Modifier une copie",this::chooseRetouch);
        retouchGlb.setVisibility(isMcp()?View.GONE:View.VISIBLE);
        gallery=button(p,"Sync Galerie · Mes modèles",this::gallery);
        Button cacheButton=button(advanced,"Sync Cache · Libérer les calculs",this::clearDerivedCaches);
        Button settingsButton=button(advanced,"Sync Réglages · Diagnostic et journaux",()->startActivity(new Intent(this,SettingsActivity.class)));
        SyncUi.icon(selectDetail, R.drawable.sync_zoom, false);
        SyncUi.icon(detectFaceDetail, R.drawable.sync_visage, false);
        SyncUi.icon(finishTitle, R.drawable.sync_finition, false);
        SyncUi.icon(ai, R.drawable.sync_decoupe, false);
        SyncUi.icon(depthAi, R.drawable.sync_profondeur, false);
        SyncUi.icon(fusionDepth, R.drawable.sync_profondeur, false);
        SyncUi.icon(photoCheck, R.drawable.sync_controle, false);
        SyncUi.icon(compare, R.drawable.sync_comparaison, false);
        SyncUi.icon(inspect, R.drawable.sync_decoupe, false);
        SyncUi.icon(open, R.drawable.sync_vue, false);
        SyncUi.icon(animateGlb, R.drawable.sync_motion, false);
        SyncUi.icon(export, R.drawable.sync_export, false);
        SyncUi.icon(retouchGlb, R.drawable.sync_retouche, false);
        SyncUi.icon(gallery, R.drawable.sync_galerie, false);
        SyncUi.icon(cacheButton, R.drawable.sync_cache, false);
        SyncUi.icon(settingsButton, R.drawable.sync_reglages, false);
        LinearLayout footer=column(root);footer.setBackgroundColor(Color.WHITE);
        footer.setPadding(pad,dp(5),pad,dp(10));footer.setElevation(dp(6));
        elapsed=text(footer,"",13);elapsed.setTextColor(0xFF006658);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);footer.addView(progress,new LinearLayout.LayoutParams(-1,dp(6)));
        status=text(footer,"Prêt hors connexion. Aucun compte requis.",14);
        status.setMaxLines(2);status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setOnClickListener(v->details("Suivi du calcul",status.getText().toString()));
        generate=button(footer,fusion360?"Générer avec Sync Fusion":"Générer sur ce téléphone",this::generate);
        styleButton(generate,0xFF006C61,Color.WHITE);generate.setTextSize(17);
        cancel=button(footer,"Arrêter après l’étape en cours",this::stopWork);
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){
            @Override public void handleOnBackPressed(){
                if(!busy){finish();return;}
                new androidx.appcompat.app.AlertDialog.Builder(Offline3DActivity.this)
                    .setTitle("Un calcul est en cours").setMessage("Tu peux attendre le résultat ou demander un arrêt. Les GLB déjà enregistrés seront conservés.")
                    .setPositiveButton("Continuer",null)
                    .setNegativeButton("Arrêter",(d,w)->{if(busy)stopWork();}).show();
            }
        });
        if(prefs().getBoolean("interruptedWork",false))status.setText("Le calcul précédent a été interrompu. Tes photos et GLB sont conservés. Générer reprend les vues IA déjà calculées.");
        lastId=prefs().getString("last","");buttons();
        worker.execute(()->{
            try(LocalComputeSlot slot=LocalComputeSlot.acquire()){
                if(!isMcp())photoSet().recover();
                for(int i=0;i<4;i++)if(source(i).isFile())showPreview(source(i),i);
                ui(this::buttons);
            }catch(IOException error){message("La restauration des photos est incomplète. Vérifie le stockage.");}
            catch(CancellationException ignored){}
        });
        fourViews.setOnCheckedChangeListener((b,checked)->{if(!isMcp()&&engine.getSelectedItemPosition()==1)prefs().edit().putBoolean("fourViews",checked).apply();buttons();});
        engine.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){
                if(isMcp())fourViews.setChecked(mcpMode.endsWith("_four"));
                else if(fusion360)fourViews.setChecked(true);
                else fourViews.setChecked(position==0||(position==1&&prefs().getBoolean("fourViews",true)));
                buttons();
            }
            public void onNothingSelected(AdapterView<?> parent){}
        });
        shape.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){
                buttons();
            }public void onNothingSelected(AdapterView<?> parent){}
        });
        if(isMcp()&&!prefs().getBoolean("mcpComplete_"+mcpCommandId,false)){
            mcpGenerating=true;
            status.setText("Sync Lien · Commande ChatGPT reçue. Génération locale automatique…");
            status.postDelayed(()->{if(!isDestroyed()&&!isFinishing())generate();},300);
        }
    }
    private void updateDepthLabel(){
        depthLabel.setText(fusion360?"Échelle du volume des profils : "+(65+Math.round(depth.getProgress()*.7f))+" %":fourViews.isChecked()?"Profondeur des profils : "+(65+Math.round(depth.getProgress()*.7f))+" %":shape.getSelectedItemPosition()==2?"Épaisseur déduite de la silhouette pour l’objet rond à 360°":"Réglage de l’épaisseur : "+depth.getProgress()+" / 100");
    }
    private void updateHeadOption(){
        boolean available=!isMcp()&&engine.getSelectedItemPosition()==2&&detailRegion!=null
                &&assistDetail.isChecked()&&faceRelief.isChecked();
        headCompletion.setVisibility(available?View.VISIBLE:View.GONE);
        headHelp.setVisibility(available?View.VISIBLE:View.GONE);
        headCompletion.setEnabled(available&&!busy&&detailStrength.getProgress()>0);
    }
    private void buttons(){
        updateToolTitle();
        boolean managed=isMcp();
        boolean single=engine.getSelectedItemPosition()==2,learned=engine.getSelectedItemPosition()!=1,multiple=!single&&fourViews.isChecked(),saved=lastId.matches("[a-f0-9]{32}")&&model(lastId).isFile();int count=0;
        for(int slot=0;slot<4;slot++) {
            boolean exists=source(slot).isFile();if(exists)count++;
            choices[slot].setEnabled(!busy&&!managed);rotations[slot].setEnabled(!busy&&!managed&&exists);cards[slot].setVisibility(multiple||slot==0?View.VISIBLE:View.GONE);
            mirrors[slot].setEnabled(!busy&&!managed&&exists);
        }
        modeHelp.setText(fusion360?"Garde la même pose et la même distance sur les quatre photos. Vérifie les profils avant le calcul."
                :single?"Choisis une vue de face ou de trois-quarts sur fond uni. L’IA estime le dos et les surfaces cachées."
                :multiple?"Photographie le sujet entier dans une même pose, de face, de dos et des deux côtés."
                :"Choisis le volume ou le relief dans les réglages avancés.");
        countLabel.setText(multiple?count+" / 4 vues"+(count==4?" · prêtes à générer":" · même sujet, même pose"):
                (source().isFile()?"1 / 1 image prête":"Choisis ta photo"));
        for(int slot=0;slot<4;slot++){
            boolean exists=source(slot).isFile();
            choices[slot].setText(exists?"Remplacer":"Choisir la photo");
            choices[slot].setContentDescription((exists?"Remplacer":"Choisir")+" · "+VIEWS[slot]);
            previews[slot].setEnabled(choices[slot].isEnabled());
            rotations[slot].setVisibility(exists?View.VISIBLE:View.GONE);
            mirrors[slot].setVisibility(exists?View.VISIBLE:View.GONE);
            android.view.ViewGroup.LayoutParams lp=previews[slot].getLayoutParams();
            int height=dp(multiple?108:184);
            if(lp.height!=height){lp.height=height;previews[slot].setLayoutParams(lp);}
        }
        batch.setVisibility(multiple&&!managed?View.VISIBLE:View.GONE);
        batch.setEnabled(!busy);
        finishTitle.setVisibility(learned?View.VISIBLE:View.GONE);
        textureQuality.setVisibility(learned?View.VISIBLE:View.GONE);
        generate.setVisibility(busy?View.GONE:View.VISIBLE);
        elapsed.setVisibility(busy?View.VISIBLE:View.GONE);
        updatePowerHint();
        generate.setEnabled(!busy&&!(!isMcp()&&ManualGlbService.active())&&(multiple?count==4:source().isFile()));inspect.setEnabled(!busy&&(multiple?count>0:source().isFile()));
        cancel.setVisibility(busy?View.VISIBLE:View.GONE);cancel.setEnabled(busy&&!cancelled);
        open.setEnabled(!busy&&saved);export.setEnabled(!busy&&saved);gallery.setEnabled(!busy);retouchGlb.setEnabled(!busy&&!managed);
        animateGlb.setEnabled(!busy&&saved&&!managed);
        depth.setVisibility(single?View.GONE:View.VISIBLE);depthLabel.setVisibility(single?View.GONE:View.VISIBLE);
        depth.setEnabled(!busy&&!single&&(multiple||shape.getSelectedItemPosition()!=2));depthAi.setEnabled(!busy&&!learned&&(multiple||shape.getSelectedItemPosition()!=2));depthAi.setVisibility(learned?View.GONE:View.VISIBLE);fusionDepth.setVisibility(fusion360?View.VISIBLE:View.GONE);fusionDepth.setEnabled(fusion360&&!busy&&!managed);
        selectDetail.setVisibility(single?View.VISIBLE:View.GONE);detectFaceDetail.setVisibility(single?View.VISIBLE:View.GONE);assistDetail.setVisibility(single?View.VISIBLE:View.GONE);detailLabel.setVisibility(single?View.VISIBLE:View.GONE);detailStrength.setVisibility(single?View.VISIBLE:View.GONE);
        faceRelief.setVisibility(single&&!managed?View.VISIBLE:View.GONE);
        faceRelief.setEnabled(!busy&&!managed&&single&&detailRegion!=null&&assistDetail.isChecked());
        updateHeadOption();
        selectDetail.setEnabled(!busy&&!managed&&single&&source().isFile());detectFaceDetail.setEnabled(!busy&&!managed&&single&&source().isFile());assistDetail.setEnabled(!busy&&!managed&&single&&detailRegion!=null);detailStrength.setEnabled(!busy&&!managed&&single&&detailRegion!=null);
        tripoInputBoost.setEnabled(!busy&&!managed&&learned);tripoInputBoost.setVisibility(learned?View.VISIBLE:View.GONE);adaptiveMesh.setEnabled(!busy&&!managed&&(single||fusion360));adaptiveMesh.setVisibility(single||fusion360?View.VISIBLE:View.GONE);textureQuality.setEnabled(!busy&&!managed&&learned);fineDetail.setEnabled(!busy&&!managed&&(single||fusion360));maximumPower.setEnabled(!busy&&!managed&&(single||fusion360));maximumPower.setVisibility(single||fusion360?View.VISIBLE:View.GONE);
        photoFidelity.setEnabled(!busy&&!managed&&single);photoFidelityLabel.setVisibility(single?View.VISIBLE:View.GONE);photoFidelity.setVisibility(single?View.VISIBLE:View.GONE);fineDetail.setVisibility(single||fusion360?View.VISIBLE:View.GONE);photoCheck.setEnabled(!busy&&!managed);
        tolerance.setEnabled(!busy&&!managed);quality.setEnabled(!busy&&!managed);shape.setEnabled(!busy&&!managed&&!multiple);shape.setVisibility(multiple||single?View.GONE:View.VISIBLE);
        ai.setEnabled(!busy&&!managed);engine.setEnabled(!busy&&!managed&&!fusion360);engine.setVisibility(fusion360?View.GONE:View.VISIBLE);fourViews.setEnabled(!busy&&!managed&&!learned&&!fusion360);fourViews.setVisibility(single||fusion360?View.GONE:View.VISIBLE);progress.setVisibility(busy?View.VISIBLE:View.GONE);updateDepthLabel();
        projectName.setEnabled(!busy&&!managed);compare.setEnabled(!busy&&!managed&&multiple);compare.setVisibility(multiple?View.VISIBLE:View.GONE);smoothing.setEnabled(!busy&&!managed&&learned);smoothing.setVisibility(learned?View.VISIBLE:View.GONE);
    }
    private void updatePowerHint(){
        int requested=quality.getSelectedItemPosition();
        int safe=isMcp()?requested:TripoComputePolicy.safeQuality(this,requested);
        String label=safe==0?"Rapide":safe==1?"Équilibré":"Précis";
        String texture="";
        if(engine.getSelectedItemPosition()!=1 && textureQuality!=null){
            int index=textureQuality.getSelectedItemPosition();
            int cell=new int[]{512,768,1024}[Math.max(0,index)];
            if(safe==0)cell=512;
            if(safe==1&&safe!=requested)cell=Math.min(768,cell);
            texture=" · texture "+new TripoQualityOptions(cell,1,true).effectiveTextureCell()+" px par face";
        }
        powerHint.setText((requested!=safe?"Protection mémoire, chaleur ou batterie · ":"")
                +label+texture+"\n"+TripoComputePolicy.threads(this)+" threads CPU · import jusqu’à "+photoLimit()+" px");
    }

    /** Decode only the pixels needed for a thumbnail, never the full HD source on the UI thread. */
    private void showPreview(File file,int slot){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(file.getPath(),options);
        if(options.outWidth<1||options.outHeight<1)return;
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>640)
            options.inSampleSize*=2;
        Bitmap thumbnail=BitmapFactory.decodeFile(file.getPath(),options);
        if(thumbnail!=null)ui(()->previews[slot].setImageBitmap(thumbnail));
    }

    private void reviewPhotos(List<Uri> uris){
        if(uris==null||uris.isEmpty()||isMcp())return;
        if(uris.size()!=4||new HashSet<>(uris).size()!=4){
            message("Choisis quatre photos différentes. Tes photos actuelles sont conservées.");
            return;
        }
        message("Préparation des quatre aperçus…");
        work(()->{
            Bitmap[] thumbs=new Bitmap[4];
            boolean ready=false;
            try{
                for(int i=0;i<4;i++){
                    checkpoint();
                    thumbs[i]=OfflineImageImporter.decode(getContentResolver(),uris.get(i),384);
                }
                checkpoint();
                ready=true;
                message("Vérifie l’ordre des vues avant de remplacer les photos.");
                runOnUiThread(()->PhotoOrderDialog.show(this,VIEWS,uris,thumbs,this::importPhotos));
            }finally{
                if(!ready)for(Bitmap b:thumbs)if(b!=null)b.recycle();
            }
        });
    }

    private void importPhotos(List<Uri> ordered){
        work(()->{
            OfflinePhotoSet set=photoSet();
            set.recover();
            try{
                for(int i=0;i<4;i++){
                    checkpoint();
                    message("Import "+(i+1)+" / 4 · "+VIEWS[i]);
                    Bitmap photo=OfflineImageImporter.decode(getContentResolver(),ordered.get(i),inputLimit);
                    try{saveBitmap(photo,set.incoming(i));}finally{photo.recycle();}
                }
                checkpoint();
                set.commit();
            }finally{set.recover();}
            for(int i=0;i<4;i++)invalidatePhoto(i);
            message("Quatre photos prêtes. Tu peux comparer les silhouettes ou générer le modèle.");
        });
    }

    private void saveBitmap(Bitmap bitmap,File target)throws IOException{
        File part=new File(target.getPath()+".part");try{
            try(FileOutputStream out=new FileOutputStream(part)){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Image locale non enregistrée.");out.getFD().sync();}
            checkpoint();if(!part.renameTo(target))throw new IOException("Image locale non enregistrée.");
        }finally{part.delete();}
    }
    private void saveImage(Bitmap bitmap,int slot)throws IOException{
        saveBitmap(bitmap,source(slot));
        invalidatePhoto(slot);
    }
    private void invalidatePhoto(int slot){
        if(slot==0){new File(getFilesDir(),"offline-workshop-detail-depth.bin").delete();prefs().edit().remove("detailRegion").remove("detailCutoutKey").putBoolean("assistDetail",false).apply();ui(()->{detailRegion=null;assistDetail.setChecked(false);});}
        cutout(slot).delete();depthCache(slot).delete();TripoSREngine.clearDetailedCache(learnedCache(slot));learnedCache(slot).delete();new File(learnedCache(slot).getPath()+".key").delete();for(int side:new int[]{64,88,112}){new File(learnedCache(slot).getPath()+".field-"+side).delete();new File(learnedCache(slot).getPath()+".field-"+side+"-rgb").delete();}prefs().edit().remove(key("cutoutKey",slot)).remove(key("depthKey",slot)).apply();
        showPreview(source(slot),slot);
    }
    private File prepareCutout(int tolerance,boolean useAi)throws Exception{return prepareCutout(0,tolerance,useAi);}
    private File prepareCutout(int slot,int tolerance,boolean useAi)throws Exception{
        String cache="v3-soft-alpha:"+inputLimit+":"+source(slot).lastModified()+":"+source(slot).length()+":"+tolerance+":"+useAi;
        if(cutout(slot).isFile()&&cache.equals(prefs().getString(key("cutoutKey",slot),"")))return cutout(slot);
        checkpoint();Bitmap bitmap=BitmapFactory.decodeFile(source(slot).getAbsolutePath());
        if(bitmap==null)throw new IOException("Photo "+VIEWS[slot]+" illisible.");
        if(inputLimit==1024&&Math.max(bitmap.getWidth(),bitmap.getHeight())>1024){int max=Math.max(bitmap.getWidth(),bitmap.getHeight());Bitmap scaled=Bitmap.createScaledBitmap(bitmap,Math.max(3,bitmap.getWidth()*1024/max),Math.max(3,bitmap.getHeight()*1024/max),true);if(scaled!=bitmap){bitmap.recycle();bitmap=scaled;}}

        try{
            try(OfflineImageVolume.Prepared prepared=LocalImagePreparation.prepare(this,bitmap,tolerance,useAi,new TripoSREngine.Progress(){
                public void update(String value){message(VIEWS[slot]+" : "+value);}public void check(){checkpoint();}
            })){
                saveBitmap(prepared.bitmap,cutout(slot));
                prefs().edit().putString(key("cutoutKey",slot),cache).putString(key("cutoutMethod",slot),prepared.method).apply();
            }
        }finally{bitmap.recycle();}
        return cutout(slot);
    }
    private static boolean hasTransparency(Bitmap bitmap){
        return OfflineImageVolume.hasUsefulTransparency(bitmap);
    }
    private void compareSilhouettes(){
        if(busy)return;
        for(int slot=0;slot<4;slot++)if(!source(slot).isFile()){message("Ajoute la vue "+VIEWS[slot]+" pour comparer les silhouettes.");return;}
        int t=tolerance.getProgress()+8;boolean useAi=ai.isChecked();
        message("Comparaison locale des quatre silhouettes…");
        work(()->{
            Bitmap[] images=new Bitmap[4];
            try{
                for(int slot=0;slot<4;slot++){checkpoint();File ready=prepareCutout(slot,t,useAi);images[slot]=BitmapFactory.decodeFile(ready.getAbsolutePath());}
                FourViewCalibration calibration=TripoSRFourViewVolume.calibrate(images);checkpoint();
                int size=96;boolean[][] masks=new boolean[4][];for(int v=0;v<4;v++)masks[v]=calibration.alignedMask(v,size,size);
                int[] colours=new int[size*size*2];
                for(int pair=0;pair<2;pair++)for(int y=0;y<size;y++)for(int x=0;x<size;x++){
                    boolean a=masks[pair*2][y*size+x],b=masks[pair*2+1][y*size+size-1-x];
                    colours[y*size*2+pair*size+x]=a&&b?0xff2db780:a?0xfff46ca0:b?0xff64a7ff:0xff18202e;
                }
                Bitmap overlay=Bitmap.createBitmap(colours,size*2,size,Bitmap.Config.ARGB_8888);
                String agreement="Face / dos : "+Math.round(calibration.frontAgreement*100)+" % · profils : "+Math.round(calibration.profileAgreement*100)+" %";
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()){overlay.recycle();return;}
                    LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);int pad=(int)(16*getResources().getDisplayMetrics().density);content.setPadding(pad,pad,pad,pad);
                    text(content,agreement,16);text(content,"À gauche : face/dos. À droite : profils. Vert : contours communs ; rose et bleu : écarts. Vérifie la même pose, l’objet entier et le sens des profils. Cet accord de silhouettes ne mesure pas la fidélité 3D.",14);
                    ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setImageBitmap(overlay);content.addView(image,new LinearLayout.LayoutParams(-1,pad*12));
                    var dialog=new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Comparaison avant calcul IA").setView(content).setPositiveButton("Fermer",null).create();dialog.setOnDismissListener(d->overlay.recycle());dialog.show();
                });
                message(agreement+(Math.min(calibration.frontAgreement,calibration.profileAgreement)<.65f?" · Écarts importants : vérifie les photos avant de lancer l’IA.":" · Comparaison disponible sans lancer le calcul."));
            }finally{for(Bitmap image:images)if(image!=null)image.recycle();}
        });
    }
    /** Optional, on-device Android face detection; manual selection remains available. */
    private void detectFaceDetail(){
        if(busy||!source().isFile())return;
        int t=tolerance.getProgress()+8;boolean useAi=ai.isChecked();
        work(()->{
            File ready=prepareCutout(t,useAi);checkpoint();
            Bitmap image=BitmapFactory.decodeFile(ready.getPath());
            if(image==null)throw new IOException("Image préparée illisible.");
            TripoDetailRegion detected;
            try{detected=TripoFaceLocator.locate(image);}finally{image.recycle();}
            checkpoint();
            if(detected==null){
                message("Visage frontal non reconnu localement. Utilise Sync Zoom pour placer le cadre manuellement.");
                return;
            }
            String selectedKey=prefs().getString(key("cutoutKey",0),"");
            ui(()->{
                if(isFinishing())return;
                detailRegion=detected;
                prefs().edit().putString("detailRegion",detected.json().toString())
                        .putString("detailCutoutKey",selectedKey).putBoolean("assistDetail",true).apply();
                faceRelief.setChecked(true);prefs().edit().putBoolean("faceRelief",true).apply();
                assistDetail.setChecked(true);quality.setSelection(2);textureQuality.setSelection(2);
                fineDetail.setChecked(true);photoFidelity.setProgress(100);buttons();
                status.setText(headCompletion.isChecked()&&detailStrength.getProgress()>0
                        ?"Visage détecté. Les profils et les oreilles cachées seront estimés. Vérifie le cadre avant de générer."
                        :"Visage trouvé sur le téléphone. Vérifie le cadre avec Sync Zoom, puis lance Sync 3D.");
            });
        });
    }
    private android.app.Dialog detailDialog;
    private void selectDetail(){
        if(busy||!source().isFile())return;
        int t=tolerance.getProgress()+8;boolean useAi=ai.isChecked();
        work(()->{
            File ready=prepareCutout(t,useAi);checkpoint();Bitmap image=BitmapFactory.decodeFile(ready.getPath());if(image==null)throw new IOException("Détourage illisible.");
            String selectedKey=prefs().getString(key("cutoutKey",0),"");
            TripoDetailRegion saved=selectedKey.equals(prefs().getString("detailCutoutKey",""))?detailRegion:null;
            TripoDetailRegion suggested;
            try {
                suggested=saved!=null?saved:TripoFaceLocator.locate(image);
                checkpoint();
            } catch(RuntimeException|Error e){image.recycle();throw e;}
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()){image.recycle();return;}
                detailDialog=TripoDetailEditor.show(this,image,suggested,worker,(region,isFace)->{
                    detailRegion=region;
                    faceRelief.setChecked(isFace);
                    prefs().edit().putString("detailRegion",region.json().toString())
                            .putBoolean("faceRelief",isFace).putString("detailCutoutKey",selectedKey)
                            .putBoolean("assistDetail",true).apply();
                    quality.setSelection(2);textureQuality.setSelection(2);fineDetail.setChecked(true);
                    photoFidelity.setProgress(100);assistDetail.setChecked(true);buttons();
                    status.setText(isFace
                            ?"Visage cadré. Les repères seront vérifiés pendant la génération."
                            :"Détail cadré. Appuie sur Générer sur ce téléphone.");
                });
            });
        });
    }
    private void diagnosePhotos(){
        int limit=engine.getSelectedItemPosition()==2?1:(fourViews.isChecked()?4:1);
        work(()->{
            StringBuilder report=new StringBuilder("Diagnostic des images sources\n");
            for(int slot=0;slot<limit;slot++){
                checkpoint();report.append("\n").append(VIEWS[slot]).append(" : ");
                if(!source(slot).isFile()){report.append("image manquante\n");continue;}
                Bitmap bitmap=BitmapFactory.decodeFile(source(slot).getPath());
                if(bitmap==null){report.append("image illisible\n");continue;}
                try{report.append(InputPhotoDiagnostics.inspect(bitmap)).append("\n");}finally{bitmap.recycle();}
            }
            report.append("\nCes indications ne garantissent pas la fidélité 3D. Vérifie la même pose et le sujet entier sur chaque vue.");
            message(report.toString());
            ui(()->details("Diagnostic des photos",report.toString()));
        });
    }
    private void inspectCutout(){
        int t=tolerance.getProgress()+8,limit=fourViews.isChecked()?4:1;boolean useAi=ai.isChecked();
        message("Vérification locale des détourages…");work(()->{
            for(int slot=0;slot<limit;slot++)if(source(slot).isFile()) {
                checkpoint();message(VIEWS[slot]+" : vérification du détourage…");File ready=prepareCutout(slot,t,useAi);checkpoint();final int index=slot;
                showPreview(ready,index);
            }
            message("Détourages conservés sur le téléphone. Vérifie les contours et la même pose sur les quatre vues. Changer la profondeur ou le détail réutilise les résultats.");
        });
    }
    private OfflineDepthField prepareDepth(Bitmap bitmap)throws Exception{return prepareDepth(bitmap,0);}
    private OfflineDepthField prepareDepth(Bitmap bitmap,int slot)throws Exception{
        String cache="depth-v1:"+prefs().getString(key("cutoutKey",slot),"");
        if(depthCache(slot).isFile()&&cache.equals(prefs().getString(key("depthKey",slot),""))){
            try{return OfflineDepthField.read(depthCache(slot));}catch(IOException e){depthCache(slot).delete();}
        }
        message(VIEWS[slot]+" : profondeur IA embarquée : calcul CPU local sur deux threads…");checkpoint();
        float[] samples=new float[128*128];
        try(NeuralDepthEngine engine=new NeuralDepthEngine(this,2,false)){
            checkpoint();NeuralDepthEngine.DepthMap map=engine.estimate(bitmap);
            for(int y=0;y<128;y++)for(int x=0;x<128;x++)samples[y*128+x]=map.sample(x/127f,y/127f);
        }
        checkpoint();OfflineDepthField field=new OfflineDepthField(samples,128,128);File part=new File(depthCache(slot).getPath()+".part");
        try{field.write(part);checkpoint();if(!part.renameTo(depthCache(slot)))throw new IOException("Profondeur locale non enregistrée.");
            prefs().edit().putString(key("depthKey",slot),cache).apply();return field;
        }finally{part.delete();}
    }
    private void importImage(Uri uri){if(uri==null)return;final int slot=selectedSlot;message("Lecture de l’image HD et correction de l’orientation…");final int limit=(fusion360||engine.getSelectedItemPosition()==2)?TripoComputePolicy.imageLimit():1024;work(()->{
        Bitmap bitmap=OfflineImageImporter.decode(getContentResolver(),uri,limit);try{saveImage(bitmap,slot);}finally{bitmap.recycle();}message("Orientation corrigée. Image copiée sur le téléphone ; prête hors connexion.");
    });}
    private void rotateImage(){rotateImage(0);}
    private void rotateImage(int slot){work(()->{Bitmap bitmap=BitmapFactory.decodeFile(source(slot).getAbsolutePath());if(bitmap==null)throw new IOException("Image illisible.");Bitmap turned=null;
        try{Matrix matrix=new Matrix();matrix.postRotate(90);turned=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),matrix,true);saveImage(turned,slot);}finally{if(turned!=null&&turned!=bitmap)turned.recycle();bitmap.recycle();}
    });}
    private void mirrorImage(int slot){work(()->{
        Bitmap bitmap=BitmapFactory.decodeFile(source(slot).getAbsolutePath());if(bitmap==null)throw new IOException("Image illisible.");Bitmap mirrored=null;
        try{Matrix m=new Matrix();m.setScale(-1,1);mirrored=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),m,true);saveImage(mirrored,slot);}
        finally{if(mirrored!=null&&mirrored!=bitmap)mirrored.recycle();bitmap.recycle();}
    });}
    private void clearDerivedCaches(){
        if(busy)return;
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Sync Cache · Libérer les calculs ?")
            .setMessage("Les quatre photos, les modèles GLB et les poids IA restent conservés. Le prochain calcul IA sera plus long.")
            .setPositiveButton("Libérer",(dialog,which)->work(()->{
                new File(getFilesDir(),"offline-workshop-detail-depth.bin").delete();new File(getFilesDir(),"offline-workshop-detail-depth.bin.key").delete();
                for(int slot=0;slot<4;slot++){
                    depthCache(slot).delete();TripoSREngine.clearDetailedCache(learnedCache(slot));learnedCache(slot).delete();new File(learnedCache(slot).getPath()+".key").delete();
                    for(int side:new int[]{64,88,112}){new File(learnedCache(slot).getPath()+".field-"+side).delete();new File(learnedCache(slot).getPath()+".field-"+side+"-rgb").delete();}
                }message("Calculs en cache libérés. Photos et GLB conservés.");
            })).setNegativeButton("Annuler",null).show();
    }
    private void generate(){
        if(busy || isDestroyed() || isFinishing())return;
        if(!isMcp()&&ManualGlbService.active()){status.setText("Une génération arrière-plan est déjà en cours.");return;}
        int requested=quality.getSelectedItemPosition();
        int selected=isMcp()?requested:TripoComputePolicy.safeQuality(this,requested);
        int kind=shape.getSelectedItemPosition(),t=tolerance.getProgress()+8;boolean single=engine.getSelectedItemPosition()==2,learned=engine.getSelectedItemPosition()!=1,multiple=!single&&fourViews.isChecked(),useAi=ai.isChecked(),useDepth=!learned&&depthAi.isChecked()&&(multiple||kind!=2);float profileScale=.65f+depth.getProgress()*.007f;float thickness=.025f+depth.getProgress()*.0035f;
        boolean smooth=smoothing.isChecked();final boolean useFusionDepth=fusion360&&fusionDepth.isChecked();final boolean boostInput=learned&&(isMcp()||tripoInputBoost.isChecked());
        final TripoDetailRegion requestedRegion=single&&assistDetail.isChecked()?detailRegion:null;final float requestedStrength=detailStrength.getProgress()/100f;
        final boolean fitFace=requestedRegion!=null&&requestedStrength>0&&faceRelief.isChecked()&&!isMcp();
        final boolean completeHead=fitFace&&headCompletion.isChecked();
        int texture=isMcp()?1024:new int[]{512,768,1024}[textureQuality.getSelectedItemPosition()];
        if(!isMcp()&&selected==0)texture=Math.min(texture,512);
        if(!isMcp()&&selected==1&&selected!=requested)texture=Math.min(texture,768);
        TripoQualityOptions finishOptions=new TripoQualityOptions(texture,
                isMcp()?1:photoFidelity.getProgress()/100f,isMcp()||fineDetail.isChecked(),
                selected==2&&(single||fusion360)&&TripoComputePolicy.maximumPower(this,maximumPower.isChecked()),
                (single&&isMcp())||((single||fusion360)&&selected!=0&&adaptiveMesh.isChecked()));
        DiagnosticLog.record("INFO","TripoSR : préparation locale de l’image "+(boostInput?"renforcée (détails fins)":"originale"));
        DiagnosticLog.record("INFO","Reconstruction : "+(single?"TripoSR 1 image":learned?"TripoSR 4 images":"Silhouettes")+" · détail "+selected+" · texture demandée "+finishOptions.textureCell+" / effective "+finishOptions.effectiveTextureCell()+" · budget "+finishOptions.triangleBudget()+" · "+TripoComputePolicy.summary(this));
        String project=projectName.getText().toString().trim();if(project.length()>80)project=project.substring(0,80);final String savedProject=project;
        saveWorkshopSettings();
        if(learned&&!single&&!multiple){status.setText("Sync Volume utilise les quatre vues. Ajoute face, dos et les deux profils.");return;}
        if(multiple)for(int slot=0;slot<4;slot++)if(!source(slot).isFile()){status.setText("Ajoute la vue "+VIEWS[slot]+" avant de générer.");return;}
        if(!isMcp()&&ManualGlbService.enabled(this)){
            try{
                org.json.JSONObject cfg=new org.json.JSONObject()
                    .put("requested",requested).put("selected",selected).put("kind",kind).put("t",t)
                    .put("single",single).put("learned",learned).put("multiple",multiple)
                    .put("useAi",useAi).put("useDepth",useDepth).put("fusion360",fusion360)
                    .put("smooth",smooth).put("useFusionDepth",useFusionDepth).put("boostInput",boostInput)
                    .put("fitFace",fitFace).put("completeHead",completeHead)
                    .put("profileScale",profileScale).put("thickness",thickness).put("requestedStrength",requestedStrength)
                    .put("requestedRegion",requestedRegion==null?org.json.JSONObject.NULL:requestedRegion.json())
                    .put("texture",finishOptions.textureCell).put("photoWeight",finishOptions.photoWeight)
                    .put("fineDetail",finishOptions.preserveFineDetail).put("maximumPower",finishOptions.maximumPower)
                    .put("adaptiveMeshing",finishOptions.adaptiveMeshing).put("project",savedProject).put("inputLimit",photoLimit());
                File[] photos=new File[multiple?4:1],cutouts=new File[photos.length];
                for(int i=0;i<photos.length;i++){photos[i]=source(i);cutouts[i]=cutout(i);}
                ManualGlbService.submit(this,cfg,photos,cutouts,prefs());
                status.setText("Calcul arrière-plan lancé. Tu peux quitter l’atelier.");
                refreshBackground();
            }catch(Exception e){status.setText(e.getMessage()==null?"Démarrage arrière-plan impossible.":e.getMessage());}
            return;
        }
        if(isMcp())mcpGenerating=true;
        message(isMcp()?"Commande ChatGPT : création du modèle avec le moteur local…":"Création du volume local…");work(()->{
            long started=android.os.SystemClock.elapsedRealtime();
            Bitmap[] bitmaps=new Bitmap[multiple?4:1];Bitmap[] inferenceBitmaps=new Bitmap[bitmaps.length];OfflineImageVolume.Result result=null;
            TripoDetailRegion appliedRegion=null;
            String id=UUID.randomUUID().toString().replace("-","");File output=model(id),part=new File(output.getPath()+".part");
            try{
                OfflineDepthField[] fields=(useDepth||useFusionDepth)?new OfflineDepthField[bitmaps.length]:null;
                for(int slot=0;slot<bitmaps.length;slot++) {
                    checkpoint();message(VIEWS[slot]+" · "+(slot+1)+" / "+bitmaps.length);
                    File ready=prepareCutout(slot,t,useAi);checkpoint();
                    BitmapFactory.Options read=new BitmapFactory.Options();
                    if(selected==0&&!learned){
                        read.inJustDecodeBounds=true;
                        BitmapFactory.decodeFile(ready.getPath(),read);
                        read.inJustDecodeBounds=false;read.inSampleSize=1;
                        while(Math.max(read.outWidth,read.outHeight)/read.inSampleSize>1024)read.inSampleSize*=2;
                    }
                    bitmaps[slot]=BitmapFactory.decodeFile(ready.getAbsolutePath(),read);
                    if(bitmaps[slot]==null)throw new IOException("Détourage "+VIEWS[slot]+" illisible.");
                    if(fields!=null){
                        try{fields[slot]=prepareDepth(bitmaps[slot],slot);}
                        catch(Exception error){
                            checkpoint();if(!useFusionDepth)throw error;
                            DiagnosticLog.record("ERREUR","Depth Anything V2 multivue indisponible",error);
                            fields=null;message("Profondeur IA indisponible sur cette vue : fusion sans relief supplémentaire.");
                        }
                    }checkpoint();
                }
                TripoDetailRegion boostRegion=single&&requestedRegion!=null
                        &&prefs().getString("detailCutoutKey","").equals(prefs().getString(key("cutoutKey",0),""))
                        ?requestedRegion:null;
                for(int slot=0;slot<bitmaps.length;slot++){
                    checkpoint();
                    if(boostInput){
                        message(VIEWS[slot]+" · renforcement local des contours avant le calcul…");
                        inferenceBitmaps[slot]=TripoInputDetailBoost.enhance(bitmaps[slot],single?boostRegion:null,.8f);
                    }else inferenceBitmaps[slot]=bitmaps[slot];
                }
                String boostCacheTag=TripoInputDetailBoost.cacheTag(boostInput,boostRegion);
                if(single){
                    int neuralDetail=finishOptions.neuralResolution(selected);
                    TripoSRRefinedField learnedField=TripoSREngine.reconstructSingleDetailed(this,inferenceBitmaps[0],learnedCache(0),TripoSREngine.CACHE_VERSION+":"+prefs().getString(key("cutoutKey",0),"")+boostCacheTag,neuralDetail,new TripoSREngine.Progress(){
                        public void update(String value){message(value);}public void check(){checkpoint();}
                    });checkpoint();message("Maillage détaillé et texture photo sur les surfaces visibles…");
                    OfflineDepthField detailDepth=null;
                    if(requestedRegion!=null){
                        if(prefs().getString("detailCutoutKey","").equals(prefs().getString(key("cutoutKey",0),""))){
                            appliedRegion=requestedRegion;
                            if(requestedStrength>0)detailDepth=TripoDetailDepth.estimate(this,bitmaps[0],appliedRegion,new File(getFilesDir(),"offline-workshop-detail-depth.bin"),prefs().getString(key("cutoutKey",0),""),new TripoSREngine.Progress(){public void update(String value){message(value);}public void check(){checkpoint();}});
                        }else message("Le détourage a changé : sélectionne à nouveau le gros plan. Génération Sync 3D standard pour cette image.");
                    }
                    TripoFaceRelief face=fitFace&&detailDepth!=null
                            ?TripoFaceLandmarks.optional(this,bitmaps[0],appliedRegion,new TripoSREngine.Progress(){
                                public void update(String value){message(value);}
                                public void check(){checkpoint();}
                            }):null;
                    checkpoint();message("Affinage du détail et texture dédiée…");
                    result=TripoSRSingleViewVolume.buildDetailed(learnedField,bitmaps[0],smooth,finishOptions,
                            appliedRegion,detailDepth,requestedStrength,face,completeHead&&face!=null);
                }else if(learned){
                    File[] caches=new File[4];String[] keys=new String[4];for(int slot=0;slot<4;slot++){caches[slot]=learnedCache(slot);keys[slot]=TripoSREngine.CACHE_VERSION+":"+prefs().getString(key("cutoutKey",slot),"")+boostCacheTag;}
                    int neuralDetail=new int[]{64,88,112}[selected];
                    TripoSRField[] learnedFields=TripoSREngine.reconstruct(this,inferenceBitmaps,caches,keys,neuralDetail,new TripoSREngine.Progress(){
                        public void update(String value){message(value);}public void check(){checkpoint();}
                    });checkpoint();message((fusion360?"Sync Fusion":"Sync Volume")+" · maillage texturé HD…");
                    int meshResolution=fusion360?finishOptions.fusionResolution(selected):neuralDetail;
                    result=fusion360?TripoSRFourViewVolume.buildFusion(bitmaps,learnedFields,meshResolution,profileScale,smooth,finishOptions,useFusionDepth?fields:null):
                        TripoSRFourViewVolume.build(bitmaps,learnedFields,neuralDetail,profileScale,smooth,finishOptions);
                }else{
                message("Construction locale du maillage et des textures…");
                result=multiple?OfflineFourViewVolume.build(bitmaps,new int[]{64,88,112}[selected],profileScale,fields)
                    :OfflineImageVolume.buildPrepared(bitmaps[0],new int[]{80,112,144}[selected],thickness,kind,prefs().getString("cutoutMethod","Détourage local"),useDepth?fields[0]:null);
                }checkpoint();
                if(!output.getParentFile().isDirectory()&&!output.getParentFile().mkdirs())throw new IOException("Stockage du modèle indisponible.");
                org.json.JSONObject provenance=new org.json.JSONObject().put("appVersion",UpdateManager.currentVersion(this))
                    .put("reconstructionMode",fusion360?"tripo-fusion-360":single?"single-image":multiple?"four-view":"silhouette-single").put("hiddenSurfacesEstimated",single||fusion360)
                    .put("engine",learned?"TripoSR":multiple?"Silhouettes":"Volume local").put("method",result.method)
                    .put("projectName",savedProject).put("localOnly",true).put("inputViews",bitmaps.length)
                    .put("fusion360",fusion360).put("fusionSilhouetteAnchor","signed-contour-v2").put("fusionDepthRequested",useFusionDepth).put("fusionDepthUsed",useFusionDepth&&fields!=null).put("textureMode",single?"visible-photo-neural-hidden":"existing").put("localTripoInputBoost",boostInput).put("adaptiveMeshing",finishOptions.adaptiveMeshing).put("tripoInputBoostRevision",boostInput?TripoInputDetailBoost.CACHE_REVISION:"disabled").put("detail",selected).put("smoothing",learned&&smooth).put("profileScale",multiple?profileScale:1f).put("generatedAt",System.currentTimeMillis());
                checkpoint();
                message("Vérification du maillage et écriture du GLB…");
                MeshQualityReport measurement=MeshQualityReport.inspect(result.mesh);
                String measured=measurement.summary()+" · texture "+result.texture.getWidth()+" × "+result.texture.getHeight()+"\n"+result.method;
                provenance.put("detailRegion",appliedRegion==null?org.json.JSONObject.NULL:appliedRegion.json()).put("detailStrength",requestedStrength).put("computeThreads",TripoComputePolicy.threads(this)).put("qualityReport",measurement.summary()).put("textureWidth",result.texture.getWidth()).put("textureHeight",result.texture.getHeight()).put("photoFidelity",finishOptions.photoWeight).put("fineDetail",finishOptions.preserveFineDetail).put("maximumPower",finishOptions.maximumPower).put("triangleBudget",finishOptions.triangleBudget());
                provenance.put("faceReliefRequested",fitFace)
                        .put("faceReliefUsed",result.method.contains(TripoFaceRelief.METHOD))
                        .put("headCompletionRequested",completeHead)
                        .put("headCompletionUsed",result.method.contains(TripoSRSingleViewVolume.HEAD_METHOD))
                        .put("headColorUsed",result.method.contains(TripoSRSingleViewVolume.COLOR_METHOD))
                        .put("hiddenMaterialUsed",result.method.contains(TripoSRSingleViewVolume.MATERIAL_METHOD))
                        .put("seamsAdjusted",result.method.contains(TripoSRSingleViewVolume.SEAM_METHOD));
                provenance.put("requestedQuality",requested).put("effectiveQuality",selected)
                        .put("preExportMs",android.os.SystemClock.elapsedRealtime()-started);
                ExternalViewerGlbExporter.write(part,result.mesh,result.texture,provenance);
                if(part.length()>64L*1024*1024)throw new IOException("Le modèle dépasse la limite mobile de 64 Mo.");
                checkpoint();if(!part.renameTo(output))throw new IOException("Modèle non enregistré.");
                // Sidecar is optional: a full disk must never invalidate an already saved GLB.
                try(Writer info=new OutputStreamWriter(new FileOutputStream(new File(output.getPath()+".json")),java.nio.charset.StandardCharsets.UTF_8)){info.write(provenance.toString());}catch(IOException ignored){}
                prefs().edit().putString("lastQualityReport",measured).putString("last",id).apply();
                DiagnosticLog.record("OK",measured+" · durée totale "+(android.os.SystemClock.elapsedRealtime()-started)+" ms");
                int triangles=result.mesh.getTriangleCount();
                String notice="";
                if(fitFace&&!result.method.contains(TripoFaceRelief.METHOD))
                    notice="Relief du visage non appliqué. Vérifie le cadrage et la force du détail.\n";
                else if(completeHead&&!result.method.contains(TripoSRSingleViewVolume.HEAD_METHOD))
                    notice="Relief du visage conservé. La forme du crâne est restée inchangée.\n";
                String method=notice+result.method;
                long seconds=(android.os.SystemClock.elapsedRealtime()-started)/1000;
                if(isMcp()){
                    message("Modèle créé sur le téléphone. Synchronisation du GLB avec ChatGPT…");
                    McpBridgeSession.uploadResult(this,mcpCommandId,output);
                    prefs().edit().putBoolean("mcpComplete_"+mcpCommandId,true).apply();
                    mcpGenerating=false;
                }
                ui(()->{lastId=id;status.setText((isMcp()?"Commande ChatGPT terminée • ":"Modèle enregistré • ")+triangles+" triangles • "+String.format(Locale.FRANCE,"%.1f Mo",output.length()/1048576.0)+" • "+seconds+" s\n"+method+"\n"+(isMcp()?"GLB synchronisé avec le MCP et conservé sur le téléphone.":"Ouvre-le ou exporte-le sans connexion."));
                    if(!isMcp()&&!isFinishing()&&getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){
                        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Modèle prêt")
                            .setMessage(triangles+" triangles · "+String.format(Locale.FRANCE,"%.1f Mo",output.length()/1048576.0)
                                +" · "+seconds+" s\n"+method)
                            .setPositiveButton("Sync Vue",(d,w)->openModel(id))
                            .setNeutralButton("Exporter",(d,w)->beginExport(id))
                            .setNegativeButton("Fermer",null).show();
                    }
                });
            }finally{part.delete();for(int i=0;i<bitmaps.length;i++){if(inferenceBitmaps[i]!=null&&inferenceBitmaps[i]!=bitmaps[i])inferenceBitmaps[i].recycle();if(bitmaps[i]!=null)bitmaps[i].recycle();}if(result!=null)result.texture.recycle();}
        });
    }
    private void openModel(String id){if(id.matches("[a-f0-9]{32}")&&model(id).isFile())startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",id));}
    private final ActivityResultLauncher<String[]> retouchPicker=registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),uri->{
                if(uri!=null&&!busy&&!isMcp())retouchOptions(null,uri);
            });

    private void chooseRetouch(){
        if(busy||isMcp())return;
        new androidx.appcompat.app.AlertDialog.Builder(this).setIcon(R.drawable.sync_retouche).setTitle("Sync Retouche")
                .setItems(new String[]{"Mes modèles sur ce téléphone","Choisir un fichier GLB"},(dialog,which)->{
                    if(which==0)gallery(true);
                    else retouchPicker.launch(new String[]{"*/*"});
                }).setNegativeButton("Annuler",null).show();
    }

    private void retouchOptions(File saved,Uri selected){
        if(busy||isFinishing()||isDestroyed()||isMcp())return;
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(20),dp(4),dp(20),dp(8));
        scroll.addView(panel);
        text(panel,"Pour les GLB créés avec Sync Photo (une image). Une nouvelle copie est enregistrée. L’original reste intact.",15);
        TextView amount=text(panel,"Lissage du relief · 90 %",16);
        SeekBar strength=new SeekBar(this);strength.setMax(99);strength.setProgress(89);panel.addView(strength);
        strength.setContentDescription("Force du lissage de 1 à 100 %");
        strength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int value,boolean user){amount.setText("Lissage du relief · "+(value+1)+" %");}
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });
        CheckBox face=new CheckBox(this);
        face.setText("Affiner le visage du gros plan intégré");panel.addView(face);
        text(panel,"Uniquement si le GLB contient un gros plan et si les repères du visage sont confirmés. Le casque et les cheveux sont conservés.",14);
        CheckBox profiles=new CheckBox(this);
        profiles.setText("Côtés et dos");
        profiles.setChecked(true);
        panel.addView(profiles);
        text(panel,"Harmonise les textures latérales et arrière. Si le GLB contient déjà un visage confirmé, ajuste aussi le crâne et la nuque. Décoche pour garder les textures des côtés.",14);
        CheckBox photo=new CheckBox(this);
        photo.setText("Recaler la photo de face de l’atelier");panel.addView(photo);
        boolean available=source().isFile();photo.setEnabled(available);
        text(panel,available?"À activer seulement si la photo ci-dessous est bien celle du modèle. La texture des zones visibles sera recalculée."
                :"Pour corriger un motif déformé, importe d’abord la photo d’origine dans l’atelier puis reviens ici.",14);
        if(available){
            BitmapFactory.Options options=new BitmapFactory.Options(); options.inSampleSize=8;
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImageBitmap(BitmapFactory.decodeFile(source().getPath(),options));
            image.setContentDescription("Photo actuellement sélectionnée dans l’atelier");
            panel.addView(image,new LinearLayout.LayoutParams(-1,dp(100)));
        }
        new androidx.appcompat.app.AlertDialog.Builder(this).setIcon(R.drawable.sync_retouche).setTitle("Sync Retouche · Copie").setView(scroll)
                .setPositiveButton("Créer la copie",(dialog,which)->retouch(saved,selected,
                        (strength.getProgress()+1)/100f,face.isChecked(),photo.isChecked(),profiles.isChecked()))
                .setNegativeButton("Annuler",null).show();
    }

    private void retouch(File saved,Uri selected,float strength,boolean face,boolean usePhoto,boolean profiles){
        if(busy||isMcp())return;
        final boolean useAi=ai.isChecked();
        final int threshold=tolerance.getProgress()+8;
        work(()->{
            String id=UUID.randomUUID().toString().replace("-","");
            File output=model(id),part=new File(output.getPath()+".part");
            File imported=null;Bitmap bitmap=null;
            try{
                if(!output.getParentFile().isDirectory()&&!output.getParentFile().mkdirs())
                    throw new IOException("Dossier des modèles indisponible.");
                if(selected!=null){
                    message("Copie temporaire du GLB…");
                    imported=File.createTempFile("retouche-",".glb",getCacheDir());
                    try(InputStream in=getContentResolver().openInputStream(selected);OutputStream out=new FileOutputStream(imported)){
                        if(in==null)throw new IOException("Impossible de lire ce GLB.");
                        byte[] buffer=new byte[65536];int total=0;
                        for(int n;(n=in.read(buffer))!=-1;){
                            checkpoint();total+=n;
                            if(total>TripoLocalGlb.MAX_BYTES)throw new IOException("Choisis un GLB de 64 Mio maximum.");
                            out.write(buffer,0,n);
                        }
                    }
                }
                if(usePhoto){
                    File cut=prepareCutout(threshold,useAi);
                    bitmap=BitmapFactory.decodeFile(cut.getPath());
                    if(bitmap==null)throw new IOException("Photo de l’atelier illisible.");
                }
                org.json.JSONObject info=TripoGlbRetouch.write(this,imported==null?saved:imported,part,bitmap,face,profiles,strength,
                        new TripoSREngine.Progress(){
                            public void update(String value){message(value);}
                            public void check(){checkpoint();}
                        });
                checkpoint();
                if(output.exists()||!part.renameTo(output))throw new IOException("La copie n’a pas pu être enregistrée.");
                try(Writer meta=new OutputStreamWriter(new FileOutputStream(output.getPath()+".json"),java.nio.charset.StandardCharsets.UTF_8)){
                    meta.write(info.toString());
                }catch(IOException ignored){}
                String summary=info.getString("method")+"\n"+info.getString("qualityReport");
                prefs().edit().putString("lastQualityReport",summary).putString("last",id).apply();
                ui(()->{
                    lastId=id;status.setText("Copie enregistrée · "+summary);
                    if(!isFinishing())new androidx.appcompat.app.AlertDialog.Builder(this)
                            .setTitle("Copie enregistrée").setMessage(summary)
                            .setPositiveButton("Sync Vue",(dialog,which)->openModel(id))
                            .setNegativeButton("Fermer",null).show();
                });
            }finally{
                if(imported!=null)imported.delete();
                if(bitmap!=null)bitmap.recycle();
                part.delete();
            }
        });
    }

    private void gallery(){gallery(false);}
    private void gallery(boolean editing){
        if(busy)return;
        gallery.setEnabled(false);
        worker.execute(()->{
            File folder=new File(getFilesDir(),"cloud_models");
            File[] files=folder.listFiles((d,n)->n.matches("[a-f0-9]{32}\\.glb"));
            if(files==null||files.length==0){
                ui(()->{gallery.setEnabled(!busy);status.setText("Aucun modèle conservé. Génère ton premier volume local.");});
                return;
            }
            Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
            String[] labels=new String[files.length];
            java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("dd/MM HH:mm",Locale.FRANCE);
            for(int i=0;i<files.length;i++){
                if(Thread.currentThread().isInterrupted())return;
                String name=files[i].getName().substring(0,8);
                try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(files[i].getPath()+".json"),java.nio.charset.StandardCharsets.UTF_8))){
                    String custom=new org.json.JSONObject(in.readLine()).optString("projectName");
                    if(!custom.isEmpty())name=custom;
                }catch(Exception ignored){}
                labels[i]=name+" · "+format.format(new Date(files[i].lastModified()))+" · "
                        +String.format(Locale.FRANCE,"%.1f Mo",files[i].length()/1048576.0);
            }
            ui(()->{
                gallery.setEnabled(!busy);
                if(isFinishing()||busy)return;
                new androidx.appcompat.app.AlertDialog.Builder(this).setIcon(editing?R.drawable.sync_retouche:R.drawable.sync_galerie).setTitle(editing?"Sync Retouche · Choisir un GLB":"Sync Galerie")
                    .setItems(labels,(dialog,index)->{
                        if(editing){retouchOptions(files[index],null);return;}
                        lastId=files[index].getName().substring(0,32);
                        prefs().edit().putString("last",lastId).apply();
                        buttons();openModel(lastId);
                    }).setNegativeButton("Fermer",null).show();
            });
        });
    }
    private void saveWorkshopSettings(){
        if(isMcp())return;
        SharedPreferences.Editor edit=prefs().edit()
                .putString("projectName",projectName.getText().toString().trim())
                .putInt("depth",depth.getProgress()).putInt("tolerance",tolerance.getProgress())
                .putBoolean("smoothing",smoothing.isChecked());
        if(fusion360){
            edit.putInt("fusionQuality",quality.getSelectedItemPosition())
                .putBoolean("fusionAi",ai.isChecked()).putBoolean("fusionDepthSafeV2",fusionDepth.isChecked())
                .putBoolean("fusionBoostSafeV2",tripoInputBoost.isChecked())
                .putInt("fusionTexture",textureQuality.getSelectedItemPosition())
                .putBoolean("fusionFine",fineDetail.isChecked()).putBoolean("fusionAdaptive",adaptiveMesh.isChecked());
        }else{
            edit.putInt("engine",engine.getSelectedItemPosition()).putInt("quality",quality.getSelectedItemPosition())
                .putInt("shape",shape.getSelectedItemPosition()).putBoolean("depthAi",depthAi.isChecked())
                .putBoolean("ai",ai.isChecked()).putBoolean("tripoInputBoost",tripoInputBoost.isChecked())
                .putBoolean("adaptiveMesh",adaptiveMesh.isChecked()).putBoolean("assistDetail",assistDetail.isChecked())
                .putBoolean("faceRelief",faceRelief.isChecked())
                .putBoolean("headCompletion",headCompletion.isChecked())
                .putInt("detailStrength",detailStrength.getProgress()).putInt("textureQuality",textureQuality.getSelectedItemPosition())
                .putInt("photoFidelity",photoFidelity.getProgress()).putBoolean("fineDetail",fineDetail.isChecked());
            if(engine.getSelectedItemPosition()==1)edit.putBoolean("fourViews",fourViews.isChecked());
        }
        edit.apply();
    }
    private final android.os.Handler backgroundUi=new android.os.Handler(android.os.Looper.getMainLooper());
    private String observedBackgroundState="";
    private final Runnable backgroundTick=new Runnable(){
        public void run(){if(!isDestroyed()){refreshBackground();backgroundUi.postDelayed(this,1000);}}
    };
    private void refreshBackground(){
        if(isMcp()||status==null||busy)return;
        String state=ManualGlbService.settings(this).getString("state","");
        boolean active=ManualGlbService.active();
        String message=ManualGlbService.status(this);
        if(active){
            observedBackgroundState="active";
            status.setText("Arrière-plan · "+message);
            generate.setEnabled(false);cancel.setVisibility(View.VISIBLE);cancel.setEnabled(true);
            progress.setVisibility(View.VISIBLE);
        }else if(!state.equals(observedBackgroundState)&&!message.isEmpty()){
            observedBackgroundState=state;
            lastId=prefs().getString("last","");
            buttons();status.setText(message);
        }
    }
    @Override protected void onResume(){
        super.onResume();backgroundUi.removeCallbacks(backgroundTick);backgroundTick.run();
    }
    @Override protected void onPause(){
        backgroundUi.removeCallbacks(backgroundTick);
        saveWorkshopSettings();
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putInt("selectedSlot",selectedSlot);state.putString("pendingExport",pendingExport);super.onSaveInstanceState(state);}
    @Override protected void onDestroy(){
        backgroundUi.removeCallbacks(backgroundTick);
        cancelled=true;
        if(elapsed!=null)elapsed.removeCallbacks(clock);
        if(detailDialog!=null&&detailDialog.isShowing())detailDialog.dismiss();
        worker.shutdownNow();
        super.onDestroy();
    }
}
