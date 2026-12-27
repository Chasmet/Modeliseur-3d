package com.chasmet.modeliseur3d.background;

import android.content.*;
import android.graphics.*;
import android.os.Looper;
import com.chasmet.modeliseur3d.model.LocalComputeSlot;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ManualGlbBackgroundTest {
    private JSONObject contourConfig()throws Exception{
        return new JSONObject().put("requested",0).put("selected",0).put("kind",0).put("t",43)
            .put("single",false).put("learned",false).put("multiple",false)
            .put("useAi",false).put("useDepth",false).put("fusion360",false)
            .put("smooth",true).put("useFusionDepth",false).put("boostInput",false)
            .put("fitFace",false).put("completeHead",false).put("profileScale",1.0).put("thickness",0.15)
            .put("requestedStrength",0.7).put("requestedRegion",JSONObject.NULL)
            .put("texture",512).put("photoWeight",1.0).put("fineDetail",true)
            .put("maximumPower",false).put("adaptiveMeshing",false)
            .put("project","Synthetic background fixture").put("inputLimit",1024);
    }
    private void photo(File target)throws Exception{
        Bitmap image=Bitmap.createBitmap(96,160,Bitmap.Config.ARGB_8888);
        Paint paint=new Paint();paint.setColor(Color.RED);Canvas canvas=new Canvas(image);
        canvas.drawRoundRect(new RectF(22,38,74,152),12,12,paint);
        canvas.drawOval(new RectF(35,8,61,40),paint);
        try(OutputStream stream=new FileOutputStream(target)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,stream));}
        image.recycle();
    }
    @Before public void setup(){
        ManualGlbService.settings(RuntimeEnvironment.getApplication()).edit().clear().commit();
    }
    @Test public void disabledByDefaultAndDoesNotStartServiceWhenEnabled()throws Exception{
        var app=RuntimeEnvironment.getApplication();
        assertFalse(ManualGlbService.enabled(app));
        assertThrows(IOException.class,()->ManualGlbService.submit(app,new JSONObject(),new File[0],new File[0],app.getSharedPreferences("offline_workshop",0)));
        assertNull(shadowOf(app).getNextStartedService());
        ManualGlbService.setEnabled(app,true);
        assertTrue(ManualGlbService.enabled(app));assertFalse(ManualGlbService.active());
        assertNull(shadowOf(app).getNextStartedService());
        ManualGlbService.setEnabled(app,false);
        assertFalse(ManualGlbService.enabled(app));
    }
    @Test public void snapshotAndManualGenerationSurviveTaskRemovalAndToggleOff()throws Exception{
        var app=RuntimeEnvironment.getApplication();ManualGlbService.setEnabled(app,true);
        File source=new File(app.getFilesDir(),"synthetic-manual-photo.png");photo(source);
        byte[] expected=Files.readAllBytes(source.toPath());
        File missing=new File(app.getFilesDir(),"missing-cutout.png");
        String id;
        var controller=Robolectric.buildService(ManualGlbService.class).create();
        var service=controller.get();
        try{
            try(LocalComputeSlot hold=LocalComputeSlot.acquire()){
                id=ManualGlbService.submit(app,contourConfig(),new File[]{source},new File[]{missing},app.getSharedPreferences("offline_workshop",0));
                Intent launch=shadowOf(app).getNextStartedService();assertNotNull(launch);
                assertEquals(ManualGlbService.class.getName(),launch.getComponent().getClassName());
                assertEquals(id,launch.getStringExtra("job"));
                assertTrue(ManualGlbService.active());
                File snap=new File(app.getNoBackupFilesDir(),"manual_glb_jobs/"+id+"/image-0.png");
                assertArrayEquals(expected,Files.readAllBytes(snap.toPath()));
                assertThrows(IOException.class,()->ManualGlbService.submit(app,contourConfig(),new File[]{source},new File[]{missing},app.getSharedPreferences("offline_workshop",0)));
                assertEquals(android.app.Service.START_NOT_STICKY,service.onStartCommand(launch,0,1));
                assertNotNull(shadowOf(service).getLastForegroundNotification());
                service.onTaskRemoved(new Intent());
                ManualGlbService.setEnabled(app,false);
                assertTrue(ManualGlbService.active());
                // Simulate replacing the source in another workshop screen.
                File changed=new File(source.getPath()+".part");Files.write(changed.toPath(),new byte[]{1,2,3});
                assertTrue(changed.renameTo(source));assertArrayEquals(expected,Files.readAllBytes(snap.toPath()));
            }
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
            while(!"done".equals(ManualGlbService.settings(app).getString("state",""))&&System.nanoTime()<deadline){
                if("error".equals(ManualGlbService.settings(app).getString("state","")))break;
                Thread.sleep(25);
            }
            assertEquals(ManualGlbService.status(app),"done",ManualGlbService.settings(app).getString("state",""));
            File model=new File(app.getFilesDir(),"cloud_models/"+id+".glb");
            assertTrue(model.length()>1000);
            try(RandomAccessFile input=new RandomAccessFile(model,"r")){
                byte[] h=new byte[12];input.readFully(h);ByteBuffer b=ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
                assertEquals(0x46546c67,b.getInt());assertEquals(2,b.getInt());assertEquals(model.length(),Integer.toUnsignedLong(b.getInt()));
            }
            assertEquals(id,app.getSharedPreferences("offline_workshop",0).getString("last",""));
            assertFalse(ManualGlbService.enabled(app));
            shadowOf(Looper.getMainLooper()).idle();
        }finally{controller.destroy();source.delete();}
    }
}
