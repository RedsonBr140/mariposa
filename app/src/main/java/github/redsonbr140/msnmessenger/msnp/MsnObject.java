package github.redsonbr140.msnmessenger.msnp;

import org.w3c.dom.Element;

import java.io.IOException;

/** Description of a shared image, advertised in presence and requested over P2P. */
final class MsnObject {
    static final int DISPLAY_PICTURE = 3;
    final String xml, sha1d;
    final int size;

    private MsnObject(String xml, String sha1d, int size) { this.xml = xml; this.sha1d = sha1d; this.size = size; }

    static MsnObject create(String creator, byte[] data) {
        String sha1d = Codec.base64(Codec.digest("SHA-1", data));
        String c = Codec.xml(creator);
        String fields = "Creator" + creator + "Size" + data.length + "Type3Locationpic.datFriendlyAAA=SHA1D" + sha1d;
        String xml = "<msnobj Creator=\"" + c + "\" Size=\"" + data.length + "\" Type=\"3\" Location=\"pic.dat\" Friendly=\"AAA=\" SHA1D=\""
                + sha1d + "\" SHA1C=\"" + Codec.base64(Codec.digest("SHA-1", Codec.utf8(fields))) + "\"/>";
        return new MsnObject(xml, sha1d, data.length);
    }

    /** Null if there is no usable object, such as the empty one the server sends for "no picture". */
    static MsnObject parse(String xml) {
        try {
            if (xml == null || xml.trim().length() == 0) return null;
            Element e = Xml.parse(xml.replace("\0", ""));
            String sha = e.getAttribute("SHA1D");
            return sha.length() == 0 ? null : new MsnObject(xml, sha, Integer.parseInt(e.getAttribute("Size")));
        } catch (IOException e) {
            return null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    boolean matches(byte[] data) { return Codec.base64(Codec.digest("SHA-1", data)).equals(sha1d); }
}
