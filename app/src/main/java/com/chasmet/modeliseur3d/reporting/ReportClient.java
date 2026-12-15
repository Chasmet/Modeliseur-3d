package com.chasmet.modeliseur3d.reporting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Explicit, text-only report. Never send local models, URIs, identifiers or diagnostics. */
final class ReportClient {
    static final String[] CATEGORIES = {"child_safety", "sexual_content", "violence", "deception", "hate", "other"};
    static final String[] SURFACES = {"photo", "fusion", "relief", "profiles", "retouch", "other"};
    static final int MAX_BYTES = 4096;
    private static final String PATH = "/v1/sync3d/reports";

    static boolean validEndpoint(String endpoint) {
        try {
            URI uri = new URI(endpoint);
            return "https".equals(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && PATH.equals(uri.getRawPath())
                    && (uri.getPort() == -1 || uri.getPort() == 443);
        } catch (Exception e) { return false; }
    }

    static byte[] payload(String id, String category, String surface, String comment, String version) throws Exception {
        UUID uuid = UUID.fromString(id);
        if (!uuid.toString().equals(id) || uuid.version() != 4
                || !Arrays.asList(CATEGORIES).contains(category) || !Arrays.asList(SURFACES).contains(surface)
                || comment.codePointCount(0, comment.length()) > 500 || !version.matches("[0-9.]{1,24}"))
            throw new IllegalArgumentException("Invalid report");
        for (int i = 0; i < comment.length(); i++) {
            char c = comment.charAt(i);
            if (c < 32 && c != '\n' && c != '\t') throw new IllegalArgumentException("Invalid comment");
        }
        byte[] bytes = new JSONObject().put("report_id", id).put("category", category)
                .put("surface", surface).put("comment", comment).put("app_version", version)
                .toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Report too large");
        return bytes;
    }

    static boolean received(int code, byte[] response, String id) {
        if ((code != 200 && code != 201) || response.length > MAX_BYTES) return false;
        try {
            JSONObject data = new JSONObject(new String(response, StandardCharsets.UTF_8));
            return "received".equals(data.getString("status")) && id.equals(data.getString("report_id"));
        } catch (Exception e) { return false; }
    }

    static boolean submit(String endpoint, String id, byte[] bytes) throws Exception {
        if (!validEndpoint(endpoint) || bytes.length > MAX_BYTES) throw new IllegalArgumentException("Invalid endpoint or payload");
        HttpsURLConnection conn = (HttpsURLConnection) new URI(endpoint).toURL().openConnection();
        return sendOnConnection(conn, id, bytes);
    }

    // Shared transport path. Production creates the connection only after validEndpoint.
    // Tests use this method with an ephemeral loopback TLS certificate and standard hostname checks.
    static boolean sendOnConnection(HttpsURLConnection conn, String id, byte[] bytes) throws Exception {
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Invalid payload");
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setUseCaches(false);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) { out.write(bytes); }
            int code = conn.getResponseCode();
            if (code != 200 && code != 201) return false;
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[512];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > MAX_BYTES) throw new IOException("Report response too large");
                    out.write(buffer, 0, n);
                }
                return received(code, out.toByteArray(), id);
            }
        } finally { conn.disconnect(); }
    }
}
