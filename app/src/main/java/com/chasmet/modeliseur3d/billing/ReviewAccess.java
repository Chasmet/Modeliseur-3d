package com.chasmet.modeliseur3d.billing;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Offline access for authorized Google Play reviewers, separate from purchase ownership.
 * No default credential, no persisted bypass and no payment or purchase-cache modification.
 */
public final class ReviewAccess {
    private static volatile boolean session;
    private ReviewAccess() {}
    public static boolean configured(String expected) {
        return expected != null && expected.matches("[a-f0-9]{64}");
    }
    static boolean matches(String code,String expected) {
        if (!configured(expected) || code == null || !code.matches("[A-Za-z0-9]{32,64}")) return false;
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.US_ASCII));
            byte[] wanted=new byte[32];
            for(int i=0;i<32;i++) wanted[i]=(byte)Integer.parseInt(expected.substring(i*2,i*2+2),16);
            return MessageDigest.isEqual(digest,wanted);
        } catch(Exception e) {return false;}
    }
    public static boolean unlock(String code,String expected) {
        if (!matches(code,expected)) return false;
        session=true;
        return true;
    }
    public static boolean active(){return session;}
    public static void end(){session=false;}
}
