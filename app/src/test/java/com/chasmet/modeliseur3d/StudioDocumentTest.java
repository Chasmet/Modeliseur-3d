package com.chasmet.modeliseur3d;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.Assert.assertThrows;

public final class StudioDocumentTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private File file(byte[] data) throws IOException {
        File f = folder.newFile();
        try (FileOutputStream stream = new FileOutputStream(f)) { stream.write(data); }
        return f;
    }

    private static byte[] model(String channels) {
        byte[] json = ("{\"asset\":{\"version\":\"2.0\"},\"animations\":[{\"channels\":"
                + channels + "}]}").getBytes(StandardCharsets.UTF_8);
        int n = (json.length + 3) & ~3;
        ByteBuffer b = ByteBuffer.allocate(28 + n + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(n).putInt(0x4e4f534a).put(json);
        while (b.position() < 20 + n) b.put((byte) ' ');
        return b.putInt(4).putInt(0x004e4942).putInt(42).array();
    }

    @Test public void onlySceneMayExportNodeAnimationWithoutSkin() throws Exception {
        File good = file(model("[{\"target\":{\"node\":0,\"path\":\"translation\"}}]"));
        StudioDocument.verifyGlb(good, true, false);
        assertThrows(IOException.class, () -> StudioDocument.verifyGlb(good, true, true));
        assertThrows(IOException.class, () -> StudioDocument.verifyGlb(file(model("[]")), true, false));
        assertThrows(IOException.class, () -> StudioDocument.verifyProject(good));
    }

    @Test public void projectEnvelopeRejectsTruncationUnknownVersionAndOversize() throws Exception {
        byte[] bytes = "SYNC3D01....{}".getBytes(StandardCharsets.US_ASCII);
        File valid = file(bytes);
        StudioDocument.verifyProject(valid);
        assertThrows(IOException.class, () -> StudioDocument.verifyGlb(valid, false, false));
        assertThrows(IOException.class, () -> StudioDocument.verifyProject(file(Arrays.copyOf(bytes,12))));
        bytes[7] = '2';
        assertThrows(IOException.class, () -> StudioDocument.verifyProject(file(bytes)));
        try (RandomAccessFile f = new RandomAccessFile(valid, "rw")) {
            f.setLength(StudioDocument.PROJECT_LIMIT + 1L);
        }
        assertThrows(IOException.class, () -> StudioDocument.verifyProject(valid));
    }

    @Test public void verifyActualCopyAcrossChunkBoundaries() throws Exception {
        byte[] data = new byte[131071];
        for (int i = 0; i < data.length; i++) data[i] = (byte) i;
        File expected = file(data);
        StudioDocument.verifySaved(expected, new ByteArrayInputStream(data) {
            @Override public int read(byte[] b, int off, int len) {
                return super.read(b, off, Math.min(37, len));
            }
        });
        assertThrows(IOException.class, () -> StudioDocument.verifySaved(expected,
                new ByteArrayInputStream(Arrays.copyOf(data, data.length - 1))));
        assertThrows(IOException.class, () -> StudioDocument.verifySaved(expected,
                new ByteArrayInputStream(Arrays.copyOf(data, data.length + 1))));
        data[65536] ^= 1;
        assertThrows(IOException.class, () -> StudioDocument.verifySaved(expected, new ByteArrayInputStream(data)));
    }
}
