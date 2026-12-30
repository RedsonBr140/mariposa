package github.redsonbr140.msnmessenger.msnp;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;

/** One MSNP socket: a reader thread that parses commands and a writer thread that drains a queue. */
final class Connection {
    interface Handler {
        void onConnected();
        /** payload is null for commands without one. */
        void onCommand(String[] args, byte[] payload) throws Exception;
        /** Called exactly once, unless close() was called first. */
        void onLost(IOException cause);
    }

    private static final int MAX_PAYLOAD = 10 * 1024 * 1024, CONNECT_TIMEOUT = 20000;
    private static final byte[] END = new byte[0];
    private static final Set<String> PAYLOAD = new HashSet<String>(Arrays.asList(
            "MSG", "UBX", "NOT", "GCF", "ADL", "RML", "UBN", "UBM", "IPG", "FQY"));

    private final String host;
    private final int port;
    private final Handler handler;
    private final LinkedBlockingQueue<byte[]> out = new LinkedBlockingQueue<byte[]>();
    private final Socket socket = new Socket();
    private volatile boolean closed;
    private int nextId = 1;
    volatile long lastReceived = System.currentTimeMillis();

    Connection(String host, int port, Handler handler) { this.host = host; this.port = port; this.handler = handler; }

    static Connection to(String address, Handler handler) throws IOException {
        int colon = address.lastIndexOf(':');
        try {
            return new Connection(address.substring(0, colon), Integer.parseInt(address.substring(colon + 1)), handler);
        } catch (RuntimeException e) {
            throw new IOException("Bad server address");
        }
    }

    void start() {
        thread("msnp-read", new Runnable() { public void run() { read(); } });
    }

    private static void thread(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }

    /** Queues "CMD id args" and returns the transaction id. Arguments must already be encoded. */
    synchronized int send(String command, String... args) { return send(command, null, args); }

    synchronized int send(String command, byte[] payload, String... args) {
        int id = nextId++;
        StringBuilder line = new StringBuilder(command).append(' ').append(id);
        for (String a : args) line.append(' ').append(a);
        if (payload != null) line.append(' ').append(payload.length);
        byte[] head = Codec.utf8(line.append("\r\n").toString());
        out.add(payload == null ? head : Codec.join(head, payload));
        return id;
    }

    /** For PNG and OUT, which carry no transaction id. */
    void sendBare(String command) { out.add(Codec.utf8(command + "\r\n")); }

    boolean isClosed() { return closed; }

    void close() {
        closed = true;
        out.add(END);
        // Let the writer flush what is queued (such as OUT); it then closes the socket.
    }

    private void fail(IOException e) {
        boolean report;
        synchronized (this) { report = !closed; closed = true; }
        out.add(END);
        try { socket.close(); } catch (IOException ignored) { }
        if (report) handler.onLost(e);
    }

    private void write() {
        try {
            OutputStream o = socket.getOutputStream();
            for (byte[] b = out.take(); b != END; b = out.take()) { o.write(b); o.flush(); }
            socket.close();
        } catch (IOException e) {
            fail(e);
        } catch (InterruptedException e) {
            fail(new IOException("Interrupted"));
        }
    }

    private void read() {
        try {
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
            thread("msnp-write", new Runnable() { public void run() { write(); } });
            handler.onConnected();
            InputStream in = new BufferedInputStream(socket.getInputStream(), 8192);
            while (!closed) {
                String line = readLine(in);
                if (line.length() == 0) continue;
                String[] args = line.split(" ");
                byte[] payload = null;
                int size = payloadSize(args);
                if (size >= 0) {
                    if (size > MAX_PAYLOAD) throw new IOException("Payload too large");
                    payload = new byte[size];
                    for (int n = 0; n < size; ) {
                        int r = in.read(payload, n, size - n);
                        if (r < 0) throw new EOFException("Connection closed");
                        n += r;
                    }
                }
                lastReceived = System.currentTimeMillis();
                if (closed) break;
                try {
                    handler.onCommand(args, payload);
                } catch (Exception e) {
                    // One malformed command must not take the session down.
                    Log.warn("Error handling " + args[0], e);
                }
            }
        } catch (IOException e) {
            fail(e);
        } catch (RuntimeException e) {
            fail(new IOException("Connection error: " + e.getClass().getSimpleName()));
        }
    }

    private static int payloadSize(String[] args) {
        if (!PAYLOAD.contains(args[0]) && !(args[0].matches("\\d{3}") && args.length > 2)) return -1;
        try {
            return Integer.parseInt(args[args.length - 1]);
        } catch (NumberFormatException e) {
            return -1; // such as "ADL 5 OK"
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(128);
        for (int c = in.read(); c != '\n'; c = in.read()) {
            if (c < 0) throw new EOFException("Connection closed");
            if (b.size() > 65536) throw new IOException("Line too long");
            if (c != '\r') b.write(c);
        }
        return Codec.utf8(b.toByteArray());
    }
}
