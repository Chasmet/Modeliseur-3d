package com.chasmet.modeliseur3d.manga;

import org.junit.Test;
import static org.junit.Assert.*;

public class FightMotionTest {
    @Test public void allThreeChoreographiesHavePhysicalContacts() {
        for (int count : new int[]{24,36,48}) {
            for (int mode=0;mode<3;mode++) {
                int impacts=0;
                for (int frame=0;frame<count;frame++) {
                    FightMotion.Shot s=FightMotion.at(mode,frame,count);
                    for (FightMotion.Fighter f : new FightMotion.Fighter[]{s.hero,s.rival}) {
                        for (int i=0;i<12;i++) {
                            assertTrue(f.x[i]>0 && f.x[i]<512 && f.y[i]>0 && f.y[i]<512);
                            if (i%3 != 0) {
                                double length=Math.hypot(f.x[i]-f.x[i-1],f.y[i]-f.y[i-1]);
                                assertTrue(length<=(i<6 ? 55.1 : 62.1));
                            }
                        }
                    }
                    if (s.impact==1) {
                        FightMotion.Fighter attacker=s.target==1?s.hero:s.rival;
                        int index=mode==1?8:mode==0 && impacts==0?2:5;
                        double reach=Math.hypot(s.hitX-attacker.x[index],s.hitY-attacker.y[index]);
                        assertEquals(mode==1?Math.hypot(18,6):13,reach,0.2);
                        impacts++;
                    }
                }
                assertEquals(mode==0?3:2,impacts);
            }
        }
    }
}
