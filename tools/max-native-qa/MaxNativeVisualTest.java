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
    @Test public void actualMaxPhoto()throws Exception{
        File root=new File(System.getenv("SG_QA_ROOT"));
        Sf3dPack pack=new Sf3dPack(root);
        var app=RuntimeEnvironment.getApplication();
        pack.verify(new Sf3dPack.Progress(){public void update(String s){}public void check(){}});
        Bitmap full=BitmapFactory.decodeFile(new File(root,"input.webp").getAbsolutePath());assertNotNull(full);
        Bitmap source=Bitmap.createScaledBitmap(full,683,1024,true);full.recycle();
        long start=System.nanoTime();
        try(PrintStream log=new PrintStream(new File(root,"metrics.txt"),"UTF-8");
            OfflineImageVolume.Prepared cut=LocalImagePreparation.prepare(app,source,27,true,new TripoSREngine.Progress(){public void check(){}public void update(String s){}})){
            Bitmap image=cut.bitmap;
            TripoDetailRegion region=TripoFaceLocator.locate(image);
            Bitmap inference=TripoInputDetailBoost.enhance(image,region,.8f);
            try{
                var options=new Sf3dNativeEngine.Options(95,Math.min(4,Runtime.getRuntime().availableProcessors()),true,false,true,.8f,1f);
                File result=new File(root,"result.glb");
                int[] stage={-1};
                Sf3dNativeEngine.Progress progress=new Sf3dNativeEngine.Progress(){
                    public void begin(int id){stage[0]=id;log.println("SG_INFO stage="+id+" time="+(System.nanoTime()-start)/1000000);log.flush();}
                    public void check(){}public void units(int n,int d){}
                    public void note(String text){log.println("SG_INFO "+text);log.flush();}
                    public void phase(String text){note(text);}
                };
                boolean face=new Sf3dNativeEngine(pack,options,progress).generate(app,image,inference,region,result,null);
                assertEquals(12,stage[0]);
                byte[] data=Files.readAllBytes(result.toPath());ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(data.length,b.getInt());int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());
                String json=new String(data,20,len,java.nio.charset.StandardCharsets.UTF_8);
                for(String s:new String[]{"TEXCOORD_0","images","stable-fast-3d","postprocessRecovered"})assertTrue(s,json.contains(s));
                assertTrue(data.length>8192);
                log.println("SG_VISUAL max success ms="+(System.nanoTime()-start)/1000000+" bytes="+data.length+" face="+face);log.flush();
            }finally{if(inference!=image)inference.recycle();}
        }finally{source.recycle();}
    }
}
