import java.io.InputStream;
import java.nio.file.Path;
import java.security.CodeSigner;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Verify the signer of every payload entry, not merely the presence of a certificate.
 * Does not build or sign anything; expected fingerprint must be obtained independently.
 * Java 17+. A valid signature alone is not a valid or compliant Android App Bundle.
 */
public final class VerifySignedJar {
    private static final String PERSONAL="29e4bf6469e65741750b25f7ea50c97e7b538d5ead63bffebfd93cf197dd9335";

    static boolean signingMetadata(String name) {
        String n=name.toUpperCase(Locale.ROOT);
        return n.equals("META-INF/MANIFEST.MF") ||
                n.matches("META-INF/[A-Z0-9_-]{1,8}\\.(SF|RSA|DSA|EC)") ||
                n.matches("META-INF/SIG-[A-Z0-9_.-]+");
    }

    static int verify(Path archive,String expected) throws Exception {
        if(!expected.matches("[0-9a-f]{64}") || expected.equals(PERSONAL))
            throw new IllegalArgumentException("Expected public upload fingerprint missing, invalid or historical personal certificate.");
        var digest=MessageDigest.getInstance("SHA-256");
        var seen=new HashSet<String>();
        int verified=0;
        byte[] buffer=new byte[128*1024];
        try(JarFile jar=new JarFile(archive.toFile(),true)){
            if(jar.getManifest()==null) throw new SecurityException("Signed archive manifest missing.");
            var entries=jar.entries();
            while(entries.hasMoreElements()){
                JarEntry entry=entries.nextElement();
                String name=entry.getName();
                if(!seen.add(name) || name.startsWith("/") || name.contains("\\") ||
                        java.util.Arrays.asList(name.split("/")).contains(".."))
                    throw new SecurityException("Duplicate or unsafe entry path.");
                if(entry.isDirectory() || signingMetadata(name)) continue;
                // Reading to EOF is required: JDK verifies entry digest only during reads.
                try(InputStream input=jar.getInputStream(entry)){
                    while(input.read(buffer)!=-1) {}
                }
                CodeSigner[] signers=entry.getCodeSigners();
                if(signers==null || signers.length!=1)
                    throw new SecurityException("Payload not signed by exactly one signer: "+name);
                var certificates=signers[0].getSignerCertPath().getCertificates();
                if(certificates.isEmpty() || !(certificates.get(0) instanceof X509Certificate cert))
                    throw new SecurityException("Missing X.509 signer certificate.");
                cert.checkValidity();
                var pk=cert.getPublicKey();
                if(!(pk instanceof RSAPublicKey rsa) || rsa.getModulus().bitLength()<2048)
                    throw new SecurityException("Upload certificate must use RSA >= 2048 bits.");
                if(cert.getSubjectX500Principal().getName().toLowerCase(Locale.ROOT).contains("cn=android debug"))
                    throw new SecurityException("Debug certificate forbidden.");
                String fp=HexFormat.of().formatHex(digest.digest(cert.getEncoded()));
                if(!MessageDigest.isEqual(fp.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                        expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
                    throw new SecurityException("Payload signer does not match independently confirmed upload certificate.");
                verified++;
            }
        }
        if(verified==0) throw new SecurityException("No signed payload entries.");
        return verified;
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=2) throw new IllegalArgumentException("Usage: java VerifySignedJar.java archive expected_lowercase_sha256");
        int entries=verify(Path.of(args[0]),args[1]);
        System.out.println("Verified "+entries+" signed payload entries against the expected public fingerprint.");
    }
}
