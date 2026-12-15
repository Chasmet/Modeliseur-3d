package com.chasmet.modeliseur3d.reporting;

import org.json.JSONObject;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.junit.Assert.*;

public class ReportClientTest {
    private static final String ID = "f9c4a840-6328-4e8c-a004-8b5a45faa723";
    private static final String URL = "https://reports.example.test/v1/sync3d/reports";

    @Test public void exactHttpsRouteOnly() {
        assertTrue(ReportClient.validEndpoint(URL));
        assertTrue(ReportClient.validEndpoint("https://reports.example.test:443/v1/sync3d/reports"));
        for (String invalid : new String[] {"", "http://reports.example.test/v1/sync3d/reports",
                URL + "?token=x", URL + "#fragment", URL + "/", "https://name@reports.example.test/v1/sync3d/reports",
                "https://reports.example.test:8443/v1/sync3d/reports", "https:///v1/sync3d/reports"})
            assertFalse(invalid, ReportClient.validEndpoint(invalid));
    }

    @Test public void payloadOnlyFiveDocumentedTextFields() throws Exception {
        byte[] bytes = ReportClient.payload(ID, "child_safety", "photo", "Texte libre", "6.19.0");
        JSONObject object = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        assertEquals(5, object.length());
        assertEquals(ID, object.getString("report_id"));
        assertEquals("child_safety", object.getString("category"));
        assertEquals("photo", object.getString("surface"));
        assertEquals("Texte libre", object.getString("comment"));
        assertEquals("6.19.0", object.getString("app_version"));
    }

    @Test public void invalidFieldsRejectedBeforeTransport() {
        for (String[] values : new String[][] {
            {"00000000-0000-0000-0000-000000000000","other","photo","","6"},
            {ID,"unknown","photo","","6"}, {ID,"other","unknown","","6"},
            {ID,"other","photo",String.valueOf((char)1),"6"}, {ID,"other","photo","","6 beta"},
            {ID,"other","photo",new String(new char[501]).replace('\0','a'),"6"}}) {
            assertThrows(IllegalArgumentException.class, () -> ReportClient.payload(values[0],values[1],values[2],values[3],values[4]));
        }
    }

    @Test public void receiptRequiresMatchingUuidAndSuccessfulStatus() throws Exception {
        byte[] valid = new JSONObject().put("report_id",ID).put("status","received").toString().getBytes(StandardCharsets.UTF_8);
        assertTrue(ReportClient.received(201, valid, ID));
        assertTrue(ReportClient.received(200, valid, ID));
        for (int code : new int[]{202, 301, 302, 400, 409, 429, 500})
            assertFalse(ReportClient.received(code, valid, ID));
        assertFalse(ReportClient.received(201, valid, UUID.randomUUID().toString()));
        assertFalse(ReportClient.received(201, "{\"status\":\"received\"}".getBytes(StandardCharsets.UTF_8), ID));
        assertFalse(ReportClient.received(201, new byte[4097], ID));
        assertFalse(ReportClient.received(201, new byte[0], ID));
    }
}
