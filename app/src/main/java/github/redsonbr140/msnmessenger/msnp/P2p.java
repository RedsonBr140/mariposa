package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.Transfer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * MSN peer-to-peer version 1 with one contact, carried in switchboard messages: display pictures and files.
 * Every packet is a 48-byte little-endian header, up to 1202 bytes of data and a 4-byte big-endian application id.
 */
final class P2p {
    interface Host {
        String self();
        /** Sends one P2P message; blocks while too many are unacknowledged. Throws when the chat is gone. */
        void sendP2p(byte[] packet) throws IOException;
        byte[] ownPicture();
        void onPicture(byte[] data);
        void onTransfer(Transfer t);
        void run(Runnable longTask);
    }

    static final int CHUNK = 1202, HEADER = 48;
    private static final int FLAG_ACK = 2, FLAG_DATA = 0x20, FLAG_FILE = 0x1000030, FLAG_BYE = 0x40, FLAG_ERROR = 8;
    private static final int APP_PICTURE = 1, APP_FILE = 2, MAX_SLP = 65536, MAX_PICTURE = 2 * 1024 * 1024;
    private static final String GUID_PICTURE = "{A4268EEC-FEC5-49E5-95C3-F126696BDBF6}", GUID_FILE = "{5D3E02AB-6190-11D3-BBBB-00C04F795683}";
    private static final String TYPE_SESSION = "application/x-msnmsgr-sessionreqbody", TYPE_CLOSE = "application/x-msnmsgr-sessionclosebody";

    private static final class Session {
        int id;
        String callId;
        Transfer file;              // null for pictures
        MsnObject picture;          // the picture we asked for
        String inviteBranch;        // incoming invitation, to answer it later
        ByteArrayOutputStream data; // picture being received
        RandomAccessFile target;
        volatile boolean ended;
    }

    private final String peer;
    private final Host host;
    private final Random random = new Random();
    private final Map<Integer, Session> sessions = new HashMap<Integer, Session>();
    private final Map<Integer, ByteArrayOutputStream> partialSlp = new HashMap<Integer, ByteArrayOutputStream>();
    private int nextId;

    P2p(String peer, Host host) {
        this.peer = peer;
        this.host = host;
        nextId = 1000 + random.nextInt(1 << 30);
    }

    synchronized boolean isBusy() { return !sessions.isEmpty(); }

    // --- Starting sessions ---------------------------------------------------------------------------------------

    void requestPicture(MsnObject object) throws IOException {
        Session s = open();
        s.picture = object;
        s.data = new ByteArrayOutputStream();
        invite(s, GUID_PICTURE, APP_PICTURE, Codec.utf8(object.xml + "\0"));
    }

    void offerFile(Transfer t) throws IOException {
        Session s = open();
        s.file = t;
        invite(s, GUID_FILE, APP_FILE, fileContext(t.fileName, t.size));
    }

    private synchronized Session open() {
        Session s = new Session();
        do { s.id = 1 + random.nextInt(Integer.MAX_VALUE - 1); } while (sessions.containsKey(s.id));
        s.callId = Codec.guid();
        sessions.put(s.id, s);
        return s;
    }

    private void invite(Session s, String guid, int app, byte[] context) throws IOException {
        try {
            sendSlp("INVITE MSNMSGR:" + peer + " MSNSLP/1.0", Codec.guid(), 0, s.callId, TYPE_SESSION, "EUF-GUID: " + guid + "\r\nSessionID: " + s.id
                    + "\r\nSChannelState: 0\r\nCapabilities-Flags: 1\r\nAppID: " + app + "\r\nContext: " + Codec.base64(context) + "\r\n\r\n");
        } catch (IOException e) {
            end(s, Transfer.State.FAILED);
            throw e;
        }
    }

    void acceptFile(Transfer t, String destination) throws IOException {
        Session s = find(t);
        if (s == null) throw new IOException("The offer is no longer available");
        t.path = destination;
        s.target = new RandomAccessFile(destination, "rw");
        s.target.setLength(0);
        t.state = Transfer.State.RUNNING;
        host.onTransfer(t);
        answer(s, "200 OK");
    }

