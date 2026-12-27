package com.chasmet.modeliseur3d;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import org.json.JSONObject;
import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local lossless GLB compressor. Original documents are never opened for writing. */
public final class CompressionActivity extends AppCompatActivity {
    private static final String ORIGIN="https://modeliseur.local";
    private static final String PAGE=ORIGIN+"/compression/index.html";
    private static final int LIMIT=64*1024*1024, CHUNK=128*1024;
    private static final String MIME="model/gltf-binary";
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Bridge bridge=new Bridge();
    private final Object operationLock=new Object();
    private enum Work { IDLE, PICKING_INPUT, READING_INPUT, RECEIVING_EXPORT, PICKING_EXPORT, WRITING_EXPORT, READING_SAVED }
    private volatile Work work=Work.IDLE;
    private volatile boolean closed;
    private boolean ready, active;
    private WebView web;
    private volatile Source source, exportedSource;
    private File pending;
    private String pendingName;

    private static final class Fingerprint {
        final long size;
        final byte[] sha256;
        Fingerprint(long size,byte[] sha256){this.size=size;this.sha256=sha256;}
        boolean matches(Fingerprint other){
            return other!=null&&size==other.size&&MessageDigest.isEqual(sha256,other.sha256);
        }
    }

    private static final class Source {
        final File file;
        final String name,url;
        final Uri original;
        final long size;
        final Fingerprint fingerprint;
        Source(File f,String n,Uri u) {
            this(f,n,u,null);
        }
        Source(File f,String n,Uri u,Fingerprint digest) {
            file=f;name=n;original=u;size=f.length();fingerprint=digest;
            url=ORIGIN+"/compression/input/"+UUID.randomUUID()+".glb";
        }
    }

