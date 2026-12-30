package github.redsonbr140.msnmessenger.msnp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** The two proofs MSNP15 asks for: the single sign-on response and the client challenge. */
final class Auth {
    static final String PRODUCT_ID = "PROD0119GSJUC$18", PRODUCT_KEY = "ILTXC!4IXB5FB*PX", CLIENT_VERSION = "8.5.1302";
    private static final long M = 0x7FFFFFFFL;

    private Auth() { }

    static String ssoResponse(String binarySecret, String nonce) {
        byte[] iv = new byte[8];
        new SecureRandom().nextBytes(iv);
        return ssoResponse(binarySecret, nonce, iv);
    }

    static String ssoResponse(String binarySecret, String nonce, byte[] iv) {
        byte[] secret = Codec.unbase64(binarySecret), data = Codec.utf8(nonce);
        byte[] hash = Codec.hmacSha1(deriveKey(secret, "WS-SecureConversationSESSION KEY HASH"), data);
        int pad = 8 - data.length % 8;
        byte[] padding = new byte[pad];
        java.util.Arrays.fill(padding, (byte) pad);
        byte[] cipherText;
        try {
            Cipher c = Cipher.getInstance("DESede/CBC/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(deriveKey(secret, "WS-SecureConversationSESSION KEY ENCRYPTION"), "DESede"),
                    new IvParameterSpec(iv));
            cipherText = c.doFinal(Codec.join(data, padding));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        ByteBuffer header = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN);
        // header size, CBC, 3DES, SHA-1, IV length, hash length, cipher length
        header.putInt(28).putInt(1).putInt(0x6603).putInt(0x8004).putInt(iv.length).putInt(hash.length).putInt(cipherText.length);
        return Codec.base64(Codec.join(header.array(), iv, hash, cipherText));
    }

    private static byte[] deriveKey(byte[] secret, String label) {
        byte[] l = Codec.utf8(label);
        byte[] h1 = Codec.hmacSha1(secret, l), h2 = Codec.hmacSha1(secret, h1, l);
        byte[] h3 = Codec.hmacSha1(secret, h1), h4 = Codec.hmacSha1(secret, h3, l);
        return Codec.join(h2, Codec.slice(h4, 0, 4));
    }

    static String challenge(String challenge) { return challenge(challenge, PRODUCT_ID, PRODUCT_KEY); }

    static String challenge(String challenge, String id, String key) {
        ByteBuffer md5 = ByteBuffer.wrap(Codec.digest("MD5", Codec.utf8(challenge + key))).order(ByteOrder.LITTLE_ENDIAN);
        long[] k = new long[4];
        for (int i = 0; i < 4; i++) k[i] = md5.getInt(i * 4) & M;
        StringBuilder text = new StringBuilder(challenge + id);
        while (text.length() % 8 != 0) text.append('0');
        ByteBuffer words = ByteBuffer.wrap(Codec.utf8(text.toString())).order(ByteOrder.LITTLE_ENDIAN);
        long high = 0, low = 0;
        while (words.hasRemaining()) {
            long t = (words.getInt() & 0xFFFFFFFFL) * 0x0E79A9C1L % M + high;
            t = (t * k[0] + k[1]) % M;
            high = ((words.getInt() & 0xFFFFFFFFL) + t) % M;
            high = (high * k[2] + k[3]) % M;
            low += high + t;
        }
        ByteBuffer mask = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        mask.putInt((int) ((high + k[1]) % M)).putInt((int) ((low + k[3]) % M));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 16; i++) out.append(String.format("%02x", (md5.get(i) ^ mask.get(i % 8)) & 255));
        return out.toString();
    }
}
