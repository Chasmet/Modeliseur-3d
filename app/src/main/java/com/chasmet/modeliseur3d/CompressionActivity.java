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
    private volatile boolean closed, choosing, exporting;
    private boolean ready;
    private WebView web;
    private volatile Source source;
    private File pending;

    private static final class Source {
        final File file;
        final String name,url;
        final Uri original;
        Source(File f,String n,Uri u) {
            file=f;name=n;original=u;url=ORIGIN+"/compression/input/"+UUID.randomUUID()+".glb";
        }
    }

    private final ActivityResultLauncher<Intent> picker=registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(), result->{
            if(closed)return;
            Uri uri=result.getData()==null?null:result.getData().getData();
            if(result.getResultCode()!=RESULT_OK||!document(uri)){choosing=false;message("Import annulé.",false);return;}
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
                if(PAGE.equals(u)&&!closed){ready=true;announce();}
            }
        });
        web.loadUrl(PAGE);
    }
    private WebResourceResponse resource(String url){
        if(closed)return blocked();
        try{
            if(PAGE.equals(url))return new WebResourceResponse("text/html","UTF-8",getAssets().open("compression/index.html"));
            if((ORIGIN+"/compression/compression.js").equals(url))return new WebResourceResponse("application/javascript","UTF-8",getAssets().open("compression/compression.js"));
            Source active=source;
            if(active!=null&&active.url.equals(url))
                return new WebResourceResponse(MIME,null,200,"OK",java.util.Collections.singletonMap("Cache-Control","no-store"),new FileInputStream(active.file));
        }catch(IOException|SecurityException ignored){}
        return blocked();
    }
    private static WebResourceResponse blocked(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",null,new ByteArrayInputStream(new byte[0]));}
    private static boolean document(Uri u){return u!=null&&"content".equals(u.getScheme())&&u.getAuthority()!=null;}
    private void js(String code){if(!closed&&ready&&web!=null&&!isFinishing())web.evaluateJavascript(code,null);}
    private void announce(){Source a=source;if(a!=null)js("window.compressionLoad("+JSONObject.quote(a.url)+","+JSONObject.quote(a.name)+","+a.file.length()+")");}
    private void message(String text,boolean success){js("window.compressionMessage("+JSONObject.quote(text)+","+success+")");}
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
        if(closed||choosing||exporting)return;
        choosing=true;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{picker.launch(intent);}catch(RuntimeException e){choosing=false;message("Sélecteur de fichiers indisponible.",false);}
    }
    private void last(){
        if(closed||choosing||exporting)return;
        String id=getSharedPreferences("offline_workshop",MODE_PRIVATE).getString("last","");
        if(!id.matches("[a-f0-9]{32}")){message("Aucun dernier modèle enregistré.",false);return;}
        File file=new File(getFilesDir(),"cloud_models/"+id+".glb");
        if(!file.isFile()){message("Le dernier modèle est introuvable.",false);return;}
        choosing=true;importFile(null,file,"Modele-"+id.substring(0,8));
    }
    private void importFile(Uri uri,File existing,String name){
        io.execute(()->{
            File f=null;
            try{
                f=File.createTempFile("sync-compress-in-",".glb",getCacheDir());
                try(InputStream in=uri!=null?getContentResolver().openInputStream(uri):new FileInputStream(existing);
                    OutputStream out=new FileOutputStream(f)){copy(in,out);}
                verify(f);
                Source next=new Source(f,name!=null?name:nameOf(uri),uri);
                f=null;
                runOnUiThread(()->{
                    choosing=false;if(closed){discard(next.file);return;}
                    Source previous=source;source=next;if(previous!=null)discard(previous.file);
                    announce();
                });
            }catch(IOException|RuntimeException e){
                runOnUiThread(()->{choosing=false;message(e.getMessage()==null?"Import impossible.":e.getMessage(),false);});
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
        @JavascriptInterface public void back(){runOnUiThread(CompressionActivity.this::finish);}
        @JavascriptInterface public synchronized boolean begin(String name,int bytes){
            if(closed||choosing||exporting||source==null||staging!=null||bytes<28||bytes>LIMIT)return false;
            try{
                fileName=safeName(name)+".glb";
                staging=File.createTempFile("sync-compress-out-",".glb",getCacheDir());
                output=new FileOutputStream(staging);remaining=bytes;return true;
            }catch(IOException|RuntimeException e){cancel();return false;}
        }
        @JavascriptInterface public synchronized boolean chunk(String encoded){
            if(closed||output==null||encoded==null||encoded.length()==0||encoded.length()>((CHUNK+2)/3)*4){cancel();return false;}
            try{
                byte[] b=Base64.decode(encoded,Base64.NO_WRAP);
                if(b.length==0||b.length>CHUNK||b.length>remaining){cancel();return false;}
                output.write(b);remaining-=b.length;return true;
            }catch(IOException|RuntimeException e){cancel();return false;}
        }
        @JavascriptInterface public synchronized void finish(){
            try{
                if(closed||output==null||remaining!=0)throw new IOException("Copie incomplète.");
                output.close();output=null;verify(staging);
                File f=staging;String name=fileName;staging=null;
                runOnUiThread(()->offer(f,name));
            }catch(IOException|RuntimeException e){cancel();runOnUiThread(()->message("Export incomplet. Original conservé.",false));}
        }
        @JavascriptInterface public synchronized void cancel(){
            if(output!=null)try{output.close();}catch(IOException ignored){}
            output=null;discard(staging);staging=null;remaining=0;
        }
    }
    private void offer(File f,String name){
        if(closed||exporting||isFinishing()){discard(f);return;}
        pending=f;exporting=true;
        try{saver.launch(name);}catch(RuntimeException e){saveCopy(null);}
    }
    private void saveCopy(Uri target){
        File f=pending;pending=null;Source a=source;
        if(f==null||!document(target)||(a!=null&&target.equals(a.original))){
            discard(f);exporting=false;message("Export annulé. Choisis une nouvelle copie du GLB.",false);return;
        }
        io.execute(()->{
            boolean ok=false;
            try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(target,"wt")){
                copy(in,out);out.flush();ok=true;
            }catch(IOException|RuntimeException ignored){ok=false;}
            finally{discard(f);}
            final boolean saved=ok;
            runOnUiThread(()->{exporting=false;message(saved?"Nouvelle copie enregistrée. Original intact.":"Échec d'enregistrement. Original intact.",saved);});
        });
    }
    @Override protected void onDestroy(){
        closed=true;bridge.cancel();io.shutdown();
        Source a=source;source=null;if(a!=null)discard(a.file);discard(pending);pending=null;
        if(web!=null){web.removeJavascriptInterface("CompressionAndroid");web.stopLoading();web.destroy();web=null;}
        super.onDestroy();
    }
}
