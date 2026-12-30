package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.Transfer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** A chat session with one contact. Messages wait until the contact has joined. */
final class Switchboard implements Connection.Handler, P2p.Host {
    interface Owner {
        String self();
        byte[] ownPicture();
        void onMessage(Message m);
        void onTyping(String peer);
        void onPicture(String peer, byte[] data);
        void onTransfer(Switchboard s, Transfer t);
        /** The contact could not be reached or left before these were sent. */
        void onUndelivered(List<Message> messages);
        void onClosed(Switchboard s);
        void run(Runnable longTask);
    }

    /** Body bytes per MSG; the server refuses payloads over 1664 bytes. */
    static final int MAX_BODY = 1202;
    private static final int WINDOW = 8;

    final String peer;
    final P2p p2p;
    private final Owner owner;
    private final Connection connection;
    private final String token, incomingSession;
    private final Set<String> present = new HashSet<String>();
    private final List<Message> waiting = new ArrayList<Message>();
    private final Map<Integer, Message> unconfirmed = new HashMap<Integer, Message>();
    private final List<Runnable> whenReady = new ArrayList<Runnable>();
    private final Map<String, byte[][]> chunks = new LinkedHashMap<String, byte[][]>();
    private final Set<Integer> p2pUnconfirmed = new HashSet<Integer>();
    private final Semaphore window = new Semaphore(WINDOW);
    private boolean ready, ended;
    volatile long lastUsed = System.currentTimeMillis();

    /** incomingSession is null when we are the one calling. */
    Switchboard(String address, String token, String incomingSession, String peer, Owner owner) throws IOException {
        this.owner = owner;
        this.token = token;
        this.incomingSession = incomingSession;
        this.peer = peer;
        connection = Connection.to(address, this);
        p2p = new P2p(peer, this);
    }

    void start() { connection.start(); }

    synchronized boolean isOpen() { return !ended; }
    synchronized boolean isReady() { return ready && !ended; }
    /** Nothing under way that closing would interrupt. */
    synchronized boolean isQuiet() { return ready && unconfirmed.isEmpty() && !p2p.isBusy(); }

    /** False if the session has already ended. */
    boolean send(Message m) {
        lastUsed = System.currentTimeMillis();
        synchronized (this) {
            if (ended) return false;
            if (!ready) { waiting.add(m); return true; }
        }
        transmit(m);
        return true;
    }

    /** Runs the task once the contact is there. False if the session has already ended. */
    boolean whenReady(Runnable r) {
        lastUsed = System.currentTimeMillis();
        synchronized (this) {
            if (ended) return false;
            if (!ready) { whenReady.add(r); return true; }
        }
        r.run();
        return true;
    }

    void sendTyping() {
        if (isReady()) connection.send("MSG", Mime.build("text/x-msmsgscontrol", "TypingUser: " + owner.self() + "\r\n", Codec.utf8("\r\n")), "U");
    }

    private void transmit(Message m) {
        List<byte[]> parts = m.type == Message.Type.NUDGE ? java.util.Collections.singletonList(
                Mime.build("text/x-msnmsgr-datacast", "", Codec.utf8("ID: 1\r\n\r\n"))) : textParts(m.text);
        for (byte[] p : parts) {
            synchronized (this) { unconfirmed.put(connection.send("MSG", p, "A"), m); }
        }
    }

    static List<byte[]> textParts(String text) {
        byte[] body = Codec.utf8(text.replace("\r\n", "\n").replace("\n", "\r\n"));
        String type = "text/plain; charset=UTF-8", format = "X-MMS-IM-Format: FN=Segoe%20UI; EF=; CO=0; CS=0; PF=0\r\n";
        List<byte[]> out = new ArrayList<byte[]>();
        if (body.length <= MAX_BODY) {
            out.add(Mime.build(type, format, body));
            return out;
        }
        List<byte[]> pieces = new ArrayList<byte[]>();
        for (int from = 0; from < body.length; ) {
            int to = Math.min(body.length, from + MAX_BODY);
            while (to < body.length && (body[to] & 0xC0) == 0x80) to--; // do not split a character
            pieces.add(Codec.slice(body, from, to));
            from = to;
        }
        String id = "Message-ID: " + Codec.guid() + "\r\n";
        for (int i = 0; i < pieces.size(); i++) {
            out.add(Mime.build(type, i == 0 ? format + id + "Chunks: " + pieces.size() + "\r\n" : id + "Chunk: " + i + "\r\n", pieces.get(i)));
        }
        return out;
    }

    /** The user closed the chat. Running transfers are cancelled. */
    void close() {
        connection.sendBare("OUT");
        connection.close();
        finish();
    }

    private void finish() {
        List<Message> lost;
        synchronized (this) {
            if (ended) return;
            ended = true;
            lost = new ArrayList<Message>(waiting);
            for (Message m : unconfirmed.values()) if (!lost.contains(m)) lost.add(m);
            waiting.clear();
            unconfirmed.clear();
            whenReady.clear();
        }
        window.release(1000); // wake senders, which then notice the end
        p2p.closeAll();
        if (!lost.isEmpty()) owner.onUndelivered(lost);
        owner.onClosed(this);
    }

    // --- Connection ----------------------------------------------------------------------------------------------

    @Override public void onConnected() {
        if (incomingSession == null) connection.send("USR", owner.self(), token);
        else connection.send("ANS", owner.self(), token, incomingSession);
    }