    void cancelFile(Transfer t) throws IOException {
        Session s = find(t);
        if (s == null) return;
        boolean decline = t.incoming && t.state == Transfer.State.OFFERED;
        end(s, decline ? Transfer.State.DECLINED : Transfer.State.CANCELLED);
        if (decline) answer(s, "603 Decline");
        else bye(s);
    }

    /** The chat closed: everything unfinished has failed. */
    void closeAll() {
        Session[] all;
        synchronized (this) { all = sessions.values().toArray(new Session[0]); }
        for (Session s : all) end(s, Transfer.State.FAILED);
    }

    private synchronized Session find(Transfer t) {
        for (Session s : sessions.values()) if (s.file == t) return s;
        return null;
    }

    // --- Receiving -----------------------------------------------------------------------------------------------

    void receive(byte[] raw) throws IOException {
        if (raw.length < HEADER) return;
        ByteBuffer h = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int session = h.getInt(), id = h.getInt();
        long offset = h.getLong(), total = h.getLong();
        int size = h.getInt(), flags = h.getInt(), unique = h.getInt();
        if ((flags & FLAG_ACK) != 0 || (flags & (FLAG_BYE | FLAG_ERROR)) != 0 && size == 0) return;
        if (size < 0 || size > raw.length - HEADER || offset < 0 || total < 0 || offset + size > total) return;
        byte[] data = Codec.slice(raw, HEADER, HEADER + size);
        boolean last = offset + size >= total;
        if (session == 0) {
            byte[] slp = null;
            synchronized (this) {
                ByteArrayOutputStream b = partialSlp.get(id);
                if (b == null) partialSlp.put(id, b = new ByteArrayOutputStream());
                b.write(data);
                if (b.size() > MAX_SLP || partialSlp.size() > 16) { partialSlp.clear(); return; }
                if (last) { partialSlp.remove(id); slp = b.toByteArray(); }
            }
            if (last) {
                acknowledge(session, id, unique, total);
                receiveSlp(slp);
            }
            return;
        }
        Session s;
        synchronized (this) { s = sessions.get(session); }
        if (s == null) return;
        if (total == 4 && (flags & FLAG_DATA) == 0) { // data preparation
            acknowledge(session, id, unique, total);
            return;
        }
        if (s.data != null) {
            if (total > MAX_PICTURE) { end(s, null); bye(s); return; }
            s.data.write(data);
        } else if (s.target != null) {
            if (total != s.file.size) { end(s, Transfer.State.FAILED); bye(s); return; }
            try {
                s.target.seek(offset);
                s.target.write(data);
            } catch (IOException e) { // disk full or removed
                end(s, Transfer.State.FAILED);
                bye(s);
                return;
            }
            progress(s, offset + size);
        } else {
            return;
        }
        if (!last) return;
        acknowledge(session, id, unique, total);
        byte[] picture = s.data == null ? null : s.data.toByteArray();
        end(s, Transfer.State.DONE);
        bye(s);
        if (picture != null && s.picture.matches(picture)) host.onPicture(picture);
    }

