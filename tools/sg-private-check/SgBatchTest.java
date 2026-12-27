package com.chasmet.modeliseur3d;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.chasmet.modeliseur3d.model.*;
import com.chasmet.modeliseur3d.sf3d.*;
import java.util.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SgBatchTest {
    @Test public void actualAndroidEngineToTexturedGlb() throws Exception {
        File root=new File(System.getenv("SG_QA_ROOT"));
        SgPack pack=new SgPack(root);
        File output=new File(root,"result.glb");
        File input=new File(root,"input.webp");
        var app=RuntimeEnvironment.getApplication();
        long start=System.nanoTime();
        try(PrintStream log=new PrintStream(new File(root,"diagnostics.txt"),true)){
            pack.verify(new Sf3dPack.Progress(){
                public void update(String s){}
                public void check(){}
            });
            log.println("Pack V3 verified: "+pack.bytes());
            Sf3dPhotoCache cache=new Sf3dPhotoCache(input,new File(root,"prepared.png"));
            Bitmap cut=cache.load(app,35,true,new TripoSREngine.Progress(){
                public void check(){}
                public void update(String s){log.println(s);}
            });
            log.println("Cutout "+cache.method()+" "+cut.getWidth()+"x"+cut.getHeight());
            TripoDetailRegion region=TripoFaceLocator.locate(cut);
            log.println("Android face region: "+(region!=null));
            Bitmap texture=TripoInputDetailBoost.enhanceTexture(cut,region,.8f);
            var options=new Sf3dNativeEngine.Options(64,4,true,false,true,.8f,1f);
            Sf3dNativeEngine.Progress progress=new Sf3dNativeEngine.Progress(){
                public void begin(int id){note("Stage "+id);}
                public void units(int n,int d){}
                public void check(){if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();}
                public void note(String text){log.println(((System.nanoTime()-start)/1000000L)+" ms | "+text);}
                public void phase(String text){if(!text.contains("bloc ")||text.endsWith("bloc 21/21"))note(text);}
                public void retry(String why){note(why);}
            };
            SgNativeEngine engine=new SgNativeEngine(pack,options,progress,true);
            boolean face=engine.generate(app,texture,cut,region,output,null);
            log.println("Relief: "+face);
            byte[] data=Files.readAllBytes(output.toPath());
            ByteBuffer bytes=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(0x46546c67,bytes.getInt());assertEquals(2,bytes.getInt());assertEquals(data.length,bytes.getInt());
            int len=bytes.getInt();assertEquals(0x4e4f534a,bytes.getInt());
            String json=new String(data,20,len,java.nio.charset.StandardCharsets.UTF_8);
            for(String s:new String[]{"TEXCOORD_0","images","triposg","sg-mobile-v3","referenceProfile"})assertTrue(s,json.contains(s));
            assertTrue(data.length>8192);
            log.println("Verified textured GLB "+data.length+" bytes");
            if(texture!=cut)texture.recycle();cut.recycle();
        }
    }
}
