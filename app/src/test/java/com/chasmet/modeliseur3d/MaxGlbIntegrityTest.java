package com.chasmet.modeliseur3d;

import com.chasmet.modeliseur3d.model.ExternalViewerGlbExporter;
import com.chasmet.modeliseur3d.model.MeshData;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class MaxGlbIntegrityTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private File model(long declared, long offset, long length) throws IOException {
        byte[] json = ("{\"asset\":{\"version\":\"2.0\"},\"meshes\":[{}],"
                + "\"buffers\":[{\"byteLength\":" + declared + "}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteOffset\":" + offset
                + ",\"byteLength\":" + length + "}]}" ).getBytes(StandardCharsets.UTF_8);
        int n = (json.length + 3) & ~3;
        ByteBuffer b = ByteBuffer.allocate(28 + n + 16).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(n).putInt(0x4e4f534a).put(json);
        while (b.position() < 20 + n) b.put((byte)' ');
        b.putInt(16).putInt(0x004e4942);
        File f = folder.newFile();
        Files.write(f.toPath(), b.array());
        return f;
    }

    @Test public void binaryViewsMustFitIncludingPaddingAndOverflow() throws Exception {
        GlbAlbum.header(model(13, 4, 9));
        GlbAlbum.header(model(16, 0, 16));
        assertThrows(IOException.class, () -> GlbAlbum.header(model(13, 4, 10)));
        assertThrows(IOException.class, () -> GlbAlbum.header(model(16, 4, Long.MAX_VALUE)));
        assertThrows(IOException.class, () -> GlbAlbum.header(model(17, 0, 16)));
        assertThrows(IOException.class, () -> GlbAlbum.header(model(16, -1, 1)));
    }

    @Test public void maxValidatesFinalMeshBeforeTouchingTextureOrOutput() throws Exception {
        File f = folder.newFile();
        Files.write(f.toPath(), new byte[]{42});
        JSONObject info = new JSONObject().put("engine","stable-fast-3d");
        float[] xyz = {0,0,0, 0,1,0, 1,0,0};
        float[] uv = {0,0, 0,1, 1,0};
        for (int[] indices : new int[][]{{0,1,3}, {0,1}, {0,0,0}}) {
            MeshData mesh = new MeshData(xyz,xyz,uv,indices);
            assertThrows(IOException.class, () -> ExternalViewerGlbExporter.write(f,mesh,null,info));
        }
        uv[2] = Float.NaN;
        MeshData mesh = new MeshData(xyz,xyz,uv,new int[]{0,1,2});
        assertThrows(IOException.class, () -> ExternalViewerGlbExporter.write(f,mesh,null,info));
        assertArrayEquals(new byte[]{42}, Files.readAllBytes(f.toPath()));
    }
}
