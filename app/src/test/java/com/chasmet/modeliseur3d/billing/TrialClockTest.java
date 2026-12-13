package com.chasmet.modeliseur3d.billing;

import org.junit.Test;
import static org.junit.Assert.*;

public class TrialClockTest {
    @Test public void exactDay() {
        assertEquals(86400000L, TrialClock.LIMIT_MS);
        assertEquals(1L, TrialClock.remaining(86399999L));
        assertEquals(0L, TrialClock.remaining(86400000L));
    }
    @Test public void monotonicTimeSurvivesWallClockRollback() {
        assertEquals(3500L, TrialClock.advance(500L, 200000L, 1000L, 100000L, 4000L, true));
    }
    @Test public void forwardWallJumpDoesNotConsumeTrialOnSameBoot() {
        assertEquals(500L, TrialClock.advance(0L, 1000L, 100L, 999999999L, 600L, true));
    }
    @Test public void rebootCountsTimeSpentAway() {
        assertEquals(10000L, TrialClock.advance(1000L, 10000L, 8000L, 19000L, 1000L, false));
    }
    @Test public void rollbackAfterRebootDoesNotResetUsedTime() {
        assertEquals(2000L, TrialClock.advance(1000L, 10000L, 8000L, 5000L, 1000L, false));
    }
    @Test public void saturationNeverReopensExpiredTrial() {
        assertEquals(TrialClock.LIMIT_MS, TrialClock.advance(TrialClock.LIMIT_MS-1, 0, 0, Long.MAX_VALUE, Long.MAX_VALUE, true));
        assertEquals(TrialClock.LIMIT_MS, TrialClock.advance(TrialClock.LIMIT_MS, 0, 0, 0, 0, false));
    }
}
