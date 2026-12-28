package com.chasmet.modeliseur3d;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Color;
import com.chasmet.modeliseur3d.model.TripoSREngine;
import java.io.*;
import java.util.concurrent.CancellationException;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/** Real PNG I/O. Only transparent and uniform backgrounds, no model execution. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, application=Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Sf3dPhotoCacheTest {
    @Rule public final TemporaryFolder dir = new TemporaryFolder();
    private File input, prepared;
    private Sf3dPhotoCache cache;
    private String message = "";
    private final TripoSREngine.Progress progress = new TripoSREngine.Progress() {
        public void update(String text) { message = text; }
        public void check() {}
    };

    @Before public void init() {
        input = new File(dir.getRoot(), "input.png");
        prepared = new File(dir.getRoot(), "prepared.png");
        cache = new Sf3dPhotoCache(input, prepared);
    }

    private void writePhoto(int background) throws IOException {
        Bitmap image = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        try (FileOutputStream stream = new FileOutputStream(input)) {
            image.eraseColor(background);
            for (int y = 16; y < 32; y++) for (int x = 16; x < 32; x++) image.setPixel(x, y, Color.RED);
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally { image.recycle(); }
    }

    @Test public void previewAndGenerationUseTheSameCutoutAfterReopening() throws Exception {
        writePhoto(Color.TRANSPARENT);
        assertFalse(cache.ready(35, true));
        Bitmap first = cache.load(RuntimeEnvironment.getApplication(), 35, true, progress);
        assertEquals(20, first.getWidth());
        assertEquals("Transparence PNG", cache.method());
        assertTrue(cache.ready(35, true));
        assertFalse(cache.ready(35, false));
        assertNull(cache.current(35, false));
        Sf3dPhotoCache restored = new Sf3dPhotoCache(input, prepared);
        Bitmap second = restored.load(RuntimeEnvironment.getApplication(), 35, true, progress);
        assertTrue(message.contains("réutilisé"));
        assertNotSame(first, second);
        first.recycle();
        assertEquals(Color.RED, second.getPixel(10, 10));
        assertEquals(0, Color.alpha(second.getPixel(0, 0)));
        second.recycle();
        restored.clear();
        assertTrue(input.isFile());
        assertNull(cache.current(35, true));
        assertFalse(prepared.exists());
    }

    @Test public void reimportPreservesCutoutAndRegionKeyOnlyForIdenticalPhoto() throws Exception {
        Bitmap image = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        try {
            image.eraseColor(Color.TRANSPARENT);
            for (int y = 16; y < 32; y++) for (int x = 16; x < 32; x++) image.setPixel(x, y, Color.RED);
            assertTrue(cache.importBitmap(image));
            assertTrue(input.setLastModified(1500000000000L));
            cache.load(RuntimeEnvironment.getApplication(), 35, true, progress).recycle();
            String key = cache.key(35, true);
            Sf3dPhotoCache reopened = new Sf3dPhotoCache(input, prepared);
            assertFalse(reopened.importBitmap(image));
            assertEquals(key, reopened.key(35, true));
            assertTrue(reopened.ready(35, true));
            assertFalse(reopened.ready(36, true));
            Bitmap restored = reopened.current(35, true);
            assertNotNull(restored);
            restored.recycle();
            image.setPixel(16, 16, Color.BLUE);
            try {
                reopened.importBitmap(image, () -> {throw new CancellationException();});
                fail("an interrupted compression must not replace the input");
            } catch (CancellationException expected) { }
            assertEquals(key, reopened.key(35, true));
            Bitmap previous = reopened.current(35, true);
            assertNotNull(previous);
            previous.recycle();
            assertFalse(new File(input.getPath() + ".part").exists());
            assertTrue(reopened.importBitmap(image));
            assertNull(reopened.current(35, true));
            assertFalse(prepared.exists());
            assertFalse(new File(input.getPath() + ".part").exists());
        } finally { image.recycle(); }
    }

    @Test public void staleCorruptAndCancelledInputsAreNotCommitted() throws Exception {
        writePhoto(Color.WHITE);
        cache.load(RuntimeEnvironment.getApplication(), 35, false, progress).recycle();
        assertFalse(cache.ready(36, false));
        assertNull(cache.current(36, false));
        try (RandomAccessFile out = new RandomAccessFile(prepared, "rw")) { out.write(0); }
        assertNull(cache.current(35, false));
        cache.load(RuntimeEnvironment.getApplication(), 35, false, progress).recycle();
        try {
            cache.load(RuntimeEnvironment.getApplication(), 36, false, new TripoSREngine.Progress() {
                public void update(String text) {}
                public void check() { throw new CancellationException(); }
            });
            fail("Expected cancellation");
        } catch (CancellationException expected) { /* Existing result remains usable. */ }
        Bitmap kept = cache.current(35, false);
        assertNotNull(kept);
        kept.recycle();
        long time = input.lastModified();
        try (RandomAccessFile out = new RandomAccessFile(input, "rw")) { out.write(0); }
        assertTrue(input.setLastModified(time));
        assertNull(cache.current(35, false));
    }
}
