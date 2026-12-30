package github.redsonbr140.msnmessenger.core;

import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSession;

/** Matches a server's name against its certificate. Android 2.3's own check lets "*.example.com" stand for "a.b.example.com". */
public final class StrictHostNames implements HostnameVerifier {
    private static final int DNS_NAME = 2;

    @Override public boolean verify(String host, SSLSession session) {
        try {
            Certificate[] chain = session.getPeerCertificates();
            Collection<List<?>> names = ((X509Certificate) chain[0]).getSubjectAlternativeNames();
            if (names == null) return false;
            for (List<?> n : names) if (((Integer) n.get(0)) == DNS_NAME && matches(host, (String) n.get(1))) return true;
        } catch (SSLException e) {
            return false;
        } catch (java.security.cert.CertificateException e) {
            return false;
        }
        return false;
    }

    /** A wildcard stands for exactly one label, the first, below at least two others. */
    public static boolean matches(String host, String pattern) {
        String h = host.toLowerCase(Locale.US), p = pattern.toLowerCase(Locale.US);
        if (!p.startsWith("*.")) return h.equals(p);
        int dot = h.indexOf('.');
        return dot > 0 && p.indexOf('.', 2) > 0 && h.substring(dot).equals(p.substring(1));
    }
}
