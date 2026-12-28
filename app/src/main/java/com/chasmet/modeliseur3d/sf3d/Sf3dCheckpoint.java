package com.chasmet.modeliseur3d.sf3d;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * One disposable checkpoint just before shape_out. Only the derived tensor and
 * the image digest are persisted. A cache miss requires recomputing the full tensor.
 */
public final class Sf3dCheckpoint {
    private static final String NAME = "sf3d-pre-output-v1.bin";
    private static final String PART = NAME + ".part";
    private static final String PLANES = "sf3d-planes-v1.bin";
    private static final int MAGIC = 0x31434653; // SFC1 in little endian
    private static final int TRIPLANE = 27648 * 1024;
    private static final int CHUNK = 256 * 1024;
    private static final int SHA_BYTES = 32;
    private static final int HEADER = 8 + SHA_BYTES;
    private static final Object LOCK = new Object();
    private final File cache, file, temp;
    private final Runnable check;
    private final int elements;
    private final byte[] key;

    public Sf3dCheckpoint(File cacheDir, float[] rgb, Runnable check) {
        this(cacheDir, image(rgb), check, TRIPLANE);
    }

    private static float[] image(float[] rgb) {
        if (rgb.length != 512 * 512 * 3) throw new IllegalArgumentException("Invalid SF3D RGB size");
        return rgb;
    }

    Sf3dCheckpoint(File cacheDir, float[] rgb, Runnable check, int elements) {
        this(cacheDir,rgb,check,elements,false);
    }

