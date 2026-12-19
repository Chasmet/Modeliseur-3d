package com.chasmet.modeliseur3d.manga;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import androidx.exifinterface.media.ExifInterface;
import com.chasmet.modeliseur3d.model.AnimeSegmentationEngine;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.concurrent.atomic.AtomicBoolean;

final class MangaInput {
    private static InputStream open(ContentResolver resolver, Uri uri) throws IOException {
        if (!"content".equals(uri.getScheme())) throw new IOException("Format d’image non pris en charge.");
        InputStream in = resolver.openInputStream(uri);
        if (in == null) throw new IOException("Image inaccessible.");
        return in;
    }

    static Bitmap whole(Context context, Uri uri, AtomicBoolean cancel) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream in = open(resolver, uri)) {
            BitmapFactory.decodeStream(in, null, opts);
        }
        if (opts.outWidth < 32 || opts.outHeight < 32 || opts.outWidth > 32768 || opts.outHeight > 32768) {
            throw new IOException("Choisis un portrait JPG, PNG ou WebP de taille adaptée.");
        }
        int sample = 1;
        while (Math.max(opts.outWidth, opts.outHeight) / sample > 1536) sample *= 2;
        opts.inSampleSize = sample;
        opts.inJustDecodeBounds = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap raw;
        try (InputStream in = open(resolver, uri)) {
            raw = BitmapFactory.decodeStream(in, null, opts);
        }
        if (raw == null) throw new IOException("Image illisible.");
        Matrix m = new Matrix();
        try (InputStream in = open(resolver, uri)) {
            ExifInterface meta = new ExifInterface(in);
            if (meta.isFlipped()) m.postScale(-1,1);
            m.postRotate(meta.getRotationDegrees());
        } catch (IOException ignored) { /* EXIF is optional. */ }
        if (!m.isIdentity()) {
            Bitmap oriented = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
            if (oriented != raw) raw.recycle();
            raw = oriented;
        }
        if (cancel.get()) throw new InterruptedIOException();
        return raw;
    }

    static Bitmap load(Context context, Uri uri, AtomicBoolean cancel) throws Exception {
        Bitmap raw = whole(context,uri,cancel);
        int w = raw.getWidth(), h = raw.getHeight();
        int[] pixels = new int[w*h];
        raw.getPixels(pixels, 0, w, 0, 0, w, h);
        int clear = 0, opaque = 0;
        for (int c : pixels) {
            if ((c >>> 24) < 32) clear++;
            if ((c >>> 24) > 160) opaque++;
        }
        if (opaque < w*h/100) throw new IOException("Le personnage est trop petit ou transparent.");
        if (clear > w*h/50) return raw;
        // The IS-Net session is released before THA3 is opened.
        AnimeSegmentationEngine.Mask mask;
        try (AnimeSegmentationEngine engine = new AnimeSegmentationEngine(context, 2)) {
            mask = engine.segment(raw);
        }
        int visible = 0;
        for (int y=0; y<h; y++) {
            if (cancel.get()) throw new InterruptedIOException();
            for (int x=0; x<w; x++) {
                int i = y*w+x;
                int alpha = Math.round((pixels[i] >>> 24)*mask.sampleNormalized(x/(w-1f), y/(h-1f)));
                if (alpha >= 128) visible++;
                pixels[i] = (pixels[i]&0xffffff) | (alpha << 24);
            }
        }
        raw.recycle();
        if (visible < w*h/100 || visible > w*h*.99) {
            throw new IOException("Détourage difficile. Essaie un PNG transparent ou un fond uni.");
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    private MangaInput() {}
}
