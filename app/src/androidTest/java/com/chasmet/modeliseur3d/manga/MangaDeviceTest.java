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
                render(context, dir);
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
