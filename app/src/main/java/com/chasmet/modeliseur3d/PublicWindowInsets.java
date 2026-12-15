package com.chasmet.modeliseur3d;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/** The public targetSdk 36 is edge-to-edge on API 35+. Keep the interactive
 * native and WebView panels inside real system bars and display cutouts. */
public final class PublicWindowInsets {
    private PublicWindowInsets() {}
    public static void apply(Activity activity) {
        if (Build.VERSION.SDK_INT < 35 || activity.isFinishing()) return;
        View content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        // The root padding is only for the system-bar background; children keep their own colors.
        boolean dark = activity instanceof CloudModelViewerActivity ||
            (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        content.setBackgroundColor(Color.parseColor(dark ? "#10283D" : "#F5F8FB"));
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(activity.getWindow(), content);
        controller.setAppearanceLightStatusBars(!dark);
        controller.setAppearanceLightNavigationBars(!dark);
        final int left = content.getPaddingLeft(), top = content.getPaddingTop();
        final int right = content.getPaddingRight(), bottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() |
                    WindowInsetsCompat.Type.displayCutout());
            v.setPadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom);
            // Preserve inset dispatch (including IME) for child controls.
            return insets;
        });
        ViewCompat.requestApplyInsets(content);
    }
}