    private final ActivityResultLauncher<Intent> picker=registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result->{
            if(closed)return;
            Uri uri=result.getData()==null?null:result.getData().getData();
            boolean accepted=result.getResultCode()==RESULT_OK&&document(uri);
            synchronized(operationLock){
                if(work!=Work.PICKING_INPUT)return;
                work=accepted?Work.READING_INPUT:Work.IDLE;
            }
            if(!accepted){message("Import annulé.",false);return;}
            importFile(uri,null,null);
        });
    private final ActivityResultLauncher<String> saver=registerForActivityResult(
        new ActivityResultContracts.CreateDocument(MIME),this::saveCopy);

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        web=new WebView(this);setContentView(web);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setDomStorageEnabled(false);settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.addJavascriptInterface(bridge,"CompressionAndroid");
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,String u){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
                return "GET".equals(r.getMethod())?resource(r.getUrl().toString()):blocked();
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,String u){return resource(u);}
            @Override public void onPageFinished(WebView w,String u){
                if(PAGE.equals(u)&&!closed){ready=true;notifyActive();announce();}
            }
        });
        web.loadUrl(PAGE);
    }
    private WebResourceResponse resource(String url){
        if(closed)return blocked();
        try{
            if(PAGE.equals(url))return asset("compression/index.html","text/html");
            if((ORIGIN+"/compression/compression.js").equals(url))return asset("compression/compression.js","application/javascript");
            if((ORIGIN+"/compression/compression-worker.js").equals(url))return asset("compression/compression-worker.js","application/javascript");
            Source active=source;
            if(active!=null&&active.url.equals(url))
                return new WebResourceResponse(MIME,null,200,"OK",java.util.Collections.singletonMap("Cache-Control","no-store"),new FileInputStream(active.file));
            Source saved=exportedSource;
            if(saved!=null&&saved.url.equals(url))
                return new WebResourceResponse(MIME,null,200,"OK",java.util.Collections.singletonMap("Cache-Control","no-store"),new FileInputStream(saved.file));
        }catch(IOException|SecurityException ignored){}
        return blocked();
    }
    private WebResourceResponse asset(String path,String mime)throws IOException{
        return new WebResourceResponse(mime,"UTF-8",200,"OK",
                java.util.Collections.singletonMap("Cache-Control","no-store"),getAssets().open(path));
    }
    private static WebResourceResponse blocked(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",null,new ByteArrayInputStream(new byte[0]));}
    private static boolean document(Uri u){return u!=null&&"content".equals(u.getScheme())&&u.getAuthority()!=null;}
    private void js(String code){if(!closed&&ready&&web!=null&&!isFinishing())web.evaluateJavascript(code,null);}
    private void announce(){Source a=source;if(a!=null)js("if(typeof window.compressionLoad==='function')window.compressionLoad("+JSONObject.quote(a.url)+","+JSONObject.quote(a.name)+","+a.size+");");}
    private void announceSaved(Source saved){
        js("if(typeof window.compressionSaved==='function')window.compressionSaved("+JSONObject.quote(saved.url)+","+JSONObject.quote(saved.name)+","+saved.size+");");
    }
    private void message(String text,boolean success){js("if(typeof window.compressionMessage==='function')window.compressionMessage("+JSONObject.quote(text)+","+success+");");}
    private void exportError(String text){
        String quoted=JSONObject.quote(text);
        js("if(typeof window.compressionExportError==='function')window.compressionExportError("+quoted+");"+
            "else if(typeof window.compressionMessage==='function')window.compressionMessage("+quoted+",false);");
    }
    private void notifyActive(){js("if(typeof window.compressionActive==='function')window.compressionActive("+active+");");}
    private boolean startWork(Work next){
        synchronized(operationLock){
            if(closed||work!=Work.IDLE)return false;
            work=next;return true;
        }
    }
    private void endWork(Work expected){
        synchronized(operationLock){if(work==expected)work=Work.IDLE;}
    }
    private static String safeName(String name){
        if(name==null)name="Modele";
        name=name.replaceAll("[^\\p{L}\\p{N}._ -]","-").replaceFirst("(?i)\\.glb$","").trim();
        if(name.isEmpty()||name.equals(".")||name.equals(".."))name="Modele";
        return name.substring(0,Math.min(72,name.length()));
    }
    private String nameOf(Uri uri){
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return safeName(c.getString(0));
        }catch(RuntimeException ignored){}
        return "Modele";
    }
    private static void discard(File f){if(f!=null)f.delete();}
    private static void copy(InputStream in,OutputStream out)throws IOException{
        if(in==null||out==null)throw new IOException("Fichier inaccessible.");
        byte[] buffer=new byte[65536];int n;long total=0;
        while((n=in.read(buffer))!=-1){total+=n;if(total>LIMIT)throw new IOException("Limite de 64 Mio par GLB.");out.write(buffer,0,n);}
    }
    private static Fingerprint copyAndFingerprint(InputStream in,OutputStream out)throws IOException{
        if(in==null||out==null)throw new IOException("Fichier inaccessible.");
        final MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IOException("Contrôle SHA-256 indisponible.",e);}
        byte[] buffer=new byte[65536];int n;long size=0;
        while((n=in.read(buffer))!=-1){
            size+=n;if(size>LIMIT)throw new IOException("Limite de 64 Mio par GLB.");
            digest.update(buffer,0,n);out.write(buffer,0,n);
        }
        return new Fingerprint(size,digest.digest());
    }
    private static void verify(File file)throws IOException{
        if(file==null||file.length()<28||file.length()>LIMIT)throw new IOException("Taille GLB invalide.");
        try(DataInputStream in=new DataInputStream(new FileInputStream(file))){
            if(in.readInt()!=0x676c5446||Integer.reverseBytes(in.readInt())!=2||Integer.toUnsignedLong(Integer.reverseBytes(in.readInt()))!=file.length())throw new IOException("Ce fichier n'est pas un GLB 2.0 complet.");
            int size=Integer.reverseBytes(in.readInt());
            if(size<4||size%4!=0||size>4*1024*1024||size>file.length()-28||in.readInt()!=0x4a534f4e)throw new IOException("En-tête GLB invalide.");
            int left=size;while(left>0){int n=in.skipBytes(left);if(n==0)throw new EOFException();left-=n;}
            int bin=Integer.reverseBytes(in.readInt());
            if(bin<0||bin%4!=0||in.readInt()!=0x42494e00||28L+size+bin!=file.length())throw new IOException("Données GLB incomplètes.");
        }
    }
    private void choose(){
        if(!startWork(Work.PICKING_INPUT))return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{picker.launch(intent);}catch(RuntimeException e){endWork(Work.PICKING_INPUT);message("Sélecteur de fichiers indisponible.",false);}
    }
    private void last(){
        if(!startWork(Work.READING_INPUT))return;
        String id=getSharedPreferences("offline_workshop",MODE_PRIVATE).getString("last","");
        if(id==null||!id.matches("[a-f0-9]{32}")){endWork(Work.READING_INPUT);message("Aucun dernier modèle enregistré.",false);return;}
        File file=new File(getFilesDir(),"cloud_models/"+id+".glb");
        if(!file.isFile()){endWork(Work.READING_INPUT);message("Le dernier modèle est introuvable.",false);return;}
        importFile(null,file,"Modele-"+id.substring(0,8));
    }
    private void importFile(Uri uri,File existing,String name){
        io.execute(()->{
            File f=null;
            try{
                if(closed)return;
                f=File.createTempFile("sync-compress-in-",".glb",getCacheDir());
                try(InputStream in=uri!=null?getContentResolver().openInputStream(uri):new FileInputStream(existing);
                    OutputStream out=new FileOutputStream(f)){copy(in,out);}
                verify(f);
                Source next=new Source(f,name!=null?name:nameOf(uri),uri);
                f=null;
                runOnUiThread(()->{
                    if(closed){discard(next.file);return;}
                    Source previous,saved;
                    synchronized(operationLock){
                        previous=source;saved=exportedSource;source=next;exportedSource=null;
                        work=Work.IDLE;
                    }
                    if(previous!=null)discard(previous.file);
                    if(saved!=null)discard(saved.file);
                    announce();
                });
            }catch(IOException|RuntimeException e){
                runOnUiThread(()->{endWork(Work.READING_INPUT);message(e.getMessage()==null?"Import impossible.":e.getMessage(),false);});
            }finally{discard(f);}
        });
    }
    public final class Bridge{
        private File staging;
        private FileOutputStream output;
        private int remaining;
        private String fileName;
        @JavascriptInterface public void choose(){runOnUiThread(CompressionActivity.this::choose);}
        @JavascriptInterface public void last(){runOnUiThread(CompressionActivity.this::last);}
        @JavascriptInterface public void reopenSaved(){runOnUiThread(CompressionActivity.this::reopenSaved);}
        @JavascriptInterface public void back(){runOnUiThread(CompressionActivity.this::finish);}
        @JavascriptInterface public synchronized boolean begin(String name,int bytes){
            if(source==null||staging!=null||bytes<28||bytes>LIMIT||!startWork(Work.RECEIVING_EXPORT))return false;
            try{
                fileName=safeName(name)+".glb";
                staging=File.createTempFile("sync-compress-out-",".glb",getCacheDir());
                output=new FileOutputStream(staging);remaining=bytes;return true;
            }catch(IOException|RuntimeException e){cancel();return false;}
        }
        @JavascriptInterface public synchronized boolean chunk(String encoded){
            if(closed||work!=Work.RECEIVING_EXPORT||output==null||encoded==null||encoded.length()==0||encoded.length()>((CHUNK+2)/3)*4){cancel();return false;}
            try{
                byte[] b=Base64.decode(encoded,Base64.NO_WRAP);
                if(b.length==0||b.length>CHUNK||b.length>remaining){cancel();return false;}
                output.write(b);remaining-=b.length;return true;
            }catch(IOException|RuntimeException e){cancel();return false;}
        }
        @JavascriptInterface public synchronized void finish(){
            try{
                if(closed||work!=Work.RECEIVING_EXPORT||output==null||remaining!=0)throw new IOException("Copie incomplète.");
                output.close();output=null;verify(staging);
                File f=staging;String name=fileName;staging=null;
                synchronized(operationLock){work=Work.PICKING_EXPORT;}
                runOnUiThread(()->offer(f,name));
            }catch(IOException|RuntimeException e){cancel();runOnUiThread(()->message("Export incomplet. Original conservé.",false));}
        }
        @JavascriptInterface public synchronized void cancel(){
            if(output!=null)try{output.close();}catch(IOException ignored){}
            output=null;discard(staging);staging=null;remaining=0;
            endWork(Work.RECEIVING_EXPORT);
        }
    }
    private void offer(File f,String name){
        if(closed||work!=Work.PICKING_EXPORT||isFinishing()){discard(f);endWork(Work.PICKING_EXPORT);return;}
        pending=f;pendingName=name;
        try{saver.launch(name);}catch(RuntimeException e){saveCopy(null);}
    }
    private void saveCopy(Uri target){
        File f=pending;String name=pendingName;pending=null;pendingName=null;Source a=source;
        if(closed||work!=Work.PICKING_EXPORT||f==null||!document(target)||(a!=null&&target.equals(a.original))){
            discard(f);endWork(Work.PICKING_EXPORT);message("Export annulé. Choisis une nouvelle copie du GLB.",false);return;
        }
        synchronized(operationLock){work=Work.WRITING_EXPORT;}
        io.execute(()->{
            Source readback=null;
            String failure="Échec d'enregistrement. Le fichier original est conservé.";
            try{
                if(closed)return;
                verify(f);
                final Fingerprint expected;
                // Closing the destination is part of the write: a provider may only commit on close.
                try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(target,"wt")){
                    expected=copyAndFingerprint(in,out);out.flush();
                }
                failure="Copie écrite, mais sa relecture est impossible. Export non validé ; original conservé.";
                if(expected.size!=f.length())throw new IOException("Copie source incomplète.");
                readback=readSavedDocument(target,name);
                failure="La taille ou le SHA-256 du fichier relu diffère. Export non validé ; original conservé.";
                if(!expected.matches(readback.fingerprint))throw new IOException("La copie relue diffère.");
                GlbAlbum.retain(this,f,"Compression · "+name);
                Source verified=readback;readback=null;
                runOnUiThread(()->{
                    if(closed){discard(verified.file);return;}
                    Source previous;
                    synchronized(operationLock){previous=exportedSource;exportedSource=verified;work=Work.IDLE;}
                    if(previous!=null)discard(previous.file);
                    message("Copie enregistrée et relue : taille et SHA-256 identiques. Vérification du modèle…",true);
                    announceSaved(verified);
                });
            }catch(IOException|RuntimeException e){
                String text=failure;
                runOnUiThread(()->{endWork(Work.WRITING_EXPORT);exportError(text);});
            }
            finally{discard(f);if(readback!=null)discard(readback.file);}
        });
    }
    /** A new private snapshot read from the real destination, never from the export staging file. */
    private Source readSavedDocument(Uri target,String fallbackName)throws IOException{
        File copy=File.createTempFile("sync-compress-saved-",".glb",getCacheDir());
        boolean keep=false;
        try{
            final Fingerprint fingerprint;
            try(InputStream in=getContentResolver().openInputStream(target);OutputStream out=new FileOutputStream(copy)){
                fingerprint=copyAndFingerprint(in,out);
            }
            verify(copy);
            String name=nameOf(target);
            if("Modele".equals(name)&&fallbackName!=null)name=safeName(fallbackName);
            Source result=new Source(copy,name+".glb",target,fingerprint);keep=true;return result;
        }finally{if(!keep)discard(copy);}
    }
    private void reopenSaved(){
        if(!startWork(Work.READING_SAVED))return;
        Source saved=exportedSource;
        if(saved==null||!document(saved.original)||saved.fingerprint==null){
            endWork(Work.READING_SAVED);message("Aucun export relu et validé à rouvrir dans cet atelier.",false);return;
        }
        io.execute(()->{
            Source readback=null;
            String failure="Impossible de relire le fichier exporté. Il est inaccessible ou incomplet.";
            try{
                if(closed)return;
                readback=readSavedDocument(saved.original,saved.name);
                failure="Le fichier exporté a changé depuis sa validation : taille ou SHA-256 différent. Relecture refusée.";
                if(!saved.fingerprint.matches(readback.fingerprint))throw new IOException("Export modifié.");
                Source verified=readback;readback=null;
                runOnUiThread(()->{
                    if(closed){discard(verified.file);return;}
                    Source previous;
                    synchronized(operationLock){previous=exportedSource;exportedSource=verified;work=Work.IDLE;}
                    if(previous!=null)discard(previous.file);
                    message("Fichier exporté relu : taille et SHA-256 toujours identiques. Vérification du modèle…",true);
                    announceSaved(verified);
                });
            }catch(IOException|RuntimeException e){
                String text=failure;
                runOnUiThread(()->{endWork(Work.READING_SAVED);exportError(text);});
            }finally{if(readback!=null)discard(readback.file);}
        });
    }
    @Override protected void onPause(){
        active=false;notifyActive();if(web!=null)web.onPause();super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();active=true;if(web!=null)web.onResume();notifyActive();
    }
    @Override protected void onDestroy(){
        closed=true;ready=false;bridge.cancel();io.shutdown();
        Source a=source,saved=exportedSource;source=null;exportedSource=null;
        if(a!=null)discard(a.file);if(saved!=null)discard(saved.file);
        discard(pending);pending=null;pendingName=null;
        if(web!=null){web.removeJavascriptInterface("CompressionAndroid");web.stopLoading();web.destroy();web=null;}
        super.onDestroy();
    }
}
