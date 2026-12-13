package com.chasmet.modeliseur3d.assets;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebSettings;
import com.chasmet.modeliseur3d.AnimationStudioActivity;
import com.chasmet.modeliseur3d.HomeActivity;
import com.chasmet.modeliseur3d.R;
import com.chasmet.modeliseur3d.StudioHubActivity;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;
import org.json.JSONObject;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class PublicOfflineSmokeTest {
    @Test public void actualBundledCataloguePreservesMetadataAndBinary() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        assertEquals(259, Asset3DCatalog.all().size());
        int count=0;
        for(Asset3DItem item:Asset3DCatalog.all()) {
            if(item.isGenerated()) continue;
            count++;
            byte[] original;
            try(InputStream in=c.getAssets().open("catalogue/"+item.getId()+".glb")){original=in.readAllBytes();}
            File file=Asset3DDownloader.download(c,item,null);
            assertTrue(item.getId(),Asset3DDownloader.isDownloaded(c,item));
            byte[] copied=Files.readAllBytes(file.toPath());
            int a=ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN).getInt(12);
            int b=ByteBuffer.wrap(copied).order(ByteOrder.LITTLE_ENDIAN).getInt(12);
            JSONObject metadata=new JSONObject(new String(copied,20,b,StandardCharsets.UTF_8));
            JSONObject note=metadata.getJSONObject("asset").getJSONObject("extras").getJSONObject("sync3dAttribution");
            assertEquals(item.getCredit(),note.getString("credit"));
            assertEquals(item.getSourceUrl(),note.getString("source"));
            assertArrayEquals(item.getId(),Arrays.copyOfRange(original,20+a,original.length),Arrays.copyOfRange(copied,20+b,copied.length));
            assertTrue(new File(file.getParentFile(),item.getId()+"_LICENCE.txt").isFile());
            assertEquals(file,Asset3DDownloader.download(c,item,null));
        }
        assertEquals(12,count);
    }
    @Test public void publicNavigationAndLocalStudioBoundary() throws Exception {
        try(var controller=Robolectric.buildActivity(StudioHubActivity.class).setup()){
            var hub=controller.get();
            assertTrue(hub.findViewById(R.id.hubCreate).performClick());
            assertEquals(HomeActivity.class.getName(),shadowOf(hub).getNextStartedActivity().getComponent().getClassName());
            assertTrue(hub.findViewById(R.id.hubAnimate).performClick());
            assertEquals(AnimationStudioActivity.class.getName(),shadowOf(hub).getNextStartedActivity().getComponent().getClassName());
        }
        try(var controller=Robolectric.buildActivity(AnimationStudioActivity.class).setup()){
            var activity=controller.get();
            WebView web=ReflectionHelpers.getField(activity,"view");
            assertFalse(web.getSettings().getAllowFileAccess());
            assertFalse(web.getSettings().getAllowContentAccess());
            assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW,web.getSettings().getMixedContentMode());
            for(String url:new String[]{"https://modeliseur.local/studio/index.html","https://modeliseur.local/studio/studio.js","https://modeliseur.local/studio/studio.css"}){
                WebResourceResponse r=ReflectionHelpers.callInstanceMethod(activity,"resource",ReflectionHelpers.ClassParameter.from(String.class,url));
                assertEquals(url,200,r.getStatusCode());
                try(InputStream in=r.getData()){assertTrue(url,in.read()!=-1);}
            }
            for(String url:new String[]{"https://example.net/studio/studio.js","https://modeliseur.local/model/missing.glb","content://documents/x","file:///sdcard/input.glb","https://modeliseur.local/studio/../private"}){
                WebResourceResponse r=ReflectionHelpers.callInstanceMethod(activity,"resource",ReflectionHelpers.ClassParameter.from(String.class,url));
                assertEquals(url,403,r.getStatusCode());
            }
        }
    }
    @Test public void publicManifestNoNetworkOrConnector() throws Exception {
        Context c=RuntimeEnvironment.getApplication();
        String[] permissions=c.getPackageManager().getPackageInfo(c.getPackageName(),PackageManager.GET_PERMISSIONS).requestedPermissions;
        assertNotNull(permissions);
        assertFalse(Arrays.asList(permissions).contains("android.permission.INTERNET"));
        assertFalse(Arrays.asList(permissions).contains("android.permission.ACCESS_NETWORK_STATE"));
        try {Class.forName("com.chasmet.modeliseur3d.mcp.McpConnectionService");fail("MCP still packaged");}
        catch(ClassNotFoundException expected){}
        try {Class.forName("com.chasmet.modeliseur3d.cloud.CloudApi");fail("Cloud still packaged");}
        catch(ClassNotFoundException expected){}
    }
}
