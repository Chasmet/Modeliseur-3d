package com.chasmet.modeliseur3d;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.concurrent.CancellationException;
import org.json.JSONException;

/** Export an immutable album entry to a user-selected document. SAF gives us
 * one URI, not a parent directory or a guaranteed atomic rename. Never delete
 * the destination on failure: it may be a document the user already owned. */
final class GlbDocumentExport {
    private GlbDocumentExport() {}

    static void save(Context context, File source, Uri target, Runnable check) throws IOException {
        String authority = target == null ? null : target.getAuthority();
        if (authority == null || !ContentResolver.SCHEME_CONTENT.equals(target.getScheme())
                || (context.getPackageName() + ".fileprovider")
                    .equalsIgnoreCase(authority.substring(authority.lastIndexOf('@') + 1))) {
            throw new IOException("Choisis un nouveau document en dehors de l’album.");
        }
        ContentResolver resolver = context.getContentResolver();
        // 'w' alone does not require the provider to truncate a longer file.
        write(source, () -> resolver.openOutputStream(target, "wt"),
                () -> resolver.openInputStream(target), check);
    }

    interface Open<T> { T open() throws IOException; }

    static void write(File source, Open<OutputStream> destination, Open<InputStream> readback,
                      Runnable check) throws IOException {
        check.run();
        long size = source.length();
        try {
            GlbAlbum.header(source);
        } catch (IOException | JSONException e) {
            throw new IOException("Le GLB source est absent ou incomplet. Export annulé.", e);
        }
        check.run();
        String error = "Écriture incomplète. Le GLB de l’album est conservé.";
        try {
            // Complete close before reopening. Some providers commit only on close.
            try (InputStream in = new FileInputStream(source); OutputStream out = destination.open()) {
                if (GlbAlbum.copy(in, out, size, check) != size) throw new EOFException();
            }
            check.run();
            error = "Copie externe non vérifiée. Le GLB de l’album est conservé.";
            try (InputStream saved = readback.open()) {
                StudioDocument.verifySaved(source, saved);
                if (source.length() != size) throw new IOException();
            }
            check.run();
        } catch (CancellationException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            check.run();
            throw new IOException(error, e);
        }
    }
}
