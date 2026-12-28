package com.chasmet.modeliseur3d.update;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

/**
 * Test-only HTTPS transport fixture. Uses the real parsing, redirect, digest,
 * progress, archive validation, installer and project-preservation paths.
 * No test bytes or endpoints are packaged in the app.
 */
public final class UpdateHttpFixture implements AutoCloseable {
    private static final String META="https://api.github.com/repos/Chasmet/Modeliseur-3d/releases/latest";
    private static final String APK="https://github.com/Chasmet/Modeliseur-3d/releases/download/v6.38.5/Modeliseur-3D-6.38.5.apk";
    private static final String REDIRECT="https://release-assets.githubusercontent.com/fixture/modeliseur.apk";
    private final byte[] apk=new byte[196613];
    private final byte[] metadata;
    private final AtomicInteger metadataRequests=new AtomicInteger(), assetRequests=new AtomicInteger();
    private final UpdateManager.ConnectionOpener old;
    public UpdateHttpFixture() throws Exception {
        new java.util.Random(6375).nextBytes(apk);
        StringBuilder hash=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(apk))hash.append(String.format(Locale.ROOT,"%02x",b&255));
        metadata=new JSONObject().put("tag_name","v6.38.5").put("draft",false).put("prerelease",false)
            .put("body","Release de test").put("assets",new JSONArray().put(new JSONObject()
                .put("name","Modeliseur-3D-6.38.5.apk").put("browser_download_url",APK)
                .put("size",apk.length).put("digest","sha256:"+hash))).toString().getBytes(StandardCharsets.UTF_8);
        old=UpdateManager.connectionOpener;
        UpdateManager.connectionOpener=url->{
            String address=url.toExternalForm();
            if(META.equals(address)){metadataRequests.incrementAndGet();return response(url,200,metadata,null);}
            if(APK.equals(address))return response(url,302,new byte[0],REDIRECT);
            if(REDIRECT.equals(address)){assetRequests.incrementAndGet();return response(url,200,apk,null);}
            throw new IOException("Unexpected fixture request");
        };
    }
    private static HttpURLConnection response(URL url,int code,byte[] content,String location){
        return new HttpURLConnection(url){
            @Override public int getResponseCode(){return code;}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(content);}
            @Override public String getHeaderField(String name){return "Location".equalsIgnoreCase(name)?location:null;}
            @Override public void connect(){}
            @Override public void disconnect(){}
            @Override public boolean usingProxy(){return false;}
        };
    }
    public byte[] apkBytes(){return apk.clone();}
    public int metadataRequests(){return metadataRequests.get();}
    public int assetRequests(){return assetRequests.get();}
    @Override public void close(){UpdateManager.connectionOpener=old;}
}
