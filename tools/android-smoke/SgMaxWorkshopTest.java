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
            Switch tint=ReflectionHelpers.getField(screen,"harmonize");
            assertNotNull(tint);
            assertTrue(tint.isChecked());
            tint.setChecked(false);
            assertFalse(screen.getSharedPreferences("triposg",0).getBoolean("harmonize",true));
            tint.setChecked(true);
            RadioGroup quality=ReflectionHelpers.getField(screen,"quality");
            assertEquals(R.id.sf3d_quality_balanced,quality.getCheckedRadioButtonId());
            int[][] profiles={{R.id.sf3d_quality_balanced,64,2048,50},
                {R.id.sf3d_quality_preview,48,1024,24},
                {R.id.sf3d_quality_detailed,128,2048,50},
                {R.id.sf3d_quality_balanced,64,2048,50}};
            for(int[] profile:profiles){
                quality.check(profile[0]);
                assertEquals(Integer.valueOf(profile[1]),ReflectionHelpers.<Integer>getField(screen,"grid"));
                String label=ReflectionHelpers.<TextView>getField(screen,"qualityLabel").getText().toString();
                assertTrue(label,label.contains(profile[1]+"³"));
                assertTrue(label,label.contains(profile[2]+" jetons"));
                assertTrue(label,label.contains(profile[3]+" étapes"));
                assertEquals(profile[2],SgFlow.tokens(profile[1]));
                assertEquals(profile[3],SgFlow.steps(profile[1]));
            }
        }
    }
}
