package com.chasmet.modeliseur3d;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.chasmet.modeliseur3d.model.*;
import com.chasmet.modeliseur3d.sf3d.Sf3dPack;
import com.chasmet.modeliseur3d.util.OfflineImageImporter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Private, optional WebGPU beta; the stable TripoSR workshop is untouched. */
public final class Sf3dActivity extends AppCompatActivity {
    private static final String HOST="sf3d.sync30.invalid", ROOT="https://"+HOST+"/";
    private static final int MAX_GLB=32*1024*1024;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile long epoch=0, webEpoch=0;
    private volatile boolean busy,ready,gpu,generated,closed;
    private volatile String last="";
    private volatile CountDownLatch completion;
    private Future<?> task;
    private Sf3dPack pack; private File input,prepared;
    private WebView web; private LinearLayout pane; private TextView status,capability; private ImageView preview;
    private Button install,choose,generate,cancel,open,export,remove; private CheckBox ai; private Spinner resolution;
    private final ActivityResultLauncher<String[]> picker=registerForActivityResult(new ActivityResultContracts.OpenDocument(),this::importPhoto);
    private final ActivityResultLauncher<String> saver=registerForActivityResult(new ActivityResultContracts.CreateDocument("model/gltf-binary"),this::exportTo);
    private final Object sinkLock=new Object();private FileOutputStream sink;private File part;private String job;private int expected,received;
    @Override protected void onCreate(Bundle b){super.onCreate(b);pack=new Sf3dPack(getNoBackupFilesDir());File dir=new File(getNoBackupFilesDir(),"sf3d_workspace");dir.mkdirs();input=new File(dir,"input.png");prepared=new File(dir,"prepared.png");ready=false;
        last=getSharedPreferences("sf3d",MODE_PRIVATE).getString("last","");
        ScrollView scroll=new ScrollView(this);pane=new LinearLayout(this);pane.setOrientation(LinearLayout.VERTICAL);int pad=dp(18);pane.setPadding(pad,pad,pad,pad);scroll.addView(pane);setContentView(scroll);
        TextView title=new TextView(this);title.setText("Sync SF3D · Bêta locale");title.setTextSize(25);title.setTypeface(null,android.graphics.Typeface.BOLD);pane.addView(title);
        label("Powered by Stability AI · Stable Fast 3D FP16\nUne photo → forme IA + couleurs de sommets GLB. Le pilote GPU et la mémoire peuvent limiter ce moteur. Pas de texture PBR/UV complète dans cette bêta.");
        capability=label("Vérification de WebGPU…");status=label("Préparation de l'atelier…");
        button("Lire la licence du modèle",this::showLicense);install=button("Installer / vérifier le moteur ("+Math.round(Sf3dPack.bytes()/1e6)+" Mo)",this::confirmInstall);
        remove=button("Supprimer uniquement le pack SF3D",()->new AlertDialog.Builder(this).setTitle("Libérer le pack SF3D ?").setMessage("Tes photos et GLB resteront enregistrés. TripoSR ne sera pas modifié.").setNegativeButton("Annuler",null).setPositiveButton("Supprimer",(d,w)->launch(t->{pack.remove();ready=false;message(t,"Pack supprimé.");})).show());
        choose=button("Choisir une photo",()->picker.launch(new String[]{"image/*"}));preview=new ImageView(this);preview.setAdjustViewBounds(true);preview.setMaxHeight(dp(190));pane.addView(preview,new LinearLayout.LayoutParams(-1,dp(190)));showPhoto();
        ai=new CheckBox(this);ai.setText("Détourage IS-Net local (photos non transparentes)");ai.setChecked(true);pane.addView(ai);
        resolution=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Aperçu · 48³","Équilibré · 64³","Détaillé · 80³"});resolution.setAdapter(a);pane.addView(resolution);
        generate=button("Générer le GLB · WebGPU",this::generate);cancel=button("Annuler le calcul / téléchargement",this::cancel);open=button("Ouvrir mon dernier GLB SF3D",()->startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",last)));export=button("Exporter mon dernier GLB SF3D",()->saver.launch("sync-sf3d-"+last.substring(0,8)+".glb"));
        button("Revenir au moteur TripoSR",()->{if(busy)cancel();startActivity(new Intent(this,Offline3DActivity.class).putExtra(Offline3DActivity.EXTRA_SINGLE_IMAGE,true));});
        createWeb();refresh();if(pack.present())launch(t->{pack.verify(progress(t));ready=true;message(t,"Moteur installé et vérifié. Utilisable hors connexion.");});else status.setText("Installe une seule fois les poids et la bibliothèque WebGPU. Aucune photo n'est envoyée.");
    }
    private int dp(int px){return Math.round(px*getResources().getDisplayMetrics().density);}
    private TextView label(String t){TextView v=new TextView(this);v.setText(t);v.setPadding(0,dp(8),0,dp(8));pane.addView(v);return v;}
    private Button button(String text,Runnable f){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->f.run());pane.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;}
    private boolean alive(long t){return !closed&&epoch==t&&!Thread.currentThread().isInterrupted();}
    private void checkpoint(long t){if(!alive(t))throw new CancellationException();}
    private void message(long t,String s){runOnUiThread(()->{if(alive(t)){status.setText(s);refresh();}});}
    private void refresh(){if(install==null)return;install.setEnabled(!busy&&gpu);remove.setEnabled(!busy);choose.setEnabled(!busy);ai.setEnabled(!busy);resolution.setEnabled(!busy);generate.setEnabled(!busy&&gpu&&ready&&input.isFile());cancel.setEnabled(busy);boolean has=last.matches("[a-f0-9]{32}")&&result(last).isFile();open.setEnabled(!busy&&has);export.setEnabled(!busy&&has);}
    private interface Job{void run(long t)throws Exception;}
    private void launch(Job j){if(busy||closed)return;long t=++epoch;busy=true;refresh();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);task=worker.submit(()->{try{j.run(t);}catch(CancellationException ignored){}catch(Exception|OutOfMemoryError e){if(alive(t))message(t,"Impossible : "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));}finally{runOnUiThread(()->{if(alive(t)){busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);refresh();}});}});}
    private Sf3dPack.Progress progress(long t){return new Sf3dPack.Progress(){public void update(String s){message(t,s);}public void check(){checkpoint(t);}};}
    private String license(){try(InputStream in=getAssets().open("sf3d/LICENSE.md");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return new String(out.toByteArray(),StandardCharsets.UTF_8);}catch(IOException e){return "Licence indisponible : installation bloquée.";}}
    private void showLicense(){new AlertDialog.Builder(this).setTitle("Stability AI Community License").setMessage(license()).setPositiveButton("Fermer",null).show();}
    private void confirmInstall(){if(!gpu)return;String terms=license();if(terms.startsWith("Licence indisponible")){status.setText(terms);return;}new AlertDialog.Builder(this).setTitle("Installation personnelle expérimentale")
        .setMessage("Environ "+Math.round(Sf3dPack.bytes()/1e6)+" Mo à télécharger par Wi-Fi. Seuls les poids publics et le runtime vérifiés SHA-256 seront téléchargés. Lis la licence avant d'accepter. L'usage commercial requiert notamment l'enregistrement auprès de Stability AI.\n\n"+terms)
        .setNegativeButton("Annuler",null).setPositiveButton("J’accepte pour mon test",(d,w)->launch(t->{ready=false;pack.install(progress(t));checkpoint(t);ready=true;message(t,"Installation terminée. Tu peux couper Internet et générer.");})).show();}
    private void importPhoto(Uri uri){if(uri==null)return;launch(t->{Bitmap b=OfflineImageImporter.decode(getContentResolver(),uri,1024);try{save(b,input);checkpoint(t);runOnUiThread(()->{if(alive(t))showPhoto();});message(t,"Photo enregistrée localement.");}finally{b.recycle();}});}
    private void showPhoto(){Bitmap b=input.isFile()?BitmapFactory.decodeFile(input.getPath()):null;preview.setImageBitmap(b);preview.setVisibility(b==null?View.GONE:View.VISIBLE);}
    private static void save(Bitmap b,File dst)throws IOException{File temp=new File(dst.getPath()+".part");try(FileOutputStream out=new FileOutputStream(temp)){if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG invalide");out.getFD().sync();}if(!temp.renameTo(dst)){temp.delete();throw new IOException("Photo non enregistrée");}}
    private File result(String id){return new File(getFilesDir(),"cloud_models/"+id+".glb");}
    private void exportTo(Uri uri){if(uri==null||!last.matches("[a-f0-9]{32}"))return;final File f=result(last);launch(t->{try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(uri,"w")){if(out==null)throw new IOException("Destination indisponible");byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){checkpoint(t);out.write(b,0,n);}}message(t,"GLB exporté.");});}
    private void generate(){if(!gpu||!ready||!input.isFile())return;ActivityManager manager=(ActivityManager)getSystemService(ACTIVITY_SERVICE);ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();if(manager!=null){manager.getMemoryInfo(memory);if(memory.lowMemory||memory.availMem<3L*1024*1024*1024){status.setText("Ferme les autres applications : au moins 3 Gio libres sont demandés pour ce test.");return;}}
        if(TripoComputePolicy.conservePower(this)){status.setText("Le mode économie ou la température limite le GPU. Laisse refroidir ton téléphone.");return;}
        final int grid=new int[]{48,64,80}[resolution.getSelectedItemPosition()];final boolean removeBg=ai.isChecked();launch(t->{try(LocalComputeSlot slot=LocalComputeSlot.acquire()){checkpoint(t);pack.verify(progress(t));Bitmap b=BitmapFactory.decodeFile(input.getPath());if(b==null)throw new IOException("Photo illisible");try(OfflineImageVolume.Prepared cut=LocalImagePreparation.prepare(this,b,35,removeBg,new TripoSREngine.Progress(){public void update(String s){message(t,s);}public void check(){checkpoint(t);}})){save(cut.bitmap,prepared);}finally{b.recycle();}
        checkpoint(t);final CountDownLatch latch=new CountDownLatch(1);completion=latch;generated=false;runOnUiThread(()->{if(alive(t)&&web!=null){status.setText("Calcul local WebGPU · ne quitte pas cet écran…");web.evaluateJavascript("window.generateSf3d && window.generateSf3d("+grid+")",null);}else latch.countDown();});
        if(!latch.await(20,TimeUnit.MINUTES)){runOnUiThread(()->{if(alive(t)){discardSink();destroyWeb();createWeb();status.setText("Temps maximum atteint. Réessaie en Aperçu ou utilise TripoSR.");}});}else if(generated)message(t,"GLB SF3D enregistré. Tu peux le voir ou l’exporter.");}finally{completion=null;}});}
    private void cancel(){epoch++;busy=false;generated=false;if(task!=null)task.cancel(true);discardSink();CountDownLatch l=completion;if(l!=null)l.countDown();getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);destroyWeb();createWeb();status.setText("Arrêt demandé. Tes GLB et fichiers vérifiés sont conservés.");refresh();}
    private void destroyWeb(){webEpoch++;if(web!=null){web.removeJavascriptInterface("SyncSf3d");web.stopLoading();pane.removeView(web);web.destroy();web=null;}gpu=false;}
    private static WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",null,new ByteArrayInputStream(new byte[0]));}
    @SuppressLint("SetJavaScriptEnabled") private void createWeb(){web=new WebView(this);pane.addView(web,new LinearLayout.LayoutParams(-1,dp(2)));web.getSettings().setJavaScriptEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);web.getSettings().setDomStorageEnabled(false);web.addJavascriptInterface(new Bridge(++webEpoch),"SyncSf3d");
        web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}@Override public boolean shouldOverrideUrlLoading(WebView w,String r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){Uri u=r.getUrl();if(!"https".equals(u.getScheme())||!HOST.equals(u.getHost())||!"GET".equals(r.getMethod()))return denied();String path=u.getPath();if(path==null)return denied();try{InputStream in;String mime="application/octet-stream";if(path.equals("/index.html")||path.equals("/engine.mjs")||path.equals("/mesh.mjs")){in=getAssets().open("sf3d"+path);mime=path.endsWith("html")?"text/html":"application/javascript";}else if(path.equals("/input.png")&&busy&&prepared.isFile()){in=new FileInputStream(prepared);mime="image/png";}else if(ready){File f=pack.allowed(path.substring(1));if(f==null)return denied();in=new FileInputStream(f);if(path.endsWith(".js")||path.endsWith(".mjs"))mime="application/javascript";else if(path.endsWith(".wasm"))mime="application/wasm";}else return denied();return new WebResourceResponse(mime,mime.startsWith("text")||mime.equals("application/javascript")?"UTF-8":null,200,"OK",Collections.singletonMap("Cache-Control","no-store"),in);}catch(Exception e){return denied();}}
            @Override public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail detail){if(w==web){destroyWeb();gpu=false;discardSink();CountDownLatch l=completion;if(l!=null)l.countDown();status.setText("Le GPU/WebView a interrompu le calcul. Réouvre Sync SF3D ou utilise TripoSR.");refresh();}return true;}
        }); if(android.os.Build.VERSION.SDK_INT>=26)web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT,false);web.loadUrl(ROOT+"index.html");}
    private void discardSink(){synchronized(sinkLock){try{if(sink!=null)sink.close();}catch(IOException ignored){}sink=null;if(part!=null)part.delete();part=null;job=null;}}
    private final class Bridge{
        private final long generation; Bridge(long generation){this.generation=generation;}
        private boolean current(){return !closed&&webEpoch==generation;}
        @JavascriptInterface public void probe(boolean ok,String msg){runOnUiThread(()->{if(!current())return;gpu=ok;capability.setText(msg);refresh();});}
        @JavascriptInterface public void status(String msg){if(current()&&completion!=null&&busy)message(epoch,msg);}
        @JavascriptInterface public void failure(String msg){if(!current())return;discardSink();if(completion!=null&&busy){message(epoch,"Échec SF3D · "+msg+". TripoSR reste utilisable.");completion.countDown();}}
        @JavascriptInterface public boolean begin(int n){synchronized(sinkLock){if(!current()||!busy||completion==null||n<28||n>MAX_GLB)return false;discardSink();try{job=UUID.randomUUID().toString().replace("-","");File dst=result(job);if(!dst.getParentFile().isDirectory()&&!dst.getParentFile().mkdirs())return false;part=new File(dst.getPath()+".part");sink=new FileOutputStream(part);expected=n;received=0;return true;}catch(IOException e){discardSink();return false;}}}
        @JavascriptInterface public boolean append(String s){synchronized(sinkLock){if(!current()||sink==null||s==null||s.length()>45000||!busy||completion==null)return false;try{byte[] b=Base64.decode(s,Base64.DEFAULT);if(received+b.length>expected)return false;sink.write(b);received+=b.length;return true;}catch(Exception e){discardSink();return false;}}}
        @JavascriptInterface public boolean finish(){synchronized(sinkLock){if(!current()||sink==null||part==null||received!=expected||!busy||completion==null)return false;try{sink.getFD().sync();sink.close();sink=null;try(DataInputStream d=new DataInputStream(new FileInputStream(part))){if(d.readInt()!=0x676c5446||Integer.reverseBytes(d.readInt())!=2||Integer.reverseBytes(d.readInt())!=expected)throw new IOException("Entête GLB invalide");int json= Integer.reverseBytes(d.readInt());if(json<=0||json>65536||d.readInt()!=0x4a534f4e||json+28>expected)throw new IOException("JSON GLB invalide");byte[] j=new byte[json];d.readFully(j);org.json.JSONObject parsed=new org.json.JSONObject(new String(j,StandardCharsets.UTF_8));if(!parsed.getJSONObject("asset").getString("generator").contains("SF3D"))throw new IOException("Provenance invalide");int bin=Integer.reverseBytes(d.readInt());if(d.readInt()!=0x42494e00||bin+json+28!=expected)throw new IOException("Bloc GLB invalide");}
            File out=result(job);if(!part.renameTo(out))throw new IOException("Écriture GLB impossible");last=job;part=null;job=null;getSharedPreferences("sf3d",MODE_PRIVATE).edit().putString("last",last).apply();getSharedPreferences("offline_workshop",MODE_PRIVATE).edit().putString("last",last).putString("lastQualityReport","Stable Fast 3D WebGPU bêta · couleurs de sommets").apply();generated=true;completion.countDown();return true;}catch(Exception e){discardSink();return false;}}}
    }
    @Override protected void onDestroy(){closed=true;epoch++;if(task!=null)task.cancel(true);CountDownLatch l=completion;if(l!=null)l.countDown();discardSink();worker.shutdownNow();destroyWeb();super.onDestroy();}
}
