package com.chasmet.modeliseur3d.manga;

import android.app.ActivityManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Toast;
import android.widget.VideoView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.chasmet.modeliseur3d.R;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Isolated, single-shot portrait studio. It never writes to the 3D workshop or its history. */
public final class MangaActivity extends AppCompatActivity {
    private static final int[] STAGE_TINTS = {0,0x990c1949,0x4eff733a,0x84ffffff};
    private static final int[] COLORS = {0xffe7eefa,0xff15243b,0xffffdfc9,0xffffffff};
    // No overlapping neural sessions, including when Android replaces this activity.
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final ActivityResultLauncher<String[]> choose = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::importPortrait);
    private final ActivityResultLauncher<String> save = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("video/mp4"), this::copyVideo);
    private PortraitFrame portrait;
    private Button action, playback;
    private VideoView preview;
    private AlertDialog progress;
    private ProgressBar meter;
    private File directory, clip;
    private boolean showingResult, paused, sceneResult;
    private final ActivityResultLauncher<String[]> chooseScene = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::animateScene);

        private final ActivityResultLauncher<String[]> chooseAction = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),this::actionPrompt);
    private boolean actionResult;
    private SyncAction actionEngine(){return new SyncAction(this,cancelled,this::report);}
    private void actionMenu(){
        SyncAction engine=actionEngine();
        if(!engine.supported()){
            message("Sync Action nécessite Android 9 ou supérieur et le moteur 64 bits.");
            return;
        }
        boolean ready=engine.models.ready();
        new AlertDialog.Builder(this).setTitle("Sync Action · Bêta")
            .setMessage("Anime une image carrée avec une consigne. Clip de 33 images, environ 2 secondes. Laisse l’atelier ouvert. Le calcul demande beaucoup de mémoire et peut durer plusieurs minutes.\n\n"
                +(ready?"Modèles installés. Calcul hors ligne.":"Installation unique de 7,1 Go via Hugging Face et GitHub. Wi-Fi conseillé. Prévois 8 Go libres. Ni ton image ni ta consigne ne sont envoyées."))
            .setPositiveButton(ready?"Choisir une image":"Installer les modèles",(d,w)->{
                if(ready) chooseAction.launch(new String[]{"image/png","image/jpeg","image/webp"});
                else work("Installation de Sync Action",300,true,()->{
                    try{engine.models.install();}
                    catch(java.net.UnknownHostException|java.net.SocketTimeoutException e){
                        throw new IOException("Connexion interrompue. Relance l’installation en Wi-Fi.");
                    }
                    return this::actionMenu;
                });
            }).setNegativeButton("Fermer",null)
            .setNeutralButton("Gérer",(d,w)->new AlertDialog.Builder(this)
                .setTitle("Sync Action · Crédits")
                .setMessage("Wan 2.2 · FastVideo FastWan 5B · Green-Sky · UMT5 city96 · TAEHV madebyollin · stable-diffusion.cpp et ggml.\n\nSupprimer les fichiers de ce moteur conserve les autres modèles et tes vidéos.")
                .setPositiveButton("Effacer les modèles",(a,v)->work("Suppression",0,false,()->{
                    engine.models.remove();return ()->message("Modèles de Sync Action supprimés.");
                })).setNegativeButton("Retour",(a,v)->actionMenu()).show()).show();
    }
    private void actionPrompt(Uri uri){
        if(uri==null)return;
        String[] moves={"Coup d’épée","Esquive","Course","Énergie","Personnaliser"};
        String[] texts={
            "The fighter swings the sword down with both hands. A blue arc of light follows the blade. Keep the whole warrior in frame.",
            "The fighter ducks under a fast attack, steps to the side and counterattacks. Wide shot.",
            "The hero runs forward, hair and clothes blowing in the wind. Camera tracks the sprint.",
            "The fighter raises both hands and releases a blazing sphere of fire. Sparks light up the landscape.",""};
        new AlertDialog.Builder(this).setTitle("Sync Action · Mouvement")
            .setItems(moves,(dialog,index)->{
                android.widget.EditText edit=new android.widget.EditText(this);
                edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(480)});
                edit.setHint("Décris le mouvement souhaité");
                edit.setText(texts[index]);edit.setMinLines(3);edit.setMaxLines(6);
                new AlertDialog.Builder(this).setTitle(moves[index]).setView(edit)
                    .setMessage("Tu peux adapter la consigne. L’anglais est conseillé.")
                    .setPositiveButton("Animer",(d,w)->{
                        String prompt=edit.getText().toString().trim();
                        if(prompt.isEmpty()){message("Ajoute une consigne.");actionPrompt(uri);}
                        else animateAction(uri,prompt);
                    }).setNegativeButton("Retour",(d,w)->actionPrompt(uri)).show();
            }).setNegativeButton("Fermer",null).show();
    }
    private void animateAction(Uri uri,String prompt){
        work("Sync Action",35,true,()->{
            ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
            ((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(info);
            if(info.lowMemory||info.totalMem<8000000000L||info.availMem<5000000000L)
                throw new IOException("Mémoire insuffisante. Ferme les autres applications. Sync Action demande au moins 5 Go disponibles et peut en utiliser davantage.");
            if((!directory.mkdirs()&&!directory.isDirectory())||directory.getUsableSpace()<250000000L)
                throw new IOException("Libère au moins 250 Mo.");
            Bitmap source=MangaInput.whole(getApplicationContext(),uri,cancelled);
            List<File> frames=new ArrayList<>();
            try{
                actionEngine().render(directory,source,prompt,image->writeFrame(image,frames));
                checkCancel();
                report("Encodage MP4…",35);
                MangaMp4.encode(clip,frames,16,cancelled);
                return ()->{sceneResult=false;actionResult=true;showResult(true);};
            }finally{ source.recycle(); for(File f:frames)f.delete(); }
        });
    }

    private int intensity=1;

    private MobileScene sceneEngine(){
        return new MobileScene(this,cancelled,this::report);
    }

    private void sceneMenu(){
        MobileScene engine=sceneEngine();
        boolean ready=engine.ready();
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Sync Scène")
            .setMessage("Choisis une image, de préférence carrée, avec son décor. Le moteur imagine la suite sur 17 images en 384 × 384. Les gestes sont libres et le résultat peut varier. Le calcul peut durer plusieurs minutes.\n\n"
                +(ready?"Modèles installés. Calcul hors ligne sur ce téléphone.":"Installe les modèles une fois via Wi-Fi (2,75 Go depuis Hugging Face). Prévois 3 Go libres. Aucune image envoyée.")
                +"\n\nMobileI2V · HUST Vision Lab. Codec LTX-Video · Lightricks, licence spécifique.")
            .setPositiveButton(ready?"Choisir une image":"Installer les modèles",(d,w)->{
                if(ready) new AlertDialog.Builder(this).setTitle("Intensité du mouvement")
                    .setItems(new String[]{"Doux","Normal","Fort · risque de déformation"},(dialog,index)->{
                        intensity=index;
                        chooseScene.launch(new String[]{"image/png","image/jpeg","image/webp"});
                    }).setNegativeButton("Retour",(dialog,index)->sceneMenu()).show();
                else work("Installation de Sync Scène",200,true,()->{
                    try { engine.install(); }
                    catch (java.net.UnknownHostException | java.net.SocketTimeoutException e) {
                        throw new IOException("Connexion interrompue. Relance l’installation en Wi-Fi.");
                    }
                    return this::sceneMenu;
                });
            })
            .setNegativeButton("Fermer",null)
            .setNeutralButton("Gérer", (d,w)->new AlertDialog.Builder(this)
                .setTitle("Modèles de scène")
                .setMessage("https://huggingface.co/hustvl/MobileI2V\nhttps://huggingface.co/Lightricks/LTX-Video\n\nTu peux effacer les modèles et les téléchargements partiels sans toucher à tes projets.")
                .setPositiveButton("Effacer les modèles",(a,v)->work("Suppression",0,false,()->{
                    engine.remove(); return ()->message("Modèles de scène supprimés.");
                })).setNegativeButton("Retour",(a,v)->sceneMenu()).show());
        b.show();
    }

    private void animateScene(Uri uri){
        if(uri==null)return;
        work("Scène hors ligne",32,true,()->{
            ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();
            ((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(info);
            if(info.lowMemory||info.availMem<2600000000L||android.os.Build.VERSION.SDK_INT<23||!android.os.Process.is64Bit())
                throw new IOException("Sync Scène nécessite Android 64 bits et 2,6 Go de mémoire disponible. Ferme les autres applications.");
            if((!directory.mkdirs()&&!directory.isDirectory())||directory.getUsableSpace()<180000000L)
                throw new IOException("Libère au moins 180 Mo.");
            Bitmap source=MangaInput.whole(getApplicationContext(),uri,cancelled);
            List<File> frames=new ArrayList<>();
            try{
                sceneEngine().render(source,new float[]{0.75f,2f,5.5f}[intensity],image->writeFrame(image,frames));
                checkCancel();
                report("Encodage MP4…",32);
                MangaMp4.encode(clip,frames,8,cancelled);
                return ()->{ sceneResult=true; actionResult=false; showResult(true); };
            }finally{
                source.recycle();
                for(File file:frames)file.delete();
            }
        });
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.manga_studio);
        findViewById(R.id.mangaAction).setOnClickListener(v->actionMenu());
        if(state==null){
            String requested=getIntent().getStringExtra("engine");
            if("Sync Scène".equals(requested))sceneMenu();
            if("Sync Action".equals(requested))actionMenu();
        }
        findViewById(R.id.mangaScene).setOnClickListener(v->sceneMenu());
        String session = state == null ? null : state.getString("shot");
        if (session == null || !session.matches("[a-f0-9-]{36}")) session = UUID.randomUUID().toString();
        directory = new File(getCacheDir(), "manga-" + session);
        clip = new File(directory, "shot.mp4");
        portrait = findViewById(R.id.mangaPortrait);
        action = findViewById(R.id.mangaGenerate);
        playback = findViewById(R.id.mangaPlayback);
        preview = findViewById(R.id.mangaPreview);
        // VideoView inside a ScrollView can otherwise start with a zero-height surface.
        preview.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            int side = r - l;
            if (side > 0 && v.getLayoutParams().height != side) {
                android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
                lp.height = side;
                v.setLayoutParams(lp);
            }
        });
        preview.setOnPreparedListener(player -> {
            player.setLooping(true);
            if (!paused && showingResult) preview.start();
        });
        preview.setOnErrorListener((player, what, extra) -> {
            message("Aperçu indisponible. Tu peux toujours enregistrer le MP4.");
            return true;
        });
        findViewById(R.id.mangaBack).setOnClickListener(v -> back());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { back(); }
        });
        findViewById(R.id.mangaImport).setOnClickListener(v ->
                choose.launch(new String[]{"image/png","image/jpeg","image/webp"}));
        findViewById(R.id.mangaDemo).setOnClickListener(v -> demo());
        findViewById(R.id.mangaMinus).setOnClickListener(v -> portrait.zoom(.85f));
        findViewById(R.id.mangaPlus).setOnClickListener(v -> portrait.zoom(1/.85f));
        findViewById(R.id.mangaReset).setOnClickListener(v -> portrait.resetFrame());
        findViewById(R.id.mangaEdit).setOnClickListener(v -> showResult(false));
        findViewById(R.id.mangaCredit).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Talking Head Anime 3")
                .setMessage("Pramook Khungurn, 2022\nhttps://pkhungurn.github.io/talking-head-anime-3/\n\n"
                        + "Modèle sous licence CC BY 4.0\nhttps://creativecommons.org/licenses/by/4.0/\n\n"
                        + "Conversion ONNX FP16 par queuerra\nhttps://huggingface.co/queuerra/tha3-onnx\n\n"
                        + "Compression sans perte et mouvements par Sync 30 Numérique. "
                        + "Les photos et les calculs restent sur cet appareil.")
                .setPositiveButton(android.R.string.ok, null).show());
        playback.setOnClickListener(v -> {
            paused = !paused;
            if (paused) preview.pause(); else preview.start();
            playback.setText(paused ? R.string.manga_resume : R.string.manga_pause);
        });
        action.setOnClickListener(v -> {
            if (showingResult) save.launch("Sync-Manga-" + System.currentTimeMillis() + ".mp4");
            else generate();
        });
        demo();
        if(state!=null)intensity=state.getInt("intensity",1);
        actionResult=state!=null && state.getBoolean("actionResult");
        sceneResult=state!=null && state.getBoolean("sceneResult");
        if (state != null && state.getBoolean("result") && clip.length() > 0) showResult(true);
    }

    private void demo() {
        portrait.setExample(BitmapFactory.decodeResource(getResources(), R.drawable.manga_demo));
    }

    private void back() {
        if (showingResult) showResult(false);
        else finish();
    }

    private void showResult(boolean ready) {
        showingResult = ready;
        android.widget.TextView fmt=findViewById(R.id.mangaFormat);
        if(ready && actionResult)fmt.setText("Sync Action · 33 images · MP4 512 × 512 · 16 images/s · Sans son");
        else if(ready && sceneResult)fmt.setText("Sync Scène · 17 images · MP4 512 × 512 · 8 images/s · Sans son");
        else fmt.setText(R.string.manga_local);
        findViewById(R.id.mangaEditor).setVisibility(ready ? View.GONE : View.VISIBLE);
        findViewById(R.id.mangaResult).setVisibility(ready ? View.VISIBLE : View.GONE);
        action.setText(ready ? R.string.manga_save : R.string.manga_render);
        if (ready) {
            paused = false;
            playback.setText(R.string.manga_pause);
            preview.setVideoPath(clip.getAbsolutePath());
            preview.start();
        } else preview.stopPlayback();
        ((ScrollView)findViewById(R.id.mangaScroll)).scrollTo(0,0);
    }

    private interface Job { Runnable run() throws Exception; }

    private void work(String title, int total, boolean interruptible, Job job) {
        if (progress != null || isFinishing()) return;
        cancelled.set(false);
        meter = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        meter.setIndeterminate(total == 0);
        meter.setMax(Math.max(1,total));
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(title)
                .setView(meter).setMessage("Traitement sur ce téléphone…").setCancelable(false);
        if (interruptible) builder.setNegativeButton(R.string.manga_cancel, null);
        progress = builder.show();
        if (progress.getWindow() != null) {
            progress.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (interruptible) progress.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            cancelled.set(true);
            v.setEnabled(false);
            progress.setMessage("Annulation en cours…");
        });
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WORKER.execute(() -> {
            try {
                Runnable success = job.run();
                done(success);
            } catch (Exception | OutOfMemoryError | LinkageError error) {
                String reason = error instanceof IOException && error.getMessage() != null
                        ? error.getMessage() : "Rendu indisponible. Ferme les autres ateliers et réessaie avec un PNG transparent.";
                done(() -> message(reason));
            }
        });
    }

    private void done(Runnable result) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (progress != null) progress.dismiss();
            progress = null;
            if (!cancelled.get()) result.run();
        });
    }

    private void report(String text, int index) {
        runOnUiThread(() -> {
            if (progress != null && !cancelled.get()) {
                progress.setMessage(text);
                meter.setProgress(index);
            }
        });
    }

    private void importPortrait(Uri uri) {
        if (uri == null) return;
        work("Préparation du portrait",0,true,() -> {
            checkCancel();
            checkMemory();
            Bitmap loaded = MangaInput.load(getApplicationContext(), uri, cancelled);
            return () -> portrait.setPortrait(loaded);
        });
    }

    private int selection(int id) {
        return ((Spinner)findViewById(id)).getSelectedItemPosition();
    }

    private void checkMemory() throws IOException {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        ActivityManager am = (ActivityManager)getSystemService(ACTIVITY_SERVICE);
        if (am == null) return;
        am.getMemoryInfo(info);
        if (info.lowMemory || (info.availMem > 0 && info.availMem < 950L*1024*1024)) {
            throw new IOException("Mémoire disponible insuffisante. Ferme les autres applications puis réessaie.");
        }
    }

    private void checkCancel() throws InterruptedIOException {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
    }

    private void generate() {
        int count = MangaPoses.FPS*(2 + selection(R.id.mangaDuration));
        int mode = selection(R.id.mangaMotion);
        int palette = selection(R.id.mangaBackground);
        int color = COLORS[palette];
        Bitmap source = portrait.snapshot();
        boolean duel = mode < 3;
        work(duel ? "Animation du combat" : "Création de l’animation", count,true,() -> {
            List<File> frames = new ArrayList<>();
            try {
                checkCancel();
                checkMemory();
                if ((!directory.mkdirs() && !directory.isDirectory()) || directory.getUsableSpace() < 128L*1024*1024) {
                    throw new IOException("Libère au moins 128 Mo de stockage puis réessaie.");
                }
                checkCancel();
                if (duel) {
                    renderFight(source, mode, count, STAGE_TINTS[palette], frames);
                } else {
                    try (MangaEngine engine = new MangaEngine(getApplicationContext(), source)) {
                        for (int i=0; i<count; i++) {
                            checkCancel();
                            report("Image " + (i+1) + " sur " + count, i);
                            writeFrame(engine.render(MangaPoses.at(mode-3,i,count),color),frames);
                        }
                    }
                }
                checkCancel();
                report("Encodage MP4…", count);
                MangaMp4.encode(clip,frames,MangaPoses.FPS,cancelled);
                return () -> { sceneResult=false; actionResult=false; showResult(true); };
            } finally {
                source.recycle();
                for (File file : frames) file.delete();
            }
        });
    }

    private void renderFight(Bitmap source, int mode, int count, int tint, List<File> frames)
            throws Exception {
        Bitmap[] heads = new Bitmap[3];
        Bitmap stage = null;
        try {
            // Release the neural session before allocating and painting the stage.
            try (MangaEngine engine = new MangaEngine(getApplicationContext(), source)) {
                for (int i=0; i<heads.length; i++) {
                    checkCancel();
                    report("Expression du visage " + (i+1) + " sur 3",0);
                    Bitmap character = engine.render(FightPortrait.pose(i),0);
                    try {
                        heads[i] = FightPortrait.head(character);
                    } finally {
                        character.recycle();
                    }
                }
            }
            stage = BitmapFactory.decodeResource(getResources(), R.drawable.manga_stage);
            if (stage == null) throw new IOException("Décor indisponible.");
            FightPainter painter = new FightPainter(stage,heads);
            for (int i=0; i<count; i++) {
                checkCancel();
                report("Combat · image " + (i+1) + " sur " + count, i);
                writeFrame(painter.frame(mode,i,count,tint),frames);
            }
        } finally {
            if (stage != null) stage.recycle();
            for (Bitmap head : heads) if (head != null) head.recycle();
        }
    }

    private void writeFrame(Bitmap bitmap, List<File> frames) throws IOException {
        File path = new File(directory, "pose-" + frames.size() + ".png");
        frames.add(path);
        try (OutputStream out = new FileOutputStream(path)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException("Écriture de l’image impossible.");
        } finally {
            bitmap.recycle();
        }
    }

    private void copyVideo(Uri uri) {
        if (uri == null) return;
        work("Enregistrement du MP4",0,false,() -> {
            if (clip.length() == 0) throw new IOException("Aperçu expiré. Relance le rendu.");
            try (FileInputStream in = new FileInputStream(clip);
                 OutputStream out = getContentResolver().openOutputStream(uri,"wt")) {
                if (out == null) throw new IOException("Emplacement non accessible.");
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer,0,n);
            }
            return () -> message("MP4 enregistré.");
        });
    }

    private void message(String text) {
        Toast.makeText(this,text,Toast.LENGTH_LONG).show();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("shot", directory.getName().substring(6));
        state.putBoolean("result", showingResult);
        state.putBoolean("sceneResult",sceneResult);
        state.putBoolean("actionResult",actionResult);
        state.putInt("intensity",intensity);
    }

    @Override protected void onPause() {
        if (showingResult) preview.pause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (showingResult && !paused) preview.start();
    }

    @Override protected void onDestroy() {
        cancelled.set(true);
        if (progress != null) progress.dismiss();
        progress = null;
        preview.stopPlayback();
        if (isFinishing()) {
            File dir = directory;
            WORKER.execute(() -> {
                File[] files = dir.listFiles();
                if (files != null) for (File f : files) f.delete();
                dir.delete();
            });
        }
        super.onDestroy();
    }
}
