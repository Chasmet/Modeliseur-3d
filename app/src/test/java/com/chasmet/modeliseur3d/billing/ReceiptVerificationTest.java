package com.chasmet.modeliseur3d.billing;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.List;

/** Actual RSA operations with disposable local keys only, no Play transaction. */
public class ReceiptVerificationTest {
    private static final String PKG="com.sync30.sync3d", PRODUCT="sync3d_lifetime";
    private static boolean identity(String pkg,List<String> items,int qty,String token) {
        return ReceiptVerification.matches(PKG,pkg,PRODUCT,items,qty,token);
    }

    @Test public void restrictsPackageProductQuantityAndToken() {
        assertTrue(identity(PKG,List.of(PRODUCT),1,"fixture-token"));
        assertFalse(identity("com.chasmet.modeliseur3d",List.of(PRODUCT),1,"fixture-token"));
        assertFalse(identity(PKG,List.of("other"),1,"fixture-token"));
        assertFalse(identity(PKG,List.of(PRODUCT,"other"),1,"fixture-token"));
        assertFalse(identity(PKG,List.of(PRODUCT,PRODUCT),1,"fixture-token"));
        assertFalse(identity(PKG,List.of(PRODUCT),2,"fixture-token"));
        assertFalse(identity(PKG,List.of(PRODUCT),0,"fixture-token"));
        assertFalse(identity(PKG,List.of(PRODUCT),1," "));
        assertFalse(identity(PKG,List.of(PRODUCT),1,null));
        assertFalse(identity(PKG,null,1,"fixture-token"));
        assertFalse(ReceiptVerification.matches("com.chasmet.modeliseur3d","com.chasmet.modeliseur3d",PRODUCT,List.of(PRODUCT),1,"fixture-token"));
    }

    private static KeyPair key(int bits) throws Exception {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
        generator.initialize(bits);
        return generator.generateKeyPair();
    }
    private static byte[] sign(String payload,KeyPair key) throws Exception {
        Signature signer=Signature.getInstance("SHA1withRSA");
        signer.initSign(key.getPrivate());
        signer.update(payload.getBytes(StandardCharsets.UTF_8));
        return signer.sign();
    }
    @Test public void verifiesActualDisposableRsaSignatureAndRejectsTamperOrWrongKey() throws Exception {
        KeyPair kp=key(2048), other=key(2048);
        String payload="{\"fixture\":\"not a Google transaction\"}";
        byte[] signature=sign(payload,kp);
        assertTrue(ReceiptVerification.signed(payload,signature,kp.getPublic().getEncoded()));
        assertFalse(ReceiptVerification.signed(payload+" ",signature,kp.getPublic().getEncoded()));
        assertFalse(ReceiptVerification.signed(payload,signature,other.getPublic().getEncoded()));
        assertFalse(ReceiptVerification.signed(payload,new byte[]{1,2,3},kp.getPublic().getEncoded()));
        assertFalse(ReceiptVerification.signed(payload,signature,new byte[]{1,2,3}));
    }
    @Test public void rejectsWeakOrMissingCredentials() throws Exception {
        KeyPair weak=key(1024);
        String payload="{\"fixture\":true}";
        assertFalse(ReceiptVerification.signed(payload,sign(payload,weak),weak.getPublic().getEncoded()));
        assertFalse(ReceiptVerification.signed(payload,new byte[0],null));
        assertFalse(ReceiptVerification.signed("",new byte[]{1},new byte[]{2}));
    }
}
