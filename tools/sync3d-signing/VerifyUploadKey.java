import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

/** Prove the configured upload key identity without signing an app or exposing
 * key bytes/passwords. Expected SHA256 must be confirmed independently from Play.
 */
public final class VerifyUploadKey {
    private static final String PERSONAL="29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335";

    private static String require(String name) {
        String value=System.getenv(name);
        if(value==null || value.isEmpty()) throw new IllegalArgumentException("Required configuration missing");
        return value;
    }
    private static String verify() throws Exception {
        String expected=require("SYNC3D_UPLOAD_CERT_SHA256").trim().replace(":","").toLowerCase(Locale.ROOT);
        if(!expected.matches("[0-9a-f]{64}") || expected.equals(PERSONAL))
            throw new IllegalArgumentException("Expected public upload fingerprint invalid or forbidden");
        File file=new File(require("SYNC3D_KEYSTORE_PATH"));
        if(!file.isFile()) throw new IllegalArgumentException("Upload keystore missing");
        String alias=require("SYNC3D_KEY_ALIAS");
        if(alias.equalsIgnoreCase("androiddebugkey")) throw new IllegalArgumentException("Debug alias forbidden");
        char[] storePass=require("SYNC3D_KEYSTORE_PASSWORD").toCharArray();
        char[] keyPass=require("SYNC3D_KEY_PASSWORD").toCharArray();
        try {
            KeyStore store=KeyStore.getInstance(file,storePass);
            if(!store.isKeyEntry(alias) || !(store.getKey(alias,keyPass) instanceof PrivateKey key))
                throw new IllegalArgumentException("Private upload entry missing");
            if(!(store.getCertificate(alias) instanceof X509Certificate cert))
                throw new IllegalArgumentException("X.509 upload certificate missing");
            cert.checkValidity();
            if(!(cert.getPublicKey() instanceof RSAPublicKey rsa) || rsa.getModulus().bitLength()<2048)
                throw new IllegalArgumentException("Upload RSA key too weak or wrong type");
            if(cert.getSubjectX500Principal().getName().toLowerCase(Locale.ROOT).contains("cn=android debug"))
                throw new IllegalArgumentException("Debug certificate forbidden");
            String actual=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
            if(actual.equals(PERSONAL) || !MessageDigest.isEqual(actual.getBytes(StandardCharsets.US_ASCII),
                    expected.getBytes(StandardCharsets.US_ASCII)))
                throw new SecurityException("Upload certificate does not match expected public identity");
            // Prove possession and matching private/public key in memory only.
            byte[] challenge=new byte[32];
            new SecureRandom().nextBytes(challenge);
            Signature signer=Signature.getInstance("SHA256withRSA");
            signer.initSign(key);
            signer.update(challenge);
            byte[] signature=signer.sign();
            Signature verifier=Signature.getInstance("SHA256withRSA");
            verifier.initVerify(cert.getPublicKey());
            verifier.update(challenge);
            if(!verifier.verify(signature)) throw new SecurityException("Key pair proof failed");
            Arrays.fill(challenge,(byte)0);
            Arrays.fill(signature,(byte)0);
            return actual;
        } finally {
            Arrays.fill(storePass,'\0');
            Arrays.fill(keyPass,'\0');
        }
    }

    public static void main(String[] args) {
        try {
            if(args.length!=0) throw new IllegalArgumentException("Credentials must not be arguments");
            String fingerprint=verify();
            System.out.println("Verified configured upload certificate SHA-256: "+fingerprint);
        } catch(Exception failure) {
            // Do not display exception messages, paths, alias, or provider data.
            System.err.println("Sync3D upload key verification failed. Check protected configuration, expected certificate, validity and key identity.");
            System.exit(1);
        }
    }
}
