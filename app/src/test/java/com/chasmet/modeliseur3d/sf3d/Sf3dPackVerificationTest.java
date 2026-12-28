package com.chasmet.modeliseur3d.sf3d;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.CancellationException;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class Sf3dPackVerificationTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Sf3dPack.Verification verification = new Sf3dPack.Verification();
    private final Sf3dPack.Entry[] entries = {
        new Sf3dPack.Entry("models", "a.onnx", 3,
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    };
    private File file;
    private String identity = "inode:mtime:ctime-1";
    private int hashes;
    private long checked;
    private boolean cancel;
    private final Sf3dPack.Progress progress = new Sf3dPack.Progress() {
        public void check() { if (cancel) throw new CancellationException(); }
        public void update(String message) { if (message.contains("SHA-256")) hashes++; }
        public void bytes(long n, long total) { checked = n; assertEquals(3L, total); }
    };

    @Before public void init() throws IOException {
        file = new File(folder.newFolder("models"), "a.onnx");
        Files.write(file.toPath(), new byte[]{'a', 'b', 'c'});
    }
    private void check(boolean reuse, long time) throws Exception {
        checked = 0;
        verification.check(folder.getRoot(), entries, progress, f -> identity, reuse, time);
        assertEquals(3L, checked);
    }

    @Test public void onlyIdenticalRecentlyVerifiedPackCanSkipHashing() throws Exception {
        check(true, 0); assertEquals(1, hashes);
        check(true, 1); assertEquals(1, hashes);
        // Repeated hits do not renew the timestamp.
        check(true, Sf3dPack.Verification.EXPIRY_NS); assertEquals(2, hashes);
        check(false, Sf3dPack.Verification.EXPIRY_NS + 1); assertEquals(3, hashes);
        verification.invalidate();
        check(true, Sf3dPack.Verification.EXPIRY_NS + 2); assertEquals(4, hashes);
        identity = null; // Missing high precision stat information.
        check(true, 10); check(true, 11); assertEquals(6, hashes);
    }
    @Test public void detectsChangedFileEvenIfLengthAndMtimeArePreserved() throws Exception {
        check(true, 0);
        long old = file.lastModified();
        Files.write(file.toPath(), new byte[]{'a', 'b', 'x'});
        assertTrue(file.setLastModified(old));
        identity = "inode:mtime:ctime-2";
        assertThrows(IOException.class, () -> check(true, 1));
        assertEquals(2, hashes);
        assertTrue(file.delete());
        assertThrows(IOException.class, () -> check(true, 2));
    }
    @Test public void changedDuringVerificationOrCancelledIsNeverTrusted() throws Exception {
        final int[] n = {0};
        assertThrows(IOException.class, () -> verification.check(folder.getRoot(), entries,
                progress, f -> "id-" + n[0]++, true, 0));
        check(true, 1); assertEquals(2, hashes);
        cancel = true;
        assertThrows(CancellationException.class, () -> check(true, 2));
        cancel = false;
        check(true, 3); assertEquals(3, hashes);
    }
}
