package com.chasmet.modeliseur3d;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import ai.onnxruntime.OrtEnvironment;
import com.chasmet.modeliseur3d.model.LocalImagePreparation;
import com.chasmet.modeliseur3d.model.OfflineImageVolume;
import com.chasmet.modeliseur3d.model.TripoSREngine;
import java.io.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** One cutout in the private Max workspace. load, current and clear run on
 * the photo worker. All returned bitmaps belong to their caller. */
final class Sf3dPhotoCache {
    private final File input, prepared, metadata, pngPart, metaPart;
    private volatile String method = "";

    Sf3dPhotoCache(File input, File prepared) {
        this.input = input;
        this.prepared = prepared;
        metadata = new File(prepared.getPath() + ".meta");
        pngPart = new File(prepared.getPath() + ".part");
        metaPart = new File(metadata.getPath() + ".part");
    }

    /** Reimporting the very same normalized PNG must keep the original timestamp,
     * cutout and face region. Never infer identity from the URI, size or mtime. */
    boolean importBitmap(Bitmap image) throws IOException {
        return importBitmap(image, () -> {});
    }
    boolean importBitmap(Bitmap image, Runnable check) throws IOException {
        File part = new File(input.getPath() + ".part");
        MessageDigest digest = sha();
        try {
            try (FileOutputStream stream = new FileOutputStream(part);
                 DigestOutputStream out = new DigestOutputStream(stream, digest)) {
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, out))
                    throw new IOException("PNG invalide");
                out.flush();
                if (input.isFile() && input.length() == part.length()
                        && MessageDigest.isEqual(digest.digest(), hash(input))) return false;
                stream.getFD().sync();
            }
            check.run();
            if (!part.renameTo(input)) throw new IOException("Photo non enregistrée");
            clear();
            return true;
        } finally {
            part.delete();
        }
    }

    String key(int tolerance, boolean ai) {
        return "max-cut-v1:" + input.lastModified() + ":" + input.length() + ":" + tolerance + ":" + ai;
    }

    String method() { return method; }

    private boolean present() {
        return input.isFile() && prepared.length() > 0 && metadata.isFile() && metadata.length() <= 512;
    }

    /** Cheap hint for buttons. Only current() validates the actual file contents. */
    boolean ready(int tolerance, boolean ai) {
        if (!present()) return false;
        try (DataInputStream in = new DataInputStream(new FileInputStream(metadata))) {
            return key(tolerance, ai).equals(in.readUTF()) && prepared.length() == in.readLong();
        } catch (IOException ignored) { return false; }
    }

    private static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static byte[] hash(File file) throws IOException {
        MessageDigest digest = sha();
        byte[] buffer = new byte[32768];
        try (InputStream stream = new FileInputStream(file)) {
            for (int n; (n = stream.read(buffer)) != -1;) digest.update(buffer, 0, n);
        }
        return digest.digest();
    }

    Bitmap current(int tolerance, boolean ai) {
        if (!present()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(metadata)))) {
            if (!key(tolerance, ai).equals(in.readUTF()) || prepared.length() != in.readLong()) return null;
            String name = in.readUTF();
            byte[] original = new byte[32], cutout = new byte[32];
            in.readFully(original);
            in.readFully(cutout);
            if (in.read() != -1 || !MessageDigest.isEqual(original, hash(input))
                    || !MessageDigest.isEqual(cutout, hash(prepared))) return null;
            Bitmap image = BitmapFactory.decodeFile(prepared.getPath());
            if (image != null) method = name;
            return image;
        } catch (IOException ignored) { return null; }
    }

    Bitmap load(Context ctx, int tolerance, boolean ai, TripoSREngine.Progress progress) throws Exception {
        progress.check();
        Bitmap cached = current(tolerance, ai);
        if (cached != null) {
            try {
                progress.check();
                progress.update("Détourage réutilisé · " + method);
                return cached;
            } catch (RuntimeException | Error failure) {
                cached.recycle();
                throw failure;
            }
        }
        String id = key(tolerance, ai);
        byte[] original = hash(input);
        Bitmap source = BitmapFactory.decodeFile(input.getPath());
        if (source == null) throw new IOException("Photo illisible.");
        try {
            progress.check();
            // The transparent PNG path does not run an inference session.
            if (ai && !OfflineImageVolume.hasUsefulTransparency(source))
                OrtEnvironment.getEnvironment().setTelemetry(false);
            try (OfflineImageVolume.Prepared cut = LocalImagePreparation.prepare(ctx, source, tolerance, ai, progress)) {
                progress.check();
                MessageDigest digest = sha();
                try (FileOutputStream stream = new FileOutputStream(pngPart);
                     DigestOutputStream out = new DigestOutputStream(stream, digest)) {
                    if (!cut.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                        throw new IOException("Détourage impossible à enregistrer.");
                    out.flush();
                    stream.getFD().sync();
                }
                try (FileOutputStream stream = new FileOutputStream(metaPart);
                     DataOutputStream out = new DataOutputStream(new BufferedOutputStream(stream))) {
                    out.writeUTF(id);
                    out.writeLong(pngPart.length());
                    out.writeUTF(cut.method);
                    out.write(original);
                    out.write(digest.digest());
                    out.flush();
                    stream.getFD().sync();
                }
                progress.check();
                // Commit metadata last. A partial replacement cannot pass the two checksums.
                if (!id.equals(key(tolerance, ai)) || !pngPart.renameTo(prepared) || !metaPart.renameTo(metadata))
                    throw new IOException("Enregistrement du détourage interrompu.");
                method = cut.method;
            }
        } finally {
            source.recycle();
            pngPart.delete();
            metaPart.delete();
        }
        progress.check();
        Bitmap result = BitmapFactory.decodeFile(prepared.getPath());
        if (result == null) throw new IOException("Détourage illisible.");
        return result;
    }

    void clear() {
        method = "";
        metadata.delete();
        prepared.delete();
        metaPart.delete();
        pngPart.delete();
    }
}
