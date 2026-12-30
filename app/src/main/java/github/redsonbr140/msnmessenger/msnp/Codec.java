package github.redsonbr140.msnmessenger.msnp;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Text and byte encodings used across the protocol. */
final class Codec {
    static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    private Codec() { }

    static byte[] utf8(String s) { return s.getBytes(UTF8); }
    static String utf8(byte[] b) { return new String(b, UTF8); }

    static String base64(byte[] in) {
        StringBuilder out = new StringBuilder((in.length + 2) / 3 * 4);
        for (int i = 0; i < in.length; i += 3) {
            int left = in.length - i;
            int v = (in[i] & 255) << 16 | (left > 1 ? (in[i + 1] & 255) << 8 : 0) | (left > 2 ? in[i + 2] & 255 : 0);
            out.append(B64.charAt(v >> 18)).append(B64.charAt(v >> 12 & 63))
                    .append(left > 1 ? B64.charAt(v >> 6 & 63) : '=').append(left > 2 ? B64.charAt(v & 63) : '=');
        }
        return out.toString();
    }

    /** Ignores white space and stops at padding. */
    static byte[] unbase64(String s) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(s.length() * 3 / 4);
        int bits = 0, value = 0;
        for (int i = 0; i < s.length() && s.charAt(i) != '='; i++) {
            int d = B64.indexOf(s.charAt(i));
            if (d < 0) continue;
            value = value << 6 | d;
            bits += 6;
            if (bits >= 8) { bits -= 8; out.write(value >> bits); value &= (1 << bits) - 1; }
        }
        return out.toByteArray();
    }

    /** Percent-encodes everything but unreserved characters. */
    static String quote(String s) {
        StringBuilder out = new StringBuilder();
        for (byte b : utf8(s)) {
            char c = (char) (b & 255);
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-_.~".indexOf(c) >= 0) out.append(c);
            else out.append('%').append(String.format("%02X", (int) c));
        }
        return out.toString();
    }

    static String unquote(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e);
        } catch (IllegalArgumentException e) {
            return s; // a stray percent sign: show the text as it came
        }
    }

    static String xml(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': out.append("&amp;"); break;
                case '<': out.append("&lt;"); break;
                case '>': out.append("&gt;"); break;
                case '"': out.append("&quot;"); break;
                case '\'': out.append("&apos;"); break;
                default: if (c >= 32 || c == '\t' || c == '\n' || c == '\r') out.append(c);
            }
        }
        return out.toString();
    }

    static byte[] digest(String algorithm, byte[] data) {
        try {
            return MessageDigest.getInstance(algorithm).digest(data);
        } catch (GeneralSecurityException e) {
            throw new AssertionError(e);
        }
    }

    static byte[] hmacSha1(byte[] key, byte[]... parts) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            for (byte[] p : parts) mac.update(p);
            return mac.doFinal();
        } catch (GeneralSecurityException e) {
            throw new AssertionError(e);
        }
    }

    static byte[] join(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n];
        n = 0;
        for (byte[] p : parts) { System.arraycopy(p, 0, out, n, p.length); n += p.length; }
        return out;
    }

    static byte[] slice(byte[] b, int from, int to) {
        byte[] out = new byte[to - from];
        System.arraycopy(b, from, out, 0, out.length);
        return out;
    }

    static String guid() { return "{" + java.util.UUID.randomUUID().toString().toUpperCase(java.util.Locale.US) + "}"; }
}
