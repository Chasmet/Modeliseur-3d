package com.chasmet.modeliseur3d.util;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class OfflinePhotoSetTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    @Test public void incompleteBatchLeavesOriginalsAndValidBatchReplacesAll()throws Exception{
        File[] targets=files();
        OfflinePhotoSet set=new OfflinePhotoSet(targets);
        for(int i=0;i<3;i++)Files.write(set.incoming(i).toPath(),new byte[]{(byte)i});
        assertThrows(IOException.class,set::commit);
        for(File f:targets)assertEquals(11,Files.readAllBytes(f.toPath())[0]);
        Files.write(set.incoming(3).toPath(),new byte[]{3});
        set.commit();set.recover();
        for(int i=0;i<4;i++)assertEquals(i,Files.readAllBytes(targets[i].toPath())[0]);
    }

    @Test public void killedBetweenRenamesRestoresOldSetIncludingAbsentSlot()throws Exception{
        File[] targets=files();
        OfflinePhotoSet set=new OfflinePhotoSet(targets);
        folder.newFile("offline-workshop-swapping");
        Files.move(targets[0].toPath(),new File(targets[0]+".original").toPath());
        Files.write(targets[0].toPath(),new byte[]{5});
        folder.newFile("1.png.absent");
        Files.write(set.incoming(2).toPath(),new byte[]{4});
        set.recover();set.recover();
        assertEquals(11,Files.readAllBytes(targets[0].toPath())[0]);
        assertFalse(targets[1].exists());
        assertFalse(set.incoming(2).exists());
        assertEquals(11,Files.readAllBytes(targets[3].toPath())[0]);
    }

    private File[] files()throws IOException {
        File[] targets=new File[4];
        for(int i=0;i<4;i++){
            targets[i]=folder.newFile(i+".png");
            Files.write(targets[i].toPath(),new byte[]{11});
        }
        return targets;
    }
}
