package airline.security;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * AES-256-GCM field encryption, HMAC-SHA256 blind indexes and PBKDF2 password hashing.
 * Keys are read from environment variables (never stored in the repo or database):
 *   AIRLINE_ENC_KEY, AIRLINE_HMAC_KEY  = Base64 of 32 random bytes  (java airline.tools.Bootstrap genkeys)
 */
public final class Crypto {
    private Crypto() {}
    private static final SecureRandom RNG = new SecureRandom();
    private static final int ITERATIONS = 600_000;
    private static SecretKey encKey, macKey;

    private static SecretKey load(String env) {
        String v = System.getenv(env);
        if (v == null) throw new IllegalStateException("Environment variable " + env + " is not set.");
        byte[] k = Base64.getDecoder().decode(v.trim());
        if (k.length != 32) throw new IllegalStateException(env + " must be 32 bytes (Base64).");
        return new SecretKeySpec(k, "AES");
    }
    private static synchronized void init() {
        if (encKey == null) { encKey = load("AIRLINE_ENC_KEY"); macKey = load("AIRLINE_HMAC_KEY"); }
    }
    public static String newKey() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    /** Output = Base64(iv[12] || ciphertext+tag). A new random IV per call. */
    public static String encrypt(String plain) {
        try {
            init();
            byte[] iv = new byte[12];
            RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, encKey, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) { throw new IllegalStateException("Encryption failed", e); }
    }

    public static String decrypt(String b64) {
        try {
            init();
            byte[] in = Base64.getDecoder().decode(b64);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, encKey, new GCMParameterSpec(128, in, 0, 12));
            return new String(c.doFinal(in, 12, in.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) { throw new IllegalStateException("Decryption failed (wrong key or tampered data)", e); }
    }

    /** Deterministic HMAC-SHA256 (hex, 64 chars) used as a blind index; input is normalised. */
    public static String blindIndex(String value) {
        try {
            init();
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(macKey.getEncoded(), "HmacSHA256"));
            return HexFormat.of().formatHex(m.doFinal(value.trim().toUpperCase().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Format: pbkdf2$iterations$saltB64$hashB64 */
    public static String hashPassword(char[] pw) {
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        byte[] h = pbkdf2(pw, salt, ITERATIONS);
        return "pbkdf2$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(h);
    }

    public static boolean verifyPassword(char[] pw, String stored) {
        try {
            String[] p = stored.split("\\$");
            byte[] salt = Base64.getDecoder().decode(p[2]);
            byte[] expected = Base64.getDecoder().decode(p[3]);
            return MessageDigest.isEqual(expected, pbkdf2(pw, salt, Integer.parseInt(p[1])));
        } catch (Exception e) { return false; }
    }

    private static byte[] pbkdf2(char[] pw, byte[] salt, int iter) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pw, salt, iter, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** Password policy: 10+ chars, upper, lower, digit. Returns an error message or null if OK. */
    public static String checkPolicy(char[] pw) {
        if (pw.length < 10) return "Password must be at least 10 characters.";
        boolean u = false, l = false, d = false;
        for (char c : pw) { u |= Character.isUpperCase(c); l |= Character.isLowerCase(c); d |= Character.isDigit(c); }
        return (u && l && d) ? null : "Password needs an uppercase letter, a lowercase letter and a digit.";
    }
}
