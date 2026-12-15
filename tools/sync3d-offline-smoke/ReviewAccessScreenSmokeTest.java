package com.chasmet.modeliseur3d.billing;

import android.app.Application;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import androidx.appcompat.app.AlertDialog;
import com.chasmet.modeliseur3d.BuildConfig;
import com.chasmet.modeliseur3d.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

/** Debug-only UI exercise: never use this public synthetic fixture in a production build. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class ReviewAccessScreenSmokeTest {
    private static final String FIXTURE = "SyntheticReviewFixture123456789012345";

    private static <T extends View> T find(View root, Class<T> type, CharSequence label) {
        if (type.isInstance(root) && (label == null ||
                (root instanceof android.widget.TextView &&
                 label.toString().contentEquals(((android.widget.TextView) root).getText())))) {
            return type.cast(root);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                T match = find(group.getChildAt(i), type, label);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static Button button(LicenseActivity activity, int stringId) {
        Button result = find(activity.getWindow().getDecorView(), Button.class, activity.getString(stringId));
        assertNotNull("Missing button: " + activity.getString(stringId), result);
        return result;
    }

    private static void submit(LicenseActivity activity, String code) {
        assertTrue(button(activity, R.string.review_access).performClick());
        assertTrue(ShadowDialog.getLatestDialog() instanceof AlertDialog);
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        EditText field = find(dialog.getWindow().getDecorView(), EditText.class, null);
        assertNotNull("Reviewer code field missing", field);
        field.setText(code);
        assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    @Test public void expiredTrialRejectsWrongCodeAndAllowsReusableReviewerSession() {
        assertTrue("This test requires the synthetic debug-only digest", ReviewAccess.matches(FIXTURE,
            BuildConfig.SYNC3D_REVIEW_CODE_SHA256));
        Context context = RuntimeEnvironment.getApplication();
        assertTrue(context.getSharedPreferences("sync3d_trial_v1", Context.MODE_PRIVATE)
            .edit().putLong("used", 24L * 60L * 60L * 1000L).commit());
        assertEquals(0L, TrialStore.remaining(context));
        ReviewAccess.end();
        try (var controller = Robolectric.buildActivity(LicenseActivity.class).setup()) {
            LicenseActivity activity = controller.get();
            assertFalse(PlayLicense.get(activity).owned());
            assertFalse(button(activity, R.string.license_continue).isEnabled());
            submit(activity, "SyntheticWrongFixture123456789012345");
            assertFalse(ReviewAccess.active());
            assertFalse(button(activity, R.string.license_continue).isEnabled());
            submit(activity, FIXTURE);
            assertTrue(ReviewAccess.active());
            assertTrue(button(activity, R.string.license_enter).isEnabled());
            assertFalse("Reviewer access must not manufacture purchase ownership", PlayLicense.get(activity).owned());
            // End the reviewer session with the same visible control.
            assertTrue(button(activity, R.string.review_access).performClick());
            assertFalse(ReviewAccess.active());
            assertFalse(button(activity, R.string.license_continue).isEnabled());
            submit(activity, FIXTURE);
            assertTrue(button(activity, R.string.license_enter).performClick());
            assertTrue(activity.isFinishing());
            assertEquals(0L, TrialStore.remaining(context));
        } finally {
            ReviewAccess.end();
            context.getSharedPreferences("sync3d_trial_v1", Context.MODE_PRIVATE).edit().clear().commit();
        }
    }
}