    private void receiveSlp(byte[] raw) throws IOException {
        Mime slp = new Mime(raw);
        String start = Codec.utf8(raw).split("\r\n", 2)[0];
        Mime body = new Mime(Codec.join(slp.body, Codec.utf8("\r\n\r\n")));
        String callId = slp.get("Call-ID"), via = slp.get("Via");
        int at = via.indexOf("branch=");
        String branch = at < 0 ? "" : via.substring(at + 7);
        if (start.startsWith("INVITE")) {
            if (slp.type().equals(TYPE_SESSION) && body.get("EUF-GUID").length() > 0) receiveInvite(callId, branch, body);
            else if (slp.type().equals("application/x-msnmsgr-transreqbody")) {
                // Offers a direct connection. We stay on the switchboard, which works through any network.
                sendSlp("MSNSLP/1.0 200 OK", branch, 1, callId, "application/x-msnmsgr-transrespbody",
                        "Bridge: TCPv1\r\nListening: false\r\nNonce: {00000000-0000-0000-0000-000000000000}\r\n\r\n");
            }
            return;
        }
        final Session s = byCall(callId);
        if (s == null) return;
        if (start.startsWith("BYE")) {
            end(s, Transfer.State.CANCELLED);
        } else if (start.startsWith("MSNSLP/1.0 200")) {
            if (!slp.type().equals(TYPE_SESSION) || s.file == null || s.file.incoming || s.file.state != Transfer.State.WAITING) return;
            s.file.state = Transfer.State.RUNNING;
            host.onTransfer(s.file);
            host.run(new Runnable() { public void run() { sendFile(s); } });
        } else if (start.startsWith("MSNSLP/1.0 603")) {
            end(s, Transfer.State.DECLINED);
        } else {
            end(s, Transfer.State.FAILED);
        }
    }

    private void receiveInvite(String callId, String branch, Mime body) throws IOException {
        final Session s = new Session();
        s.callId = callId;
        s.inviteBranch = branch;
        try {
            s.id = (int) Long.parseLong(body.get("SessionID"));
        } catch (NumberFormatException e) {
            return;
        }
        synchronized (this) {
            if (sessions.containsKey(s.id) || sessions.size() > 20) return;
            sessions.put(s.id, s);
        }
        byte[] context = Codec.unbase64(body.get("Context"));
        String guid = body.get("EUF-GUID");
        if (guid.equalsIgnoreCase(GUID_PICTURE)) {
            final byte[] own = host.ownPicture();
            MsnObject wanted = MsnObject.parse(Codec.utf8(context));
            if (own == null || wanted == null || !wanted.matches(own)) { end(s, null); answer(s, "603 Decline"); return; }
            answer(s, "200 OK");
            host.run(new Runnable() { public void run() { sendPicture(s, own); } });
        } else if (guid.equalsIgnoreCase(GUID_FILE) && context.length >= 540) {
            Transfer t = new Transfer();
            t.id = String.valueOf(s.id & 0xFFFFFFFFL);
            t.peer = peer;
            t.incoming = true;
            t.size = ByteBuffer.wrap(context).order(ByteOrder.LITTLE_ENDIAN).getLong(8);
            t.fileName = fileName(context);
            if (t.size < 0) { end(s, null); answer(s, "603 Decline"); return; }
            s.file = t;
            host.onTransfer(t);
        } else {
            end(s, null);
            answer(s, "500 Internal Error");
        }
    }

    private synchronized Session byCall(String callId) {
        for (Session s : sessions.values()) if (s.callId.equalsIgnoreCase(callId)) return s;
        return null;
    }

    private void progress(Session s, long done) {
        long step = Math.max(s.file.size / 100, 16384), before = s.file.done;
        s.file.done = done;
        if (done / step != before / step) host.onTransfer(s.file);
    }

    private void end(Session s, Transfer.State state) {
        synchronized (this) {
            if (s.ended) return;
            s.ended = true;
            sessions.remove(s.id);
        }
        if (s.target != null) {
            try { s.target.close(); } catch (IOException ignored) { }
            if (state != Transfer.State.DONE) new File(s.file.path).delete();
        }
        if (s.file != null) {
            if (state == Transfer.State.DONE) s.file.done = s.file.size;
            s.file.state = state;
            host.onTransfer(s.file);
        }
    }

    // --- Sending -------------------------------------------------------------------------------------------------

    private void sendPicture(Session s, byte[] data) {
        try {
            host.sendP2p(packet(s.id, newId(), 0, 4, new byte[4], 4, 0, APP_PICTURE));
            int id = newId();
            for (int n = 0; n < data.length && !s.ended; n += CHUNK) {
                byte[] part = Codec.slice(data, n, Math.min(data.length, n + CHUNK));
                host.sendP2p(packet(s.id, id, n, data.length, part, part.length, FLAG_DATA, APP_PICTURE));
            }
        } catch (IOException e) {
            end(s, null);
        }
        // The receiver says BYE. If it never does, the session goes away with the chat.
    }

