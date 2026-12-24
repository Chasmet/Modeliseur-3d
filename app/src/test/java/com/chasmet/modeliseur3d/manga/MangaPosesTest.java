package com.chasmet.modeliseur3d.manga;

import org.junit.Test;
import java.util.HashSet;
import java.util.Arrays;
import java.util.Set;
import static org.junit.Assert.*;

public class MangaPosesTest {
    @Test public void allDurationsRemainInThePoseDomainAndReturnToNeutral() {
        for (int seconds = 2; seconds <= 4; seconds++) {
            int length = seconds*MangaPoses.FPS;
            Set<Integer> distinct = new HashSet<>();
            for (int mode = 0; mode < 5; mode++) {
                float[] first = MangaPoses.at(mode,0,length);
                assertArrayEquals(first, MangaPoses.at(mode,length,length), 1e-5f);
                assertEquals(45,first.length);
                assertEquals(1f,MangaPoses.at(mode,length/4,length)[12],0f);
                distinct.add(Arrays.hashCode(MangaPoses.at(mode,length/2,length)));
                for (int i = 0; i < length; i++) {
                    float[] p = MangaPoses.at(mode,i,length);
                    for (int k = 0; k < p.length; k++) {
                        assertTrue(p[k] >= (k >= 37 && k <= 43 ? -1 : 0) && p[k] <= 1);
                    }
                }
            }
            assertEquals(5,distinct.size());
        }
    }
}
