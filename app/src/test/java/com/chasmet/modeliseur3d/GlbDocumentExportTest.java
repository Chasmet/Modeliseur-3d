package com.chasmet.modeliseur3d;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CancellationException;

import static org.junit.Assert.*;

public class GlbDocumentExportTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Runnable active = () -> {};

    private File model() throws IOException {
        int length = 131072;
        byte[] json = ("{\"asset\":{\"version\":\"2.0\"},\"meshes\":[{}],"
                + "\"buffers\":[{\"byteLength\":" + length + "}]}").getBytes(StandardCharsets.UTF_8);
        int n = (json.length + 3) & ~3;
        ByteBuffer b = ByteBuffer.allocate(28 + n + length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(n).putInt(0x4e4f534a).put(json);
        while (b.position() < 20 + n) b.put((byte)' ');
        b.putInt(length).putInt(0x004e4942);
        while (b.hasRemaining()) b.put((byte)b.position());
        File f = folder.newFile();
        Files.write(f.toPath(), b.array());
        return f;
    }

    @Test public void rereadAfterCommitEvenWithShortReads() throws Exception {
        File source = model();
        boolean[] committed = {false};
        ByteArrayOutputStream out = new ByteArrayOutputStream() {
            @Override public void close() { committed[0] = true; }
        };
        GlbDocumentExport.write(source, () -> out, () -> {
            assertTrue(committed[0]);
            return new ByteArrayInputStream(out.toByteArray()) {
                @Override public int read(byte[] b,int off,int len) {
                    return super.read(b, off, Math.min(37, len));
                }
            };
        }, active);
        assertArrayEquals(Files.readAllBytes(source.toPath()), out.toByteArray());
    }

    @Test public void badSourceNeverOpensTheDestination() throws Exception {
        File source = model();
        try (RandomAccessFile f = new RandomAccessFile(source,"rw")) { f.setLength(28); }
        assertThrows(IOException.class, () -> GlbDocumentExport.write(source,
                () -> { throw new AssertionError("opened destination"); }, () -> null, active));
    }

    @Test public void destinationMustMatchEveryByte() throws Exception {
        File source = model();
        byte[] original = Files.readAllBytes(source.toPath());
        byte[] wrong = original.clone();
        wrong[65536] ^= 1;
        for (byte[] bytes : new byte[][]{wrong, Arrays.copyOf(original, original.length - 1),
                Arrays.copyOf(original, original.length + 1)}) {
            assertThrows(IOException.class, () -> GlbDocumentExport.write(source,
                    ByteArrayOutputStream::new, () -> new ByteArrayInputStream(bytes), active));
        }
        assertThrows(IOException.class, () -> GlbDocumentExport.write(source,
                ByteArrayOutputStream::new, () -> null, active));
        assertArrayEquals(original, Files.readAllBytes(source.toPath()));
    }

    @Test public void rejectedCloseAndCancellationDoNotReportSuccess() throws Exception {
        File source = model();
        byte[] original = Files.readAllBytes(source.toPath());
        GlbDocumentExport.Open<InputStream> forbidden = () -> { throw new AssertionError("read back"); };
        assertThrows(IOException.class, () -> GlbDocumentExport.write(source, () -> null, forbidden, active));
        assertThrows(IOException.class, () -> GlbDocumentExport.write(source,
                () -> new ByteArrayOutputStream() {
                    @Override public void close() throws IOException { throw new IOException("full"); }
                }, forbidden, active));
        ByteArrayOutputStream partial = new ByteArrayOutputStream();
        assertThrows(CancellationException.class, () -> GlbDocumentExport.write(source, () -> partial,
                forbidden, () -> { if (partial.size() > 0) throw new CancellationException(); }));
        assertTrue(partial.size() > 0 && partial.size() < original.length);
        assertArrayEquals(original, Files.readAllBytes(source.toPath()));
    }
}
