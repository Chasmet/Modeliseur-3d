package com.chasmet.modeliseur3d.billing;

/** Elapsed calendar time for a 24-hour discovery period, without a subscription. */
public final class TrialClock {
    public static final long LIMIT_MS = 24L * 60L * 60L * 1000L;
    private TrialClock() {}

    public static long remaining(long used) {
        return LIMIT_MS - Math.min(LIMIT_MS, Math.max(0L, used));
    }

    /** Same-boot monotonic time wins over changes to the wall clock.
     * After a reboot, wall time and uptime give independent lower bounds.
     * The persisted total never decreases. Reinstallation is not account-bound.
     */
    public static long advance(long used, long lastWall, long lastUptime,
                               long nowWall, long nowUptime, boolean sameBoot) {
        long left = remaining(used);
        if (left == 0L) return LIMIT_MS;
        long elapsed = sameBoot && nowUptime >= lastUptime
                ? positiveDelta(nowUptime, lastUptime, left)
                : Math.max(positiveDelta(nowWall, lastWall, left),
                           Math.min(left, Math.max(0L, nowUptime)));
        return LIMIT_MS - left + elapsed;
    }

    private static long positiveDelta(long now, long before, long cap) {
        if (now < 0L || before < 0L || now <= before) return 0L;
        return Math.min(cap, now - before);
    }
}
