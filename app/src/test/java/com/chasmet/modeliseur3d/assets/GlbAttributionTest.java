package com.chasmet.modeliseur3d.assets;

import org.json.JSONObject;
import org.junit.Test;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import static org.junit.Assert.*;

public class GlbAttributionTest {
    private static byte[] input(){
        byte[] json="{\"asset\":{\"version\":\"2.0\",\"copyright\":\"Original author\",\"extras\":{\"existing\":true}},\"buffers\":[{\"byteLength\":4}]}".getBytes(StandardCharsets.UTF_8);
        int n=(json.length+3)&~3;
        ByteBuffer b=ByteBuffer.allocate(20+n+12).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(n).putInt(0x4e4f534a).put(json);
        while(b.position()<20+n)b.put((byte)32);
        b.putInt(4).putInt(0x004e4942).put(new byte[]{1,2,3,4});
        return b.array();
    }
    private static int jsonLength(byte[] bytes){return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12);}
    @Test public void metadataAndBinaryPreserved()throws Exception{
        Asset3DItem item=Asset3DCatalog.all().stream().filter(a->a.getId().equals("fox_animated")).findFirst().get();
        byte[] original=input(),out=GlbAttribution.withAttribution(original,item);
        JSONObject a=new JSONObject(new String(out,20,jsonLength(out),StandardCharsets.UTF_8)).getJSONObject("asset");
        assertTrue(a.getString("copyright").contains("Original author"));
        assertTrue(a.getString("copyright").contains("scurest"));
        assertTrue(a.getJSONObject("extras").getBoolean("existing"));
        JSONObject note=a.getJSONObject("extras").getJSONObject("sync3dAttribution");
        assertEquals(item.getCredit(),note.getString("credit"));
        assertEquals(item.getSourceUrl(),note.getString("source"));
        assertTrue(note.getString("additionalLicenseUrl").contains("/zero/"));
        assertArrayEquals(Arrays.copyOfRange(original,20+jsonLength(original),original.length),Arrays.copyOfRange(out,20+jsonLength(out),out.length));
        assertEquals(out.length,ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).getInt(8));
        assertArrayEquals(out,GlbAttribution.withAttribution(out,item));
    }
    @Test public void cataloguePinnedAndComplete(){
        assertEquals(259,Asset3DCatalog.all().size());
        assertEquals(247,Asset3DCatalog.countGenerated());
        for(Asset3DItem item:Asset3DCatalog.all())if(!item.isGenerated()){
            assertTrue(item.getSourceUrl().contains("e124e8d8d7330a5372bc2b4d00d39a4a9d7997ea"));
            assertTrue(item.getDownloadUrl().contains("e124e8d8d7330a5372bc2b4d00d39a4a9d7997ea"));
            assertTrue(item.getLicense().contains("CC BY")||item.getLicense().contains("CC0"));
        }
    }
    @Test public void malformedFileRejected(){
        Asset3DItem item=Asset3DCatalog.all().get(0);
        byte[] bytes=input();bytes[0]=0;
        assertThrows(java.io.IOException.class,()->GlbAttribution.withAttribution(bytes,item));
    }
}
