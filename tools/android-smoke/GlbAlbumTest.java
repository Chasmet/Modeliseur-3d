package com.chasmet.modeliseur3d;
import android.app.Application;
import android.content.Intent;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class GlbAlbumTest {
    Application app;
    GlbAlbum store;
    @Before public void init(){app=RuntimeEnvironment.getApplication();store=new GlbAlbum(app);
        com.chasmet.modeliseur3d.update.UpdateManager.prefs(app).edit().putBoolean("automatic",false).commit();
        try { androidx.work.WorkManager.getInstance(app); }
        catch(IllegalStateException e) {
            androidx.work.WorkManager.initialize(app,new androidx.work.Configuration.Builder().build());
        }
    }
    byte[] fixture(boolean clip){
        String json="{\"asset\":{\"version\":\"2.0\"},\"meshes\":[{}]"+(clip?",\"animations\":[{\"name\":\"Marche\"}]":"")+"}";
        while(json.length()%4!=0)json+=" ";
        byte[] text=json.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(20+text.length).order(ByteOrder.LITTLE_ENDIAN).putInt(0x46546c67).putInt(2)
                .putInt(20+text.length).putInt(text.length).putInt(0x4e4f534a).put(text).array();
    }
    @Test public void albumCardOpens() {
        try(var controller=Robolectric.buildActivity(StudioHubActivity.class).setup()){
            StudioHubActivity hub=controller.get();
            assertTrue(hub.findViewById(R.id.hubAlbum).performClick());
            Intent intent=shadowOf(hub).getNextStartedActivity();
            assertEquals(GlbAlbumActivity.class.getName(),intent.getComponent().getClassName());
        }
        try(var controller=Robolectric.buildActivity(GlbAlbumActivity.class).setup()){
            assertFalse(controller.get().isFinishing());
        }
    }
    @Test public void originalAndImportedCopyAreIndependent()throws Exception{
        byte[] data=fixture(true);
        String id=store.add(new ByteArrayInputStream(data),"Marche.glb",true);
        GlbAlbum.Entry e=store.list().stream().filter(x->x.id.equals(id)).findFirst().get();
        assertEquals(1,e.clips);assertEquals("Marche",e.name);
        store.prefs.edit().putString(id,"Essai").putBoolean("star"+id,true).commit();
        GlbAlbum.Entry renamed=new GlbAlbum(app).list().stream().filter(x->x.id.equals(id)).findFirst().get();
        assertTrue(renamed.favorite);assertEquals("Essai",renamed.name);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(FileInputStream in=new FileInputStream(e.file)){GlbAlbum.copy(in,out,e.file.length());}
        assertArrayEquals(data,out.toByteArray());
        String other=store.add(new ByteArrayInputStream(fixture(false)),"Marche.glb",true);
        app.getSharedPreferences("triposg",0).edit().putString("last",id).commit();
        assertTrue(store.delete(id));assertTrue(store.file(other).isFile());assertFalse(e.file.exists());
        assertFalse(app.getSharedPreferences("triposg",0).contains("last"));assertTrue(store.delete(other));
    }
    @Test public void invalidImportsNeverPublished()throws Exception{
        int n=store.list().size();
        try{store.add(new ByteArrayInputStream(new byte[64]),"invalid",true);fail();}catch(IOException ok){}
        assertEquals(n,store.list().size());
        try{store.delete("../secret");fail();}catch(IllegalArgumentException ok){}
        try{GlbAlbum.copy(new ByteArrayInputStream(new byte[10]),new ByteArrayOutputStream(),9);fail();}catch(IOException ok){}
    }
}
