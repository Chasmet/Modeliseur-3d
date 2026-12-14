package com.chasmet.modeliseur3d;

import android.app.Activity;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.ValueCallback;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import com.chasmet.modeliseur3d.update.UpdateManager;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowActivity.IntentForResult;
import org.robolectric.shadows.ShadowContentResolver;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Native SAF/bridge boundary checks. Real GLB animation/rendering checks live in the JS suites. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class CompressionWorkshopTest {
    private static final String ORIGIN="https://modeliseur.local";
    private static final String PAGE=ORIGIN+"/compression/index.html";
    @Rule public TemporaryFolder documents=new TemporaryFolder();

    @Before public void setupScheduler(){
        var app=RuntimeEnvironment.getApplication();
        UpdateManager.prefs(app).edit().putBoolean("automatic",false).commit();
        try{WorkManager.getInstance(app);}
        catch(IllegalStateException unavailable){WorkManager.initialize(app,new Configuration.Builder().build());}
    }

    private static final class RecordingWebView extends WebView {
        final List<String> scripts=new ArrayList<>();
        RecordingWebView(CompressionActivity activity){super(activity);}
        @Override public void evaluateJavascript(String script,ValueCallback<String> callback){
            scripts.add(script);super.evaluateJavascript(script,callback);
        }
        String last(){assertFalse(scripts.isEmpty());return scripts.get(scripts.size()-1);}
        int calls(String callback){
            String marker="window."+callback+"(";
            return (int)scripts.stream().filter(s->s.contains(marker)).count();
        }
    }

    private static RecordingWebView ready(CompressionActivity activity){
        WebView previous=ReflectionHelpers.getField(activity,"web");
        RecordingWebView web=new RecordingWebView(activity);
        web.setWebViewClient(shadowOf(previous).getWebViewClient());
        ReflectionHelpers.setField(activity,"web",web);
        activity.setContentView(web);previous.destroy();
        shadowOf(web).getWebViewClient().onPageFinished(web,PAGE);
        return web;
    }
    private static CompressionActivity.Bridge bridge(CompressionActivity activity){
        return ReflectionHelpers.getField(activity,"bridge");
    }
    private static void waitForFiles(CompressionActivity activity)throws Exception{
        ExecutorService io=ReflectionHelpers.getField(activity,"io");
        io.submit(()->{}).get(10,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }
    private static IntentForResult picker(CompressionActivity activity,String action){
        shadowOf(Looper.getMainLooper()).idle();
        IntentForResult request=shadowOf(activity).getNextStartedActivityForResult();
        assertNotNull("Le sélecteur attendu doit réellement être lancé",request);
        assertEquals(action,request.intent.getAction());
        return request;
    }
    private static void dispatch(CompressionActivity activity,IntentForResult request,Uri uri){
        assertTrue(activity.getActivityResultRegistry().dispatchResult(request.requestCode,
                uri==null?Activity.RESULT_CANCELED:Activity.RESULT_OK,uri==null?null:new Intent().setData(uri)));
        shadowOf(Looper.getMainLooper()).idle();
    }
    private static JSONArray args(RecordingWebView web,String callback)throws Exception{
        String script=web.last(),marker="window."+callback+"(";
        int start=script.lastIndexOf(marker);
        assertTrue(script,start>=0);
        return new JSONArray("["+script.substring(start+marker.length(),script.lastIndexOf(");"))+"]");
    }
    private static WebResourceResponse resource(CompressionActivity activity,String url){
        WebView web=ReflectionHelpers.getField(activity,"web");
        return shadowOf(web).getWebViewClient().shouldInterceptRequest(web,url);
    }
    private static byte[] served(CompressionActivity activity,String url)throws Exception{
        WebResourceResponse response=resource(activity,url);
        assertEquals(200,response.getStatusCode());
        try(InputStream in=response.getData()){return in.readAllBytes();}
    }

    // A real, embedded, animated triangle; no external URI or synthetic JSON-only mock.
    private static byte[] animatedGlb(){
        byte[] json=("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],"
                +"\"nodes\":[{\"name\":\"AnimatedTriangle\",\"mesh\":0}],"
                +"\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0},\"indices\":1}]}],"
                +"\"buffers\":[{\"byteLength\":76}],\"bufferViews\":["
                +"{\"buffer\":0,\"byteOffset\":0,\"byteLength\":36,\"target\":34962},"
                +"{\"buffer\":0,\"byteOffset\":36,\"byteLength\":6,\"target\":34963},"
                +"{\"buffer\":0,\"byteOffset\":44,\"byteLength\":8},"
                +"{\"buffer\":0,\"byteOffset\":52,\"byteLength\":24}],\"accessors\":["
                +"{\"bufferView\":0,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\",\"min\":[0,0,0],\"max\":[1,1,0]},"
                +"{\"bufferView\":1,\"componentType\":5123,\"count\":3,\"type\":\"SCALAR\"},"
                +"{\"bufferView\":2,\"componentType\":5126,\"count\":2,\"type\":\"SCALAR\",\"min\":[0],\"max\":[1]},"
                +"{\"bufferView\":3,\"componentType\":5126,\"count\":2,\"type\":\"VEC3\"}],"
                +"\"animations\":[{\"name\":\"OriginalMotion\",\"samplers\":[{\"input\":2,\"output\":3}],"
                +"\"channels\":[{\"sampler\":0,\"target\":{\"node\":0,\"path\":\"translation\"}}]}]}")
                .getBytes(StandardCharsets.UTF_8);
        int jsonLength=(json.length+3)&~3;
        ByteBuffer data=ByteBuffer.allocate(28+jsonLength+76).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46546c67).putInt(2).putInt(data.capacity()).putInt(jsonLength).putInt(0x4e4f534a).put(json);
        while(data.position()<20+jsonLength)data.put((byte)' ');
        data.putInt(76).putInt(0x004e4942);
        for(float value:new float[]{0,0,0,1,0,0,0,1,0})data.putFloat(value);
        data.putShort((short)0).putShort((short)1).putShort((short)2).putShort((short)0);
        data.putFloat(0).putFloat(1);
        for(float value:new float[]{0,0,0,0,0,1})data.putFloat(value);
        return data.array();
    }
    private static final class Original {
        final File file;
        final Uri uri;
        final String url;
        Original(File file,Uri uri,String url){this.file=file;this.uri=uri;this.url=url;}
    }
    private Original importOriginal(CompressionActivity activity,RecordingWebView web)throws Exception{
        File file=documents.newFile();Files.write(file.toPath(),animatedGlb());
        Uri uri=Uri.parse("content://compression.test/original-"+UUID.randomUUID()+".glb");
        shadowOf(activity.getContentResolver()).registerInputStream(uri,new FileInputStream(file));
        bridge(activity).choose();
        IntentForResult request=picker(activity,Intent.ACTION_OPEN_DOCUMENT);
        assertEquals("*/*",request.intent.getType());
        assertTrue(request.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
        dispatch(activity,request,uri);waitForFiles(activity);
        JSONArray loaded=args(web,"compressionLoad");
        assertEquals(animatedGlb().length,loaded.getLong(2));
        return new Original(file,uri,loaded.getString(0));
    }
    private static IntentForResult offer(CompressionActivity activity,byte[] data){
        var bridge=bridge(activity);
        assertTrue(bridge.begin("Triangle-sans-perte.glb",data.length));
        assertTrue(bridge.chunk(Base64.encodeToString(data,Base64.NO_WRAP)));
        bridge.finish();
        IntentForResult request=picker(activity,Intent.ACTION_CREATE_DOCUMENT);
        assertEquals("model/gltf-binary",request.intent.getType());
        assertEquals("Triangle-sans-perte.glb",request.intent.getStringExtra(Intent.EXTRA_TITLE));
        return request;
    }

    private enum Fault { NONE, CORRUPT_AFTER_CLOSE, TRUNCATE_AFTER_CLOSE, FAIL_CLOSE, FAIL_READ }

    /** Real temporary-file descriptors, separate from the fault-injecting stream adapter below. */
    public static final class TestDocumentsProvider extends ContentProvider {
        final Map<String,File> files=new HashMap<>();
        int readOpens,writeOpens;
        @Override public boolean onCreate(){return true;}
        @Override public String getType(Uri uri){return "model/gltf-binary";}
        @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
            MatrixCursor cursor=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
            File file=files.get(uri.toString());if(file!=null)cursor.addRow(new Object[]{file.getName()});
            return cursor;
        }
        @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
            File file=files.get(uri.toString());
            if(file==null)throw new FileNotFoundException("Unknown test document");
            if(mode.contains("w")){
                writeOpens++;
                return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_WRITE_ONLY
                        |ParcelFileDescriptor.MODE_CREATE|ParcelFileDescriptor.MODE_TRUNCATE);
            }
            readOpens++;return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
        @Override public int delete(Uri uri,String where,String[] args){throw new UnsupportedOperationException();}
        @Override public int update(Uri uri,ContentValues values,String where,String[] args){throw new UnsupportedOperationException();}
    }

    /**
     * ContentResolver test adapter backed by an actual temporary document.
     * The writer commits/changes the file on close; each new read opens that file again.
     * This tests the real native export path without relying on a device's document provider.
     */
    private final class Destination {
        final File file;
        final Uri uri=Uri.parse("content://compression.test/export-"+UUID.randomUUID()+".glb");
        final Fault fault;
        final List<String> events=new ArrayList<>();
        boolean writerClosed,readBeforeClose;
        int readOpens;
        Destination(CompressionActivity activity,Fault fault)throws Exception{
            file=documents.newFile();this.fault=fault;
            var resolver=shadowOf(activity.getContentResolver());
            resolver.registerOutputStream(uri,new OutputStream(){
                private FileOutputStream stream;
                private FileOutputStream stream()throws IOException{
                    if(stream==null){events.add("write-open");stream=new FileOutputStream(file);}
                    return stream;
                }
                @Override public void write(int value)throws IOException{stream().write(value);}
                @Override public void write(byte[] bytes,int off,int len)throws IOException{stream().write(bytes,off,len);}
                @Override public void flush()throws IOException{if(stream!=null)stream.flush();}
                @Override public void close()throws IOException{
                    if(writerClosed)return;
                    if(stream!=null)stream.close();
                    writerClosed=true;events.add("write-closed");
                    if(fault==Fault.CORRUPT_AFTER_CLOSE)corruptBin(file);
                    if(fault==Fault.TRUNCATE_AFTER_CLOSE)try(var edit=new RandomAccessFile(file,"rw")){edit.setLength(file.length()-4);}
                    if(fault==Fault.FAIL_CLOSE)throw new IOException("Simulated document commit failure");
                }
            });
            resolver.registerInputStream(uri,new InputStream(){
                private FileInputStream stream;
                private FileInputStream stream()throws IOException{
                    if(stream==null){
                        if(!writerClosed){readBeforeClose=true;throw new IOException("Read before document close");}
                        readOpens++;events.add("read-open");
                        if(fault==Fault.FAIL_READ)throw new IOException("Simulated document read failure");
                        stream=new FileInputStream(file);
                    }
                    return stream;
                }
                @Override public int read()throws IOException{return stream().read();}
                @Override public int read(byte[] bytes,int off,int len)throws IOException{return stream().read(bytes,off,len);}
                @Override public void close()throws IOException{
                    if(stream!=null){stream.close();stream=null;events.add("read-closed");}
                }
            });
        }
    }
    private static void corruptBin(File file)throws IOException{
        try(var edit=new RandomAccessFile(file,"rw")){
            long at=file.length()-1;edit.seek(at);int value=edit.read();edit.seek(at);edit.write(value^1);
        }
    }
    private static void assertOriginal(CompressionActivity activity,Original original)throws Exception{
        assertArrayEquals(animatedGlb(),Files.readAllBytes(original.file.toPath()));
        assertArrayEquals(animatedGlb(),served(activity,original.url));
    }

    @Test public void workerAssetIsServedAndUnrelatedUrlsAreBlocked()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();
            WebView web=ReflectionHelpers.getField(activity,"web");
            assertEquals(PAGE,shadowOf(web).getLastLoadedUrl());
            assertFalse(web.getSettings().getAllowFileAccess());
            assertFalse(web.getSettings().getAllowContentAccess());
            assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW,web.getSettings().getMixedContentMode());
            WebResourceResponse worker=resource(activity,ORIGIN+"/compression/compression-worker.js");
            assertEquals(200,worker.getStatusCode());
            assertEquals("application/javascript",worker.getMimeType());
            try(InputStream in=worker.getData()){assertTrue(in.read()!=-1);}
            for(String url:new String[]{"https://example.net/compression-worker.js",
                    ORIGIN+"/compression/../private",ORIGIN+"/compression/input/unknown.glb",
                    "content://compression.test/private", "file:///sdcard/private.glb"}){
                WebResourceResponse blocked=resource(activity,url);
                assertEquals(url,403,blocked.getStatusCode());blocked.getData().close();
            }
        }
    }

    @Test public void successfulExportIsReadBackAfterCloseAndPreservesBothSources()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            Destination destination=new Destination(activity,Fault.NONE);
            dispatch(activity,offer(activity,animatedGlb()),destination.uri);waitForFiles(activity);
            assertEquals(Arrays.asList("write-open","write-closed","read-open","read-closed"),destination.events);
            assertFalse(destination.readBeforeClose);assertEquals(1,destination.readOpens);
            assertArrayEquals(animatedGlb(),Files.readAllBytes(destination.file.toPath()));
            JSONArray saved=args(web,"compressionSaved");
            assertEquals(animatedGlb().length,saved.getLong(2));
            assertNotEquals(original.url,saved.getString(0));
            assertArrayEquals(animatedGlb(),served(activity,saved.getString(0)));
            assertTrue(web.scripts.get(web.scripts.size()-2).contains("window.compressionMessage("));
            assertEquals(1,web.calls("compressionSaved"));
            assertEquals(0,web.calls("compressionExportError"));
            assertOriginal(activity,original);
        }
    }

    @Test public void realContentProviderDescriptorsAreReopenedInsteadOfReusingTheStagingFile()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            TestDocumentsProvider provider=new TestDocumentsProvider();
            ProviderInfo info=new ProviderInfo();info.authority="compression.provider.test";
            provider.attachInfo(RuntimeEnvironment.getApplication(),info);
            ShadowContentResolver.registerProviderInternal(info.authority,provider);
            File target=documents.newFile();Uri uri=Uri.parse("content://"+info.authority+"/saved.glb");
            provider.files.put(uri.toString(),target);
            dispatch(activity,offer(activity,animatedGlb()),uri);waitForFiles(activity);
            assertEquals(1,provider.writeOpens);assertEquals(1,provider.readOpens);
            assertEquals(1,web.calls("compressionSaved"));
            assertArrayEquals(animatedGlb(),Files.readAllBytes(target.toPath()));
            bridge(activity).reopenSaved();waitForFiles(activity);
            assertEquals(2,provider.readOpens);assertEquals(2,web.calls("compressionSaved"));
            corruptBin(target);
            bridge(activity).reopenSaved();waitForFiles(activity);
            assertEquals(3,provider.readOpens);assertEquals(1,provider.writeOpens);
            assertEquals(2,web.calls("compressionSaved"));assertEquals(1,web.calls("compressionExportError"));
            assertOriginal(activity,original);
        }
    }

    @Test public void sameSizeBinCorruptionDoesNotPassTheReadbackCheck()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            Destination destination=new Destination(activity,Fault.CORRUPT_AFTER_CLOSE);
            dispatch(activity,offer(activity,animatedGlb()),destination.uri);waitForFiles(activity);
            byte[] written=Files.readAllBytes(destination.file.toPath());
            assertEquals(animatedGlb().length,written.length);
            assertArrayEquals(Arrays.copyOf(animatedGlb(),written.length-1),Arrays.copyOf(written,written.length-1));
            assertNotEquals(animatedGlb()[written.length-1],written[written.length-1]);
            assertEquals(1,destination.readOpens);
            assertTrue(web.last(),web.last().contains("window.compressionExportError("));
            assertTrue(web.last().contains("SHA-256"));
            assertEquals(0,web.calls("compressionSaved"));
            assertOriginal(activity,original);
        }
    }

    @Test public void truncatedDestinationIsAnExportErrorNotAValidPreview()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            Destination destination=new Destination(activity,Fault.TRUNCATE_AFTER_CLOSE);
            dispatch(activity,offer(activity,animatedGlb()),destination.uri);waitForFiles(activity);
            assertEquals(animatedGlb().length-4,destination.file.length());
            assertEquals(1,destination.readOpens);
            assertEquals(1,web.calls("compressionExportError"));
            assertEquals(0,web.calls("compressionSaved"));
            assertOriginal(activity,original);
        }
    }

    @Test public void closeAndReadFailuresNeverAnnounceASuccessfulExport()throws Exception{
        for(Fault fault:new Fault[]{Fault.FAIL_CLOSE,Fault.FAIL_READ}){
            try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
                var activity=controller.get();var web=ready(activity);
                Original original=importOriginal(activity,web);
                Destination destination=new Destination(activity,fault);
                dispatch(activity,offer(activity,animatedGlb()),destination.uri);waitForFiles(activity);
                assertTrue(destination.writerClosed);
                assertEquals(fault==Fault.FAIL_CLOSE?0:1,destination.readOpens);
                assertEquals(1,web.calls("compressionExportError"));
                assertEquals(0,web.calls("compressionSaved"));
                assertOriginal(activity,original);
            }
        }
    }

    @Test public void reopenReadsTheActualDocumentAgainAndRejectsAnExternalChange()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            Destination destination=new Destination(activity,Fault.NONE);
            dispatch(activity,offer(activity,animatedGlb()),destination.uri);waitForFiles(activity);
            String firstUrl=args(web,"compressionSaved").getString(0);
            bridge(activity).reopenSaved();waitForFiles(activity);
            String secondUrl=args(web,"compressionSaved").getString(0);
            assertNotEquals(firstUrl,secondUrl);assertEquals(2,destination.readOpens);
            assertArrayEquals(animatedGlb(),served(activity,secondUrl));
            assertEquals(403,resource(activity,firstUrl).getStatusCode());
            corruptBin(destination.file);
            bridge(activity).reopenSaved();waitForFiles(activity);
            assertEquals(3,destination.readOpens);
            assertEquals(2,web.calls("compressionSaved"));
            assertEquals(1,web.calls("compressionExportError"));
            assertTrue(web.last().contains("SHA-256"));
            assertOriginal(activity,original);
        }
    }

    @Test public void partialBridgeTransferCannotOpenTheSavePickerAndCanBeRetried()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);var bridge=bridge(activity);
            byte[] bytes=animatedGlb();
            assertTrue(bridge.begin("Triangle.glb",bytes.length));
            assertTrue(bridge.chunk(Base64.encodeToString(Arrays.copyOf(bytes,bytes.length-4),Base64.NO_WRAP)));
            bridge.choose();shadowOf(Looper.getMainLooper()).idle();
            assertNull("Un nouvel import ne doit pas concurrencer le transfert",shadowOf(activity).getNextStartedActivityForResult());
            bridge.finish();shadowOf(Looper.getMainLooper()).idle();
            assertNull(shadowOf(activity).getNextStartedActivityForResult());
            assertTrue(web.last().contains("incomplet"));assertEquals(0,web.calls("compressionSaved"));
            Destination destination=new Destination(activity,Fault.NONE);
            dispatch(activity,offer(activity,bytes),destination.uri);waitForFiles(activity);
            assertEquals(1,web.calls("compressionSaved"));assertOriginal(activity,original);
        }
    }

    @Test public void pickerCancellationKeepsOriginalAndThePreviousValidatedExport()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            Destination destination=new Destination(activity,Fault.NONE);
            dispatch(activity,offer(activity,animatedGlb()),destination.uri);waitForFiles(activity);
            String savedUrl=args(web,"compressionSaved").getString(0);
            bridge(activity).choose();dispatch(activity,picker(activity,Intent.ACTION_OPEN_DOCUMENT),null);
            assertTrue(web.last().contains("Import annulé"));
            dispatch(activity,offer(activity,animatedGlb()),null);
            assertTrue(web.last().contains("Export annulé"));
            assertEquals(0,web.calls("compressionExportError"));
            assertEquals(1,web.calls("compressionSaved"));assertEquals(1,destination.readOpens);
            assertArrayEquals(animatedGlb(),served(activity,savedUrl));
            assertOriginal(activity,original);
        }
    }

    @Test public void originalDocumentCannotBeChosenAsTheExportTarget()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            ByteArrayOutputStream forbiddenWrites=new ByteArrayOutputStream();
            shadowOf(activity.getContentResolver()).registerOutputStream(original.uri,forbiddenWrites);
            dispatch(activity,offer(activity,animatedGlb()),original.uri);waitForFiles(activity);
            assertEquals(0,forbiddenWrites.size());assertEquals(0,web.calls("compressionSaved"));
            assertTrue(web.last().contains("nouvelle copie"));assertOriginal(activity,original);
        }
    }

    @Test public void lifecycleNotifiesTheViewerWithoutReplacingTheImportedSource()throws Exception{
        try(var controller=Robolectric.buildActivity(CompressionActivity.class).setup()){
            var activity=controller.get();var web=ready(activity);
            Original original=importOriginal(activity,web);
            controller.pause();assertTrue(web.last().contains("window.compressionActive(false)"));
            controller.resume();assertTrue(web.last().contains("window.compressionActive(true)"));
            assertOriginal(activity,original);
        }
    }
}
