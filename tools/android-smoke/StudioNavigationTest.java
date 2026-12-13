package com.chasmet.modeliseur3d;

import android.content.Intent;
import android.view.View;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebSettings;
import java.io.File;
import java.io.FileOutputStream;
import androidx.work.Configuration;
import androidx.work.WorkManager;
import com.chasmet.modeliseur3d.update.UpdateManager;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.RuntimeEnvironment;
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
            int[] ids={R.id.hubCreate,R.id.hubAnimate,R.id.hubSettings};
            Class<?>[] classes={HomeActivity.class,AnimationStudioActivity.class,SettingsActivity.class};
            for(int i=0;i<ids.length;i++){
                assertTrue(hub.findViewById(ids[i]).performClick());
                assertEquals(classes[i].getName(),shadowOf(hub).getNextStartedActivity().getComponent().getClassName());
            }
            assertEquals(View.GONE,hub.findViewById(R.id.hubRecent).getVisibility());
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
}
