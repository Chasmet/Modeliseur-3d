package com.chasmet.modeliseur3d.assets;

import android.content.Context;
import android.os.Environment;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Copie locale ou génération des assets du catalogue. */
public final class Asset3DDownloader {
    public static final long MAXIMUM_ASSET_BYTES = 8_000_000L;
    private static final int BUFFER_SIZE = 64 * 1024;

    private Asset3DDownloader() {
    }

    public static File fileFor(Context context, Asset3DItem item) throws IOException {
        File documents = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (documents == null) {
            throw new IOException("Stockage externe indisponible");
        }
        File directory = new File(
                documents,
                "Modeliseur3D/Assets3D/" + (item.isGenerated() ? "" : "Khronos-e124e8d/") + safeName(item.getCategory())
        );
        if (!directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Impossible de créer le dossier des assets 3D");
        }
        return new File(directory, item.fileName());
    }

    public static File download(
            Context context,
            Asset3DItem item,
            ProgressListener listener
    ) throws IOException {
        File output = fileFor(context, item);
        if (isValidGlb(output)) {
            return output;
        }
        File temporary = new File(output.getParentFile(), output.getName() + ".part");
        deleteQuietly(temporary);
        deleteQuietly(output);

        if (ProceduralAsset3DGenerator.supports(item)) {
            return generateLocal(item, output, temporary, listener);
        }
        return copyBundled(context, item, output, temporary, listener);
    }

    private static File generateLocal(
            Asset3DItem item,
            File output,
            File temporary,
            ProgressListener listener
    ) throws IOException {
        try {
            if (listener != null) {
                listener.onProgress(0L, 1L);
            }
            ProceduralAsset3DGenerator.write(temporary, item);
            if (temporary.length() > MAXIMUM_ASSET_BYTES) {
                throw new IOException("Asset généré refusé : plus de 8 Mo");
            }
            if (!isValidGlb(temporary)) {
                throw new IOException("Le générateur local a produit un GLB invalide");
            }
            if (!temporary.renameTo(output)) {
                throw new IOException("Impossible de finaliser l'asset généré");
            }
            writeLicenseFile(output.getParentFile(), item);
            if (listener != null) {
                listener.onProgress(output.length(), output.length());
            }
            return output;
        } catch (IOException | RuntimeException error) {
            deleteQuietly(temporary);
            deleteQuietly(output);
            if (error instanceof IOException) {
                throw (IOException) error;
            }
            throw new IOException(error.getMessage(), error);
        }
    }

    private static File copyBundled(Context context, Asset3DItem item, File output,
                                   File temporary, ProgressListener listener) throws IOException {
        try {
            if (!item.getId().matches("[a-z0-9_]+")) throw new IOException("Asset invalide");
            try (InputStream input = context.getAssets().open("catalogue/" + item.getId() + ".glb");
                 OutputStream target = new BufferedOutputStream(new FileOutputStream(temporary))) {
                byte[] buffer = new byte[BUFFER_SIZE];
                long copied = 0;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    copied += read;
                    if (copied > MAXIMUM_ASSET_BYTES) throw new IOException("Asset supérieur à 8 Mo");
                    target.write(buffer,0,read);
                    if (listener != null) listener.onProgress(copied,-1);
                }
            }
            if (!isValidGlb(temporary)) throw new IOException("GLB embarqué invalide");
            GlbAttribution.attach(temporary,item);
            if (!isValidGlb(temporary)) throw new IOException("GLB avec attribution invalide");
            if (!temporary.renameTo(output)) throw new IOException("Copie locale impossible");
            writeLicenseFile(output.getParentFile(),item);
            return output;
        } catch (IOException error) {
            deleteQuietly(temporary);
            deleteQuietly(output);
            throw error;
        }
    }

    public static boolean isDownloaded(Context context, Asset3DItem item) {
        try {
            return isValidGlb(fileFor(context, item));
        } catch (IOException ignored) {
            return false;
        }
    }

    public static String formatBytes(long bytes) {
        if (bytes >= 1_000_000L) {
            return String.format(Locale.FRANCE, "%.2f Mo", bytes / 1_000_000.0);
        }
        return String.format(Locale.FRANCE, "%.0f ko", bytes / 1000.0);
    }

    static boolean isValidGlb(File file) {
        if (file == null || !file.isFile() || file.length() < 20L
                || file.length() > MAXIMUM_ASSET_BYTES) {
            return false;
        }
        byte[] header = new byte[12];
        try (InputStream input = new FileInputStream(file)) {
            int offset = 0;
            while (offset < header.length) {
                int read = input.read(header, offset, header.length - offset);
                if (read < 0) {
                    return false;
                }
                offset += read;
            }
        } catch (IOException ignored) {
            return false;
        }
        int version = littleEndianInt(header, 4);
        long declaredLength = littleEndianInt(header, 8) & 0xFFFFFFFFL;
        return header[0] == 'g'
                && header[1] == 'l'
                && header[2] == 'T'
                && header[3] == 'F'
                && version == 2
                && declaredLength == file.length();
    }

    private static int littleEndianInt(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF)
                | ((bytes[offset + 1] & 0xFF) << 8)
                | ((bytes[offset + 2] & 0xFF) << 16)
                | ((bytes[offset + 3] & 0xFF) << 24);
    }

    private static void writeLicenseFile(File directory, Asset3DItem item)
            throws IOException {
        File license = new File(directory, item.getId() + "_LICENCE.txt");
        String source = item.isGenerated()
                ? "Générateur local intégré à Modéliseur 3D"
                : item.getSourceUrl();
        String action = item.isGenerated()
                ? "Généré localement"
                : "Embarqué depuis la source officielle";
        String text = "Asset : " + item.getName() + "\n"
                + "Catégorie : " + item.getCategory() + "\n"
                + "Animation : " + (item.isAnimated() ? "oui" : "non") + "\n"
                + "Licence : " + item.getLicense() + "\n"
                + "Crédit : " + item.getCredit() + "\n"
                + "Licence (URL) : " + GlbAttribution.licenseUrl(item.getLicense()) + "\n"
                + (item.getLicense().contains("CC0") && item.getLicense().contains("CC BY") ? "CC0 : https://creativecommons.org/publicdomain/zero/1.0/\n" : "")
                + (item.isGenerated() ? "" : "Modification : ajout des mentions de provenance aux métadonnées GLB, contenu géométrique et binaire préservé.\n")
                + "Source : " + source + "\n"
                + action + " avec Sync3D.\n";
        try (OutputStream output = new FileOutputStream(license)) {
            output.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String safeName(String value) {
        return value.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private static void deleteQuietly(File file) {
        if (file != null && file.exists() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    public interface ProgressListener {
        void onProgress(long downloadedBytes, long totalBytes);
    }
}
