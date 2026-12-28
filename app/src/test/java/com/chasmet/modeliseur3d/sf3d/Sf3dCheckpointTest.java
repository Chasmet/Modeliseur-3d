package com.chasmet.modeliseur3d.sf3d;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class Sf3dCheckpointTest {
    @Rule public final TemporaryFolder cache = new TemporaryFolder();
    private static final int N = 65539; // crosses the transfer boundary
    private static final float[] RGB = {0, 0.1f, 0.5f};
    private Sf3dCheckpoint cp() {
        return new Sf3dCheckpoint(cache.getRoot(), RGB, () -> {}, N);
    }
    private static FloatBuffer tensor() {
        FloatBuffer f = ByteBuffer.allocateDirect(N * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < N; i++) f.put(i, i + 0.25f);
        return f;
    }
    private File onlyFile() {
        File[] files = cache.getRoot().listFiles();
        assertNotNull(files);
        assertEquals(1, files.length);
        return files[0];
    }
    @Test public void roundTripAcrossChunksPreservesMarksLimitsAndPosition() {
        FloatBuffer src = tensor();
        FloatBuffer dst = ByteBuffer.allocateDirect(N * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        assertFalse(cp().restore(dst));
        src.position(10); src.mark(); src.position(23); src.limit(60);
        dst.position(12); dst.mark(); dst.position(43); dst.limit(80);
        assertTrue(cp().save(src));
        assertEquals(N * 4L + 72, onlyFile().length());
        assertTrue(cp().restore(dst));
        assertEquals(23, src.position()); assertEquals(60, src.limit());
        assertEquals(43, dst.position()); assertEquals(80, dst.limit());
        src.reset(); dst.reset();
        assertEquals(10, src.position()); assertEquals(12, dst.position());
        src.clear(); dst.clear();
        assertEquals(src, dst);
    }
    @Test public void differentInputMissesAndSuccessfulSaveReplacesOnlyEntry() {
        assertTrue(cp().save(tensor()));
        Sf3dCheckpoint other = new Sf3dCheckpoint(cache.getRoot(), new float[]{0, .1f, .51f}, () -> {}, N);
        assertFalse(other.restore(tensor()));
        assertTrue(cp().restore(tensor()));
        assertTrue(other.save(tensor()));
        assertFalse(cp().restore(tensor()));
        assertTrue(other.restore(tensor()));
        onlyFile();
    }
    @Test public void headerRejectsWrongPhotoBeforeAllocationAndFullReadStillChecksPayload() throws Exception {
        assertFalse(cp().matchesInput());
        assertTrue(cp().save(tensor()));
        assertTrue(cp().matchesInput());
        Sf3dCheckpoint other = new Sf3dCheckpoint(cache.getRoot(), new float[]{0, .1f, .51f}, () -> {}, N);
        assertFalse(other.matchesInput());
        try (RandomAccessFile f = new RandomAccessFile(onlyFile(), "rw")) {
            f.seek(45);
            int old = f.read();
            f.seek(45);
            f.write(old ^ 1);
        }
        assertTrue(cp().matchesInput());
        assertFalse(cp().restore(tensor()));
        assertFalse(cp().matchesInput());
    }
    @Test public void rejectsTruncationOrCorruptedData() throws Exception {
        assertTrue(cp().save(tensor()));
        try (RandomAccessFile f = new RandomAccessFile(onlyFile(), "rw")) {
            f.seek(45);
            int old = f.read();
            f.seek(45);
            f.write(old ^ 1);
        }
        assertFalse(cp().restore(tensor()));
        assertTrue(cp().save(tensor()));
        try (RandomAccessFile f = new RandomAccessFile(onlyFile(), "rw")) {
            f.setLength(99);
        }
        assertFalse(cp().restore(tensor()));
    }
    @Test public void cancellationCleansPartAndKeepsPreviousCheckpoint() {
        assertTrue(cp().save(tensor()));
        AtomicInteger checks = new AtomicInteger();
        Sf3dCheckpoint cancel = new Sf3dCheckpoint(cache.getRoot(), RGB, () -> {
            if (checks.incrementAndGet() == 6) throw new CancellationException();
        }, N);
        assertThrows(CancellationException.class, () -> cancel.save(FloatBuffer.allocate(N)));
        onlyFile();
        FloatBuffer restored = FloatBuffer.allocate(N);
        assertTrue(cp().restore(restored));
        assertEquals(tensor(), restored);
        checks.set(2);
        assertThrows(CancellationException.class, () -> cancel.restore(restored));
        assertTrue(cp().restore(restored));
    }
    @Test public void cacheUnavailableAndCleanupNeverAffectOtherFiles() throws Exception {
        File unrelated = cache.newFile("unrelated.glb");
        Sf3dCheckpoint broken = new Sf3dCheckpoint(unrelated, RGB, () -> {}, N);
        assertFalse(broken.save(tensor()));
        assertFalse(broken.restore(tensor()));
        assertTrue(cp().save(tensor()));
        assertFalse(cp().restore(FloatBuffer.allocate(16)));
        assertFalse(cp().restore(tensor().asReadOnlyBuffer()));
        Sf3dCheckpoint.clear(cache.getRoot());
        assertFalse(cp().restore(tensor()));
        assertEquals(unrelated, onlyFile());
    }
}
