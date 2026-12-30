package github.redsonbr140.msnmessenger.msnp;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** Verified TLS that also trusts the bundled roots, which old devices lack, and uses every TLS version the device has. */
final class Tls extends SSLSocketFactory {
    private final SSLSocketFactory inner;

    Tls(InputStream roots) {
        try {
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            int i = 0;
            for (Certificate c : CertificateFactory.getInstance("X.509").generateCertificates(roots)) store.setCertificateEntry("root" + i++, c);
            final X509TrustManager system = trustManager(null), bundled = trustManager(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] { new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException { throw new CertificateException(); }
                public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    try {
                        system.checkServerTrusted(chain, type);
                    } catch (CertificateException e) {
                        bundled.checkServerTrusted(chain, type);
                    }
                }
                public X509Certificate[] getAcceptedIssuers() { return system.getAcceptedIssuers(); }
            } }, null);
            inner = context.getSocketFactory();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            try { roots.close(); } catch (IOException ignored) { }
        }
    }

    private static X509TrustManager trustManager(KeyStore store) throws GeneralSecurityException {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(store);
        for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        throw new GeneralSecurityException("No X509TrustManager");
    }

    private static Socket enable(Socket s) {
        SSLSocket ssl = (SSLSocket) s;
        List<String> have = Arrays.asList(ssl.getSupportedProtocols()), use = new ArrayList<String>();
        for (String p : new String[] { "TLSv1", "TLSv1.1", "TLSv1.2", "TLSv1.3" }) if (have.contains(p)) use.add(p);
        ssl.setEnabledProtocols(use.toArray(new String[use.size()]));
        return s;
    }

    @Override public String[] getDefaultCipherSuites() { return inner.getDefaultCipherSuites(); }
    @Override public String[] getSupportedCipherSuites() { return inner.getSupportedCipherSuites(); }
    @Override public Socket createSocket() throws IOException { return enable(inner.createSocket()); }
    @Override public Socket createSocket(Socket s, String h, int p, boolean c) throws IOException { return enable(inner.createSocket(s, h, p, c)); }
    @Override public Socket createSocket(String h, int p) throws IOException { return enable(inner.createSocket(h, p)); }
    @Override public Socket createSocket(String h, int p, InetAddress l, int lp) throws IOException { return enable(inner.createSocket(h, p, l, lp)); }
    @Override public Socket createSocket(InetAddress h, int p) throws IOException { return enable(inner.createSocket(h, p)); }
    @Override public Socket createSocket(InetAddress h, int p, InetAddress l, int lp) throws IOException { return enable(inner.createSocket(h, p, l, lp)); }
}
