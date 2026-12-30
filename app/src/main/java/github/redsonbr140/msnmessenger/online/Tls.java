package github.redsonbr140.msnmessenger.online;

import github.redsonbr140.msnmessenger.compat.Compat;
import github.redsonbr140.msnmessenger.tls.TlsSocketFactory;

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

/** TLS that trusts the phone's certificate authorities plus the ones shipped with the application. */
final class Tls {
    private Tls() { }

    static SSLSocketFactory socketFactory(InputStream extraRootsPem) throws IOException {
        try {
            KeyStore extra = KeyStore.getInstance(KeyStore.getDefaultType());
            extra.load(null, null);
            try {
                int i = 0;
                for (Certificate c : CertificateFactory.getInstance("X.509").generateCertificates(extraRootsPem))
                    extra.setCertificateEntry("extra" + i++, c);
            } finally { extraRootsPem.close(); }
            X509TrustManager trust = new EitherTrustManager(trustManager(null), trustManager(extra));
            // GitHub and others want TLS 1.2 with ciphers that Android has only since 5.0.
            if (!Compat.atLeast(21)) return new TlsSocketFactory(trust);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] { trust }, null);
            return new ModernSocketFactory(context.getSocketFactory());
        } catch (GeneralSecurityException e) {
            throw (IOException) new IOException("TLS is not available").initCause(e);
        }
    }

    private static X509TrustManager trustManager(KeyStore roots) throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(roots);
        for (TrustManager t : factory.getTrustManagers())
            if (t instanceof X509TrustManager) return (X509TrustManager) t;
        throw new GeneralSecurityException("No X.509 trust manager");
    }

    /** Accepts a chain that either set of roots can verify. */
    private static final class EitherTrustManager implements X509TrustManager {
        private final X509TrustManager system, extra;

        EitherTrustManager(X509TrustManager system, X509TrustManager extra) { this.system = system; this.extra = extra; }

        @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            try {
                system.checkServerTrusted(chain, authType);
            } catch (CertificateException e) {
                extra.checkServerTrusted(chain, authType);
            }
        }

        @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("Client certificates are not used");
        }

        @Override public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> all = new ArrayList<X509Certificate>(Arrays.asList(system.getAcceptedIssuers()));
            all.addAll(Arrays.asList(extra.getAcceptedIssuers()));
            return all.toArray(new X509Certificate[all.size()]);
        }
    }

    /** Android 4.1 to 4.4 support TLS 1.1 and 1.2 but leave them off; this turns on every TLS version there is, and no SSL 3. */
    private static final class ModernSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory base;

        ModernSocketFactory(SSLSocketFactory base) { this.base = base; }

        private static Socket modern(Socket socket) {
            SSLSocket ssl = (SSLSocket) socket;
            List<String> versions = new ArrayList<String>();
            for (String p : ssl.getSupportedProtocols()) if (p.startsWith("TLS")) versions.add(p);
            if (!versions.isEmpty()) ssl.setEnabledProtocols(versions.toArray(new String[versions.size()]));
            return ssl;
        }

        @Override public String[] getDefaultCipherSuites() { return base.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return base.getSupportedCipherSuites(); }
        @Override public Socket createSocket() throws IOException { return modern(base.createSocket()); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return modern(base.createSocket(s, host, port, autoClose));
        }
        @Override public Socket createSocket(String host, int port) throws IOException { return modern(base.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, InetAddress from, int fromPort) throws IOException {
            return modern(base.createSocket(host, port, from, fromPort));
        }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException { return modern(base.createSocket(host, port)); }
        @Override public Socket createSocket(InetAddress host, int port, InetAddress from, int fromPort) throws IOException {
            return modern(base.createSocket(host, port, from, fromPort));
        }
    }
}
