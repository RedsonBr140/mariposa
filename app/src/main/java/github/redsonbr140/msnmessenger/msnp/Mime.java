package github.redsonbr140.msnmessenger.msnp;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** A block of "Name: value" headers followed by a body, as carried by MSG and MSNSLP. */
final class Mime {
    private final Map<String, String> headers = new LinkedHashMap<String, String>();
    final byte[] body;

    Mime(byte[] raw) {
        int end = indexOfBlankLine(raw);
        String head = Codec.utf8(end < 0 ? raw : Codec.slice(raw, 0, end));
        body = end < 0 ? new byte[0] : Codec.slice(raw, end + 4, raw.length);
        for (String line : head.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) headers.put(line.substring(0, colon).trim().toLowerCase(Locale.US), line.substring(colon + 1).trim());
        }
    }

    String get(String name) {
        String v = headers.get(name.toLowerCase(Locale.US));
        return v == null ? "" : v;
    }

    String type() { return get("Content-Type").split(";")[0].trim().toLowerCase(Locale.US); }

    String text() { return Codec.utf8(body); }

    static byte[] build(String contentType, String extraHeaders, byte[] body) {
        return Codec.join(Codec.utf8("MIME-Version: 1.0\r\nContent-Type: " + contentType + "\r\n" + extraHeaders + "\r\n"), body);
    }

    private static int indexOfBlankLine(byte[] b) {
        for (int i = 0; i + 3 < b.length; i++) if (b[i] == 13 && b[i + 1] == 10 && b[i + 2] == 13 && b[i + 3] == 10) return i;
        return -1;
    }
}
