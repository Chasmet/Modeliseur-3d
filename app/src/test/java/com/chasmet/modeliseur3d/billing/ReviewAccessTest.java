package com.chasmet.modeliseur3d.billing;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import static org.junit.Assert.*;

public class ReviewAccessTest {
    private static final String FIXTURE="SyntheticReviewFixture123456789012345";
    private static String hash(String s)throws Exception{
        StringBuilder out=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.US_ASCII)))out.append(String.format("%02x",b&255));
        return out.toString();
    }
    @Test public void disabledWithoutProvisionedHash() {
        ReviewAccess.end();assertFalse(ReviewAccess.unlock(FIXTURE,""));assertFalse(ReviewAccess.active());
    }
    @Test public void incorrectCodeDoesNotUnlock()throws Exception{
        ReviewAccess.end();assertFalse(ReviewAccess.unlock(FIXTURE+"X",hash(FIXTURE)));assertFalse(ReviewAccess.active());
    }
    @Test public void reusableSessionAndExplicitEnd()throws Exception{
        ReviewAccess.end();assertTrue(ReviewAccess.unlock(FIXTURE,hash(FIXTURE)));assertTrue(ReviewAccess.active());
        ReviewAccess.end();assertFalse(ReviewAccess.active());
        assertTrue(ReviewAccess.unlock(FIXTURE,hash(FIXTURE)));ReviewAccess.end();
    }
    @Test public void rejectWeakFormatAndInvalidHash()throws Exception{
        ReviewAccess.end();assertFalse(ReviewAccess.unlock("short",hash("short")));
        assertFalse(ReviewAccess.unlock(FIXTURE,"not-a-digest"));assertFalse(ReviewAccess.active());
    }
}