    private void sendFile(Session s) {
        RandomAccessFile in = null;
        try {
            in = new RandomAccessFile(s.file.path, "r");
            if (in.length() != s.file.size) throw new IOException("The file changed");
            int id = newId();
            byte[] buffer = new byte[CHUNK];
            for (long n = 0; n < s.file.size && !s.ended; ) {
                int size = (int) Math.min(CHUNK, s.file.size - n);
                in.readFully(buffer, 0, size);
                host.sendP2p(packet(s.id, id, n, s.file.size, buffer, size, FLAG_FILE, APP_FILE));
                n += size;
                if (!s.ended) progress(s, n);
            }
            end(s, Transfer.State.DONE);
        } catch (IOException e) {
            boolean tell = !s.ended;
            end(s, Transfer.State.FAILED);
            if (tell) try { bye(s); } catch (IOException ignored) { }
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
        }
    }

    private void answer(Session s, String status) throws IOException {
        sendSlp("MSNSLP/1.0 " + status, s.inviteBranch, 1, s.callId, TYPE_SESSION, "SessionID: " + (s.id & 0xFFFFFFFFL) + "\r\n\r\n");
    }

    private void bye(Session s) throws IOException {
        sendSlp("BYE MSNMSGR:" + peer + " MSNSLP/1.0", Codec.guid(), 0, s.callId, TYPE_CLOSE, "\r\n");
    }

    private void sendSlp(String start, String branch, int sequence, String callId, String type, String body) throws IOException {
        byte[] b = Codec.utf8(body + "\0");
        byte[] all = Codec.join(Codec.utf8(start + "\r\nTo: <msnmsgr:" + peer + ">\r\nFrom: <msnmsgr:" + host.self() + ">\r\nVia: MSNSLP/1.0/TLP ;branch="
                + branch + "\r\nCSeq: " + sequence + " \r\nCall-ID: " + callId + "\r\nMax-Forwards: 0\r\nContent-Type: " + type + "\r\nContent-Length: "
                + b.length + "\r\n\r\n"), b);
        int id = newId();
        for (int n = 0; n < all.length; n += CHUNK) {
            byte[] part = Codec.slice(all, n, Math.min(all.length, n + CHUNK));
            host.sendP2p(packet(0, id, n, all.length, part, part.length, 0, 0));
        }
    }

    private void acknowledge(int session, int id, int unique, long total) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(HEADER + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(session).putInt(newId()).putLong(0).putLong(total).putInt(0).putInt(FLAG_ACK).putInt(id).putInt(unique).putLong(total);
        host.sendP2p(b.array());
    }

    private synchronized int newId() { return nextId++; }

    private byte[] packet(int session, int id, long offset, long total, byte[] data, int size, int flags, int app) {
        ByteBuffer b = ByteBuffer.allocate(HEADER + size + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(session).putInt(id).putLong(offset).putLong(total).putInt(size).putInt(flags).putInt(random.nextInt()).putInt(0).putLong(0);
        b.put(data, 0, size).order(ByteOrder.BIG_ENDIAN).putInt(app);
        return b.array();
    }

    // --- File description ----------------------------------------------------------------------------------------

    static byte[] fileContext(String name, long size) {
        ByteBuffer b = ByteBuffer.allocate(638).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(638).putInt(3).putLong(size).putInt(1); // 1: no preview
        for (int i = 0; i < Math.min(name.length(), 259); i++) b.putChar(name.charAt(i));
        b.putInt(570, 0xFFFFFFFF);
        return b.array();
    }

    static String fileName(byte[] context) {
        ByteBuffer b = ByteBuffer.wrap(context).order(ByteOrder.LITTLE_ENDIAN);
        StringBuilder s = new StringBuilder();
        for (int i = 20; i < 540; i += 2) {
            char c = b.getChar(i);
            if (c == 0) break;
            s.append(c);
        }
        return s.length() == 0 ? "file" : s.toString();
    }
}
