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
import com.chasmet.modeliseur3d.model.TripoInputDetailBoost;
import static org.junit.Assert.*;

/** CI-only native graphics run. The only image is a procedural fixture. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SgFullPathTest {
    @Test public void actualAndroidEngineToTexturedGlb()throws Exception{
        File root=new File(System.getenv("SG_QA_ROOT"));
        SgPack pack=new SgPack(root);
        Bitmap source=BitmapFactory.decodeFile(new File(root,"mannequin.png").getAbsolutePath());
        assertNotNull(source);
        Bitmap texture=TripoInputDetailBoost.enhanceTexture(source,null,.8f);
        File output=new File(root,"result.glb");
        int grid=Integer.parseInt(System.getenv("SG_QA_GRID"));
        Sf3dNativeEngine.Options options=new Sf3dNativeEngine.Options(grid,2,true,false,false,0f,1f);
        File log=new File(root,"diagnostics.txt");
        try(PrintStream stream=new PrintStream(log)){
            boolean[] resumed={false},interrupt={grid==64};
            Sf3dNativeEngine.Progress progress=new Sf3dNativeEngine.Progress(){
                public void begin(int id){note("Stage "+id);}
                public void units(int n,int d){
                    if(interrupt[0]&&d>43&&n==43){
                        interrupt[0]=false;
                        throw new java.util.concurrent.CancellationException("Stop after the first checkpoint");
                    }
                }
                public void resumed(){resumed[0]=true;note("Resumed from saved latent");}
                public void check(){if(Thread.currentThread().isInterrupted())throw new java.util.concurrent.CancellationException();}
                public void note(String text){System.out.println(text);stream.println(text);stream.flush();}
                public void phase(String text){if(!text.contains("bloc ")||text.endsWith("bloc 21/21"))note(text);}
                public void retry(String why){note(why);}
            };
            SgNativeEngine engine=new SgNativeEngine(pack,options,progress);
            if(grid==64){
                try{
                    engine.generate(RuntimeEnvironment.getApplication(),texture,source,null,output,null);
                    fail("Missing interruption");
                }catch(java.util.concurrent.CancellationException expected){assertFalse(output.exists());}
                engine=new SgNativeEngine(pack,options,progress);
            }
            assertFalse(engine.generate(RuntimeEnvironment.getApplication(),texture,source,null,output,null));
            if(grid==64)assertTrue("No saved step restored",resumed[0]);
        }
        byte[] file=Files.readAllBytes(output.toPath());
        ByteBuffer b=ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(file.length,b.getInt());
        int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());
        String json=new String(file,20,len,java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(json.contains("TEXCOORD_0"));assertTrue(json.contains("images"));assertTrue(json.contains("triposg"));
        assertTrue(json.contains("visible-photo-projection-estimated-hidden-palette"));
        assertTrue(json.contains("sg-mobile-v3"));
        assertTrue(file.length>8192);
        if(texture!=source)texture.recycle();source.recycle();
    }
}
