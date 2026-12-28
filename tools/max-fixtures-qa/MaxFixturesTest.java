package com.chasmet.modeliseur3d.sf3d;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.concurrent.CancellationException;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import com.chasmet.modeliseur3d.model.*;
import org.json.JSONObject;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MaxFixturesTest {
    private static Bitmap shape(int id,File root){
        if(id==1)return BitmapFactory.decodeFile(new File(root,"mannequin.png").getAbsolutePath());
        Bitmap raw=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Canvas c=new Canvas(raw);
        if(id==3){
            // A small synthetic animal with separated ears, tail and feet.
            p.setColor(0xff9f633a);
            c.drawOval(new RectF(65,236,423,434),p);
            c.drawOval(new RectF(267,62,325,244),p);
            c.drawOval(new RectF(339,39,389,229),p);
            p.setColor(0xffc0895d);
            c.drawCircle(351,220,85,p);c.drawCircle(149,348,90,p);
            p.setColor(0xffeed9bd);
            c.drawOval(new RectF(257,398,417,446),p);
            c.drawOval(new RectF(93,398,243,446),p);
            c.drawCircle(60,303,43,p);
            c.drawOval(new RectF(353,234,446,284),p);
            p.setColor(0xff282223);
            c.drawCircle(385,209,13,p);c.drawCircle(436,249,10,p);
        }else if(id==0){
            p.setShader(new LinearGradient(161,0,350,0,new int[]{0xff303050,0xff963060,0xffe6d5bd},null,Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(161,140,350,475),49,49,p);
            c.drawOval(new RectF(161,119,350,240),p);
            c.drawRoundRect(new RectF(222,50,290,178),9,9,p);
            p.setShader(null);p.setColor(0xff505077);c.drawRoundRect(new RectF(211,30,301,64),6,6,p);
            p.setColor(0xffeeeeea);c.drawRect(175,222,336,339,p);p.setColor(0xffa32f6d);c.drawCircle(255,280,23,p);
        }else{
            p.setColor(0xff236770);c.drawRoundRect(new RectF(102,110,370,292),64,64,p);
            p.setColor(0xff73abbd);c.drawRoundRect(new RectF(127,130,236,230),18,18,p);
            c.drawRoundRect(new RectF(250,130,346,230),18,18,p);
            p.setShader(new LinearGradient(0,218,0,350,0xff47adbc,0xff1a5961,Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(28,220,485,354),44,44,p);
            p.setShader(null);p.setColor(0xffffcc65);c.drawCircle(451,266,16,p);
            for(int x:new int[]{128,384}){
                p.setColor(0xff242536);c.drawCircle(x,341,59,p);
                p.setColor(0xff90969a);c.drawCircle(x,341,30,p);
            }
        }
        return raw;
    }
    @Test public void actualGenerationsWithChangedInputs()throws Exception {
        File root=new File(System.getenv("SG_QA_ROOT")),folder=new File(root,"results");
        var app=RuntimeEnvironment.getApplication();
        Sf3dPack pack=new Sf3dPack(root);
        pack.verify(new Sf3dPack.Progress(){public void check(){}public void update(String s){}});
        String[] names={"bottle","mannequin","toycar","rabbit"};
        try(PrintStream log=new PrintStream(new File(folder,"bench.txt"),"UTF-8")){
            for(int trial=0;trial<names.length;trial++){
                Bitmap raw=shape(trial,root);
                try(OfflineImageVolume.Prepared cut=OfflineImageVolume.prepare(raw,32,null)){
                    Bitmap image=cut.bitmap;
                    int[] stage={-1};boolean[] hit={false};
                    var callback=new Sf3dNativeEngine.Progress(){
                        public void begin(int id){stage[0]=id;}
                        public void units(int n,int d){}
                        public void check(){}
                        public void note(String s){log.println(s);}
                        public void resumed(){hit[0]=true;}
                    };
                    int n=trial==1?48:95;
                    var opts=new Sf3dNativeEngine.Options(n,4,true,false,false,0,1f);
                    File dst=new File(folder,names[trial]+".glb");
                    long t=System.nanoTime();
                    Sf3dNativeEngine engine=new Sf3dNativeEngine(pack,opts,callback);
                    assertFalse(engine.generate(app,image,image,null,dst,null));
                    assertFalse("a different object must miss the cache",hit[0]);
                    assertEquals(12,stage[0]);
                    byte[] data=Files.readAllBytes(dst.toPath());
                    ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
                    assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(data.length,b.getInt());
                    int len=b.getInt();assertEquals(0x4e4f534a,b.getInt());
                    JSONObject doc=new JSONObject(new String(data,20,len,java.nio.charset.StandardCharsets.UTF_8));
                    JSONObject extras=doc.getJSONObject("extras");
                    assertFalse(extras.getBoolean("faceReliefApplied"));
                    assertEquals(0,extras.getInt("faceVerticesMoved"));
                    assertFalse(extras.getBoolean("extremitiesAdjusted"));
                    assertFalse(extras.getBoolean("uvFallback"));
                    assertEquals(n,extras.getInt("meshGrid"));
                    if(trial!=1)assertFalse(extras.getBoolean("bodyPalette"));
                    log.println(names[trial]+" ms="+(System.nanoTime()-t)/1000000+" "+extras);
                    log.flush();
                    engine.cancel();
                    try{engine.generate(app,image,image,null,new File(folder,"cancelled.glb"),null);fail("cancel ignored");}
                    catch(CancellationException expected){assertFalse(new File(folder,"cancelled.glb").exists());}
                }finally{raw.recycle();}
            }
        }
    }
}
