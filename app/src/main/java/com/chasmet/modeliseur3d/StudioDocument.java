package com.chasmet.modeliseur3d;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** File envelopes shared by the picker and the save bridge. The local JS
 * codec verifies scene manifest, embedded resources and animation tracks. */
final class StudioDocument {
    static final int GLB_LIMIT = 96 * 1024 * 1024;
    static final int PROJECT_LIMIT = 256 * 1024 * 1024;
    static final String SCENE_SUFFIX = ".syncscene";
    private static final byte[] MAGIC = "SYNC3D01".getBytes(StandardCharsets.US_ASCII);

    private StudioDocument() {}

    static void verifyProject(File file) throws IOException {
        if (file.length() <= 12 || file.length() > PROJECT_LIMIT) throw new IOException();
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            byte[] header = new byte[MAGIC.length];
            in.readFully(header);
            if (!Arrays.equals(MAGIC, header)) throw new IOException();
        }
    }

    static void verifyGlb(File file, boolean exporting, boolean requireSkin) throws IOException {
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            if (file.length() > GLB_LIMIT || in.readInt() != 0x676c5446 || in.readInt() != 0x02000000
                    || Integer.reverseBytes(in.readInt()) != file.length()) throw new IOException();
            int size = Integer.reverseBytes(in.readInt());
            if (size <= 0 || (size & 3) != 0 || size > file.length() - 28
                    || in.readInt() != 0x4a534f4e) throw new IOException();
            if (!exporting) return;
            if (size > 4 * 1024 * 1024) throw new IOException();
            byte[] data = new byte[size];
            in.readFully(data);
            JSONObject gltf = new JSONObject(new String(data, StandardCharsets.UTF_8));
            JSONArray clips = gltf.getJSONArray("animations");
            // Scenes can animate nodes directly, without skinning the mesh.
            if (clips.length() == 0 || (requireSkin && gltf.getJSONArray("skins").length() == 0))
                throw new IOException();
            for (int i = 0; i < clips.length(); i++)
                if (clips.getJSONObject(i).getJSONArray("channels").length() == 0)
                    throw new IOException();
            if (Integer.reverseBytes(in.readInt()) != file.length() - 28 - size
                    || in.readInt() != 0x42494e00) throw new IOException();
        } catch (JSONException e) { throw new IOException(e); }
    }

    /** Bounded RAM even for projects near the limit. SAF streams may
     * return fewer bytes per read than the original local file. */
    static void verifySaved(File expected, InputStream saved) throws IOException {
        if (saved == null) throw new IOException();
        try (FileInputStream in = new FileInputStream(expected)) {
            DataInputStream other = new DataInputStream(saved);
            byte[] a = new byte[65536], b = new byte[65536];
            for (int count; (count = in.read(a)) != -1;) {
                if (Thread.currentThread().isInterrupted()) throw new IOException();
                other.readFully(b, 0, count);
                for (int i = 0; i < count; i++) if (a[i] != b[i]) throw new IOException();
            }
            if (other.read() != -1) throw new IOException();
        }
    }
}
