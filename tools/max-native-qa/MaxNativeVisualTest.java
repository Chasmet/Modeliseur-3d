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
                for(int trial=0;trial<3;trial++){
                    int grid=trial==2?160:95;
                    long origin=trial==0?start:now();
                    var options=new Sf3dNativeEngine.Options(grid,Math.min(4,Runtime.getRuntime().availableProcessors()),true,false,true,.8f,1f);
                    File result=new File(root,trial==0?"result.glb":trial==1?"repeat.glb":"detail.glb");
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
                    assertEquals(trial>0,hit[0]);
                    byte[] data=Files.readAllBytes(result.toPath());
                    ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                    assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(data.length,b.getInt());
                    int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());
                    String json=new String(data,20,len,java.nio.charset.StandardCharsets.UTF_8);
                    for(String s:new String[]{"TEXCOORD_0","images","stable-fast-3d","postprocessRecovered","6.38.8","adaptiveGrid"})assertTrue(s,json.contains(s));
                    assertTrue(data.length>8192);
                    log.println("SG_VISUAL trial="+trial+" elapsedMs="+elapsed+" bytes="+data.length+" face="+face+" cache="+hit[0]);log.flush();
                    if(trial==1)assertTrue("same GLB on repeat",java.util.Arrays.equals(Files.readAllBytes(new File(root,"result.glb").toPath()),data));
                }
            }finally{if(inference!=image)inference.recycle();}
        }finally{source.recycle();}
    }
}
