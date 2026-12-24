package com.chasmet.modeliseur3d.manga;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo.CodecCapabilities;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Build;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Worker-thread AVC export. Only one decoded frame is held at a time. */
final class MangaMp4 {
    private static final int SIDE = 512;
    private static final int FRAME_BYTES = SIDE * SIDE * 3 / 2;
    private static final String AVC = "video/avc";

    private MangaMp4() {}

    static void encode(File dest, List<File> frames, int fps, AtomicBoolean cancelled)
            throws IOException {
        checkCancelled(cancelled);
        if (frames.isEmpty() || fps < 1 || fps > 60 || frames.contains(dest)) {
            throw new IOException("Séquence vidéo invalide.");
        }
        File part = File.createTempFile("manga-", ".mp4", dest.getAbsoluteFile().getParentFile());
        try {
            MediaCodec codec = MediaCodec.createEncoderByType(AVC);
            try {
                MediaFormat format = MediaFormat.createVideoFormat(AVC, SIDE, SIDE);
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, inputFormat(codec));
                format.setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000);
                format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
                format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
                if (Build.VERSION.SDK_INT >= 24) {
                    format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC);
                    format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
                    format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
                MediaMuxer muxer = new MediaMuxer(part.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                try {
                    pump(codec, muxer, frames, fps, cancelled);
                    muxer.stop();
                } finally {
                    muxer.release();
                }
            } finally {
                codec.release();
            }
            checkCancelled(cancelled);
            if (part.length() == 0 || !part.renameTo(dest)) {
                throw new IOException("Échec de l’enregistrement MP4.");
            }
        } catch (RuntimeException error) {
            throw new IOException("Encodage H.264 indisponible sur cet appareil.", error);
        } finally {
            if (part.exists()) part.delete();
        }
    }

    // Flexible 4:2:0 is guaranteed only from API 22. Some API 21 codecs
    // advertise their concrete layout but still expose the three Image planes.
    @SuppressWarnings("deprecation")
    private static int inputFormat(MediaCodec codec) throws IOException {
        int fallback = 0;
        for (int color : codec.getCodecInfo().getCapabilitiesForType(AVC).colorFormats) {
            if (color == CodecCapabilities.COLOR_FormatYUV420Flexible) return color;
            if (color == CodecCapabilities.COLOR_FormatYUV420Planar
                    || color == CodecCapabilities.COLOR_FormatYUV420SemiPlanar) fallback = color;
        }
        if (fallback == 0) throw new IOException("Aucun encodeur compatible YUV 4:2:0.");
        return fallback;
    }

    private static void pump(MediaCodec codec, MediaMuxer muxer, List<File> frames,
                             int fps, AtomicBoolean cancelled) throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int[] pixels = new int[SIDE * SIDE];
        int next = 0, track = -1, written = 0;
        boolean inputEnded = false;
        long lastProgress = SystemClock.elapsedRealtime();
        while (true) {
            checkCancelled(cancelled);
            if (!inputEnded) {
                int input = codec.dequeueInputBuffer(5_000);
                if (input >= 0) {
                    long pts = next * 1_000_000L / fps;
                    if (next == frames.size()) {
                        codec.queueInputBuffer(input, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputEnded = true;
                    } else {
                        readFrame(frames.get(next), pixels);
                        try (Image image = codec.getInputImage(input)) {
                            writeFrame(image, pixels);
                        }
                        codec.queueInputBuffer(input, 0, FRAME_BYTES, pts, 0);
                        next++;
                    }
                    lastProgress = SystemClock.elapsedRealtime();
                }
            }
            int output = codec.dequeueOutputBuffer(info, 5_000);
            if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (track >= 0) throw new IOException("Le format vidéo a changé.");
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
            } else if (output >= 0) {
                try {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer data = codec.getOutputBuffer(output);
                        if (data == null || track < 0) throw new IOException("Flux vidéo incomplet.");
                        data.position(info.offset);
                        data.limit(info.offset + info.size);
                        muxer.writeSampleData(track, data, info);
                        written++;
                        lastProgress = SystemClock.elapsedRealtime();
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        if (written != frames.size()) throw new IOException("Séquence MP4 incomplète.");
                        return;
                    }
                } finally {
                    codec.releaseOutputBuffer(output, false);
                }
            }
            if (SystemClock.elapsedRealtime() - lastProgress > 15_000) {
                throw new IOException("L’encodeur vidéo ne répond plus.");
            }
        }
    }

    private static void checkCancelled(AtomicBoolean cancelled) throws InterruptedIOException {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("Export annulé.");
        }
    }

    private static void readFrame(File frame, int[] pixels) throws IOException {
        Bitmap bitmap = BitmapFactory.decodeFile(frame.getPath());
        if (bitmap == null) throw new IOException("Image illisible.");
        try {
            if (bitmap.getWidth() != SIDE || bitmap.getHeight() != SIDE) {
                throw new IOException("Image attendue en 512 × 512 pixels.");
            }
            bitmap.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE);
        } finally {
            bitmap.recycle();
        }
    }

    // BT.601 limited range. Average four source pixels for each chroma pair.
    // Plane offsets and pixel strides cover I420, NV12 and NV21 layouts.
    private static void writeFrame(Image image, int[] pixels) throws IOException {
        if (image == null || image.getFormat() != ImageFormat.YUV_420_888) {
            throw new IOException("L’encodeur ne fournit pas de plans YUV compatibles.");
        }
        Image.Plane[] planes = image.getPlanes();
        Plane y = new Plane(planes[0]), u = new Plane(planes[1]), v = new Plane(planes[2]);
        for (int row = 0; row < SIDE; row += 2) {
            for (int col = 0; col < SIDE; col += 2) {
                int red = 0, green = 0, blue = 0;
                for (int dy = 0; dy < 2; dy++) {
                    for (int dx = 0; dx < 2; dx++) {
                        int rgb = pixels[(row + dy) * SIDE + col + dx];
                        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                        y.put(row + dy, col + dx, 16 + ((66*r + 129*g + 25*b + 128) >> 8));
                        red += r;
                        green += g;
                        blue += b;
                    }
                }
                u.put(row/2, col/2, 128 + ((-38*red - 74*green + 112*blue + 512) >> 10));
                v.put(row/2, col/2, 128 + ((112*red - 94*green - 18*blue + 512) >> 10));
            }
        }
    }

    private static final class Plane {
        final ByteBuffer buffer;
        final int offset, rowStride, pixelStride;

        Plane(Image.Plane plane) {
            buffer = plane.getBuffer();
            offset = buffer.position();
            rowStride = plane.getRowStride();
            pixelStride = plane.getPixelStride();
        }

        void put(int row, int col, int value) {
            buffer.put(offset + row * rowStride + col * pixelStride, (byte) value);
        }
    }
}
