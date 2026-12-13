package com.chasmet.modeliseur3d.model;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.zip.CRC32;

/**
 * Reads only the single-photo atlas written by ExternalViewerGlbExporter.
 * Unknown scene features are rejected because a new export would discard them.
 * Caller owns the decoded bitmap. Run on a worker with a private input copy.
 */
public final class TripoLocalGlb {
    public static final int MAX_BYTES = 64 * 1024 * 1024;
    public final MeshData mesh;
    public final Bitmap texture;
    public final JSONObject extras;

    private TripoLocalGlb(MeshData mesh, Bitmap texture, JSONObject extras) {
        this.mesh = mesh;
        this.texture = texture;
        this.extras = extras;
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("GLB endommagé ou incompatible. Choisis un export local TripoSR à une photo.");
    }

    private static void running() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    public static TripoLocalGlb read(File file) throws IOException {
        running();
        check(file != null && file.isFile() && file.length() <= MAX_BYTES);
        Bitmap atlas = null;
        try {
            TripoLocalGlb result;
            try (FileInputStream stream = new FileInputStream(file)) {
                DataInputStream in = new DataInputStream(stream);
                long size = stream.getChannel().size();
                check(size >= 32 && size <= MAX_BYTES && size % 4 == 0);
                check(le(in) == 0x46546c67 && le(in) == 2 && le(in) == size);
                int length = le(in);
                check(length > 0 && length <= 65536 && length % 4 == 0 && le(in) == 0x4e4f534a);
                byte[] json = new byte[length];
                in.readFully(json);
                JSONObject root;
                try (JsonReader reader = new JsonReader(new InputStreamReader(
                        new ByteArrayInputStream(json), StandardCharsets.UTF_8.newDecoder()))) {
                    Object value = readValue(reader, 0);
                    check(value instanceof JSONObject && reader.peek() == JsonToken.END_DOCUMENT);
                    root = (JSONObject) value;
                }
                int binary = le(in);
                check(binary == size - length - 28 && le(in) == 0x004e4942);
                JSONObject provenance = scene(root, binary);
                int[] counts = layout(root, binary);
                int vertices = counts[0], indices = counts[1], pngSize = counts[2];
                ByteBuffer block = ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN);
                float[] xyz = floats(in, block, vertices * 3, -8, 8);
                float[] normals = floats(in, block, vertices * 3, -1.001f, 1.001f);
                float[] uv = floats(in, block, vertices * 2, 0, 1);
                int[] triangles = new int[indices];
                for (int i = 0; i < indices; ) {
                    running();
                    int count = Math.min(indices - i, block.capacity() / 4);
                    in.readFully(block.array(), 0, count * 4);
                    block.asIntBuffer().get(triangles, i, count);
                    i += count;
                }
                MeshData mesh = new MeshData(xyz, normals, uv, triangles);
                MeshQualityReport report = MeshQualityReport.inspect(mesh);
                check(report.degenerateTriangles == 0);
                JSONObject position = root.getJSONArray("accessors").getJSONObject(0);
                for (int i = 0; i < 3; i++) {
                    check((float) position.getJSONArray("min").getDouble(i) == report.minimum[i]
                            && (float) position.getJSONArray("max").getDouble(i) == report.maximum[i]);
                }
                for (int i = 0; i < normals.length; i += 3) {
                    float x = normals[i], y = normals[i + 1], z = normals[i + 2];
                    check(Math.abs(x*x + y*y + z*z - 1) < .02f);
                }
                long offset = stream.getChannel().position();
                int[] dimensions = checkPng(in, pngSize, block.array());
                int w = dimensions[0], h = dimensions[1];
                if (provenance.has("textureWidth")) check(integer(provenance, "textureWidth") == w);
                if (provenance.has("textureHeight")) check(integer(provenance, "textureHeight") == h);
                stream.getChannel().position(offset);
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                opts.inMutable = true;
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                running();
                atlas = BitmapFactory.decodeStream(stream, null, opts);
                running();
                check(atlas != null && atlas.getWidth() == w && atlas.getHeight() == h
                        && atlas.isMutable() && atlas.getConfig() == Bitmap.Config.ARGB_8888);
                result = new TripoLocalGlb(mesh, atlas, provenance);
            }
            atlas = null;
            return result;
        } catch (CancellationException e) {
            throw e;
        } catch (EOFException | JSONException | IllegalArgumentException | IllegalStateException e) {
            throw new IOException("GLB TripoSR incomplet ou invalide.", e);
        } finally {
            if (atlas != null) atlas.recycle();
        }
    }

    private static int le(DataInputStream in) throws IOException {
        return Integer.reverseBytes(in.readInt());
    }

    // Strict tokenization with bounded nesting, even for metadata supplied by another app.
    private static Object readValue(JsonReader reader, int depth) throws IOException, JSONException {
        check(depth <= 16);
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                JSONObject object = new JSONObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    check(!object.has(name) && object.length() < 256);
                    object.put(name, readValue(reader, depth + 1));
                }
                reader.endObject();
                return object;
            case BEGIN_ARRAY:
                JSONArray array = new JSONArray();
                reader.beginArray();
                while (reader.hasNext()) {
                    check(array.length() < 256);
                    array.put(readValue(reader, depth + 1));
                }
                reader.endArray();
                return array;
            case STRING: return reader.nextString();
            case NUMBER:
                String token = reader.nextString();
                check(token.length() <= 64);
                if (token.indexOf('.') < 0 && token.indexOf('e') < 0 && token.indexOf('E') < 0) {
                    return Long.parseLong(token);
                }
                double value = Double.parseDouble(token);
                check(!Double.isInfinite(value) && !Double.isNaN(value));
                return value;
            case BOOLEAN: return reader.nextBoolean();
            case NULL: reader.nextNull(); return JSONObject.NULL;
            default: throw new IOException("Métadonnées GLB invalides.");
        }
    }

    private static int integer(JSONObject object, String key) throws IOException, JSONException {
        Object value = object.get(key);
        check(value instanceof Long && (long) value >= 0 && (long) value <= Integer.MAX_VALUE);
        return ((Long) value).intValue();
    }

    private static JSONObject only(JSONObject parent, String key) throws IOException, JSONException {
        JSONArray array = parent.getJSONArray(key);
        check(array.length() == 1);
        return array.getJSONObject(0);
    }

    private static JSONObject scene(JSONObject root, int binary) throws IOException, JSONException {
        JSONObject extras = root.getJSONObject("extras");
        JSONObject asset = root.getJSONObject("asset");
        check("2.0".equals(asset.get("version")) && asset.getString("generator").startsWith("Modéliseur 3D "));
        // Early locally rendered comparison files recorded the method, not the engine field.
        boolean tripo = extras.has("engine") ? "TripoSR".equals(extras.get("engine"))
                : extras.optString("method").startsWith("TripoSR IA 3D · 1 image · ");
        check(integer(extras, "inputViews") == 1 && tripo
                && "single-image".equals(extras.optString("reconstructionMode", "single-image"))
                && "visible-photo-neural-hidden".equals(extras.optString("textureMode", "visible-photo-neural-hidden"))
                && !extras.optBoolean("fusion360", false));
        // Fixed schema. No skins, animations, transforms, morph targets, additional UV sets or remote data.
        check(root.length() == 14 && integer(root, "scene") == 0);
        JSONArray extensions = root.getJSONArray("extensionsUsed");
        check(extensions.length() == 1 && "KHR_materials_unlit".equals(extensions.get(0)));
        JSONObject scene = only(root, "scenes"), node = only(root, "nodes"), mesh = only(root, "meshes");
        JSONArray nodes = scene.getJSONArray("nodes");
        check(scene.length() == 1 && nodes.length() == 1 && Long.valueOf(0).equals(nodes.get(0)));
        check(node.length() == 2 && node.has("name") && integer(node, "mesh") == 0);
        check(mesh.length() == 2 && mesh.has("name"));
        JSONObject primitive = only(mesh, "primitives"), attributes = primitive.getJSONObject("attributes");
        check(primitive.length() == 4 && integer(primitive, "mode") == 4 && integer(primitive, "material") == 0
                && integer(primitive, "indices") == 3 && attributes.length() == 3
                && integer(attributes, "POSITION") == 0 && integer(attributes, "NORMAL") == 1
                && integer(attributes, "TEXCOORD_0") == 2);
        JSONObject material = only(root, "materials"), pbr = material.getJSONObject("pbrMetallicRoughness");
        JSONObject base = pbr.getJSONObject("baseColorTexture");
        check(material.length() == 6 && material.has("name") && "MASK".equals(material.get("alphaMode"))
                && Boolean.FALSE.equals(material.get("doubleSided")) && material.getDouble("alphaCutoff") == .24
                && material.getJSONObject("extensions").length() == 1
                && material.getJSONObject("extensions").getJSONObject("KHR_materials_unlit").length() == 0
                && pbr.length() == 4 && pbr.getDouble("metallicFactor") == 0 && pbr.getDouble("roughnessFactor") == 1
                && base.length() == 1 && integer(base, "index") == 0);
        JSONArray factor = pbr.getJSONArray("baseColorFactor");
        check(factor.length() == 4);
        for (int i = 0; i < 4; i++) check(factor.getDouble(i) == 1);
        JSONObject image = only(root, "images"), buffer = only(root, "buffers"), texture = only(root, "textures");
        check(image.length() == 3 && image.has("name") && integer(image, "bufferView") == 4
                && "image/png".equals(image.get("mimeType")) && buffer.length() == 1 && integer(buffer,"byteLength") == binary
                && texture.length() == 2 && integer(texture,"source") == 0 && integer(texture,"sampler") == 0);
        JSONObject sampler = only(root, "samplers");
        check(sampler.length() == 4 && integer(sampler, "minFilter") == 9729 && integer(sampler, "magFilter") == 9729
                && integer(sampler, "wrapS") == 33071 && integer(sampler, "wrapT") == 33071);
        return extras;
    }

    /** Validate every offset and count before allocating the first vertex. */
    private static int[] layout(JSONObject root, int binary) throws IOException, JSONException {
        JSONArray accessors = root.getJSONArray("accessors"), views = root.getJSONArray("bufferViews");
        check(accessors.length() == 4 && views.length() == 5);
        int vertices = integer(accessors.getJSONObject(0), "count");
        int indices = integer(accessors.getJSONObject(3), "count");
        check(vertices >= 3 && vertices <= 512000 && indices >= 3 && indices <= 3 * 500000 && indices % 3 == 0);
        int offset = 0;
        String[] types = {"VEC3", "VEC3", "VEC2", "SCALAR"};
        for (int i = 0; i < 4; i++) {
            JSONObject accessor = accessors.getJSONObject(i), view = views.getJSONObject(i);
            int count = i == 3 ? indices : vertices;
            int bytes = count * (i == 3 ? 4 : i == 2 ? 8 : 12);
            check(accessor.length() == (i == 0 ? 6 : 4) && integer(accessor, "count") == count
                    && integer(accessor, "bufferView") == i && integer(accessor, "componentType") == (i == 3 ? 5125 : 5126)
                    && types[i].equals(accessor.get("type")));
            if (i == 0) check(accessor.getJSONArray("min").length() == 3 && accessor.getJSONArray("max").length() == 3);
            check(view.length() == 4 && integer(view, "buffer") == 0 && integer(view, "byteOffset") == offset
                    && integer(view, "byteLength") == bytes && integer(view, "target") == (i == 3 ? 34963 : 34962));
            offset += bytes;
        }
        JSONObject image = views.getJSONObject(4);
        int png = integer(image, "byteLength");
        check(image.length() == 3 && integer(image, "buffer") == 0 && integer(image, "byteOffset") == offset
                && png > 0 && png <= binary - offset && binary - offset - png <= 3);
        return new int[]{vertices, indices, png};
    }

    private static float[] floats(DataInputStream in, ByteBuffer block, int length, float min, float max)
            throws IOException {
        float[] values = new float[length];
        for (int i = 0; i < length; ) {
            running();
            int count = Math.min(length - i, block.capacity() / 4);
            in.readFully(block.array(), 0, count * 4);
            block.asFloatBuffer().get(values, i, count);
            i += count;
        }
        for (float v : values) check(v >= min && v <= max);
        return values;
    }

    // Decode from the same file descriptor after checking dimensions, chunks and CRC.
    // Avoid holding an extra compressed atlas or a second decoded bitmap in RAM.
    private static int[] checkPng(DataInputStream in, int bytes, byte[] block) throws IOException {
        check(in.readLong() == 0x89504e470d0a1a0aL);
        int w = 0, h = 0, chunks = 0;
        boolean data = false;
        CRC32 crc = new CRC32();
        for (int left = bytes - 8; left >= 12; ) {
            running();
            int length = in.readInt();
            check(length >= 0 && length <= left - 12 && ++chunks <= 16384);
            left -= length + 12;
            in.readFully(block, 0, 4);
            int type = ByteBuffer.wrap(block).getInt();
            crc.reset();
            crc.update(block, 0, 4);
            if (chunks == 1) check(type == 0x49484452 && length == 13); // IHDR
            else if (type == 0x49444154) data |= length > 0; // IDAT
            else if (type == 0x49454e44) check(left == 0 && length == 0 && data); // IEND
            else check(!data && (type == 0x73524742 || type == 0x73424954
                    || type == 0x67414d41 || type == 0x6348524d) && length <= 32);
            for (int i = 0; i < length; ) {
                running();
                int n = Math.min(length - i, block.length);
                in.readFully(block, 0, n);
                crc.update(block, 0, n);
                i += n;
            }
            check((int) crc.getValue() == in.readInt());
            if (chunks == 1) {
                ByteBuffer header = ByteBuffer.wrap(block);
                w = header.getInt();
                h = header.getInt();
                check(w > 0 && w <= 4096 && h >= 16 && h <= 2048 && h % 2 == 0 && (w == h * 2 || w == h / 2 * 3));
                check(block[8] == 8 && (block[9] == 2 || block[9] == 6)
                        && block[10] == 0 && block[11] == 0 && block[12] == 0);
            }
            if (type == 0x49454e44) return new int[]{w, h};
        }
        throw new IOException("Texture PNG incomplète.");
    }
}
