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
import ai.onnxruntime.OrtException;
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

    private static float[] prepare(Bitmap photo, float x, float y, float sx, float sy) {
        Bitmap crop = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(crop);
            canvas.drawColor(Color.BLACK);
            float scale = SIZE / sx, scaleY = SIZE / sy;
            canvas.drawBitmap(photo, null, new RectF(-x*scale, -y*scaleY,
                    (photo.getWidth()-x)*scale, (photo.getHeight()-y)*scaleY),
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
        progress.update(face==null?"Visage non confirmé. Gros plan conservé. Inclure le front, les joues et le menton."
                :face.allowsHeadCompletion()?"468 repères détectés. Ajustement du relief du visage…"
                :"Deux cadrages confirment le visage. Seul le relief de face sera ajusté.");
        return face;
    }

    public static TripoFaceRelief estimate(Context context, Bitmap photo, TripoDetailRegion region)
            throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        float width = (region.right-region.left) * photo.getWidth();
        float height = (region.bottom-region.top) * photo.getHeight();
        if (Math.min(width, height) < 32 || width > 2*height || height > 2*width) return null;
        return detect(context,photo,region.left*photo.getWidth(),region.top*photo.getHeight(),
                width,height,width/height,true);
    }

    /** Seventh atlas tile, restored to its measured aspect before inference.
     * An already baked crop cannot establish how the skull or headgear looks. */
    public static TripoFaceRelief estimateDetail(Context context, Bitmap detail, float widthOverHeight)
            throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        if (detail==null || detail.isRecycled() || !Float.isFinite(widthOverHeight)
                || widthOverHeight<.5f || widthOverHeight>2f
                || Math.min(detail.getWidth(),detail.getHeight())<32) return null;
        return detect(context,detail,0,0,detail.getWidth(),detail.getHeight(),widthOverHeight,false);
    }

    // First pass unchanged. Only a failed detection uses alternate, translated
    // windows. Offsets are fractions of the original user-selected rectangle.
    private static final float[][] WINDOWS={
            {1.24f,0,0}, {1.16f,0,-.12f}, {1.10f,.06f,-.12f}, {1.10f,-.06f,-.12f},
            {1.10f,0,-.12f},
            {1.04f,.06f,.07f}, {1.04f,-.06f,.07f}, {1f,0,0}, {1.42f,0,0}
    };

    private static TripoFaceRelief detect(Context context,Bitmap photo,float left,float top,
            float width,float height,float ratio,boolean original) throws Exception {
        byte[] model=asset(context,"face_mesh_468.onnx",2426662);
        if(model.length!=2426662) throw new IOException("Poids Face Mesh incomplets.");
        byte[] triangles=Base64.decode(asset(context,"face_mesh_468.tri",8192),Base64.DEFAULT);
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions opts=new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(2);
            opts.setInterOpNumThreads(1);
            try (OrtSession session=env.createSession(model,opts)) {
                Detector detector=new Detector(env,session,triangles,photo,left,top,width,height,ratio,original);
                TripoFaceRelief[] candidates=new TripoFaceRelief[WINDOWS.length];
                for(int i=0;i<WINDOWS.length;i++) {
                    float[] window=WINDOWS[i];
                    TripoFaceRelief face=detector.infer(window[0],window[1],window[2],
                            i==0?2.2f:3f,i==0&&original,null);
                    if(face==null) continue;
                    if(i==0) return face;
                    for(int j=1;j<i;j++) if(agrees(face,candidates[j])) return face;
                    candidates[i]=face;
                }
                // A hand-drawn contour or enlarged, small crop can alias at 192 px.
                // Filter only the detector input. Never touch the photo or the atlas.
                // Require agreement at two scales and a stricter confidence score
                // than the normal retries. No skull inference from tight crops.
                float[] scratch=new float[SIZE*SIZE];
                for(float dy:OFFSETS) for(float dx:OFFSETS) {
                    TripoFaceRelief first=detector.infer(.90f,dx,dy,4f,false,scratch);
                    if(!framed(first)) continue;
                    TripoFaceRelief second=detector.infer(.98f,dx,dy,4f,false,scratch);
                    if(framed(second)&&agrees(first,second)) return second;
                }
            }
        }
        return null;
    }

    private static final float[] OFFSETS={0,-.08f,.08f};

    /** All attempts share the same session and project into the original crop. */
    private static final class Detector {
        final OrtEnvironment env;
        final OrtSession session;
        final String name;
        final byte[] triangles;
        final Bitmap photo;
        final float left,top,width,height,baseX,baseY;

        Detector(OrtEnvironment env,OrtSession session,byte[] triangles,Bitmap photo,
                 float left,float top,float width,float height,float ratio,boolean original)
                 throws OrtException {
            this.env=env;this.session=session;this.name=session.getInputNames().iterator().next();
            this.triangles=triangles;this.photo=photo;
            this.left=left;this.top=top;this.width=width;this.height=height;
            baseX=original?Math.max(width,height):width*Math.max(1f,1f/ratio);
            baseY=original?baseX:height*Math.max(1f,ratio);
        }

        TripoFaceRelief infer(float zoom,float dx,float dy,float threshold,boolean allowHead,float[] scratch)
                throws OrtException {
            if(Thread.currentThread().isInterrupted()) throw new CancellationException();
            float sx=baseX*zoom,sy=baseY*zoom;
            float x=left+(width-sx)*.5f+width*dx;
            float y=top+(height-sy)*.5f+height*dy;
            float[] input=prepare(photo,x,y,sx,sy);
            if(scratch!=null) antiAlias(input,scratch);
            float[] xyz=new float[468*3];
            try(OnnxTensor tensor=OnnxTensor.createTensor(env,FloatBuffer.wrap(input),new long[]{1,3,SIZE,SIZE});
                OrtSession.Result result=session.run(Collections.singletonMap(name,tensor))) {
                if(Thread.currentThread().isInterrupted()) throw new CancellationException();
                float logit=((OnnxTensor)result.get(1)).getFloatBuffer().get();
                if(!Float.isFinite(logit) || logit<threshold) return null;
                ((OnnxTensor)result.get(0)).getFloatBuffer().get(xyz);
            }
            // Restore the exact input frame used for the UVs.
            for(int j=0;j<xyz.length;j+=3) {
                xyz[j]=.5f+(xyz[j]/SIZE-.5f)*sx/width+dx;
                xyz[j+1]=.5f+(xyz[j+1]/SIZE-.5f)*sy/height+dy;
                xyz[j+2]*=-sx/(SIZE*width);
            }
            return TripoFaceRelief.create(xyz,triangles,allowHead);
        }
    }

    /** Separable [1 2 2 2 1] / 8 kernel, clamped within each color plane. */
    static void antiAlias(float[] rgb,float[] tmp) {
        for(int plane=0;plane<rgb.length;plane+=SIZE*SIZE) {
            for(int y=0;y<SIZE;y++) for(int x=0;x<SIZE;x++) {
                int row=plane+y*SIZE;
                tmp[y*SIZE+x]=(rgb[row+Math.max(0,x-2)]+rgb[row+Math.min(SIZE-1,x+2)]
                        +2*(rgb[row+Math.max(0,x-1)]+rgb[row+x]+rgb[row+Math.min(SIZE-1,x+1)]))*.125f;
            }
            for(int y=0;y<SIZE;y++) for(int x=0;x<SIZE;x++) {
                rgb[plane+y*SIZE+x]=(tmp[Math.max(0,y-2)*SIZE+x]+tmp[Math.min(SIZE-1,y+2)*SIZE+x]
                        +2*(tmp[Math.max(0,y-1)*SIZE+x]+tmp[y*SIZE+x]+tmp[Math.min(SIZE-1,y+1)*SIZE+x]))*.125f;
            }
        }
    }

    /** Reject a cut-off forehead or inverted features on a tight retry. */
    static boolean framed(TripoFaceRelief face) {
        if(face==null) return false;
        float eyes=(face.v(33)+face.v(263))*.5f;
        return face.u(10)>=0 && face.u(10)<=1 && face.v(10)>=0 && face.v(10)<eyes
                && eyes<face.v(1) && face.v(1)<face.v(13) && face.v(13)<face.v(152)
                && face.v(152)<=1;
    }

    private static final int[] ANCHORS={33,263,1,13,152,234,454};
    static boolean agrees(TripoFaceRelief a,TripoFaceRelief b) {
        if(a==null || b==null) return false;
        float span=Math.min(a.u(454)-a.u(234),b.u(454)-b.u(234));
        float height=Math.min(a.v(152)-a.v(10),b.v(152)-b.v(10));
        if(!(span>0 && height>0)) return false;
        for(int point:ANCHORS) {
            float x=a.u(point),y=a.v(point);
            if(x<0 || x>1 || y<0 || y>1 || b.u(point)<0 || b.u(point)>1
                    || b.v(point)<0 || b.v(point)>1
                    || Math.abs(x-b.u(point))>.09f*span
                    || Math.abs(y-b.v(point))>.09f*height) return false;
        }
        return true;
    }
}
