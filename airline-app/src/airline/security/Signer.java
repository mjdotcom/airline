package airline.security;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.Base64;

/**
 * ECDSA P-256 (SHA256withECDSA) receipt signing for non-repudiation (REQ-10).
 * Private key file: AIRLINE_SIGN_KEY (default keys/receipt_private.key) - keep it OUT of git.
 * Public key file:  keys/receipt_public.key - safe to share, used to verify.
 */
public final class Signer {
    private Signer() {}
    static final Path PRIV = Paths.get(System.getenv().getOrDefault("AIRLINE_SIGN_KEY", "keys/receipt_private.key"));
    static final Path PUB  = Paths.get(System.getenv().getOrDefault("AIRLINE_VERIFY_KEY", "keys/receipt_public.key"));

    public static void generateKeysIfMissing() throws Exception {
        if (Files.exists(PRIV) && Files.exists(PUB)) return;
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = g.generateKeyPair();
        Files.createDirectories(PRIV.toAbsolutePath().getParent());
        Files.writeString(PRIV, Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()));
        Files.writeString(PUB, Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()));
        try { // owner-only on POSIX systems; ignored on Windows
            Files.setPosixFilePermissions(PRIV, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        } catch (Exception ignored) {}
    }

    public static String sign(String payload) throws Exception {
        PrivateKey k = KeyFactory.getInstance("EC").generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getDecoder().decode(Files.readString(PRIV).trim())));
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(k);
        s.update(payload.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(s.sign());
    }

    public static boolean verify(String payload, String sigB64) {
        try {
            PublicKey k = KeyFactory.getInstance("EC").generatePublic(
                    new X509EncodedKeySpec(Base64.getDecoder().decode(Files.readString(PUB).trim())));
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(k);
            s.update(payload.getBytes(StandardCharsets.UTF_8));
            return s.verify(Base64.getDecoder().decode(sigB64));
        } catch (Exception e) { return false; }
    }
}
