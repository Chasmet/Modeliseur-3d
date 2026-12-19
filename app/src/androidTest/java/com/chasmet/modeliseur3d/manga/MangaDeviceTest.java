package com.chasmet.modeliseur3d.manga;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import androidx.test.platform.app.InstrumentationRegistry;
import com.chasmet.modeliseur3d.R;
import com.chasmet.modeliseur3d.StudioHubActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercises Android's ONNX JNI library and actual platform video codec in an isolated emulator. */
public final class MangaDeviceTest {
    @Test public void offline() throws Exception {
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context ctx=inst.getTargetContext();
        File d=new File(ctx.getCacheDir(),"qa-manga");d.mkdirs();
        Activity a=inst.startActivitySync(new Intent(ctx,MangaActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertNotNull(a.findViewById(R.id.mangaScene));
        AtomicBoolean stop=new AtomicBoolean();
        SyncAction engine=new SyncAction(ctx,stop,(s,n)->Log.i("MangaTest",s));
        assertTrue("Executable absent",engine.supported());
        assertTrue("Modeles incomplets",engine.models.ready());
        Bitmap demo=BitmapFactory.decodeResource(ctx.getResources(),R.drawable.manga_demo);
        java.util.List<File> frames=new java.util.ArrayList<>();
        engine.render(d,demo,"The warrior jumps back and raises his arms.",b->{
            File f=new File(d,"frame"+frames.size()+".png");
            try(FileOutputStream o=new FileOutputStream(f)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,o));}
            b.recycle();frames.add(f);
        });
        assertEquals(33,frames.size());
        File clip=new File(d,"loop.mp4");
        MangaMp4.encode(clip,frames,16,stop);
        MediaMetadataRetriever video=new MediaMetadataRetriever();
        video.setDataSource(clip.getPath());
        assertEquals("33",video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT));
        assertNotNull(video.getFrameAtTime(1900000,MediaMetadataRetriever.OPTION_CLOSEST));
        video.release();
        engine.models.remove();assertFalse(engine.models.ready());
        inst.runOnMainSync(a::finish);
    }
}
