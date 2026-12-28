package com.chasmet.modeliseur3d.sf3d;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import com.chasmet.modeliseur3d.model.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MaxNativeVisualTest {
    private static long now(){return System.nanoTime()/1000000L;}
    @Test public void actualMaxPhoto()throws Exception{
        File root=new File(System.getenv("SG_QA_ROOT"));
        Sf3dPack pack=new Sf3dPack(root);
        var app=RuntimeEnvironment.getApplication();
        Sf3dCheckpoint.clear(app.getCacheDir());
        var control=new Sf3dPack.Progress(){
            public void update(String s){}
            public void check(){}
        };
        var feedback=new TripoSREngine.Progress(){public void check(){}public void update(String s){}};
        long before=now();
        pack.verifyForGeneration(control);
        long verified=now();
        pack.verifyForGeneration(control);
        long repeat=now();
        Bitmap source=BitmapFactory.decodeFile(new File(root,"input.webp").getAbsolutePath());assertNotNull(source);
        long start=now();
        try(PrintStream log=new PrintStream(new File(root,"metrics.txt"),"UTF-8");
            OfflineImageVolume.Prepared cut=LocalImagePreparation.prepare(app,source,27,true,feedback)){
            log.println("SG_INFO verifyMs="+(verified-before)+" repeatVerifyMs="+(repeat-verified));
            Bitmap image=cut.bitmap;
            Sf3dFaceSearch match=Sf3dFaceSearch.detect(app,image,feedback);
            TripoDetailRegion region=match==null?null:match.region;
            log.println("SG_INFO cut="+image.getWidth()+"x"+image.getHeight()+" landmarks="+(match!=null));
            Bitmap inference=TripoInputDetailBoost.enhance(image,region,.8f);
            try{
                long prepared=now();
                log.println("SG_INFO preMs="+(prepared-start)+" cpus="+Runtime.getRuntime().availableProcessors());
                for(int trial=0;trial<4;trial++){
                    if(trial==3)Sf3dCheckpoint.clear(app.getCacheDir());
                    int grid=trial==2?160:95;
                    long origin=now();
                    var options=new Sf3dNativeEngine.Options(grid,Math.min(trial==3?2:4,Runtime.getRuntime().availableProcessors()),true,false,true,.8f,1f);
                    File result=new File(root,trial==0?"result.glb":trial==1?"repeat.glb":trial==2?"detail.glb":"two.glb");
                    int[] stage={-1};boolean[] hit={false};
                    Sf3dNativeEngine.Progress progress=new Sf3dNativeEngine.Progress(){
                        public void begin(int id){stage[0]=id;log.println("SG_INFO stage="+id+" time="+(now()-origin));log.flush();}
                        public void check(){}public void units(int n,int d){}
                        public void note(String text){log.println("SG_INFO "+text);log.flush();}
                        public void phase(String text){if(!text.contains("bande "))note(text);}
                        public void resumed(){hit[0]=true;}
                    };
                    boolean face=new Sf3dNativeEngine(pack,options,progress).generate(app,image,inference,region,result,match==null?null:match.landmarks);
                    long elapsed=now()-origin;
                    assertEquals(12,stage[0]);
                    assertEquals(trial==1||trial==2,hit[0]);
                    byte[] data=Files.readAllBytes(result.toPath());
                    ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                    assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(data.length,b.getInt());
                    int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());
                    String json=new String(data,20,len,java.nio.charset.StandardCharsets.UTF_8);
                    for(String s:new String[]{"TEXCOORD_0","images","stable-fast-3d","postprocessRecovered","6.38.8","adaptiveGrid"})assertTrue(s,json.contains(s));
                    org.json.JSONObject doc=new org.json.JSONObject(json);
                    org.json.JSONObject info=doc.getJSONObject("extras");
                    log.println("SG_INFO geometry="+info);
                    assertTrue("expected a measurable fitting",face&&info.getInt("faceVerticesMoved")>0&&info.getDouble("faceMaxDepthDelta")>0);
                    assertTrue(info.getBoolean("faceLandmarksConfirmed"));
                    assertEquals(grid,info.getInt("meshGrid"));
                    assertTrue(info.getBoolean("adaptiveGrid"));
                    assertFalse(info.getBoolean("postprocessRecovered"));
                    assertFalse(info.getBoolean("uvFallback"));
                    assertFalse(info.getBoolean("textureReviewRequired"));
                    assertTrue(info.getInt("uvSeamEdges")>0);
                    assertTrue(100L*info.getInt("uvStrongSeams")<info.getInt("uvSeamEdges"));
                    assertTrue(doc.getJSONArray("accessors").getJSONObject(3).getInt("count")/3>(grid==95?30000:95000));
                    assertTrue(data.length>8192);
                    log.println("SG_VISUAL trial="+trial+" elapsedMs="+elapsed+" bytes="+data.length+" face="+face+" cache="+hit[0]);log.flush();
                    if(trial==1)assertTrue("same GLB on repeat",java.util.Arrays.equals(Files.readAllBytes(new File(root,"result.glb").toPath()),data));
                }
                // Benchmark the embedded Standard with the same cutout, boost and
                // landmarks. Times start at ready input for both engines.
                for(int trial=0;trial<2;trial++){
                    long origin=now();
                    var field=TripoSREngine.reconstructSingleDetailed(app,inference,new File(root,"standard.bin"),
                        "QA-6388",192,feedback);
                    long encoded=now();
                    var depth=TripoDetailDepth.estimate(app,image,region,new File(root,"face-depth.bin"),"QA-6388",feedback);
                    var model=TripoSRSingleViewVolume.buildDetailed(field,image,false,
                        new TripoQualityOptions(768,1,true,false,true),region,depth,.8f,match.landmarks,true);
                    try {
                        File standard=new File(root,"standard.glb");
                        ExternalViewerGlbExporter.write(standard,model.mesh,model.texture,new org.json.JSONObject()
                            .put("engine","TripoSR").put("appVersion",com.chasmet.modeliseur3d.BuildConfig.VERSION_NAME));
                        try(FileOutputStream sync=new FileOutputStream(standard,true)){sync.getFD().sync();}
                        log.println("SG_VISUAL standard="+trial+" elapsedMs="+(now()-origin)
                            +" encoderAndFieldMs="+(encoded-origin)+" threads="+TripoComputePolicy.threads(app)
                            +" triangles="+model.mesh.getTriangleCount()+" bytes="+standard.length());log.flush();
                    }finally{model.texture.recycle();}
                }
            }finally{if(inference!=image)inference.recycle();}
        }finally{source.recycle();}
    }
}
