package com.chasmet.modeliseur3d.manga;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import androidx.test.platform.app.InstrumentationRegistry;
import com.chasmet.modeliseur3d.R;
import com.chasmet.modeliseur3d.StudioHubActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercises Android's ONNX JNI library and actual platform video codec in an isolated emulator. */
public final class MangaDeviceTest {
    @Test public void hubToPortraitAndRealMp4() throws Exception {
        Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        Context context = inst.getTargetContext();
        File dir = new File(context.getCacheDir(), "qa-manga");
        assertTrue(dir.mkdirs() || dir.isDirectory());
        Activity hub = inst.startActivitySync(new Intent(context, StudioHubActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        try {
            View open = hub.findViewById(R.id.hubManga);
            assertNotNull(open);
            inst.runOnMainSync(() -> open.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, open.getWidth(), open.getHeight()), true));
            screenshot(inst, dir, "hub.png");
            Instrumentation.ActivityMonitor m = inst.addMonitor(MangaActivity.class.getName(), null, false);
            inst.runOnMainSync(() -> assertTrue(open.performClick()));
            Activity editor = inst.waitForMonitorWithTimeout(m, 10000);
            inst.removeMonitor(m);
            assertNotNull("MangaActivity did not open", editor);
            try {
                inst.waitForIdleSync();
                assertNotNull(editor.findViewById(R.id.mangaGenerate));
                screenshot(inst, dir, "manga.png");
                android.content.ContentResolver resolver = context.getContentResolver();
                Bitmap sample = BitmapFactory.decodeResource(context.getResources(),R.drawable.manga_demo);
                for (String extension : new String[]{"jpg","png"}) {
                    android.content.ContentValues meta = new android.content.ContentValues();
                    meta.put("_display_name","Manga-Test." + extension);
                    meta.put("mime_type",extension.equals("jpg")?"image/jpeg":"image/png");
                    android.net.Uri testImage = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,meta);
                    assertNotNull(testImage);
                    try {
                        try (java.io.OutputStream dest = resolver.openOutputStream(testImage)) {
                            if(extension.equals("jpg")) {
                                Bitmap opaque = Bitmap.createBitmap(768,768,Bitmap.Config.ARGB_8888);
                                android.graphics.Canvas canvas = new android.graphics.Canvas(opaque);
                                canvas.drawColor(0xffffffff);
                                canvas.drawBitmap(sample,0,0,null);
                                assertTrue(opaque.compress(Bitmap.CompressFormat.JPEG,97,dest));
                                opaque.recycle();
                            } else assertTrue(sample.compress(Bitmap.CompressFormat.PNG,100,dest));
                        }
                        Bitmap read = MangaInput.load(context,testImage,new AtomicBoolean());
                        assertTrue(android.graphics.Color.alpha(read.getPixel(0,0)) < 100);
                        assertTrue(android.graphics.Color.alpha(read.getPixel(384,192)) > 150);
                        Log.i("MangaTest","Import and alpha verified " + extension);
                        if(extension.equals("png")) {
                            inst.runOnMainSync(() -> {
                                PortraitFrame p=editor.findViewById(R.id.mangaPortrait);
                                p.setPortrait(read);
                                p.zoom(1.05f);
                                p.resetFrame();
                                ((android.widget.Spinner)editor.findViewById(R.id.mangaMotion)).setSelection(1);
                                ((android.widget.Spinner)editor.findViewById(R.id.mangaDuration)).setSelection(1);
                            });
                            screenshot(inst,dir,"imported.png");
                        }
                    } finally { resolver.delete(testImage,null,null); }
                }
                // Then exercise the real editor, including preview and going back.
                View generate = editor.findViewById(R.id.mangaGenerate);
                View panel = editor.findViewById(R.id.mangaResult);
                inst.runOnMainSync(() -> assertTrue(generate.performClick()));
                long until = SystemClock.elapsedRealtime() + 330000;
                AtomicBoolean ready = new AtomicBoolean();
                while (SystemClock.elapsedRealtime() < until && !ready.get()) {
                    SystemClock.sleep(1200);
                    inst.runOnMainSync(() -> ready.set(panel.isShown()));
                }
                assertTrue("No preview after rendering",ready.get());
                android.widget.VideoView video = editor.findViewById(R.id.mangaPreview);
                screenshot(inst,dir,"preview.png");
                android.content.ContentValues fields = new android.content.ContentValues();
                fields.put("_display_name","Test-Export.mp4");
                fields.put("mime_type","video/mp4");
                android.net.Uri movie = resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,fields);
                assertNotNull(movie);
                try {
                    java.lang.reflect.Method method = MangaActivity.class.getDeclaredMethod("copyVideo",android.net.Uri.class);
                    method.setAccessible(true);
                    inst.runOnMainSync(() -> {
                        try { method.invoke(editor,movie); }
                        catch(Exception ex) { throw new RuntimeException(ex); }
                    });
                    SystemClock.sleep(2200);
                    File export = new File(dir,"export.mp4");
                    try (java.io.InputStream in = resolver.openInputStream(movie);
                        java.io.FileOutputStream out = new java.io.FileOutputStream(export)) {
                        byte[] b=new byte[65536]; int n;
                        while ((n=in.read(b))!=-1) out.write(b,0,n);
                    }
                    try(MediaMetadataRetriever probe=new MediaMetadataRetriever()) {
                        probe.setDataSource(export.getAbsolutePath());
                        assertEquals("36",probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
                        assertNotNull(probe.getFrameAtTime(1500000L,MediaMetadataRetriever.OPTION_CLOSEST));
                        Log.i("MangaTest","Export MP4 via MediaStore read back, 36 frames, bytes "+export.length());
                    }
                } finally {resolver.delete(movie,null,null);}
                inst.runOnMainSync(() -> {
                    assertTrue(video.getWidth()>0 && video.getHeight()>0);
                    assertTrue("Preview does not play",video.isPlaying());
                    assertTrue("clip duration " + video.getDuration(), video.getDuration() >= 1900);
                    assertTrue(editor.findViewById(R.id.mangaPlayback).performClick());
                    assertTrue(editor.findViewById(R.id.mangaEdit).performClick());
                    assertFalse(panel.isShown());
                });
                Log.i("MangaTest","Complete editor to MP4 to editor passed");
            } finally {
                inst.runOnMainSync(editor::finish);
            }
            inst.waitForIdleSync();
            assertFalse(hub.isFinishing());
            assertFalse(hub.isDestroyed());
            assertTrue(open.isEnabled());
        } finally {
            inst.runOnMainSync(hub::finish);
        }
    }

    private static void screenshot(Instrumentation inst, File dir, String name) throws Exception {
        inst.waitForIdleSync();
        SystemClock.sleep(450);
        Bitmap b = inst.getUiAutomation().takeScreenshot();
        if (b != null) {
            save(b, new File(dir, name));
            b.recycle();
        }
    }

    private static void save(Bitmap b, File f) throws Exception {
        try (FileOutputStream stream = new FileOutputStream(f)) {
            assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
    }

    private static void render(Context context, File dir) throws Exception {
        Bitmap image = BitmapFactory.decodeResource(context.getResources(), R.drawable.manga_demo);
        assertNotNull(image);
        Bitmap input = Bitmap.createScaledBitmap(image, 512, 512, true);
        File first = new File(dir, "frame0.png");
        File second = new File(dir, "frame1.png");
        long start = SystemClock.elapsedRealtime();
        try (MangaEngine engine = new MangaEngine(context, input)) {
            float[] pose = new float[45];
            Bitmap a = engine.render(pose, 0xffe7eefa);
            save(a, first);
            pose[12] = pose[13] = 1f;
            pose[40] = 0.45f;
            Bitmap b = engine.render(pose, 0xffe7eefa);
            save(b, second);
            assertEquals(512, b.getWidth());
            assertEquals(512, b.getHeight());
            assertFalse("Identical poses", Arrays.equals(java.nio.file.Files.readAllBytes(first.toPath()),
                    java.nio.file.Files.readAllBytes(second.toPath())));
        }
        Log.i("MangaTest", "Two neural frames in ms: " + (SystemClock.elapsedRealtime() - start));
        File clip = new File(dir, "loop.mp4");
        MangaMp4.encode(clip, Arrays.asList(first, second, first, second), 8, new AtomicBoolean());
        assertTrue(clip.length() > 0);
        try (MediaMetadataRetriever probe = new MediaMetadataRetriever()) {
            probe.setDataSource(clip.getAbsolutePath());
            assertEquals("512", probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            assertEquals("512", probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            assertEquals("4", probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
            Bitmap frame = probe.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST);
            assertNotNull(frame);
            frame.recycle();
        }
        Log.i("MangaTest", "Decoded 512x512 AVC container, bytes: " + clip.length());
    }
}
