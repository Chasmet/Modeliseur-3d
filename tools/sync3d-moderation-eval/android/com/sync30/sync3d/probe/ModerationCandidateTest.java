package com.sync30.sync3d.probe;

import android.content.res.AssetManager;
import android.os.Build;
import android.os.Debug;
import android.util.Log;
import androidx.test.platform.app.InstrumentationRegistry;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Locale;
import static org.junit.Assert.*;

public final class ModerationCandidateTest {
    private static final String TAG="SYNC3D_MODERATION_PROBE";
    private static final String EXPECTED_HASH="20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d";
    private static byte[] read(AssetManager assets,String file) throws Exception {
        try(InputStream input=assets.open(file)){return input.readAllBytes();}
    }
    private static String hash(byte[] data) throws Exception {
        StringBuilder text=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(data)) text.append(String.format(Locale.ROOT,"%02x",b&255));
        return text.toString();
    }
    @Test public void actualAndroidOnnxScoresMatchBenignDesktopReferences() throws Exception {
        var instrumentation=InstrumentationRegistry.getInstrumentation();
        assertEquals("com.sync30.sync3d",instrumentation.getTargetContext().getPackageName());
        assertEquals("com.sync30.sync3d.test",instrumentation.getContext().getPackageName());
        assertEquals("x86_64",Build.SUPPORTED_ABIS[0]);
        AssetManager assets=instrumentation.getContext().getAssets();
        JSONObject manifest=new JSONObject(new String(read(assets,"probe.json"),java.nio.charset.StandardCharsets.UTF_8));
        byte[] weights=read(assets,"candidate.onnx");
        assertEquals(6661897,weights.length);
        assertEquals(EXPECTED_HASH,hash(weights));
        assertEquals(EXPECTED_HASH,manifest.getString("model_sha256"));
        JSONArray cases=manifest.getJSONArray("cases");
        assertEquals(12,cases.length());
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            long start=System.nanoTime();
            try(OrtSession session=env.createSession(weights,options)){
                double loadMs=(System.nanoTime()-start)/1e6;
                assertEquals(Collections.singleton("pixel_values"),session.getInputNames());
                assertEquals(Collections.singleton("logits"),session.getOutputNames());
                Log.i(TAG,String.format(Locale.ROOT,"LOAD ms=%.2f abi=%s api=%d pss_kib=%d",loadMs,Build.SUPPORTED_ABIS[0],Build.VERSION.SDK_INT,Debug.getPss()));
                for(int i=0;i<cases.length();i++){
                    JSONObject fixture=cases.getJSONObject(i);
                    byte[] data=read(assets,fixture.getString("file"));
                    assertEquals(3*384*384*4,data.length);
                    assertEquals(fixture.getString("sha256"),hash(data));
                    ByteBuffer direct=ByteBuffer.allocateDirect(data.length).order(ByteOrder.nativeOrder());
                    direct.put(data);direct.rewind();
                    try(OnnxTensor input=OnnxTensor.createTensor(env,direct.asFloatBuffer(),new long[]{1,3,384,384})){
                        start=System.nanoTime();
                        try(OrtSession.Result output=session.run(Collections.singletonMap("pixel_values",input))){
                            double ms=(System.nanoTime()-start)/1e6;
                            float[][] logits=(float[][])output.get(0).getValue();
                            assertEquals(1,logits.length);assertEquals(2,logits[0].length);
                            double a=logits[0][0],b=logits[0][1];
                            assertTrue(Double.isFinite(a)&&Double.isFinite(b));
                            double max=Math.max(a,b),score=Math.exp(a-max)/(Math.exp(a-max)+Math.exp(b-max));
                            double ref=fixture.getDouble("nsfw_score");
                            assertTrue(score>=0&&score<=1);
                            assertEquals("Android versus CPU reference "+fixture.getString("fixture"),ref,score,0.01);
                            Log.i(TAG,String.format(Locale.ROOT,"CASE %02d %s %s score=%.6f ref=%.6f ms=%.2f pss_kib=%d",
                                i,fixture.getString("fixture"),fixture.getString("preprocessing"),score,ref,ms,Debug.getPss()));
                        }
                    }
                }
            }
        }
        Log.i(TAG,"COMPLETE 12 benign cases; no policy threshold or efficacy claim");
    }
}
