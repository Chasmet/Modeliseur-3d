package com.chasmet.modeliseur3d;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.chasmet.modeliseur3d.model.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Base64;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TripoFaceAndroidTest {
    @Test public void actualModelRejectsBlankInputAndTinySelection() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        Bitmap image=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        try {
            image.eraseColor(0xff838383);
            assertNull(TripoFaceLandmarks.estimate(app,image,new TripoDetailRegion(0,0,1,1)));
            assertNull(TripoFaceLandmarks.estimate(app,image,new TripoDetailRegion(0,0,.1f,.1f)));
        } finally { image.recycle(); }
    }

    @Test public void detailRetriesRejectHighContrastPatternsWithoutChangingTheTexture() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        int size=192;
        int[] pixels=new int[size*size];
        for(int i=0;i<pixels.length;i++)
            pixels[i]=((i%size/13+i/size/13)%2)==0?0xffffffff:0xff000000;
        Bitmap patch=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        try {
            patch.setPixels(pixels,0,size,0,0,size,size);
            assertNull(TripoFaceLandmarks.estimateDetail(app,patch,1.15f));
            int[] after=new int[pixels.length];
            patch.getPixels(after,0,size,0,0,size,size);
            assertArrayEquals(pixels,after);
        } finally { patch.recycle(); }
    }

    /** Optional local regression. No photo, coordinates or GLB is part of the repository. */
    @Test public void sameNeuralGridWithAndWithoutFaceFit() throws Exception {
        String path=System.getenv("MODELISEUR_FACE_INPUT");
        Assume.assumeTrue(path!=null&&new File(path).isFile());
        var app=RuntimeEnvironment.getApplication();
        Bitmap image=BitmapFactory.decodeFile(path);
        assertNotNull(image);
        TripoDetailRegion region=TripoDetailRegion.fromJson(
                new org.json.JSONArray(System.getenv("MODELISEUR_FACE_CROP")));
        File folder=new File("build/local-face");
        assertTrue(folder.isDirectory()||folder.mkdirs());
        String key=TripoSREngine.CACHE_VERSION+":"+region.cacheKey()+":"+Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(new File(path).toPath())));
        TripoSREngine.Progress progress=new TripoSREngine.Progress(){
            public void update(String message){System.out.println(message);}
            public void check(){}
        };
        Bitmap enhanced=TripoInputDetailBoost.enhance(image,region,.8f);
        try {
            TripoFaceRelief face=TripoFaceLandmarks.estimate(app,image,region);
            assertNotNull("Présenter une photo de face, cadrée du front au menton.",face);
            TripoSRRefinedField field=TripoSREngine.reconstructSingleDetailed(app,enhanced,
                    new File(folder,"field.bin"),key,320,progress);
            OfflineDepthField depth=TripoDetailDepth.estimate(app,image,region,
                    new File(folder,"depth.bin"),key,progress);
            TripoQualityOptions options=new TripoQualityOptions(1024,1,true,true,true);
            MeshData reference=null;
            MeshData faceOnly=null;
            for(int stage=0;stage<3;stage++) {
                boolean enabled=stage>0, complete=stage==2;
                OfflineImageVolume.Result model=TripoSRSingleViewVolume.buildDetailed(
                        field,image,true,options,region,depth,.71f,enabled?face:null,complete);
                try {
                    assertEquals(enabled,model.method.contains(TripoFaceRelief.METHOD));
                    assertTrue(model.mesh.getTriangleCount()<=options.triangleBudget());
                    assertEquals(0,MeshQualityReport.inspect(model.mesh).degenerateTriangles);
                    assertEquals(complete,model.method.contains(TripoSRSingleViewVolume.HEAD_METHOD));
                    if (complete) assertValidWarp(faceOnly,model.mesh,false);
                    else if (enabled) { assertValidWarp(reference,model.mesh,true); faceOnly=model.mesh; }
                    else reference=model.mesh;
                    System.out.println(model.method);
                    ExternalViewerGlbExporter.write(new File(folder,complete?"face.glb":enabled?"faceOnly.glb":"reference.glb"),
                            model.mesh,model.texture,new org.json.JSONObject()
                                    .put("appVersion",app.getPackageManager().getPackageInfo(app.getPackageName(),0).versionName)
                                    .put("method",model.method).put("faceReliefUsed",enabled)
                                    .put("headCompletionUsed",complete)
                                    .put("inputViews",1).put("localOnly",true).put("source","local regression"));
                } finally { model.texture.recycle(); }
            }
        } finally {
            if(enhanced!=image)enhanced.recycle();
            image.recycle();
        }
    }

    private static double[] normal(float[] p,int i,int j,int k) {
        double ux=(double)p[j]-p[i],uy=(double)p[j+1]-p[i+1],uz=(double)p[j+2]-p[i+2];
        double vx=(double)p[k]-p[i],vy=(double)p[k+1]-p[i+1],vz=(double)p[k+2]-p[i+2];
        return new double[]{uy*vz-uz*vy,uz*vx-ux*vz,ux*vy-uy*vx};
    }
    private static double lengthSquared(float[] p,int a,int b) {
        double dx=(double)p[a]-p[b],dy=(double)p[a+1]-p[b+1],dz=(double)p[a+2]-p[b+2];
        return dx*dx+dy*dy+dz*dz;
    }
    private static void assertValidWarp(MeshData ref, MeshData fitted,boolean frontOnly) {
        // UV seams can change vertex numbers independently of the triangle order.
        int[] old=ref.getIndices(),now=fitted.getIndices();
        float[] p=ref.getPositions(),q=fitted.getPositions();
        assertEquals(old.length,now.length);
        double maxRatio=0;
        int moved=0;
        for(int i=0;i<old.length;i+=3) {
            double[] a=normal(p,3*old[i],3*old[i+1],3*old[i+2]);
            double[] b=normal(q,3*now[i],3*now[i+1],3*now[i+2]);
            assertTrue(a[0]*b[0]+a[1]*b[1]+a[2]*b[2]>0);
            for (int j=0;j<3;j++) {
                int k=i+(j+1)%3,u=old[i+j]*3,v=now[i+j]*3;
                if(frontOnly) {assertEquals(p[u],q[v],0);assertEquals(p[u+1],q[v+1],0);}
                if(p[u+2]!=q[v+2])moved++;
                maxRatio=Math.max(maxRatio,lengthSquared(q,v,now[k]*3)/lengthSquared(p,u,old[k]*3));
            }
        }
        assertTrue(moved>0);
        assertTrue(Math.sqrt(maxRatio)<=2.351);
    }
}
