package com.chasmet.modeliseur3d.reporting;

import org.junit.Test;
import org.junit.Assume;
import java.io.FileInputStream;
import java.net.URL;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManagerFactory;
import static org.junit.Assert.*;

/** Real loopback HTTPS connection to the Python receiver, backed by a disposable SQLite DB. */
public class ReportClientTlsTest {
    private static HttpsURLConnection open(URL url, SSLContext testTrust) throws Exception {
        HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
        if (testTrust != null) conn.setSSLSocketFactory(testTrust.getSocketFactory());
        // Do not disable hostname verification, even in this test.
        return conn;
    }

    @Test public void actualTlsTransportPersistsOnceAndRejectsConflictingRetry() throws Exception {
        String port = System.getenv("SYNC3D_TEST_REPORT_TLS_PORT");
        String cert = System.getenv("SYNC3D_TEST_REPORT_TLS_CERT");
        Assume.assumeTrue("TLS fixture unavailable (preflight CI requires it)", port != null && cert != null);
        URL url = new URL("https://127.0.0.1:" + Integer.parseInt(port) + "/v1/sync3d/reports");
        String id = UUID.randomUUID().toString();
        byte[] report = ReportClient.payload(id, "other", "photo", "CI TLS integration fixture", "6.19.0");
        byte[] conflicting = ReportClient.payload(id, "other", "photo", "different text", "6.19.0");

        // Fresh, self-signed fixture must NOT be accepted by production trust defaults.
        assertThrows(SSLHandshakeException.class, () -> ReportClient.sendOnConnection(open(url, null), id, report));

        Certificate certificate;
        try (FileInputStream in = new FileInputStream(cert)) {
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        store.setCertificateEntry("disposable-fixture", certificate);
        TrustManagerFactory tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(store);
        SSLContext trust = SSLContext.getInstance("TLS");
        trust.init(null, tm.getTrustManagers(), null);
        assertTrue("Durable receipt missing", ReportClient.sendOnConnection(open(url, trust), id, report));
        assertTrue("Identical retry did not return receipt", ReportClient.sendOnConnection(open(url, trust), id, report));
        assertFalse("Conflict must not be reported received", ReportClient.sendOnConnection(open(url, trust), id, conflicting));
    }
}
