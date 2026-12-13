package com.chasmet.modeliseur3d.model;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Base64;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.concurrent.CancellationException;

/** Short-lived CPU inference on the selected crop. Landmarks never leave memory. */
public final class TripoFaceLandmarks {
    private static final int SIZE = 192;
    private TripoFaceLandmarks() {}

    private static byte[] asset(Context context, String filename, int limit) throws IOException {
        try (InputStream input = context.getAssets().open("models/" + filename);
             ByteArrayOutputStream output = new ByteArrayOutputStream(limit)) {
            byte[] buf = new byte[16384];
            for (int count; (count = input.read(buf)) != -1;) {
                if (output.size() + count > limit) throw new IOException("Fichier Face Mesh invalide.");
                output.write(buf, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static float[] prepare(Bitmap photo, float x, float y, float side) {
        Bitmap crop = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(crop);
            canvas.drawColor(Color.BLACK);
            float scale = SIZE / side;
            canvas.drawBitmap(photo, null, new RectF(-x*scale, -y*scale,
                    (photo.getWidth()-x)*scale, (photo.getHeight()-y)*scale),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            int area = SIZE * SIZE;
            int[] rgb = new int[area];
            crop.getPixels(rgb, 0, SIZE, 0, 0, SIZE, SIZE);
            float[] values = new float[area * 3];
            for (int i = 0; i < area; i++) {
                values[i] = ((rgb[i] >>> 16) & 255) / 255f;
                values[i+area] = ((rgb[i] >>> 8) & 255) / 255f;
                values[i+area*2] = (rgb[i] & 255) / 255f;
            }
            return values;
        } finally {
            crop.recycle();
        }
    }

    public static TripoFaceRelief optional(Context context, Bitmap photo, TripoDetailRegion region,
            TripoSREngine.Progress progress) {
        progress.check();
        progress.update("Analyse locale du visage et du profil…");
        TripoFaceRelief face=null;
        try {
            face=estimate(context,photo,region);
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (Exception | LinkageError unavailable) {
            com.chasmet.modeliseur3d.diagnostics.DiagnosticLog.record("INFO",
                    "Face Mesh indisponible · "+unavailable.getClass().getSimpleName());
        }
        progress.check();
        progress.update(face==null?"Visage non confirmé. Le gros plan standard est conservé."
                :"468 repères détectés. Ajustement du relief du visage…");
        return face;
    }

    public static TripoFaceRelief estimate(Context context, Bitmap photo, TripoDetailRegion region)
            throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        float width = (region.right-region.left) * photo.getWidth();
        float height = (region.bottom-region.top) * photo.getHeight();
        if (Math.min(width, height) < 32 || width > 2*height || height > 2*width) return null;
        float side = Math.max(width,height) * 1.24f;
        float x = region.left*photo.getWidth() + (width-side)*.5f;
        float y = region.top*photo.getHeight() + (height-side)*.5f;
        float[] input = prepare(photo,x,y,side);
        byte[] model = asset(context,"face_mesh_468.onnx",2426662);
        if (model.length != 2426662) throw new IOException("Poids Face Mesh incomplets.");
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        float[] xyz = new float[468*3];
        try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(2);
            opts.setInterOpNumThreads(1);
            try (OrtSession session = env.createSession(model,opts);
                 OnnxTensor tensor = OnnxTensor.createTensor(env,FloatBuffer.wrap(input),new long[]{1,3,SIZE,SIZE});
                 OrtSession.Result result = session.run(Collections.singletonMap(session.getInputNames().iterator().next(),tensor))) {
                if (Thread.currentThread().isInterrupted()) throw new CancellationException();
                float logit = ((OnnxTensor)result.get(1)).getFloatBuffer().get();
                // Require a face-presence score above 0.9 and plausible landmarks.
                if (!Float.isFinite(logit) || logit < 2.2f) return null;
                ((OnnxTensor)result.get(0)).getFloatBuffer().get(xyz);
            }
        }
        for (int i=0; i<xyz.length; i+=3) {
            xyz[i] = .5f + (xyz[i]/SIZE-.5f)*side/width;
            xyz[i+1] = .5f + (xyz[i+1]/SIZE-.5f)*side/height;
            // Relative depth is in units of crop width, positive towards the camera.
            xyz[i+2] *= -side / (SIZE*width);
        }
        return TripoFaceRelief.create(xyz,Base64.decode(asset(context,"face_mesh_468.tri",8192),Base64.DEFAULT));
    }
}
