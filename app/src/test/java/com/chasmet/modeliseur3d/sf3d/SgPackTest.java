package com.chasmet.modeliseur3d.sf3d;
import org.json.*;
import org.junit.Test;
import java.io.IOException;
import java.io.File;
import static org.junit.Assert.*;
public class SgPackTest {
    private JSONObject manifest(String validation)throws Exception{
        JSONArray files=new JSONArray();for(String n:SgPack.graphNames())files.put(entry(n));
        files.put(entry("LICENSE.txt"));
        return new JSONObject().put("format","sync-triposg-mobile-v3").put("model_revision",SgPack.REVISION).put("code_revision",SgPack.CODE_REVISION).put("validation",validation).put("files",files);
    }
    private JSONObject entry(String n)throws Exception{return new JSONObject().put("name",n).put("bytes",10).put("sha256","a".repeat(64));}
    @Test public void qualifiedPackListsEveryRealStage()throws Exception{assertEquals(27,SgPack.manifest(manifest("end_to_end_cpu").toString()).size());}
    @Test(expected=IOException.class) public void rejectsDegradedInt8Pack()throws Exception{
        JSONObject m=manifest("end_to_end_cpu");m.put("format","sync-triposg-mobile-v2");
        SgPack.manifest(m.toString());
    }
    @Test(expected=IOException.class) public void rejectsReplacementManifestEvenWhenAllGraphsAreListed()throws Exception{
        SgPack.qualified(manifest("end_to_end_cpu").toString());
    }
    @Test public void updateSeparatesOldPackFromWorkspaces()throws Exception{
        File root=java.nio.file.Files.createTempDirectory("sg-upgrade-test").toFile();
        File old=new File(root,"triposg-mobile-v2"),next=new File(root,"triposg-mobile-v3");
        assertTrue(old.mkdir());assertTrue(next.mkdir());
        File saved=new File(root,"saved.glb");assertTrue(saved.createNewFile());
        File marker=new File(old,"manifest.json");assertTrue(marker.createNewFile());
        File graph=new File(next,"dit_00.onnx");assertTrue(graph.createNewFile());
        SgPack pack=new SgPack(root);
        assertTrue(pack.upgrading());assertFalse(pack.present());
        pack.remove();
        assertFalse(pack.upgrading());assertFalse(graph.exists());assertTrue(saved.isFile());
        assertTrue(saved.delete());assertTrue(next.delete());assertTrue(old.delete());assertTrue(root.delete());
    }
    @Test(expected=IOException.class) public void rejectsOldSchedulerPack()throws Exception{JSONObject m=manifest("end_to_end_cpu");m.put("format","sync-triposg-mobile-v1");SgPack.manifest(m.toString());}
    @Test(expected=IOException.class) public void rejectsUnqualifiedExport()throws Exception{SgPack.manifest(manifest("stage_parity_only").toString());}
    @Test(expected=IOException.class) public void rejectsFileOutsidePack()throws Exception{JSONObject m=manifest("end_to_end_cpu");m.getJSONArray("files").put(entry("../sf3d_workspace/input.png"));SgPack.manifest(m.toString());}
    @Test(expected=IOException.class) public void rejectsMissingBlock()throws Exception{JSONObject m=manifest("end_to_end_cpu");m.getJSONArray("files").remove(2);SgPack.manifest(m.toString());}
}
