package com.chasmet.modeliseur3d.billing;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.List;

/** Integrity/identity checks for a locally received Play purchase, not a
 * Google server verification or proof of a real transaction. The configured
 * billing public key is independent of the upload signing certificate.
 */
public final class ReceiptVerification {
    private ReceiptVerification() {}

    static boolean matches(String expectedPackage,String actualPackage,String expectedProduct,
                           List<String> products,int quantity,String token) {
        return "com.sync30.sync3d".equals(expectedPackage)
                && expectedPackage.equals(actualPackage) && "sync3d_lifetime".equals(expectedProduct)
                && products != null && products.size() == 1 && expectedProduct.equals(products.get(0))
                && quantity == 1 && token != null && !token.trim().isEmpty();
    }

    static boolean signed(String originalJson,byte[] signature,byte[] encodedPublicKey) {
        if (originalJson == null || originalJson.isEmpty() || signature == null || signature.length == 0
                || encodedPublicKey == null || encodedPublicKey.length == 0) return false;
        try {
            var key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encodedPublicKey));
            if (!(key instanceof RSAPublicKey rsa) || rsa.getModulus().bitLength() < 2048) return false;
            // Keep Play's existing receipt-signature algorithm. Do not treat
            // this local verification as the ProductPurchaseV2 response.
            Signature verifier=Signature.getInstance("SHA1withRSA");
            verifier.initVerify(key);
            verifier.update(originalJson.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(signature);
        } catch (Exception ignored) { return false; }
    }
}
