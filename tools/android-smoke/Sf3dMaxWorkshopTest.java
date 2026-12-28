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
    @Test public void visiblePhotoToolsAreIndependentOfAdvancedOptionsAndPack(){
        try(var controller=Robolectric.buildActivity(Sf3dActivity.class).setup()){
            Sf3dActivity screen=controller.get();
            Button inspect=ReflectionHelpers.getField(screen,"inspect");
            Button auto=ReflectionHelpers.getField(screen,"autoFace");
            Button crop=ReflectionHelpers.getField(screen,"selectFace");
            android.widget.Switch face=ReflectionHelpers.getField(screen,"face");
            android.widget.Switch ai=ReflectionHelpers.getField(screen,"ai");
            android.widget.Switch boost=ReflectionHelpers.getField(screen,"boost");
            android.view.View advanced=ReflectionHelpers.getField(screen,"advanced");
            android.view.View fit=ReflectionHelpers.getField(screen,"faceControls");
            android.view.View details=ReflectionHelpers.getField(screen,"boostControls");
            android.view.View tolerance=ReflectionHelpers.getField(screen,"toleranceBox");
            assertEquals(android.view.View.GONE,advanced.getVisibility());
            for(android.view.View v:new android.view.View[]{inspect,auto,crop,face,ai,boost}){
                assertEquals(android.view.View.VISIBLE,v.getVisibility());
                for(android.view.ViewParent parent=v.getParent();parent!=null;parent=parent.getParent())
                    assertNotSame(advanced,parent);
            }
            assertTrue(inspect.getText().toString().contains("Détourer"));
            assertFalse(inspect.isEnabled());
            ai.setChecked(false);
            assertEquals(android.view.View.VISIBLE,tolerance.getVisibility());
            ai.setChecked(true);
            assertEquals(android.view.View.GONE,tolerance.getVisibility());
            face.setChecked(false);
            assertEquals(android.view.View.GONE,fit.getVisibility());
            assertEquals(android.view.View.VISIBLE,details.getVisibility());
            face.setChecked(true);boost.setChecked(false);
            assertEquals(android.view.View.GONE,details.getVisibility());
            assertEquals(android.view.View.VISIBLE,fit.getVisibility());
        }
    }

    @Test public void settingsSurviveClosingAndReopeningMax(){
        try(var controller=Robolectric.buildActivity(Sf3dActivity.class).setup()){
            Sf3dActivity screen=controller.get();
            ReflectionHelpers.<RadioGroup>getField(screen,"quality").check(R.id.sf3d_quality_detailed);
            ReflectionHelpers.<android.widget.Switch>getField(screen,"power").setChecked(false);
            ReflectionHelpers.<android.widget.Switch>getField(screen,"smooth").setChecked(true);
            ReflectionHelpers.<android.widget.Switch>getField(screen,"fine").setChecked(false);
            ReflectionHelpers.<android.widget.SeekBar>getField(screen,"fidelity").setProgress(67);
        }
        try(var controller=Robolectric.buildActivity(Sf3dActivity.class).setup()){
            Sf3dActivity screen=controller.get();
            assertEquals(Integer.valueOf(160),ReflectionHelpers.<Integer>getField(screen,"grid"));
            assertFalse(ReflectionHelpers.<android.widget.Switch>getField(screen,"power").isChecked());
            assertTrue(ReflectionHelpers.<android.widget.Switch>getField(screen,"smooth").isChecked());
            assertFalse(ReflectionHelpers.<android.widget.Switch>getField(screen,"fine").isChecked());
            assertEquals(67,ReflectionHelpers.<android.widget.SeekBar>getField(screen,"fidelity").getProgress());
        }
    }

    @Test public void freshlyRemovedPackIsInstallableAndQualityControlsWork(){
        try(var controller=Robolectric.buildActivity(Sf3dActivity.class).setup()){
            Sf3dActivity screen=controller.get();
            Button action=ReflectionHelpers.getField(screen,"generate");
            ProgressBar bar=ReflectionHelpers.getField(screen,"bar");
            RadioGroup quality=ReflectionHelpers.getField(screen,"quality");
            assertEquals(1000,bar.getMax());assertEquals(0,bar.getProgress());
            assertTrue(action.isEnabled());assertTrue(action.getText().toString().contains("Installer"));
            quality.check(R.id.sf3d_quality_detailed);
            assertEquals(Integer.valueOf(160),ReflectionHelpers.<Integer>getField(screen,"grid"));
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
