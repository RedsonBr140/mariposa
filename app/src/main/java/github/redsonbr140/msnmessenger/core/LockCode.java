package github.redsonbr140.msnmessenger.core;

import java.io.UnsupportedEncodingException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** The app lock's password as it is stored, "iterations:salt:hash", and how long to wait after wrong attempts. */
public final class LockCode {
    public static final int MIN_LENGTH = 4;
    /** Coming back within this time needs no password. */
    public static final long GRACE = 60 * 1000;
    static final int MIN_ITERATIONS = 2000, MAX_ITERATIONS = 200000;
    private static final int SAMPLE = 1000, TARGET_MILLIS = 400, SALT_BYTES = 16, HASH_BITS = 160;
    /** Seconds to wait after that many wrong attempts in a row; the last one repeats. */
    private static final int[] WAIT = { 0, 0, 0, 5, 15, 30, 60, 300 };

    private LockCode() { }

    /** Slow on purpose. The work is measured on this phone, so that checking takes about as long on an old one as on a new one. */
    public static String create(String password) {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        long start = System.nanoTime();
        derive(secret(password), salt, SAMPLE);
        return create(password, salt, iterations((System.nanoTime() - start) / 1000000));
    }

    public static String create(String password, byte[] salt, int iterations) {
        return iterations + ":" + hex(salt) + ":" + hex(derive(secret(password), salt, iterations));
    }

    public static int iterations(long sampleMillis) {
        return (int) Math.max(MIN_ITERATIONS, Math.min(MAX_ITERATIONS, (long) SAMPLE * TARGET_MILLIS / Math.max(1, sampleMillis)));
    }

    /** False also for a stored value that is damaged. */
    public static boolean matches(String password, String stored) {
        String[] parts = stored == null ? new String[0] : stored.split(":");
        if (parts.length != 3) return false;
        try {
            int iterations = Integer.parseInt(parts[0]);
            if (iterations < 1 || iterations > MAX_ITERATIONS || parts[2].length() != HASH_BITS / 4) return false;
            return same(derive(secret(password), unhex(parts[1]), iterations), unhex(parts[2]));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** PBKDF2 with HMAC-SHA1, the only kind Android 2.3 has. */
    public static byte[] derive(char[] secret, byte[] salt, int iterations) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(new PBEKeySpec(secret, salt, iterations, HASH_BITS)).getEncoded();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    /** Before 4.4 Android used only the lower half of each character; as hexadecimal digits no password is weakened or changes its hash with an update. */
    private static char[] secret(String password) {
        try {
            return hex(Normalizer.normalize(password, Normalizer.Form.NFC).getBytes("UTF-8")).toCharArray();
        } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }

    /**
     * Milliseconds until the next attempt is allowed. The times count from when the phone started, so the clock in the phone's
     * settings has no effect; an attempt that seems to lie in the future was made before a restart, and the wait begins again.
     */
    public static long waitAfter(int failures, long failedAt, long now) {
        long wait = WAIT[Math.max(0, Math.min(failures, WAIT.length - 1))] * 1000L;
        return now < failedAt ? wait : Math.max(0, wait - (now - failedAt));
    }

    /** leftAt: when the last screen was left, or 0 while one is in front. */
    public static boolean expired(long leftAt, long now) { return leftAt != 0 && (now < leftAt || now - leftAt > GRACE); }

    /** Takes the same time wherever the difference is; Android 2.3's MessageDigest.isEqual does not. */
    private static boolean same(byte[] a, byte[] b) {
        int difference = a.length ^ b.length;
        for (int i = 0; i < Math.min(a.length, b.length); i++) difference |= a[i] ^ b[i];
        return difference == 0;
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
        return s.toString();
    }

    private static byte[] unhex(String s) {
        if (s.length() == 0 || s.length() % 2 != 0) throw new IllegalArgumentException();
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
}