    static Sf3dCheckpoint planes(File cacheDir,float[] rgb,Runnable check){
        return new Sf3dCheckpoint(cacheDir,image(rgb),check,3*40*384*384,true);
    }
    /** Cheap preflight before allocating a 67.5 MiB output. The full digest
     * is still checked by restore, including after any change between calls. */
    boolean matchesInput() {
        synchronized (LOCK) {
            check.run();
            if (!file.isFile() || file.length() != size()) return false;
            try (FileInputStream input = new FileInputStream(file)) {
                ByteBuffer header = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN);
                read(input.getChannel(), header, HEADER);
                return matchesHeader(header);
            } catch (IOException | SecurityException unavailable) {
                check.run();
                return false;
            }
        }
    }

    private boolean matchesHeader(ByteBuffer header) {
        if (header.getInt() != MAGIC || header.getInt() != elements) return false;
        byte[] storedKey = new byte[SHA_BYTES];
        header.get(storedKey);
        return MessageDigest.isEqual(key, storedKey);
    }

    private Sf3dCheckpoint(File cacheDir,float[] rgb,Runnable check,int elements,boolean planes) {
        if (elements < 1 || elements > TRIPLANE) throw new IllegalArgumentException("Invalid SF3D tensor size");
        this.cache = cacheDir;
        this.file = new File(cacheDir, planes?PLANES:NAME);
        this.temp = new File(cacheDir, (planes?PLANES:NAME)+".part");
        this.check = check;
        this.elements = elements;
        MessageDigest sha = digest();
        sha.update(((planes?"shape_out/tiles-v1:":"shape_block3/v1:") + Sf3dPack.VERSION + "\n").getBytes(StandardCharsets.UTF_8));
        ByteBuffer bytes = chunk();
        for (int i = 0; i < rgb.length;) {
            check.run();
            int count = Math.min(CHUNK / 4, rgb.length - i);
            bytes.clear();
            bytes.asFloatBuffer().put(rgb, i, count);
            bytes.limit(count * 4);
            sha.update(bytes);
            i += count;
        }
        key = sha.digest();
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static ByteBuffer chunk() {
        return ByteBuffer.allocateDirect(CHUNK).order(ByteOrder.LITTLE_ENDIAN);
    }

    private long size() {
        return HEADER + 4L * elements + SHA_BYTES;
    }

    private static void discard(File file) {
        try {
            if (file.isFile()) file.delete();
        } catch (SecurityException ignored) {
            // Eviction is opportunistic. Never delete unrelated cache files.
        }
    }

    public static void clear(File cacheDir) {
        synchronized (LOCK) {
            discard(new File(cacheDir, PART));
            discard(new File(cacheDir, NAME));
            discard(new File(cacheDir, PLANES));
            discard(new File(cacheDir, PLANES+".part"));
        }
    }

    private void read(FileChannel in, ByteBuffer dst, int n) throws IOException {
        dst.clear();
        dst.limit(n);
        while (dst.hasRemaining()) {
            check.run();
            if (in.read(dst) <= 0) throw new IOException("Incomplete SF3D checkpoint");
        }
        dst.flip();
    }

    private void write(FileChannel out, ByteBuffer src) throws IOException {
        while (src.hasRemaining()) {
            check.run();
            if (out.write(src) <= 0) throw new IOException("SF3D cache unavailable");
        }
    }

    /**
     * On false the destination contents must be disregarded. Its position,
     * limit and mark are preserved, even on cancellation or checksum failure.
     */
    public boolean restore(FloatBuffer destination) {
        synchronized (LOCK) {
            check.run();
            discard(temp);
            if (destination.capacity() != elements || destination.isReadOnly()) return false;
            try {
                if (!file.isFile()) return false;
                try (FileInputStream stream = new FileInputStream(file)) {
                    FileChannel in = stream.getChannel();
                    if (in.size() != size()) throw new IOException("Incorrect checkpoint length");
                    ByteBuffer bytes = chunk();
                    read(in, bytes, HEADER);
                    if (!matchesHeader(bytes)) return false;
                    MessageDigest sha = digest();
                    sha.update(key);
                    FloatBuffer dst = destination.duplicate();
                    dst.clear();
                    while (dst.hasRemaining()) {
                        int n = Math.min(CHUNK / 4, dst.remaining());
                        read(in, bytes, n * 4);
                        sha.update(bytes.duplicate());
                        dst.put(bytes.asFloatBuffer());
                    }
                    read(in, bytes, SHA_BYTES);
                    byte[] expected = new byte[SHA_BYTES];
                    bytes.get(expected);
                    check.run();
                    if (MessageDigest.isEqual(expected, sha.digest())) return true;
                }
                discard(file);
            } catch (IOException | SecurityException unavailable) {
                check.run();
            }
            return false;
        }
    }

    /** Sync and close a sibling temporary file before a same-filesystem rename. */
    public boolean save(FloatBuffer source) {
        synchronized (LOCK) {
            check.run();
            discard(temp);
            if (source.capacity() != elements) return false;
            try {
                if (!cache.isDirectory() || cache.getUsableSpace() < size() + 64L * 1024 * 1024) return false;
                if (!temp.createNewFile()) return false;
                try (FileOutputStream stream = new FileOutputStream(temp)) {
                    FileChannel out = stream.getChannel();
                    ByteBuffer bytes = chunk();
                    bytes.putInt(MAGIC).putInt(elements).put(key);
                    bytes.flip();
                    write(out, bytes);
                    MessageDigest sha = digest();
                    sha.update(key);
                    FloatBuffer src = source.duplicate();
                    src.clear();
                    while (src.position() < elements) {
                        check.run();
                        int n = Math.min(CHUNK / 4, elements - src.position());
                        src.limit(src.position() + n);
                        bytes.clear();
                        bytes.asFloatBuffer().put(src);
                        bytes.limit(n * 4);
                        sha.update(bytes.duplicate());
                        write(out, bytes);
                    }
                    write(out, ByteBuffer.wrap(sha.digest()));
                    if (out.size() != size()) return false;
                    stream.getFD().sync();
                }
                check.run();
                return temp.renameTo(file);
            } catch (IOException | SecurityException unavailable) {
                check.run();
                return false;
            } finally {
                discard(temp);
            }
        }
    }
}
