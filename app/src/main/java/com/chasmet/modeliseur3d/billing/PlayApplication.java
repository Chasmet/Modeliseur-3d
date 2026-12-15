package com.chasmet.modeliseur3d.billing;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** Foreground license gate for the public package. No personal APK uses this class. */
public final class PlayApplication extends Application implements Application.ActivityLifecycleCallbacks {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Activity foreground;
    private boolean opening;
    private final Runnable checkpoint = new Runnable() {
        @Override public void run() {
            if (foreground == null) return;
            checkAccess();
            ui.postDelayed(this, 5000L);
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(this);
    }
    private void checkAccess() {
        Activity a = foreground;
        if (a == null || a instanceof LicenseActivity || a.isFinishing() || a.isDestroyed() || opening) return;
        long remaining = TrialStore.remaining(this);
        boolean owned = PlayLicense.get(this).owned() || ReviewAccess.active();
        boolean intro = getSharedPreferences("sync3d_ui", MODE_PRIVATE).getBoolean("intro_seen", false);
        if (!intro || (!owned && remaining <= 0)) {
            opening = true;
            getSharedPreferences("sync3d_ui", MODE_PRIVATE).edit().putBoolean("intro_seen", true).apply();
            a.startActivity(new Intent(a, LicenseActivity.class).putExtra("gate", true));
        }
    }
    @Override public void onActivityResumed(Activity activity) {
        foreground = activity;
        opening = false;
        PlayLicense.get(this).connect();
        ui.removeCallbacks(checkpoint);
        ui.post(checkpoint);
    }
    @Override public void onActivityPaused(Activity activity) {
        if (foreground == activity) { foreground = null; ui.removeCallbacks(checkpoint); }
    }
    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityPostCreated(Activity a, Bundle b) {
        // setContentView has completed. Only the public Play application uses this class.
        com.chasmet.modeliseur3d.PublicWindowInsets.apply(a);
    }
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {
        if (foreground == a) { foreground = null; ui.removeCallbacks(checkpoint); }
    }
}
