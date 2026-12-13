package com.chasmet.modeliseur3d;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.chasmet.modeliseur3d.model.ExternalViewerGlbExporter;
import com.chasmet.modeliseur3d.model.MeshData;
import com.chasmet.modeliseur3d.model.TripoLocalGlb;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.zip.CRC32;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class TripoLocalGlbTest {
    private File file;
    private byte[] original;
    private int jsonLength;
    private MeshData source;

    @Before public void fixture() throws Exception {
        file = new File(RuntimeEnvironment.getApplication().getCacheDir(), "local-roundtrip.glb");
        source = new MeshData(new float[]{0,0,0, 1,0,0, 0,1,0},
                new float[]{0,0,1, 0,0,1, 0,0,1}, new float[]{0,0, 1,0, 0,1}, new int[]{0,1,2});
        Bitmap texture = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888);
        try {
            texture.eraseColor(Color.BLUE);
            texture.setPixel(4, 5, Color.RED);
            JSONObject extras = new JSONObject().put("appVersion", "6.8.0").put("inputViews", 1)
                    .put("engine", "TripoSR").put("reconstructionMode", "single-image")
                    .put("localOnly", true).put("detailStrength", .71).put("generatedAt", 1797150229439L);
            ExternalViewerGlbExporter.write(file, source, texture, extras);
        } finally {
            texture.recycle();
        }
        original = Files.readAllBytes(file.toPath());
        jsonLength = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN).getInt(12);
    }

    @Test public void preservesArraysPixelsAndProvenanceWithoutTouchingSource() throws Exception {
        TripoLocalGlb result = TripoLocalGlb.read(file);
        try {
            assertArrayEquals(source.getPositions(), result.mesh.getPositions(), 0);
            assertArrayEquals(source.getNormals(), result.mesh.getNormals(), 0);
            assertArrayEquals(source.getTexCoords(), result.mesh.getTexCoords(), 0);
            assertArrayEquals(source.getIndices(), result.mesh.getIndices());
            assertEquals(1797150229439L, result.extras.getLong("generatedAt"));
            assertEquals(.71, result.extras.getDouble("detailStrength"), 0);
            assertTrue(result.extras.getBoolean("localOnly"));
            assertEquals(Color.RED, result.texture.getPixel(4, 5));
            assertEquals(Bitmap.Config.ARGB_8888, result.texture.getConfig());
            result.texture.setPixel(4, 5, Color.GREEN);
            assertEquals(Color.GREEN, result.texture.getPixel(4, 5));
            assertArrayEquals(original, Files.readAllBytes(file.toPath()));
        } finally {
            result.texture.recycle();
        }
    }

    private void reject(byte[] bytes) throws Exception {
        try (FileOutputStream stream = new FileOutputStream(file)) { stream.write(bytes); }
        assertThrows(IOException.class, () -> TripoLocalGlb.read(file));
    }

    private void reject(JSONObject root) throws Exception {
        byte[] data = root.toString().getBytes(StandardCharsets.UTF_8);
        int padded = (data.length + 3) & ~3;
        ByteBuffer b = ByteBuffer.allocate(original.length + padded - jsonLength).order(ByteOrder.LITTLE_ENDIAN);
        b.put(original, 0, 8).putInt(b.capacity()).putInt(padded).put(original, 16, 4).put(data);
        while (b.position() < 20 + padded) b.put((byte)' ');
        b.put(original, 20 + jsonLength, original.length - 20 - jsonLength);
        reject(b.array());
    }

    private JSONObject root() throws Exception {
        return new JSONObject(new String(original, 20, jsonLength, StandardCharsets.UTF_8));
    }

    @Test public void rejectsUnsupportedScenesBeforeRetouching() throws Exception {
        JSONObject r = root();
        r.getJSONObject("extras").put("inputViews", 4);
        reject(r);
        r = root();
        r.getJSONArray("nodes").getJSONObject(0).put("scale", new org.json.JSONArray("[1,2,1]"));
        reject(r);
        reject(root().put("animations", new org.json.JSONArray()));
        r = root();
        r.getJSONArray("images").getJSONObject(0).put("uri", "external.png");
        reject(r);
        r = root();
        r.getJSONArray("accessors").getJSONObject(1).put("sparse", new JSONObject());
        reject(r);
    }

    @Test public void rejectsOverflowInvalidGeometryAndCorruptTexture() throws Exception {
        reject(Arrays.copyOf(original, original.length - 4));
        JSONObject r = root();
        r.getJSONArray("accessors").getJSONObject(0).put("count", Integer.MAX_VALUE);
        reject(r);
        r = root();
        r.getJSONArray("bufferViews").getJSONObject(4).put("byteOffset", Long.MAX_VALUE);
        reject(r);
        int start = 28 + jsonLength;
        reject(ByteBuffer.wrap(original.clone()).order(ByteOrder.LITTLE_ENDIAN).putFloat(start, Float.NaN).array());
        reject(ByteBuffer.wrap(original.clone()).order(ByteOrder.LITTLE_ENDIAN).putFloat(start + 44, 0).array());
        reject(ByteBuffer.wrap(original.clone()).order(ByteOrder.LITTLE_ENDIAN).putFloat(start + 72, -0.5f).array());
        reject(ByteBuffer.wrap(original.clone()).order(ByteOrder.LITTLE_ENDIAN).putInt(start + 96, 3).array());
        byte[] bad = original.clone();
        bad[bad.length - 4] ^= 1;
        reject(bad);
    }

    @Test public void oversizedPngWithCorrectHeaderCrcIsRejectedBeforeDecode() throws Exception {
        int offset = 28 + jsonLength + root().getJSONArray("bufferViews").getJSONObject(4).getInt("byteOffset");
        ByteBuffer image = ByteBuffer.wrap(original.clone()).order(ByteOrder.BIG_ENDIAN);
        image.putInt(offset + 16, 16384);
        image.putInt(offset + 20, 8192);
        CRC32 crc = new CRC32();
        crc.update(image.array(), offset + 12, 17);
        image.putInt(offset + 29, (int) crc.getValue());
        reject(image.array());
    }

    @Test public void interruptIsPreserved() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> TripoLocalGlb.read(file));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    private final com.chasmet.modeliseur3d.model.TripoSREngine.Progress listener=
            new com.chasmet.modeliseur3d.model.TripoSREngine.Progress(){
                public void check(){}
                public void update(String s){}
            };

    @Test public void retouchWritesASeparateReadableCopyOnlyOnce() throws Exception {
        var app=RuntimeEnvironment.getApplication();
        File dest=new File(app.getCacheDir(),"new.glb");
        var info=com.chasmet.modeliseur3d.model.TripoGlbRetouch.write(app,file,dest,null,false,.9f,listener);
        assertEquals("6.8.0",info.getString("sourceAppVersion"));
        assertArrayEquals(original,Files.readAllBytes(file.toPath()));
        TripoLocalGlb checked=TripoLocalGlb.read(dest);
        try{
            assertEquals(1,checked.extras.getInt("retouchPasses"));
            assertArrayEquals(source.getIndices(),checked.mesh.getIndices());
            assertEquals(Color.RED,checked.texture.getPixel(4,5));
        }finally{checked.texture.recycle();}
        File duplicate=new File(app.getCacheDir(),"duplicate.glb");
        assertThrows(IOException.class,()->com.chasmet.modeliseur3d.model.TripoGlbRetouch.write(app,dest,duplicate,null,false,.9f,listener));
        assertFalse(duplicate.exists());
        assertThrows(IOException.class,()->com.chasmet.modeliseur3d.model.TripoGlbRetouch.write(app,file,file,null,false,.9f,listener));
        assertArrayEquals(original,Files.readAllBytes(file.toPath()));
    }

    @Test public void workshopImportsAFileAndPreservesIt() throws Exception {
        try(var controller=org.robolectric.Robolectric.buildActivity(Offline3DActivity.class).setup()){
            Offline3DActivity activity=controller.get();
            android.widget.Button button=org.robolectric.util.ReflectionHelpers.getField(activity,"retouchGlb");
            assertTrue(button.isEnabled());
            assertTrue(button.getText().toString().contains("Sync Retouche"));
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity,"retouch",
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(File.class,(File)null),
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(android.net.Uri.class,android.net.Uri.fromFile(file)),
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class,.9f),
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class,false),
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class,false),
                    org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class,true));
            java.util.concurrent.ExecutorService worker=org.robolectric.util.ReflectionHelpers.getField(activity,"worker");
            worker.submit(()->{}).get(25,java.util.concurrent.TimeUnit.SECONDS);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            String id=activity.getSharedPreferences("offline_workshop",0).getString("last","");
            assertTrue(id.matches("[a-f0-9]{32}"));
            File copy=new File(activity.getFilesDir(),"cloud_models/"+id+".glb");
            assertTrue(copy.isFile());
            assertTrue(new File(copy.getPath()+".json").isFile());
            assertArrayEquals(original,Files.readAllBytes(file.toPath()));
            assertTrue(button.isEnabled());
        }
    }
}
