package com.chasmet.modeliseur3d.sf3d;

import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import com.chasmet.modeliseur3d.R;
import com.chasmet.modeliseur3d.Sf3dActivity;
import java.io.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class Sf3dMaxWorkshopTest {
    @Test public void freshlyRemovedPackIsInstallableAndQualityControlsWork(){
        try(var controller=Robolectric.buildActivity(Sf3dActivity.class).setup()){
            Sf3dActivity screen=controller.get();
            Button action=ReflectionHelpers.getField(screen,"generate");
            ProgressBar bar=ReflectionHelpers.getField(screen,"bar");
            RadioGroup quality=ReflectionHelpers.getField(screen,"quality");
            assertEquals(1000,bar.getMax());assertEquals(0,bar.getProgress());
            assertTrue(action.isEnabled());assertTrue(action.getText().toString().contains("Installer"));
            quality.check(R.id.sf3d_quality_detailed);
            assertEquals(Integer.valueOf(80),ReflectionHelpers.<Integer>getField(screen,"grid"));
            quality.check(R.id.sf3d_quality_preview);
            assertEquals(Integer.valueOf(48),ReflectionHelpers.<Integer>getField(screen,"grid"));
        }
    }
    @Test public void descriptorsDecodeNextToWeightsAndCleanupIsScoped()throws Exception{
        File privateDir=Files.createTempDirectory("sync34-assets").toFile();
        File models=new File(privateDir,Sf3dPack.VERSION+"/models");
        assertTrue(models.mkdirs());
        File weight=new File(models,"shape_out_fp16.onnx");
        // A sparse placeholder only checks file placement and bundled descriptors.
        try(RandomAccessFile f=new RandomAccessFile(weight,"rw")){f.setLength(127213480);}
        Sf3dPack pack=new Sf3dPack(privateDir);
        try{
            File[] files=Sf3dTileModels.prepare(RuntimeEnvironment.getApplication(),pack);
            assertEquals(5,files.length);
            for(File descriptor:files){
                assertTrue(descriptor.length()<4096);
                assertTrue(new String(Files.readAllBytes(descriptor.toPath()),StandardCharsets.ISO_8859_1)
                        .contains("shape_out_fp16.onnx"));
            }
            assertEquals(127213480L,weight.length());
        }finally{pack.remove();models.delete();models.getParentFile().delete();privateDir.delete();}
    }
}
