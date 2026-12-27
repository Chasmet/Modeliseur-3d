package com.chasmet.modeliseur3d.update;

/** Public release metadata; no credentials. */
public final class ReleaseInfo {
    public final String version, url, sha256, notes;
    public final long bytes;
    public ReleaseInfo(String version, String url, String sha256, String notes, long bytes) {
        this.version = version; this.url = url; this.sha256 = sha256; this.notes = notes; this.bytes = bytes;
    }
    // Called only for automatic checks. The user can always refresh manually.
    static boolean foregroundDue(long now, long checked, long attempted) {
        if (checked > now || attempted > now) return true;
        if (attempted > checked) return now - attempted >= 60_000L;
        return checked <= 0 || now - checked >= 15 * 60_000L;
    }

    public static boolean newer(String remote, String local) {
        if (remote == null || local == null) return false;
        String a=remote.replaceFirst("^[vV]", ""), b=local.replaceFirst("^[vV]", "");
        if (!a.matches("\\d{1,18}\\.\\d{1,18}\\.\\d{1,18}") || !b.matches("\\d{1,18}\\.\\d{1,18}\\.\\d{1,18}")) return false;
        String[] x=a.split("\\."), y=b.split("\\.");
        for(int i=0;i<3;i++) {
            long left=Long.parseLong(x[i]), right=Long.parseLong(y[i]);
            if(left!=right) return left>right;
        }
        return false;
    }
}
