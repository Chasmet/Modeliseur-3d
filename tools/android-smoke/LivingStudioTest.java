package com.chasmet.modeliseur3d;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.util.Base64;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowActivity.IntentForResult;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Isolated SAF picker and save callbacks. The JS tests validate scene content. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class LivingStudioTest {
    private static AnimationStudioActivity.Bridge start(AnimationStudioActivity a) {
        WebView view = ReflectionHelpers.getField(a, "view");
        shadowOf(view).getWebViewClient().onPageFinished(view, "https://modeliseur.local/studio/index.html");
        return ReflectionHelpers.getField(a, "bridge");
    }

    private static String result(AnimationStudioActivity a, IntentForResult request, Intent data) throws Exception {
        assertTrue(a.getActivityResultRegistry().dispatchResult(request.requestCode, Activity.RESULT_OK, data));
        shadowOf(Looper.getMainLooper()).idle();
        ExecutorService io = ReflectionHelpers.getField(a, "io");
        io.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        WebView view = ReflectionHelpers.getField(a, "view");
        return shadowOf(view).getLastEvaluatedJavascript();
    }

    private static WebResourceResponse fetch(AnimationStudioActivity a, String url) {
        return ReflectionHelpers.callInstanceMethod(a, "resource",
                ReflectionHelpers.ClassParameter.from(String.class, url));
    }

    @Test public void twoOpaqueIndependentModelStreamsAreReadableJustOnce() throws Exception {
        try (var controller = Robolectric.buildActivity(AnimationStudioActivity.class).setup()) {
            var a = controller.get();
            var bridge = start(a);
            bridge.openLiving();
            var picker = shadowOf(a).getNextStartedActivityForResult();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.getAction());
            assertTrue(picker.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
            byte[] glb = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN).putInt(0x46546c67)
                    .putInt(2).putInt(36).putInt(4).putInt(0x4e4f534a).putInt(0x20207d7b)
                    .putInt(4).putInt(0x004e4942).putInt(42).array();
            Uri first = Uri.parse("content://local.provider/first");
            Uri second = Uri.parse("content://local.provider/second");
            var resolver = shadowOf(a.getContentResolver());
            resolver.registerInputStream(first, new ByteArrayInputStream(glb));
            resolver.registerInputStream(second, new ByteArrayInputStream(glb));
            var selection = ClipData.newRawUri("GLB", first);
            selection.addItem(new ClipData.Item(second));
            var intent = new Intent().setData(first);
            intent.setClipData(selection);
            String js = result(a,picker,intent);
            assertTrue(js, js.startsWith("window.livingLoad("));
            assertFalse(js.contains("content://"));
            Map<String,?> files = ReflectionHelpers.getField(a,"living");
            assertEquals(2, files.size());
            for (String url : new ArrayList<>(files.keySet())) {
                var response = fetch(a,url);
                assertEquals(200,response.getStatusCode());
                try (InputStream input = response.getData()) { assertArrayEquals(glb,input.readAllBytes()); }
                assertEquals(403,fetch(a,url).getStatusCode());
            }
        }
    }

    @Test public void projectsUseTheirOwnPickerAndCheckSavedBytes() throws Exception {
        try (var controller = Robolectric.buildActivity(AnimationStudioActivity.class).setup()) {
            var a = controller.get();
            var bridge = start(a);
            byte[] data = "SYNC3D01....{}".getBytes(StandardCharsets.US_ASCII);
            var resolver = shadowOf(a.getContentResolver());
            var original = Uri.parse("content://local.provider/scene");
            resolver.registerInputStream(original,new ByteArrayInputStream(data));
            bridge.openProject();
            var open = shadowOf(a).getNextStartedActivityForResult();
            assertFalse(open.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
            String js = result(a,open,new Intent().setData(original));
            assertTrue(js,js.startsWith("window.livingProject("));
            assertFalse(js.contains("content://"));
            assertTrue(bridge.beginProject("Berge",data.length));
            assertTrue(bridge.chunk(Base64.encodeToString(data,Base64.NO_WRAP)));
            bridge.finish();
            var save = shadowOf(a).getNextStartedActivityForResult();
            assertEquals(Intent.ACTION_CREATE_DOCUMENT,save.intent.getAction());
            assertEquals("Berge.syncscene",save.intent.getStringExtra(Intent.EXTRA_TITLE));
            var target = Uri.parse("content://local.provider/copy");
            var written = new ByteArrayOutputStream();
            resolver.registerOutputStream(target,written);
            resolver.registerInputStream(target,new ByteArrayInputStream(data));
            String done = result(a,save,new Intent().setData(target));
            assertTrue(done,done.startsWith("window.livingSaved(true,"));
            assertArrayEquals(data,written.toByteArray());
        }
    }
}
