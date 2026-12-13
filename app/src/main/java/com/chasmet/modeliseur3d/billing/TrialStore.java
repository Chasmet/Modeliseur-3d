package com.chasmet.modeliseur3d.billing;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;

/** Installation-local trial. Use on first launch and on foreground checkpoints.
 * SharedPreferences are not an account-bound anti-reinstallation mechanism.
 */
public final class TrialStore {
    private TrialStore() {}

    public static synchronized long remaining(Context context) {
        SharedPreferences p = context.getSharedPreferences("sync3d_trial_v1", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long uptime = SystemClock.elapsedRealtime();
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        long used = 0;
        if (p.contains("used")) {
            int oldBoot = p.getInt("boot", -1);
            long lastUptime = p.getLong("uptime", uptime);
            boolean sameBoot = boot >= 0 && boot == oldBoot;
            if (boot < 0 && oldBoot < 0) {
                // Approximate only when the boot counter is unavailable.
                long lastWall = p.getLong("wall", now);
                sameBoot = uptime >= lastUptime &&
                    Math.abs((now - lastWall) - (uptime - lastUptime)) < 120000L;
            }
            used = TrialClock.advance(p.getLong("used", 0), p.getLong("wall", now),
                    lastUptime, now, uptime, sameBoot);
        }
        boolean saved = p.edit().putLong("used", used).putLong("wall", now)
            .putLong("uptime", uptime).putInt("boot", boot).commit();
        // An unwritable store cannot safely start or extend a trial.
        return saved ? TrialClock.remaining(used) : 0L;
    }
}
