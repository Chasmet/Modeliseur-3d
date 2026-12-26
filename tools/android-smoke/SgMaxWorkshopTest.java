package com.chasmet.modeliseur3d.sf3d;
import android.content.Intent;
import android.widget.*;
import com.chasmet.modeliseur3d.Sf3dActivity;
import com.chasmet.modeliseur3d.R;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class SgMaxWorkshopTest {
    @Test public void separateWorkspaceWithPhotoControlsAndHonestMissingPack(){
        Intent intent=new Intent(RuntimeEnvironment.getApplication(),Sf3dActivity.class).putExtra(Sf3dActivity.EXTRA_SG,true);
        try(var controller=Robolectric.buildActivity(Sf3dActivity.class,intent).setup()){
            Sf3dActivity screen=controller.get();
            assertTrue(ReflectionHelpers.<Boolean>getField(screen,"sg"));
            assertTrue(ReflectionHelpers.<java.io.File>getField(screen,"input").getParentFile().getName().equals("triposg_workspace"));
            Button generate=ReflectionHelpers.getField(screen,"generate");
            assertTrue(generate.getText().toString().contains("Installer le moteur SG"));
            assertFalse(ReflectionHelpers.<Boolean>getField(screen,"ready"));
            assertEquals(1000,ReflectionHelpers.<ProgressBar>getField(screen,"bar").getMax());
            for(String field:new String[]{"inspect","autoFace","selectFace","ai","boost","face"})
                assertEquals(android.view.View.VISIBLE,ReflectionHelpers.<android.view.View>getField(screen,field).getVisibility());
            RadioGroup quality=ReflectionHelpers.getField(screen,"quality");
            quality.check(R.id.sf3d_quality_detailed);
            assertEquals(Integer.valueOf(96),ReflectionHelpers.<Integer>getField(screen,"grid"));
            assertTrue(ReflectionHelpers.<TextView>getField(screen,"qualityLabel").getText().toString().contains("2048"));
        }
    }
}