    @Override public void onLost(IOException cause) { finish(); }

    @Override public void onCommand(String[] a, byte[] payload) throws Exception {
        String c = a[0];
        if (c.equals("USR")) {
            connection.send("CAL", peer);
        } else if (c.equals("IRO")) {
            joined(a[4]);
        } else if (c.equals("JOI")) {
            joined(a[1]);
        } else if (c.equals("BYE")) {
            boolean empty;
            synchronized (this) { present.remove(address(a[1])); empty = present.isEmpty(); }
            if (empty) close();
        } else if (c.equals("MSG")) {
            receive(address(a[1]), payload);
        } else if (c.equals("ACK") || c.equals("NAK")) {
            confirm(Integer.parseInt(a[1]), c.equals("ACK"));
        } else if (c.matches("\\d{3}")) {
            // Errors here mean the call failed (217: not online), or a message was refused.
            if (!isReady()) close();
            else if (a.length > 1) confirm(Integer.parseInt(a[1]), false);
        }
    }

    /** Newer clients appear as "address;{device}". */
    private static String address(String s) { return s.split(";")[0].toLowerCase(Locale.US); }

    private void joined(String who) {
        List<Message> messages;
        List<Runnable> tasks;
        synchronized (this) {
            String address = address(who);
            if (address.equals(owner.self())) return;
            present.add(address);
            ready = true;
            messages = new ArrayList<Message>(waiting);
            tasks = new ArrayList<Runnable>(whenReady);
            waiting.clear();
            whenReady.clear();
        }
        for (Message m : messages) transmit(m);
        for (Runnable r : tasks) r.run();
    }

    private void confirm(int id, boolean ok) {
        Message failed = null;
        synchronized (this) {
            if (p2pUnconfirmed.remove(id)) { window.release(); return; }
            Message m = unconfirmed.remove(id);
            if (!ok && m != null) {
                failed = m;
                unconfirmed.values().removeAll(java.util.Collections.singleton(m));
            }
        }
        if (failed != null) owner.onUndelivered(java.util.Collections.singletonList(failed));
    }

    private void receive(String from, byte[] raw) throws IOException {
        lastUsed = System.currentTimeMillis();
        Mime m = new Mime(raw);
        String type = m.type();
        if (type.equals("application/x-msnmsgrp2p")) {
            if (from.equals(peer) && address(m.get("P2P-Dest")).equals(owner.self())) p2p.receive(m.body);
        } else if (type.equals("text/x-msmsgscontrol")) {
            if (m.get("TypingUser").length() > 0) owner.onTyping(peer);
        } else if (type.equals("text/x-msnmsgr-datacast")) {
            if (m.text().trim().matches("(?s)ID:\\s*1(\\s.*)?")) deliver(from, Message.Type.NUDGE, "");
        } else if (type.equals("text/plain") || m.get("Message-ID").length() > 0) {
            String text = m.get("Chunks").length() + m.get("Chunk").length() == 0 ? m.text() : assemble(m);
            if (text != null) deliver(from, Message.Type.TEXT, text.replace("\r\n", "\n").replace('\r', '\n'));
        }
    }

    /** The whole text once every part has arrived, otherwise null. */
    private String assemble(Mime m) {
        String id = m.get("Message-ID");
        try {
            byte[][] parts = chunks.get(id);
            int index = 0;
            if (m.get("Chunks").length() > 0) {
                int count = Integer.parseInt(m.get("Chunks"));
                if (count < 1 || count > 64 || chunks.size() > 16) return null;
                chunks.put(id, parts = new byte[count][]);
            } else {
                index = Integer.parseInt(m.get("Chunk"));
            }
            if (parts == null || index < 0 || index >= parts.length) return null;
            parts[index] = m.body;
            for (byte[] p : parts) if (p == null) return null;
            chunks.remove(id);
            return Codec.utf8(Codec.join(parts));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void deliver(String from, Message.Type type, String text) {
        Message m = new Message();
        m.type = type;
        m.peer = peer;
        m.sender = from;
        m.incoming = true;
        m.text = text;
        owner.onMessage(m);
    }

    // --- P2p.Host ------------------------------------------------------------------------------------------------

    @Override public String self() { return owner.self(); }

    @Override public void sendP2p(byte[] packet) throws IOException {
        // Replies are sent from the reader thread, which must not wait for confirmations it has to read itself.
        boolean wait = !Thread.currentThread().getName().equals("msnp-read");
        try {
            if (wait && !window.tryAcquire(60, TimeUnit.SECONDS)) throw new IOException("Timed out");
        } catch (InterruptedException e) {
            throw new IOException("Interrupted");
        }
        lastUsed = System.currentTimeMillis();
        synchronized (this) {
            if (ended) throw new IOException("The chat has ended");
            int id = connection.send("MSG", Mime.build("application/x-msnmsgrp2p", "P2P-Dest: " + peer + "\r\n", packet), "D");
            if (wait) p2pUnconfirmed.add(id);
        }
    }

    @Override public byte[] ownPicture() { return owner.ownPicture(); }
    @Override public void onPicture(byte[] data) { owner.onPicture(peer, data); }
    @Override public void onTransfer(Transfer t) { owner.onTransfer(this, t); }
    @Override public void run(Runnable r) { owner.run(r); }
}
