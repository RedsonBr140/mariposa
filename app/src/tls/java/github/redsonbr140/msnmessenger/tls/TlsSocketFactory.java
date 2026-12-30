package github.redsonbr140.msnmessenger.tls;

import org.bouncycastle.tls.Certificate;
import org.bouncycastle.tls.CertificateRequest;
import org.bouncycastle.tls.AlertDescription;
import org.bouncycastle.tls.CipherSuite;
import org.bouncycastle.tls.DefaultTlsClient;
import org.bouncycastle.tls.NameType;
import org.bouncycastle.tls.NamedGroup;
import org.bouncycastle.tls.ProtocolVersion;
import org.bouncycastle.tls.ServerName;
import org.bouncycastle.tls.TlsAuthentication;
import org.bouncycastle.tls.TlsClientProtocol;
import org.bouncycastle.tls.TlsCredentials;
import org.bouncycastle.tls.TlsFatalAlert;
import org.bouncycastle.tls.TlsServerCertificate;
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Vector;

import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.X509TrustManager;

/**
 * TLS 1.2 by Bouncy Castle, for Android before 5.0, which lacks it or the ciphers that servers want today. The certificate chain
 * is checked by the trust manager given here; the caller must check the host name, as HttpsURLConnection does.
 * build.sh shrinks and renames this together with the parts of Bouncy Castle it uses, because Android 2.3 contains an old copy.
 */
public final class TlsSocketFactory extends SSLSocketFactory {
    private static final int[] RSA = {
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256, CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
        CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256, CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA, CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA
    }, RSA_AND_ECDSA = {
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256, CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384, CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
        CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256, CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
        CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA256, CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA, CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_CBC_SHA
    };
    /** Android 2.3 cannot check ECDSA certificates, so it must not ask for them: many servers have an RSA one too. */
    private static final int[] SUITES = canCheckEcdsa() ? RSA_AND_ECDSA : RSA;

    private static boolean canCheckEcdsa() {
        try {
            KeyFactory.getInstance("EC");
            Signature.getInstance("SHA384withECDSA");
            return true;
        } catch (NoSuchAlgorithmException e) {
            return false;
        }
    }

    private final X509TrustManager trust;

    public TlsSocketFactory(X509TrustManager trust) { this.trust = trust; }

