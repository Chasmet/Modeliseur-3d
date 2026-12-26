package com.chasmet.modeliseur3d;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.TextView;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebSettings;
import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import androidx.appcompat.app.AlertDialog;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import com.chasmet.modeliseur3d.update.UpdateManager;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.fakes.RoboCursor;
import org.robolectric.shadows.ShadowActivity.IntentForResult;
import org.robolectric.shadows.ShadowDialog;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class StudioNavigationTest {
    @Test public void toolsAndLocalNoticesRemainAvailable() throws Exception {
        try(var controller=Robolectric.buildActivity(StudioHubActivity.class).setup()){
            var hub=controller.get();
            assertEquals("Sync 3D",hub.getString(R.string.app_name));
            assertEquals("Sync Atelier",hub.getString(R.string.hub_creator));
            assertEquals("Sync Motion",hub.getString(R.string.hub_animator));
            assertEquals("Sync animation manga",hub.getString(R.string.manga_title));
            assertEquals(hub.findViewById(R.id.hubAnimate).getParent(),hub.findViewById(R.id.hubManga).getParent());
            assertNotNull(((TextView)hub.findViewById(R.id.hubSettings)).getCompoundDrawablesRelative()[0]);
            for(String file:new String[]{"models/TripoSR-NOTICE.txt","models/TripoSR-LICENSE.txt",
                    "models/FaceMesh-NOTICE.txt","models/FaceMesh-LICENSE.txt","THIRD_PARTY_NOTICES.txt",
                    "licenses/three-MIT.txt","licenses/onnx-runtime-MIT.txt",
                    "licenses/depth-anything-v2-small-NOTICE.txt","licenses/depth-anything-v2-small-Apache-2.0.txt",
                    "licenses/androidx-exifinterface-Apache-2.0.txt"}){
                try(InputStream in=hub.getAssets().open(file)){assertTrue(file,in.read()!=-1);}
            }
            assertEquals("Sync Photo · Préparation locale",SyncUi.progress("Préparation locale de TripoSR","Sync Photo"));
        }
    }

    @Test public void bundledStudioIncludesTheControllerAndBothEditableSeries() throws Exception {
        var assets = RuntimeEnvironment.getApplication().getAssets();
        try (InputStream html = assets.open("studio/index.html");
             InputStream js = assets.open("studio/studio.js");
             InputStream css = assets.open("studio/studio.css")) {
            String page = new String(html.readAllBytes(), StandardCharsets.UTF_8);
            String script = new String(js.readAllBytes(), StandardCharsets.UTF_8);
            String style = new String(css.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(page.contains("id=\"combatSheet\""));
            assertTrue(page.contains("data-limb=\"punch\""));
            assertTrue(page.contains("data-limb=\"kick\""));
            assertTrue(page.contains("id=\"fitProfile\"") && page.contains("id=\"families\""));
            assertTrue(script.contains("sync30Profile") && script.contains("WingTip"));
            assertTrue(script.contains("dodge_left") && script.contains("dodge_right"));
            assertTrue(script.contains("breaststroke") && script.contains("swim_dive"));
            assertTrue(script.contains("kick_left") && script.contains("kick_combo"));
            assertTrue(script.contains("sync30Pattern") && script.contains("punch_right"));
            assertTrue(style.contains("#combatSheet") && style.contains("[data-op=punch]"));
        }
    }

    @Before public void setupScheduler() {
        // Robolectric does not run AndroidX Startup for this test configuration.
        var app = RuntimeEnvironment.getApplication();
        UpdateManager.prefs(app).edit().putBoolean("automatic",false).commit();
        try { WorkManager.getInstance(app); }
        catch (IllegalStateException unavailable) {
            WorkManager.initialize(app,new Configuration.Builder().build());
        }
    }

    @Test public void twoSeparateWorkshopsKeepOriginalHomeAndSettings(){
        try(var controller=Robolectric.buildActivity(StudioHubActivity.class).setup()){
            var hub=controller.get();
            int[] ids={R.id.hubCreate,R.id.hubAnimate,R.id.hubSettings,R.id.hubCompress,R.id.hubManga};
            Class<?>[] classes={HomeActivity.class,AnimationStudioActivity.class,SettingsActivity.class,
                    CompressionActivity.class,com.chasmet.modeliseur3d.manga.MangaActivity.class};
            for(int i=0;i<ids.length;i++){
                assertTrue(hub.findViewById(ids[i]).performClick());
                assertEquals(classes[i].getName(),shadowOf(hub).getNextStartedActivity().getComponent().getClassName());
            }
            assertEquals(View.GONE,hub.findViewById(R.id.hubRecent).getVisibility());
        }
    }

    @Test public void hubReflectsNewReleasesWhileVisibleAndHidesInstalledOnes() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        var installed=shadowOf(app.getPackageManager()).getInternalMutablePackageInfo(app.getPackageName());
        installed.versionName="6.23.0";
        var prefs=UpdateManager.prefs(app);
        prefs.edit().remove("pending").commit();
        try(var controller=Robolectric.buildActivity(StudioHubActivity.class).setup()){
            var hub=controller.get();
            TextView label=hub.findViewById(R.id.hubSettings);
            assertEquals(hub.getString(R.string.hub_settings),label.getText().toString());
            prefs.edit().putString("pending","6.24.0").commit();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(hub.getString(R.string.hub_update,"6.24.0"),label.getText().toString());
            controller.pause();
            installed.versionName="6.24.0";
            controller.resume();
            assertEquals(hub.getString(R.string.hub_settings),label.getText().toString());
        }
    }

    @Test public void lastModelRemainsInPlace() throws Exception {
        try(var controller=Robolectric.buildActivity(StudioHubActivity.class).setup()){
            var hub=controller.get();
            String id="13371551000011112222333344445555";
            File file=new File(hub.getFilesDir(),"cloud_models/"+id+".glb");
            file.getParentFile().mkdirs();
            try(FileOutputStream s=new FileOutputStream(file)){s.write(100);}
            hub.getSharedPreferences("offline_workshop",0).edit().putString("last",id).commit();
            controller.pause().resume();
            assertEquals(View.VISIBLE,hub.findViewById(R.id.hubRecent).getVisibility());
            hub.findViewById(R.id.hubRecent).performClick();
            Intent i=shadowOf(hub).getNextStartedActivity();
            assertEquals(id,i.getStringExtra("job"));
            assertEquals(AnimationStudioActivity.class.getName(),i.getComponent().getClassName());
            assertEquals(1,file.length());
        }
    }

    @Test public void webViewHasNoDirectFileAccessOrExternalResources(){
        try(var controller=Robolectric.buildActivity(AnimationStudioActivity.class).setup()){
            var activity=controller.get();
            WebView web=ReflectionHelpers.getField(activity,"view");
            assertEquals("https://modeliseur.local/studio/index.html",shadowOf(web).getLastLoadedUrl());
            assertFalse(web.getSettings().getAllowFileAccess());
            assertFalse(web.getSettings().getAllowContentAccess());
            assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW,web.getSettings().getMixedContentMode());
            for(String url:new String[]{"https://example.net/studio/studio.js","https://modeliseur.local/model/missing.glb","content://documents/x","file:///sdcard/input.glb","https://modeliseur.local/studio/../private"}){
                WebResourceResponse r=ReflectionHelpers.callInstanceMethod(activity,"resource",
                        ReflectionHelpers.ClassParameter.from(String.class,url));
                assertEquals(403,r.getStatusCode());
            }
        }
    }

    // This small GLB envelope exercises the native file boundary only. The
    // studio tests validate actual meshes and animation data in the JS codec.
    private static byte[] envelope() {
        byte[] json = ("{\"asset\":{\"version\":\"2.0\"},\"skins\":[{\"joints\":[0]}],"
                + "\"animations\":[{\"channels\":[{}]}],\"buffers\":[{\"byteLength\":4}]}")
                .getBytes(StandardCharsets.UTF_8);
        int n=(json.length+3)&~3;
        ByteBuffer b=ByteBuffer.allocate(28+n+4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(n).putInt(0x4e4f534a).put(json);
        while (b.position()<20+n) b.put((byte)' ');
        return b.putInt(4).putInt(0x004e4942).putInt(42).array();
    }

    private static AnimationStudioActivity.Bridge studio(AnimationStudioActivity a) {
        WebView web=ReflectionHelpers.getField(a,"view");
        shadowOf(web).getWebViewClient().onPageFinished(web,"https://modeliseur.local/studio/index.html");
        return ReflectionHelpers.getField(a,"bridge");
    }

    private static void waitForFiles(AnimationStudioActivity a) throws Exception {
        ExecutorService io=ReflectionHelpers.getField(a,"io");
        io.submit(()->{}).get(10,TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static String lastScript(AnimationStudioActivity a) {
        WebView web=ReflectionHelpers.getField(a,"view");
        return shadowOf(web).getLastEvaluatedJavascript();
    }

    private static IntentForResult picker(AnimationStudioActivity a, String action) {
        IntentForResult r=shadowOf(a).getNextStartedActivityForResult();
        assertNotNull(r);
        assertEquals(action,r.intent.getAction());
        assertEquals("*/*",r.intent.getType());
        assertTrue(r.intent.hasCategory(Intent.CATEGORY_OPENABLE));
        assertTrue(r.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
        assertFalse(r.intent.hasExtra(Intent.EXTRA_MIME_TYPES));
        return r;
    }

    private static void dispatch(AnimationStudioActivity a,IntentForResult r,Intent data) {
        assertTrue(a.getActivityResultRegistry().dispatchResult(r.requestCode,
                data == null ? Activity.RESULT_CANCELED : Activity.RESULT_OK,data));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static org.json.JSONArray sourceArgs(AnimationStudioActivity a) throws Exception {
        String js=lastScript(a);
        assertTrue(js,js.startsWith("window.studioLoad("));
        assertFalse(js.contains("content://"));
        return new org.json.JSONArray("["+js.substring(js.indexOf('(')+1,js.length()-1)+"]");
    }

    @Test public void phoneButtonBypassesGalleryAndReadsStreamWithoutNameSizeOrMime() throws Exception {
        try(var controller=Robolectric.buildActivity(AnimationStudioActivity.class).setup()){
            var a=controller.get();
            var bridge=studio(a);
            File local=new File(a.getFilesDir(),"cloud_models/8fdcedbc000011112222333344445555.glb");
            local.getParentFile().mkdirs();
            try(var out=new FileOutputStream(local)){out.write(envelope());}
            bridge.open();
            var initial=picker(a,Intent.ACTION_OPEN_DOCUMENT);
            dispatch(a,initial,null);
            assertTrue(lastScript(a).contains("annulé"));
            bridge.open();
            var second=picker(a,Intent.ACTION_OPEN_DOCUMENT);
            Uri provider=Uri.parse("content://files.example/document/4522");
            shadowOf(a.getContentResolver()).registerInputStream(provider,new ByteArrayInputStream(envelope()));
            dispatch(a,second,new Intent().setData(provider));
            waitForFiles(a);
            var args=sourceArgs(a);
            assertEquals("Personnage.glb",args.getString(1));
            String url=args.getString(0);
            assertTrue(url.startsWith("https://modeliseur.local/model/"));
            WebResourceResponse r=ReflectionHelpers.callInstanceMethod(a,"resource",
                    ReflectionHelpers.ClassParameter.from(String.class,url));
            assertEquals(200,r.getStatusCode());
            try(InputStream in=r.getData()){ assertArrayEquals(envelope(),in.readAllBytes()); }
            assertEquals(envelope().length,local.length());
        }
    }

    @Test public void alternativePickerAcceptsClipDataAndEscapesSpecialNames() throws Exception {
        try(var controller=Robolectric.buildActivity(AnimationStudioActivity.class).setup()){
            var a=controller.get();
            var bridge=studio(a);
            bridge.browse();
            dispatch(a,picker(a,Intent.ACTION_GET_CONTENT),new Intent().setData(Uri.parse("file:///private.glb")));
            assertTrue(lastScript(a).startsWith("window.studioMessage("));
            bridge.browse();
            var request=picker(a,Intent.ACTION_GET_CONTENT);
            Uri uri=Uri.parse("content://files.example/42");
            var resolver=shadowOf(a.getContentResolver());
            String original="L’été \"Kayro\" & 100% (1).GLB";
            RoboCursor info=new RoboCursor();
            info.setColumnNames(Collections.singletonList(OpenableColumns.DISPLAY_NAME));
            info.setResults(new Object[][]{{original}});
            resolver.setCursor(uri,info);
            resolver.registerInputStream(uri,new ByteArrayInputStream(envelope()));
            Intent data=new Intent();
            data.setClipData(ClipData.newRawUri("GLB",uri));
            dispatch(a,request,data);
            waitForFiles(a);
            assertEquals(original,sourceArgs(a).getString(1));
        }
    }

    @Test public void creationsOpensOnlyLocalProjectsAndNeverLaunchesThePicker() throws Exception {
        try(var controller=Robolectric.buildActivity(AnimationStudioActivity.class).setup()){
            var a=controller.get();
            var bridge=studio(a);
            bridge.creations();
            waitForFiles(a);
            assertTrue(lastScript(a).contains("Aucune création"));
            assertNull(shadowOf(a).getNextStartedActivityForResult());
            File f=new File(a.getFilesDir(),"cloud_models/89abcdef000011112222333344445555.glb");
            f.getParentFile().mkdirs();
            try(var out=new FileOutputStream(f)){out.write(envelope());}
            bridge.creations();
            waitForFiles(a);
            AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            var list=dialog.getListView();
            assertEquals(1,list.getAdapter().getCount());
            assertTrue(list.getItemAtPosition(0).toString().contains("89abcdef"));
            list.performItemClick(null,0,0);
            waitForFiles(a);
            assertTrue(sourceArgs(a).getString(1).contains("89abcdef"));
            assertNull(shadowOf(a).getNextStartedActivityForResult());
        }
    }

    @Test public void badFileAllowsRetryAndExportWritesNewCopy() throws Exception {
        try(var controller=Robolectric.buildActivity(AnimationStudioActivity.class).setup()){
            var a=controller.get();
            var bridge=studio(a);
            var resolver=shadowOf(a.getContentResolver());
            Uri bad=Uri.parse("content://files.example/bad.glb");
            resolver.registerInputStream(bad,new ByteArrayInputStream(new byte[]{1,2,3}));
            bridge.open();
            dispatch(a,picker(a,Intent.ACTION_OPEN_DOCUMENT),new Intent().setData(bad));
            waitForFiles(a);
            assertTrue(lastScript(a).contains("GLB 2.0"));
            bridge.open();
            Uri good=Uri.parse("content://files.example/good.glb");
            byte[] data=envelope();
            resolver.registerInputStream(good,new ByteArrayInputStream(data));
            dispatch(a,picker(a,Intent.ACTION_OPEN_DOCUMENT),new Intent().setData(good));
            waitForFiles(a);
            sourceArgs(a);
            assertTrue(bridge.begin("Kayro-anime.glb",data.length));
            assertTrue(bridge.chunk(android.util.Base64.encodeToString(data,android.util.Base64.NO_WRAP)));
            bridge.finish();
            var save=shadowOf(a).getNextStartedActivityForResult();
            assertNotNull(save);
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,save.intent.getAction());
            assertEquals("Kayro-anime.glb",save.intent.getStringExtra(Intent.EXTRA_TITLE));
            ByteArrayOutputStream written=new ByteArrayOutputStream();
            Uri dest=Uri.parse("content://files.example/second.glb");
            resolver.registerOutputStream(dest,written);
            dispatch(a,save,new Intent().setData(dest));
            waitForFiles(a);
            assertArrayEquals(data,written.toByteArray());
            assertTrue(lastScript(a).startsWith("window.studioSaved(true,"));
        }
    }
}
