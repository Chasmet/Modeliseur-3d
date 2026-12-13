package com.chasmet.modeliseur3d.update;
import android.content.Context;
import android.content.pm.PackageManager;
/** Public edition: version information only. Updates belong to Google Play. */
public final class UpdateManager {
    private UpdateManager() {}
    public static String currentVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName; }
        catch(PackageManager.NameNotFoundException e) { return ""; }
    }
}
