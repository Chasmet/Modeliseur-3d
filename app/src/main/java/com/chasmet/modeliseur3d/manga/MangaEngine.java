package com.chasmet.modeliseur3d.manga;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.InflaterInputStream;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/** THA3, Pramook Khungurn, CC BY 4.0. One session and one image tensor per shot. */
final class MangaEngine implements AutoCloseable {
    private static final int SIDE = 512, AREA = SIDE * SIDE, SIZE = 30963257;
    private static final String SHA256 = "a739183e044cb6b5f103143603ed6c93d6d0dd02c4df982c380476e3892a787e";
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession session;
    private final OnnxTensor image;
    private final int[] pixels = new int[AREA];
    private final int[] srgb = new int[4097];

    MangaEngine(Context context, Bitmap source) throws Exception {
        File model = unpack(context);
        for (int i = 0; i < srgb.length; i++) {
            double l = i / 4096.0;
            srgb[i] = (int)Math.round(255 * (l <= .0031308 ? 12.92*l : 1.055*Math.pow(l, 1/2.4)-.055));
        }
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            options.setCPUArenaAllocator(false);
            options.setMemoryPatternOptimization(false);
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            session = env.createSession(model.getAbsolutePath(), options);
        }
        try {
            source.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE);
            FloatBuffer input = ByteBuffer.allocateDirect(AREA * 16)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            float[] linear = new float[256];
            for (int i = 0; i < 256; i++) {
                double c = i / 255.0;
                linear[i] = (float)(2 * (c <= .04045 ? c/12.92 : Math.pow((c+.055)/1.055, 2.4)) - 1);
            }
            for (int i = 0; i < AREA; i++) {
                int c = pixels[i];
                input.put(i, linear[(c >>> 16) & 255]);
                input.put(i + AREA, linear[(c >>> 8) & 255]);
                input.put(i + 2 * AREA, linear[c & 255]);
                input.put(i + 3 * AREA, (c >>> 24) / 127.5f - 1);
            }
            image = OnnxTensor.createTensor(env, input, new long[]{1,4,SIDE,SIDE});
        } catch (Exception | Error failure) {
            session.close();
            throw failure;
        }
    }

    private int toColor(float value) {
        return srgb[Math.max(0, Math.min(4096, Math.round((value + 1) * 2048)))];
    }

    Bitmap render(float[] pose, int background) throws Exception {
        if (pose.length != 45) throw new IllegalArgumentException("Pose THA3 invalide");
        try (OnnxTensor p = OnnxTensor.createTensor(env, FloatBuffer.wrap(pose), new long[]{1, 45})) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            inputs.put("image", image);
            inputs.put("pose", p);
            try (OrtSession.Result result = session.run(inputs)) {
                FloatBuffer data = ((OnnxTensor)result.get(0)).getFloatBuffer();
                if (data == null || data.remaining() != AREA*4) throw new IOException("Image IA invalide.");
                int visible = 0;
                for (int i=0; i<AREA; i++) {
                    int a = Math.min(255, Math.max(0, Math.round((data.get(i+AREA*3)+1)*127.5f)));
                    if (a > 64) visible++;
                    if (background == 0) {
                        pixels[i] = (a<<24) | (toColor(data.get(i))<<16)
                                | (toColor(data.get(i+AREA))<<8) | toColor(data.get(i+2*AREA));
                        continue;
                    }
                    int b = 255 - a;
                    int red = (a * toColor(data.get(i)) + b * ((background >>> 16) & 255) + 127)/255;
                    int green = (a * toColor(data.get(i+AREA)) + b * ((background >>> 8) & 255) + 127)/255;
                    int blue = (a * toColor(data.get(i+AREA*2)) + b * (background & 255) + 127)/255;
                    pixels[i] = 0xff000000 | red << 16 | green << 8 | blue;
                }
                if (visible < 1024) throw new IOException("Visage hors cadre. Recentre le personnage.");
                return Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888);
            }
        }
    }

    // Only the manga screen expands this asset. The cache is disposable.
    private static synchronized File unpack(Context context) throws Exception {
        File out = new File(context.getCacheDir(), "tha3-" + SHA256 + ".onnx");
        if (out.length() == SIZE && verified(out)) return out;
        File temp = File.createTempFile("manga-model", ".part", context.getCacheDir());
        try {
            try (InputStream input = new InflaterInputStream(
                    new BufferedInputStream(context.getAssets().open("manga/tha3.bin"), 65536));
                 FileOutputStream stream = new FileOutputStream(temp)) {
                byte[] even = new byte[(SIZE + 1) / 2];
                new java.io.DataInputStream(input).readFully(even);
                byte[] odd = new byte[32768], block = new byte[65536];
                int offset = 0, count;
                while ((count = input.read(odd)) != -1) {
                    if (offset+count > SIZE/2) throw new IOException("Modèle invalide.");
                    for (int i = 0; i < count; i++) {
                        block[2*i] = even[offset++];
                        block[2*i+1] = odd[i];
                    }
                    stream.write(block, 0, count*2);
                }
                if (offset != SIZE/2) throw new IOException("Modèle incomplet.");
                stream.write(even[offset]);
            }
            if (!verified(temp) || !temp.renameTo(out)) throw new IOException("Modèle manga indisponible.");
            return out;
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    private static boolean verified(File file) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        try (InputStream src = new java.io.FileInputStream(file)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = src.read(buf)) != -1) sha.update(buf, 0, n);
        }
        byte[] digest = sha.digest();
        for (int i=0; i<digest.length; i++) {
            if ((digest[i]&255) != Integer.parseInt(SHA256.substring(i*2, i*2+2),16)) return false;
        }
        return true;
    }

    @Override public void close() throws ai.onnxruntime.OrtException {
        try { image.close(); } finally { session.close(); }
    }
}