    @Override public String[] getDefaultCipherSuites() { return new String[0]; }
    @Override public String[] getSupportedCipherSuites() { return new String[0]; }
    @Override public Socket createSocket() { return new TlsSocket(new Socket(), null, true, trust); }
    @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) { return new TlsSocket(s, host, autoClose, trust); }
    @Override public Socket createSocket(String host, int port) throws IOException { return new TlsSocket(new Socket(host, port), host, true, trust); }
    @Override public Socket createSocket(String host, int port, InetAddress from, int fromPort) throws IOException {
        return new TlsSocket(new Socket(host, port, from, fromPort), host, true, trust);
    }
    @Override public Socket createSocket(InetAddress host, int port) throws IOException { return new TlsSocket(new Socket(host, port), null, true, trust); }
    @Override public Socket createSocket(InetAddress host, int port, InetAddress from, int fromPort) throws IOException {
        return new TlsSocket(new Socket(host, port, from, fromPort), null, true, trust);
    }

    /** The kernel's random numbers: Android's own generator could start without a proper seed before 4.4. */
    private static final class SystemRandom extends SecureRandom {
        @Override public void nextBytes(byte[] bytes) {
            try {
                DataInputStream in = new DataInputStream(new FileInputStream("/dev/urandom"));
                try { in.readFully(bytes); } finally { in.close(); }
            } catch (IOException e) { throw new IllegalStateException("No random numbers", e); }
        }

        @Override public byte[] generateSeed(int count) {
            byte[] seed = new byte[count];
            nextBytes(seed);
            return seed;
        }
    }

    private static final class TlsSocket extends SSLSocket {
        private final Socket socket;
        private final String host;
        private final boolean autoClose;
        private final X509TrustManager trust;
        private TlsClientProtocol tls;
        private X509Certificate[] chain;
        private boolean ready, closed;

        TlsSocket(Socket socket, String host, boolean autoClose, X509TrustManager trust) {
            this.socket = socket; this.host = host; this.autoClose = autoClose; this.trust = trust;
        }

        @Override public synchronized void startHandshake() throws IOException {
            if (ready) return;
            if (tls != null) throw new SSLException("The handshake has failed");
            tls = new TlsClientProtocol(socket.getInputStream(), socket.getOutputStream());
            try {
                tls.connect(new Client());
            } catch (IOException e) {
                throw e instanceof SSLException ? e : (IOException) new SSLException(String.valueOf(e.getMessage())).initCause(e);
            }
            if (chain == null) throw new SSLPeerUnverifiedException("No certificate");
            ready = true;
        }

        private final class Client extends DefaultTlsClient {
            Client() { super(new BcTlsCrypto(new SystemRandom())); }

            @Override protected ProtocolVersion[] getSupportedVersions() { return ProtocolVersion.TLSv12.only(); }
            @Override protected int[] getSupportedCipherSuites() { return SUITES.clone(); }

            @Override @SuppressWarnings({ "rawtypes", "unchecked" }) protected Vector getSupportedGroups(Vector roles) {
                Vector groups = new Vector();
                groups.add(NamedGroup.secp256r1);
                groups.add(NamedGroup.x25519);
                groups.add(NamedGroup.secp384r1);
                return groups;
            }

            @Override @SuppressWarnings({ "rawtypes", "unchecked" }) protected Vector getSNIServerNames() {
                if (host == null) return null;
                try { return new Vector(Collections.singletonList(new ServerName(NameType.host_name, host.getBytes("US-ASCII")))); }
                catch (java.io.UnsupportedEncodingException e) { throw new IllegalStateException(e); }
            }

            @Override public TlsAuthentication getAuthentication() {
                return new TlsAuthentication() {
                    @Override public void notifyServerCertificate(TlsServerCertificate server) throws IOException { check(server.getCertificate()); }
                    @Override public TlsCredentials getClientCredentials(CertificateRequest request) { return null; }
                };
            }
        }

        private void check(Certificate sent) throws IOException {
            if (sent == null || sent.isEmpty()) throw new TlsFatalAlert(AlertDescription.bad_certificate);
            try {
                CertificateFactory factory = CertificateFactory.getInstance("X.509");
                X509Certificate[] certificates = new X509Certificate[sent.getLength()];
                for (int i = 0; i < certificates.length; i++)
                    certificates[i] = (X509Certificate) factory.generateCertificate(new ByteArrayInputStream(sent.getCertificateAt(i).getEncoded()));
                certificates[0].checkValidity();
                trust.checkServerTrusted(certificates, "RSA".equals(certificates[0].getPublicKey().getAlgorithm()) ? "ECDHE_RSA" : "ECDHE_ECDSA");
                chain = certificates;
            } catch (CertificateException e) {
                throw new TlsFatalAlert(AlertDescription.certificate_unknown, e);
            } catch (RuntimeException e) {   // some trust managers fail this way
                throw new TlsFatalAlert(AlertDescription.certificate_unknown, e);
            }
        }

        @Override public InputStream getInputStream() throws IOException { startHandshake(); return tls.getInputStream(); }
        @Override public OutputStream getOutputStream() throws IOException { startHandshake(); return tls.getOutputStream(); }

        @Override public void close() throws IOException {
            // Not synchronized: closing must be able to interrupt a handshake.
            if (closed) return;
            closed = true;
            try { if (ready) tls.close(); } catch (IOException e) { /* the connection had already gone */ }
            finally { if (autoClose) socket.close(); }
        }

        @Override public SSLSession getSession() { return new Session(); }

        private final class Session implements SSLSession {
            private final long created = System.currentTimeMillis();

            @Override public java.security.cert.Certificate[] getPeerCertificates() throws SSLPeerUnverifiedException {
                if (!ready) throw new SSLPeerUnverifiedException("Not connected");
                return chain.clone();
            }
            @Override public Principal getPeerPrincipal() throws SSLPeerUnverifiedException {
                if (!ready) throw new SSLPeerUnverifiedException("Not connected");
                return chain[0].getSubjectX500Principal();
            }
            @Override public javax.security.cert.X509Certificate[] getPeerCertificateChain() throws SSLPeerUnverifiedException {
                throw new SSLPeerUnverifiedException("Use getPeerCertificates");
            }
            @Override public String getProtocol() { return ready ? "TLSv1.2" : "NONE"; }
            @Override public String getCipherSuite() { return ready ? "TLS_ECDHE" : "SSL_NULL_WITH_NULL_NULL"; }
            @Override public String getPeerHost() { return host; }
            @Override public int getPeerPort() { return socket.getPort(); }
            @Override public boolean isValid() { return ready && !closed; }
            @Override public byte[] getId() { return new byte[0]; }
            @Override public SSLSessionContext getSessionContext() { return null; }
            @Override public long getCreationTime() { return created; }
            @Override public long getLastAccessedTime() { return created; }
            @Override public void invalidate() { }
            @Override public void putValue(String name, Object value) { }
            @Override public Object getValue(String name) { return null; }
            @Override public void removeValue(String name) { }
            @Override public String[] getValueNames() { return new String[0]; }
            @Override public java.security.cert.Certificate[] getLocalCertificates() { return null; }
            @Override public Principal getLocalPrincipal() { return null; }
            @Override public int getPacketBufferSize() { return 16 * 1024 + 2048; }
            @Override public int getApplicationBufferSize() { return 16 * 1024; }
        }

        // There is nothing to choose: it is TLS 1.2 with the ciphers above.
        @Override public String[] getSupportedCipherSuites() { return new String[0]; }
        @Override public String[] getEnabledCipherSuites() { return new String[0]; }
        @Override public void setEnabledCipherSuites(String[] suites) { }
        @Override public String[] getSupportedProtocols() { return new String[] { "TLSv1.2" }; }
        @Override public String[] getEnabledProtocols() { return getSupportedProtocols(); }
        @Override public void setEnabledProtocols(String[] protocols) { }
        @Override public void addHandshakeCompletedListener(HandshakeCompletedListener listener) { }
        @Override public void removeHandshakeCompletedListener(HandshakeCompletedListener listener) { }
        @Override public void setUseClientMode(boolean client) { if (!client) throw new IllegalArgumentException("Client only"); }
        @Override public boolean getUseClientMode() { return true; }
        @Override public void setNeedClientAuth(boolean need) { }
        @Override public boolean getNeedClientAuth() { return false; }
        @Override public void setWantClientAuth(boolean want) { }
        @Override public boolean getWantClientAuth() { return false; }
        @Override public void setEnableSessionCreation(boolean flag) { }
        @Override public boolean getEnableSessionCreation() { return true; }

        @Override public void connect(SocketAddress address) throws IOException { socket.connect(address); }
        @Override public void connect(SocketAddress address, int timeout) throws IOException { socket.connect(address, timeout); }
        @Override public void bind(SocketAddress address) throws IOException { socket.bind(address); }
        @Override public InetAddress getInetAddress() { return socket.getInetAddress(); }
        @Override public InetAddress getLocalAddress() { return socket.getLocalAddress(); }
        @Override public int getPort() { return socket.getPort(); }
        @Override public int getLocalPort() { return socket.getLocalPort(); }
        @Override public SocketAddress getRemoteSocketAddress() { return socket.getRemoteSocketAddress(); }
        @Override public SocketAddress getLocalSocketAddress() { return socket.getLocalSocketAddress(); }
        @Override public void setSoTimeout(int timeout) throws SocketException { socket.setSoTimeout(timeout); }
        @Override public int getSoTimeout() throws SocketException { return socket.getSoTimeout(); }
        @Override public void setTcpNoDelay(boolean on) throws SocketException { socket.setTcpNoDelay(on); }
        @Override public boolean getTcpNoDelay() throws SocketException { return socket.getTcpNoDelay(); }
        @Override public void setKeepAlive(boolean on) throws SocketException { socket.setKeepAlive(on); }
        @Override public boolean isConnected() { return socket.isConnected(); }
        @Override public boolean isBound() { return socket.isBound(); }
        @Override public boolean isClosed() { return closed || socket.isClosed(); }
        @Override public boolean isInputShutdown() { return socket.isInputShutdown(); }
        @Override public boolean isOutputShutdown() { return socket.isOutputShutdown(); }
        @Override public void shutdownInput() throws IOException { throw new UnsupportedOperationException(); }
        @Override public void shutdownOutput() throws IOException { throw new UnsupportedOperationException(); }
        @Override public String toString() { return "TlsSocket[" + host + "]"; }
    }
}
