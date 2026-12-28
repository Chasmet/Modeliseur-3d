package com.chasmet.modeliseur3d.sf3d;
import android.graphics.*;
import java.util.*;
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
public class SgVisualTest {
    private static long now()throws Exception{return (Long)System.class.getMethod("nanoTime").invoke(null)/1000000L;}
    private static long clock(){try{return now();}catch(Exception e){throw new AssertionError(e);}}
    @Test public void actualOutputAndCachedRepeat() throws Exception {
        File root=new File(System.getenv("SG_QA_ROOT"));
        SgPack pack=new SgPack(root);
        var app=RuntimeEnvironment.getApplication();
        SgCheckpoint.clear(app.getCacheDir());
        int grid=64;long overall=now();
        try(PrintStream log=new PrintStream(new File(root,"metrics.txt"),"UTF-8")){
            pack.verify(new Sf3dPack.Progress(){
                public void update(String s){}
                public void check(){}
            });
            Bitmap source=BitmapFactory.decodeFile(new File(root,"input.webp").getAbsolutePath());
            assertNotNull(source);Bitmap full=source;source=Bitmap.createScaledBitmap(full,683,1024,true);full.recycle();
            try(OfflineImageVolume.Prepared cut=LocalImagePreparation.prepare(app,source,27,true,new TripoSREngine.Progress(){
                public void check(){}
                public void update(String s){}
            })){
                Bitmap image=cut.bitmap;
                TripoDetailRegion region=TripoFaceLocator.locate(image);
                Bitmap texture=TripoInputDetailBoost.enhanceTexture(image,region,.8f);
                var options=new Sf3dNativeEngine.Options(grid,Math.min(4,Runtime.getRuntime().availableProcessors()),true,false,true,.8f,1f);
                File result=new File(root,"result.glb");
                for(int test=0;test<2;test++){
                    File dst=test==0?result:new File(root,"repeat.glb");
                    boolean[] hit={false};
                    Sf3dNativeEngine.Progress progress=new Sf3dNativeEngine.Progress(){
                        public void begin(int id){log.println("SG_INFO stage="+id+" time="+(clock()-overall));}
                        public void check(){}
                        public void units(int n,int d){}
                        public void note(String text){log.println("SG_INFO "+text);log.flush();}
                        public void phase(String text){if(text.contains("Forme SG réutilisée"))hit[0]=true;}
                        public void retry(String why){note(why);}
                    };
                    long t=now();
                    boolean applied=new SgNativeEngine(pack,options,progress,true,true).generate(app,texture,image,region,dst,null);
                    long elapsed=now()-(test==0?overall:t);
                    byte[] data=Files.readAllBytes(dst.toPath());
                    ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                    assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(data.length,b.getInt());
                    int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());
                    String json=new String(data,20,len,java.nio.charset.StandardCharsets.UTF_8);
                    for(String key:new String[]{"headRefined","viewGuardPassed","extremitiesAdjusted"})log.println("SG_INFO "+key+"="+json.contains("\""+key+"\":true"));
                    for(String s:new String[]{"TEXCOORD_0","images","triposg","sg-mobile-v3","surfaceRefinement","guidedSteps"})assertTrue(s,json.contains(s));
                    assertTrue(data.length>8192);
                    assertTrue(json.contains("meshGrid"));
                    assertTrue(json.contains("meshReviewRequired"));
                    log.println("SG_INFO meshReviewRequired="+json.contains("\"meshReviewRequired\":true"));
                    assertTrue(json.contains("\"lighting\":\"matte-pbr-estimate\""));
                    assertFalse(json.contains("KHR_materials_unlit"));
                    boolean equal=test==0||Arrays.equals(data,Files.readAllBytes(result.toPath()));
                    log.println("SG_VISUAL pass="+test+" ms="+elapsed+" bytes="+data.length+" face="+applied+" hit="+hit[0]+" identical="+equal);log.flush();
                    if(test>0){assertTrue(hit[0]);assertTrue(equal);}
                }
                if(texture!=image)texture.recycle();
            }finally{source.recycle();SgCheckpoint.clear(app.getCacheDir());}
        }
    }
}
