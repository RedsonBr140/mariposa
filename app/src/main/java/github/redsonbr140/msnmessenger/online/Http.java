package github.redsonbr140.msnmessenger.online;

import android.content.Context;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.core.StrictHostNames;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/** Small https client: verified certificates, time-outs, size limits. Blocking, so never call it on the main thread. */
public final class Http {
    public static final class Response {
        public final int status;
        public final byte[] body;
        /** The Content-Type header, or null. */
        public final String type;

        Response(int status, byte[] body, String type) { this.status = status; this.body = body; this.type = type; }

        public boolean ok() { return status == 200; }

        public String text() throws IOException { return new String(body, "UTF-8"); }
    }

    /** Return false to stop the transfer. */
    public interface Progress { boolean on(long done, long total); }

    public static final class Cancelled extends IOException {
        Cancelled() { super("Cancelled"); }
    }

    private static final int CONNECT_TIMEOUT = 15000, READ_TIMEOUT = 30000, MAX_REDIRECTS = 5;
    private static SSLSocketFactory sockets;

    private Http() { }

    /** Fails when the answer is larger than maxBytes. */
    public static Response get(Context context, String url, int maxBytes) throws IOException {
        HttpURLConnection c = connect(context, url, true);
        try { return read(c, maxBytes); } finally { c.disconnect(); }
    }

    public static Response post(Context context, String url, String contentType, byte[] body, int maxBytes) throws IOException {
        HttpURLConnection c = prepare(context, new URL(url));
        try {
            c.setDoOutput(true);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", contentType);
            c.setFixedLengthStreamingMode(body.length);
            OutputStream out = c.getOutputStream();
            out.write(body);
            out.close();
            return read(c, maxBytes);
        } finally { c.disconnect(); }
    }

    /** Copies the answer to out; `total` is -1 in progress calls when the server does not say. */
    public static void download(Context context, String url, OutputStream out, long maxBytes, Progress progress) throws IOException {
        // The Android 2.3 emulator loses bytes at the end of a long answer after which the server closes the connection.
        HttpURLConnection c = connect(context, url, false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            copy(c.getInputStream(), out, maxBytes, c.getContentLength(), progress);
        } finally { c.disconnect(); }
    }

    /** Opens a GET request, following redirects to https addresses only. */
    private static HttpURLConnection connect(Context context, String address, boolean serverCloses) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            HttpURLConnection c = prepare(context, url);
            if (!serverCloses) c.setRequestProperty("Connection", "keep-alive");
            boolean keep = false;
            try {
                int status = c.getResponseCode();
                String location = c.getHeaderField("Location");
                boolean redirect = status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
                if (!redirect || location == null) {
                    keep = true;
                    return c;
                }
                url = new URL(url, location);
            } finally { if (!keep) c.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    private static HttpURLConnection prepare(Context context, URL url) throws IOException {
        if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IOException("Not an https address");
        HttpsURLConnection c = (HttpsURLConnection) url.openConnection();
        c.setSSLSocketFactory(sockets(context));
        c.setHostnameVerifier(new StrictHostNames());
        c.setConnectTimeout(CONNECT_TIMEOUT);
        c.setReadTimeout(READ_TIMEOUT);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        // The default one names the phone.
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; Mariposa)");
        // Compressed answers make the content length useless for progress.
        c.setRequestProperty("Accept-Encoding", "identity");
        // Android 2.3 may reuse a connection that the server has already closed.
        c.setRequestProperty("Connection", "close");
        return c;
    }

    private static Response read(HttpURLConnection c, int maxBytes) throws IOException {
        int status = c.getResponseCode();
        InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in != null) copy(in, out, maxBytes, -1, null);
        return new Response(status, out.toByteArray(), c.getContentType());
    }

    private static void copy(InputStream in, OutputStream out, long maxBytes, long total, Progress progress) throws IOException {
        try {
            byte[] buffer = new byte[16384];
            long done = 0;
            for (int n; (n = in.read(buffer)) != -1; ) {
                done += n;
                if (done > maxBytes) throw new IOException("The answer is too large");
                out.write(buffer, 0, n);
                if (progress != null && !progress.on(done, total)) throw new Cancelled();
            }
        } finally { in.close(); }
    }

    private static synchronized SSLSocketFactory sockets(Context context) throws IOException {
        if (sockets == null) sockets = Tls.socketFactory(context.getResources().openRawResource(R.raw.ca_roots));
        return sockets;
    }
}
