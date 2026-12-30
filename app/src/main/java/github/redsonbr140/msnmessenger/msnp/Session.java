package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Group;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.MsnClient.Callback;
import github.redsonbr140.msnmessenger.core.MsnListener;
import github.redsonbr140.msnmessenger.core.MsnListener.SignInStep;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.core.Transfer;

import org.w3c.dom.Element;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

/** One sign-in, from connecting to signing out: the notification server connection, the contact list and the open chats. */
final class Session implements Switchboard.Owner {
    static final String SERVER = "ms.msgrsvcs.ctsrv.xyz:1863";
    /** MSN client generation 7 (8.5), able to receive messages split into parts. */
    private static final long CAPABILITIES = 0x70000020L;
    private static final int PING_EVERY = 45000, DEAD_AFTER = 130000, CHAT_IDLE = 5 * 60000, CHAT_JOIN = 60000, REPLY_TIMEOUT = 20;
    private static final long WEB_PICTURE_AGE = 60 * 60000;
    private static final int LIST_FORWARD = 1, LIST_ALLOW = 2, LIST_BLOCK = 4, LIST_REVERSE = 8;

    private interface Step { void run() throws IOException; }

    /** What waits for a chat to be opened. */
    private static final class Pending {
        final List<Message> messages = new ArrayList<Message>();
        final List<Runnable> tasks = new ArrayList<Runnable>();
        final List<Transfer> transfers = new ArrayList<Transfer>();
    }

    private final MsnListener listener;
    private final Soap soap;
    private final String password;
    private volatile Contact self;
    private volatile Connection ns;
    private volatile boolean signedIn, ended;
    private volatile byte[] picture;
    private int redirects;

    private final Map<String, Contact> contacts = new LinkedHashMap<String, Contact>();
    private final Map<String, Group> groups = new LinkedHashMap<String, Group>();
    private final Set<String> nicknamed = new HashSet<String>(), allowed = new HashSet<String>(), blocked = new HashSet<String>();
    private final Set<String> asked = new HashSet<String>(), offlineSeen = new HashSet<String>();
    private final Map<Integer, BlockingQueue<String[]>> replies = new HashMap<Integer, BlockingQueue<String[]>>();
    private final Map<String, Switchboard> chats = new HashMap<String, Switchboard>();
    private final Map<String, Pending> opening = new HashMap<String, Pending>();
    private final Map<Integer, String> chatRequests = new HashMap<Integer, String>();
    private final Map<Transfer, Switchboard> transfers = new HashMap<Transfer, Switchboard>();
    private boolean refreshQueued;
    /** When the server last answered about someone's picture. */
    private final Map<String, Long> webPictures = new java.util.concurrent.ConcurrentHashMap<String, Long>();

    /** Contact list and web service work, strictly in order. */
    private final ExecutorService work = Executors.newSingleThreadExecutor(threads("msnp-work"));
    /** Pictures kept by the server, one at a time. */
    private final ExecutorService web = Executors.newSingleThreadExecutor(threads("msnp-web"));
    /** Blocking peer-to-peer work. */
    private final ExecutorService pool = Executors.newCachedThreadPool(threads("msnp-p2p"));

    Session(Tls tls, MsnListener listener, String email, String password, Presence initial, byte[] picture) {
        this.listener = listener;
        this.password = password;
        this.picture = picture;
        soap = new Soap(tls);
        self = new Contact(email);
        self.presence = initial == Presence.OFFLINE ? Presence.HIDDEN : initial;
    }

    private static ThreadFactory threads(final String name) {
        return new ThreadFactory() {
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                return t;
            }
        };
    }

    // --- Life cycle ----------------------------------------------------------------------------------------------

    void start() {
        listener.onSignInProgress(SignInStep.CONNECTING);
        try {
            connect(SERVER);
        } catch (IOException e) {
            end(SignInError.SERVER, e.getMessage());
            return;
        }
        Thread t = new Thread(new Runnable() { public void run() { keepAlive(); } }, "msnp-ping");
        t.setDaemon(true);
        t.start();
    }

    private void connect(String address) throws IOException {
        NsHandler h = new NsHandler();
        h.connection = Connection.to(address, h);
        ns = h.connection;
        h.connection.start();
    }

    private void keepAlive() {
        while (!ended) {
            try {
                Thread.sleep(PING_EVERY);
            } catch (InterruptedException e) {
                return;
            }
            Connection c = ns;
            long now = System.currentTimeMillis();
            if (now - c.lastReceived > DEAD_AFTER) { end(SignInError.NETWORK, "No answer from server"); return; }
            if (signedIn) c.sendBare("PNG");
            List<Switchboard> all;
            synchronized (this) { all = new ArrayList<Switchboard>(chats.values()); }
            for (Switchboard s : all) {
                if (now - s.lastUsed > (s.isReady() ? CHAT_IDLE : CHAT_JOIN) && !(s.isReady() && s.p2p.isBusy())) s.close();
            }
        }
    }

    void signOut() {
        Connection c = ns;
        if (signedIn && c != null) c.sendBare("OUT");
        end(null, null);
    }

    private void end(SignInError error, String detail) {
        List<Switchboard> open;
        synchronized (this) {
            if (ended) return;
            ended = true;
            signedIn = false;
            open = new ArrayList<Switchboard>(chats.values());
            for (Contact c : contacts.values()) c.presence = Presence.OFFLINE;
        }
        if (ns != null) ns.close();
        for (Switchboard s : open) s.close();
        List<String> waiting;
        synchronized (this) { waiting = new ArrayList<String>(opening.keySet()); }
        for (String peer : waiting) failOpening(peer);
        synchronized (this) {
            for (BlockingQueue<String[]> q : replies.values()) q.offer(new String[] { "OUT" });
        }
        work.shutdown();
        pool.shutdown();
        web.shutdownNow();
        listener.onSignedOut(error, detail);
    }

    private void fail(IOException e) {
        SignInError error = SignInError.NETWORK;
        if (e instanceof Soap.Fault) error = "FailedAuthentication".equals(((Soap.Fault) e).code) ? SignInError.BAD_CREDENTIALS : SignInError.SERVER;
        else if (e instanceof SSLHandshakeException || e instanceof SSLPeerUnverifiedException) error = SignInError.CERTIFICATE;
        end(error, e.getClass().getSimpleName() + ": " + e.getMessage());
    }

    boolean isSignedIn() { return signedIn; }
    boolean isEnded() { return ended; }

    private void work(final Step step) {
        submit(work, new Runnable() {
            public void run() {
                try {
                    step.run();
                } catch (IOException e) {
                    Log.warn("Background task", e);
                } catch (RuntimeException e) {
                    Log.warn("Background task", e);
                }
            }
        });
    }

    /** Runs a change to the contact list, reports the result and brings our copy back in line with the server. */
    private void change(final Callback callback, final Step step) {
        if (!submit(work, new Runnable() {
            public void run() {
                String error = null;
                try {
                    if (!signedIn) throw new IOException("Not signed in");
                    step.run();
                } catch (IOException e) {
                    error = e.getMessage() == null ? "Network error" : e.getMessage();
                } catch (RuntimeException e) {
                    Log.warn("Contact change", e);
                    error = "Unexpected reply from server";
                }
                try {
                    if (signedIn) load();
                } catch (IOException e) {
                    Log.warn("Reload after change", e);
                }
                if (callback != null) callback.onResult(error == null, error);
                listener.onContactListChanged();
            }
        }) && callback != null) callback.onResult(false, "Not signed in");
    }

    private static boolean submit(ExecutorService e, Runnable r) {
        try {
            e.execute(r);
            return true;
        } catch (RejectedExecutionException x) {
            return false; // signed out meanwhile
        }
    }

    /** Sends a command and waits for its reply. Only from the work thread. */
    private void request(String command, byte[] payload, String... args) throws IOException {
        BlockingQueue<String[]> q = new ArrayBlockingQueue<String[]>(1);
        int id;
        synchronized (this) {
            id = ns.send(command, payload, args);
            replies.put(id, q);
        }
        String[] a;
        try {
            a = q.poll(REPLY_TIMEOUT, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IOException("Interrupted");
        } finally {
            synchronized (this) { replies.remove(id); }
        }
        if (a == null) throw new IOException("The server did not answer");
        if (a[0].equals("OUT")) throw new IOException("Signed out");
        if (a[0].matches("\\d{3}")) throw new IOException("Server error " + a[0]);
    }

    // --- Notification server -------------------------------------------------------------------------------------

    private final class NsHandler implements Connection.Handler {
        Connection connection;

        @Override public void onConnected() { connection.send("VER", "MSNP15", "CVR0"); }

        @Override public void onLost(IOException e) { if (ns == connection) end(SignInError.NETWORK, e.getMessage()); }

        @Override public void onCommand(String[] a, byte[] payload) throws Exception {
            if (ns == connection) Session.this.onCommand(a, payload);
        }
    }

    private void onCommand(final String[] a, byte[] payload) throws IOException {
        String c = a[0];
        if (c.equals("VER")) {
            if (a.length < 3 || !a[2].equals("MSNP15")) { end(SignInError.SERVER, "Protocol version refused"); return; }
            ns.send("CVR", "0x0409", "winnt", "5.1.3", "i386", "MSNMSGR", Auth.CLIENT_VERSION, "MSMSGS", self.email);
            ns.send("USR", "SSO", "I", self.email);
        } else if (c.equals("USR")) {
            if (a[2].equals("OK")) signedInAs(a[3]);
            else authenticate(a[5]);
        } else if (c.equals("XFR")) {
            if (a[2].equals("NS")) {
                if (++redirects > 5) { end(SignInError.SERVER, "Too many redirects"); return; }
                Connection old = ns;
                connect(a[3]);
                old.close();
            } else {
                openChat(Integer.parseInt(a[1]), a[3], a[5]);
            }
        } else if (c.equals("CHL")) {
            ns.send("QRY", Codec.utf8(Auth.challenge(a[2])), Auth.PRODUCT_ID);
        } else if (c.equals("ILN") || c.equals("NLN")) {
            int i = c.equals("ILN") ? 2 : 1; // status address network name capabilities [object]
            presence(a[i + 1], Presence.fromCode(a[i]), Codec.unquote(a[i + 3]), a[i + 4], a.length > i + 5 ? Codec.unquote(a[i + 5]) : null);
        } else if (c.equals("FLN")) {
            presence(a[1], Presence.OFFLINE, null, null, null);
        } else if (c.equals("UBX")) {
            Contact contact = contact(a[1]);
            if (contact != null) {
                contact.personalMessage = personalMessage(Codec.utf8(payload));
                if (signedIn) listener.onContactChanged(contact);
            }
        } else if (c.equals("RNG")) {
            String peer = address(a[5]);
            if (isBlocked(peer)) return;
            Switchboard s = new Switchboard(a[2], a[4], a[1], peer, this);
            synchronized (this) { chats.put(peer, s); }
            s.start();
        } else if (c.equals("ADL") && a[1].equals("0")) {
            theyHaveUs(Codec.utf8(payload), true);
            addedUs(Codec.utf8(payload));
        } else if (c.equals("RML") && a[1].equals("0")) {
            theyHaveUs(Codec.utf8(payload), false);
        } else if (c.equals("NOT")) {
            synchronized (this) {
                if (refreshQueued) return;
                refreshQueued = true;
            }
            work(new Step() { public void run() throws IOException {
                synchronized (Session.this) { refreshQueued = false; }
                if (!signedIn) return;
                load();
                listener.onContactListChanged();
            } });
        } else if (c.equals("MSG")) {
            mail(new Mime(payload));
        } else if (c.equals("OUT")) {
            boolean elsewhere = a.length > 1 && a[1].equals("OTH");
            end(elsewhere ? SignInError.SIGNED_IN_ELSEWHERE : SignInError.SERVER, "Server closed the session");
        } else if (c.matches("\\d{3}")) {
            error(a);
        }
        if (a.length > 1 && (c.equals("ADL") || c.equals("RML"))) reply(a);
    }

    private void error(String[] a) {
        if (!signedIn && isAuthError(a[0])) { end(SignInError.BAD_CREDENTIALS, "Error " + a[0]); return; }
        if (a.length < 2) return;
        String peer = null;
        try {
            synchronized (this) { peer = chatRequests.remove(Integer.parseInt(a[1])); }
        } catch (NumberFormatException ignored) { }
        if (peer != null) failOpening(peer);
        else reply(a);
    }

    private static boolean isAuthError(String code) { return code.equals("911") || code.equals("928") || code.equals("205") || code.equals("208"); }

    private void reply(String[] a) {
        try {
            BlockingQueue<String[]> q;
            synchronized (this) { q = replies.get(Integer.parseInt(a[1])); }
            if (q != null) q.offer(a);
        } catch (NumberFormatException ignored) { }
    }

    private void authenticate(final String nonce) {
        listener.onSignInProgress(SignInStep.AUTHENTICATING);
        submit(work, new Runnable() { public void run() {
            try {
                Soap.Ticket t = soap.signIn(self.email, password);
                soap.token = t.token;
                ns.send("USR", "SSO", "S", t.token, Auth.ssoResponse(t.secret, nonce));
            } catch (IOException e) {
                fail(e);
            }
        } });
    }

    private void signedInAs(String email) {
        if (!address(email).equals(self.email)) { // signed in with an alias
            Contact c = new Contact(email);
            c.presence = self.presence;
            c.personalMessage = self.personalMessage;
            self = c;
        }
        listener.onSignInProgress(SignInStep.SYNCING);
        submit(work, new Runnable() { public void run() {
            try {
                listener.onSignInProgress(SignInStep.LOADING_CONTACTS);
                List<String[]> requests = load();
                try {
                    String text = soap.personalMessage("0");
                    if (text != null && self.personalMessage.length() == 0) self.personalMessage = text;
                } catch (IOException e) {
                    Log.warn("Profile", e); // not worth failing the sign-in
                }
                ns.send("BLP", "AL");
                for (String ml : initialLists()) request("ADL", Codec.utf8(ml));
                sendPersonalMessage();
                sendPresence();
                if (ended) return;
                signedIn = true;
                listener.onSignedIn();
                fetchPicture(self);
                for (String[] r : requests) ask(r[0], r[1]);
            } catch (IOException e) {
                fail(e);
            } catch (RuntimeException e) {
                Log.warn("Sign-in", e);
                end(SignInError.SERVER, "Unexpected reply: " + e.getClass().getSimpleName());
            }
        } });
    }

    // --- Contact list --------------------------------------------------------------------------------------------

    /** Reads memberships and address book from the server. Returns {address, name} of people awaiting a decision. */
    private List<String[]> load() throws IOException {
        Element lists = soap.memberships(), book = soap.addressBook();
        List<String[]> pending = new ArrayList<String[]>();
        ReverseList reverse = ReverseList.read(lists);
        Set<String> allow = new HashSet<String>(), block = new HashSet<String>();
        for (Element m : Xml.all(lists, "Membership")) {
            String role = Xml.text(m, "MemberRole");
            for (Element e : Xml.all(m, "Member")) {
                String email = Xml.text(e, "PassportName");
                if (email == null) continue;
                email = address(email);
                if ("Allow".equals(role)) allow.add(email);
                else if ("Block".equals(role)) block.add(email);
                else if ("Pending".equals(role)) pending.add(new String[] { email, or(Xml.text(e, "DisplayName"), email) });
            }
        }
        synchronized (this) {
            allowed.clear();
            allowed.addAll(allow);
            blocked.clear();
            blocked.addAll(block);
            groups.clear();
            for (Element e : Xml.all(book, "Group")) {
                String id = Xml.text(e, "groupId");
                if (id != null) groups.put(id, new Group(id, or(Xml.text(e, "name"), "")));
            }
            Map<String, Contact> old = new HashMap<String, Contact>(contacts);
            contacts.clear();
            nicknamed.clear();
            for (Element e : Xml.all(book, "Contact")) {
                String type = Xml.text(e, "contactType"), email = Xml.text(e, "passportName");
                if (email == null || email.length() == 0) continue;
                email = address(email);
                if ("Me".equals(type)) {
                    self.contactId = Xml.text(e, "contactId");
                    self.displayName = or(Xml.text(e, "displayName"), email);
                    continue;
                }
                if (!"Regular".equals(type) && !"LivePending".equals(type) && !"Live".equals(type)) continue;
                Contact c = old.get(email);
                boolean fresh = c == null;
                if (fresh) c = new Contact(email);
                c.contactId = Xml.text(e, "contactId");
                c.blocked = block.contains(email);
                c.hasUser = reverse.has(email);
                List<String> ids = new ArrayList<String>();
                Element g = Xml.first(e, "groupIds");
                if (g != null) for (Element id : Xml.all(g, "guid")) ids.add(Xml.text(id));
                c.groupIds = ids;
                String nick = null;
                for (Element n : Xml.all(e, "Annotation")) if ("AB.NickName".equals(Xml.text(n, "Name"))) nick = Xml.text(n, "Value");
                if (nick != null && nick.length() > 0) {
                    nicknamed.add(email);
                    c.displayName = nick;
                } else if (fresh || !c.isOnline()) {
                    c.displayName = or(Xml.text(e, "displayName"), email);
                }
                contacts.put(email, c);
            }
        }
        return pending;
    }

    private synchronized List<String> initialLists() {
        Map<String, Integer> masks = new TreeMap<String, Integer>();
        for (String e : contacts.keySet()) masks.put(e, LIST_FORWARD);
        for (String e : allowed) if (!blocked.contains(e)) add(masks, e, LIST_ALLOW);
        for (String e : blocked) add(masks, e, LIST_BLOCK);
        List<String> out = new ArrayList<String>();
        Map<String, Integer> part = new TreeMap<String, Integer>();
        for (Map.Entry<String, Integer> e : masks.entrySet()) {
            part.put(e.getKey(), e.getValue());
            if (part.size() == 100) { out.add(ml(part, true)); part.clear(); }
        }
        if (!part.isEmpty() || out.isEmpty()) out.add(ml(part, true));
        return out;
    }

    private static void add(Map<String, Integer> masks, String email, int bit) {
        Integer m = masks.get(email);
        masks.put(email, (m == null ? 0 : m) | bit);
    }

    /** Contacts must be grouped so that each domain appears once. */
    static String ml(Map<String, Integer> masks, boolean initial) {
        Map<String, StringBuilder> domains = new TreeMap<String, StringBuilder>();
        for (Map.Entry<String, Integer> e : masks.entrySet()) {
            int at = e.getKey().lastIndexOf('@');
            if (at <= 0) continue;
            String domain = e.getKey().substring(at + 1);
            StringBuilder b = domains.get(domain);
            if (b == null) domains.put(domain, b = new StringBuilder());
            b.append("<c n=\"").append(Codec.xml(e.getKey().substring(0, at))).append("\" l=\"").append(e.getValue()).append("\" t=\"1\"/>");
        }
        StringBuilder out = new StringBuilder(initial ? "<ml l=\"1\">" : "<ml>");
        for (Map.Entry<String, StringBuilder> d : domains.entrySet()) {
            out.append("<d n=\"").append(Codec.xml(d.getKey())).append("\">").append(d.getValue()).append("</d>");
        }
        return out.append("</ml>").toString();
    }

    private void list(String command, String email, int lists) throws IOException {
        request(command, Codec.utf8(ml(Collections.singletonMap(email, lists), false)));
    }

    private void theyHaveUs(String xml, boolean now) throws IOException {
        for (String email : ReverseList.notified(xml)) {
            Contact c = contact(email);
            if (c != null) c.hasUser = now;
        }
        if (signedIn) listener.onContactListChanged();
    }

    private void addedUs(String xml) throws IOException {
        for (Element d : Xml.all(Xml.parse(xml), "d")) {
            for (Element c : Xml.all(d, "c")) {
                String email = address(c.getAttribute("n") + "@" + d.getAttribute("n"));
                try {
                    if ((Integer.parseInt(c.getAttribute("l")) & LIST_REVERSE) == 0) continue;
                } catch (NumberFormatException e) {
                    continue;
                }
                synchronized (this) { if (allowed.contains(email) || blocked.contains(email) || contacts.containsKey(email)) continue; }
                ask(email, or(Codec.unquote(c.getAttribute("f")), email));
            }
        }
    }

    private void ask(String email, String name) {
        synchronized (this) { if (!asked.add(email)) return; }
        listener.onAddRequest(email, name);
    }

    void addContact(final String address, final String groupId, Callback callback) {
        final String email = address(address);
        change(callback, new Step() { public void run() throws IOException { add(email, groupId); } });
    }

    private void add(String email, String groupId) throws IOException {
        if (email.equals(self.email)) throw new IOException("You cannot add yourself");
        String id = soap.addContact(email);
        if (!isBlocked(email)) list("ADL", email, LIST_FORWARD | LIST_ALLOW);
        if (groupId != null && id != null) soap.addToGroup(id, groupId);
    }

    /** The contact list is read again only once, after the last one. */
    void removeContacts(final List<String> addresses, Callback callback) {
        change(callback, new Step() { public void run() throws IOException {
            for (String a : addresses) {
                String email = address(a);
                if (!signedIn) throw new IOException("Not signed in");
                soap.deleteContact(idOf(email));
                list("RML", email, LIST_FORWARD);
            }
        } });
    }

    void setBlocked(final List<String> addresses, final boolean block, Callback callback) {
        change(callback, new Step() { public void run() throws IOException {
            for (String a : addresses) {
                String email = address(a);
                if (!signedIn) throw new IOException("Not signed in");
                list("RML", email, block ? LIST_ALLOW : LIST_BLOCK);
                list("ADL", email, block ? LIST_BLOCK : LIST_ALLOW);
            }
        } });
    }

    void answerAddRequest(String address, final boolean accept) {
        final String email = address(address);
        synchronized (this) { asked.remove(email); }
        change(null, new Step() { public void run() throws IOException {
            if (accept) add(email, null);
            else list("ADL", email, LIST_BLOCK);
        } });
    }

    void addGroup(final String name, Callback cb) { change(cb, new Step() { public void run() throws IOException { soap.addGroup(name); } }); }
    void renameGroup(final String id, final String name, Callback cb) { change(cb, new Step() { public void run() throws IOException { soap.renameGroup(id, name); } }); }
    void removeGroup(final String id, Callback cb) { change(cb, new Step() { public void run() throws IOException { soap.deleteGroup(id); } }); }

    void moveContact(String address, final String from, final String to, Callback callback) {
        final String email = address(address);
        change(callback, new Step() { public void run() throws IOException {
            String id = idOf(email);
            Contact c = contact(email);
            if (to != null && !c.groupIds.contains(to)) soap.addToGroup(id, to); // first, so that a failure never loses the contact's place
            if (from != null && !from.equals(to)) soap.removeFromGroup(id, from);
        } });
    }

    private String idOf(String email) throws IOException {
        Contact c = contact(email);
        if (c == null || c.contactId == null) throw new IOException("Not in your contact list");
        return c.contactId;
    }

    Contact selfContact() { return self; }
    synchronized List<Contact> contacts() { return new ArrayList<Contact>(contacts.values()); }
    synchronized List<Group> groups() { return new ArrayList<Group>(groups.values()); }
    synchronized Contact contact(String email) { return contacts.get(address(email)); }
    private synchronized boolean isBlocked(String email) { return blocked.contains(email); }

    // --- Presence ------------------------------------------------------------------------------------------------

    private void presence(String email, Presence p, String name, String capabilities, String object) {
        Contact c = contact(email);
        if (c == null) return;
        synchronized (this) {
            c.presence = p;
            if (name != null && name.length() > 0 && !nicknamed.contains(c.email)) c.displayName = name;
            if (p != Presence.OFFLINE) {
                try {
                    c.capabilities = Long.parseLong(capabilities.split(":")[0]);
                } catch (NumberFormatException e) {
                    c.capabilities = 0;
                }
                c.msnObject = MsnObject.parse(object) == null ? null : object;
            }
        }
        if (signedIn) listener.onContactChanged(c);
    }

    /** Not parsed as XML: the server passes some special characters through unescaped. */
    static String personalMessage(String xml) {
        int from = xml.indexOf("<PSM>"), to = xml.indexOf("</PSM>");
        if (from < 0 || to < from) return "";
        String s = xml.substring(from + 5, to);
        try {
            return Xml.text(Xml.parse("<a>" + s.replace("<", "&lt;") + "</a>"));
        } catch (IOException e) {
            return s;
        }
    }

    void setPresence(Presence p) {
        self.presence = p == Presence.OFFLINE ? Presence.HIDDEN : p;
        if (signedIn) sendPresence();
        listener.onContactChanged(self);
    }

    void setPicture(byte[] image) {
        picture = image;
        if (signedIn) sendPresence();
    }

    void storePicture(final byte[] image) {
        submit(web, new Runnable() { public void run() {
            try {
                soap.storePicture(image);
            } catch (IOException e) {
                Log.warn("Storing the picture", e);
                return;
            }
            fetchPicture(self); // the server makes its own copy
        } });
    }

    private void sendPresence() {
        byte[] p = picture;
        String object = p == null ? null : MsnObject.create(self.email, p).xml;
        self.msnObject = object;
        ns.send("CHG", self.presence.code, String.valueOf(CAPABILITIES), object == null ? "0" : Codec.quote(object));
    }

    void setPersonalMessage(String text) {
        self.personalMessage = text;
        if (signedIn) sendPersonalMessage();
        listener.onContactChanged(self);
    }

    private void sendPersonalMessage() {
        ns.send("UUX", Codec.utf8("<Data><PSM>" + Codec.xml(self.personalMessage) + "</PSM><CurrentMedia></CurrentMedia></Data>"));
    }

    void setDisplayName(String name) {
        if (!signedIn || name.trim().length() == 0) return;
        self.displayName = name;
        ns.send("PRP", "MFN", Codec.quote(name));
        listener.onContactChanged(self);
    }

    // --- Offline messages ----------------------------------------------------------------------------------------

    private void mail(Mime m) throws IOException {
        String type = m.type();
        if (!type.equals("text/x-msmsgsinitialmdatanotification") && !type.equals("text/x-msmsgsoimnotification")) return;
        final String data = new Mime(Codec.join(m.body, Codec.utf8("\r\n\r\n"))).get("Mail-Data");
        if (!data.startsWith("<")) return;
        final List<String[]> found = new ArrayList<String[]>();
        for (Element e : Xml.all(Xml.parse(data), "M")) {
            String id = Xml.text(e, "I"), from = Xml.text(e, "E");
            if (id == null || from == null) continue;
            synchronized (this) { if (offlineSeen.add(id)) found.add(new String[] { id, address(from) }); }
        }
        if (found.isEmpty()) return;
        work(new Step() { public void run() throws IOException {
            TreeMap<Long, List<Message>> byTime = new TreeMap<Long, List<Message>>();
            List<String> done = new ArrayList<String>();
            for (String[] f : found) {
                try {
                    Message x = parseOffline(soap.offlineMessage(f[0]), f[1]);
                    if (!byTime.containsKey(x.time)) byTime.put(x.time, new ArrayList<Message>());
                    byTime.get(x.time).add(x);
                    done.add(f[0]);
                } catch (IOException e) {
                    Log.warn("Offline message", e); // stays on the server for next time
                }
            }
            for (List<Message> l : byTime.values()) for (Message x : l) if (!isBlocked(x.peer)) listener.onMessage(x);
            for (String id : done) soap.deleteOfflineMessage(id);
        } });
    }

    static Message parseOffline(String raw, String from) {
        // XML parsing turned the line ends into bare line feeds.
        Mime m = new Mime(Codec.utf8(raw.replace("\r\n", "\n").replace("\n", "\r\n")));
        Message x = new Message();
        x.peer = x.sender = from;
        x.incoming = x.offline = true;
        x.text = (m.get("Content-Transfer-Encoding").equalsIgnoreCase("base64") ? Codec.utf8(Codec.unbase64(m.text())) : m.text()).replace("\r\n", "\n");
        try {
            x.time = new SimpleDateFormat("d MMM yyyy HH:mm:ss Z", Locale.US).parse(m.get("Date").replaceFirst("^\\w+,\\s*", "")).getTime();
        } catch (ParseException e) {
            // keep the time of arrival
        }
        return x;
    }

    private final Map<String, String> runIds = new HashMap<String, String>();
    private final Map<String, Integer> runNumbers = new HashMap<String, Integer>();

    private void sendOffline(final Message m) {
        if (!submit(work, new Runnable() { public void run() {
            try {
                String run = runIds.get(m.peer);
                if (run == null) runIds.put(m.peer, run = Codec.guid());
                Integer n = runNumbers.get(m.peer);
                runNumbers.put(m.peer, n = n == null ? 1 : n + 1);
                soap.sendOfflineMessage(self.email, self.displayName, m.peer, m.text, run, n);
            } catch (IOException e) {
                Log.warn("Sending offline message", e);
                failed(m);
            }
        } })) failed(m);
    }

    private void failed(Message m) {
        m.failed = true;
        listener.onSendFailed(m);
    }

    // --- Chats ---------------------------------------------------------------------------------------------------

    void sendMessage(Message m) {
        m.peer = address(m.peer);
        Contact c = contact(m.peer);
        Switchboard s;
        synchronized (this) { s = chats.get(m.peer); }
        if (s != null && s.send(m)) return;
        if (!signedIn) { failed(m); return; }
        if (c != null && !c.isOnline()) {
            if (m.type == Message.Type.TEXT) { m.offline = true; sendOffline(m); } else failed(m);
            return;
        }
        enqueue(m.peer, m, null, null);
    }

    void sendTyping(String peer) {
        Switchboard s;
        synchronized (this) { s = chats.get(address(peer)); }
        if (s != null) s.sendTyping();
    }

    void closeConversation(String peer) {
        Switchboard s;
        synchronized (this) { s = chats.get(address(peer)); }
        if (s != null && s.isQuiet()) s.close(); // otherwise the idle check closes it later
    }

    /** Adds to what waits for this chat, asking for a session if none has been requested. */
    private void enqueue(String peer, Message m, Runnable task, Transfer t) {
        synchronized (this) {
            Pending p = opening.get(peer);
            if (p == null) {
                opening.put(peer, p = new Pending());
                chatRequests.put(ns.send("XFR", "SB"), peer);
            }
            if (m != null) p.messages.add(m);
            if (task != null) p.tasks.add(task);
            if (t != null) p.transfers.add(t);
        }
    }

    private void openChat(int id, String address, String token) throws IOException {
        Switchboard s;
        Pending p;
        synchronized (this) {
            String peer = chatRequests.remove(id);
            p = peer == null ? null : opening.remove(peer);
            if (p == null) return;
            s = chats.get(peer);
            boolean reuse = s != null && s.isOpen(); // they called us meanwhile
            if (!reuse) {
                s = new Switchboard(address, token, null, peer, this);
                chats.put(peer, s);
                s.start();
            }
            for (Transfer t : p.transfers) transfers.put(t, s);
        }
        for (Message m : p.messages) if (!s.send(m)) failed(m);
        for (Runnable r : p.tasks) s.whenReady(r);
    }

    private void failOpening(String peer) {
        Pending p;
        synchronized (this) { p = opening.remove(peer); }
        if (p == null) return;
        for (Message m : p.messages) failed(m);
        for (Transfer t : p.transfers) finish(t, Transfer.State.FAILED);
    }

    private void finish(Transfer t, Transfer.State state) {
        t.state = state;
        listener.onTransfer(t);
    }

    /** Runs a task on the pool once a chat with this contact is ready. */
    private void withChat(String peer, Transfer t, final ChatTask task) {
        final String p = address(peer);
        Runnable r = new Runnable() { public void run() {
            final Switchboard s;
            synchronized (Session.this) { s = chats.get(p); }
            if (s != null) submit(pool, new Runnable() { public void run() {
                try {
                    task.run(s);
                } catch (IOException e) {
                    Log.warn("Peer-to-peer", e);
                }
            } });
        } };
        Switchboard s;
        synchronized (this) {
            s = chats.get(p);
            if (s != null && t != null) transfers.put(t, s);
        }
        if (s == null || !s.whenReady(r)) {
            if (t != null) synchronized (this) { transfers.remove(t); }
            enqueue(p, null, r, t);
        }
    }

    private interface ChatTask { void run(Switchboard s) throws IOException; }

    private void fetchPicture(final Contact c) {
        submit(web, new Runnable() { public void run() {
            try {
                byte[] image = soap.picture(c.contactId);
                webPictures.put(c.email, System.currentTimeMillis());
                if (image != null && !ended) listener.onDisplayPicture(c.email, image);
            } catch (IOException e) {
                Log.warn("Picture", e);
            }
        } });
    }

    /** Asks the server, which also knows offline people, and the contact, who has the latest one. */
    void requestPicture(String email) {
        Contact c = contact(email);
        if (c == null || !signedIn) return;
        Long asked = webPictures.get(c.email);
        if (asked == null || System.currentTimeMillis() - asked > WEB_PICTURE_AGE) fetchPicture(c);
        final MsnObject object = c.isOnline() ? MsnObject.parse(c.msnObject) : null;
        if (object == null) return;
        withChat(c.email, null, new ChatTask() { public void run(Switchboard s) throws IOException { s.p2p.requestPicture(object); } });
    }

    void sendFile(final Transfer t) {
        Contact c = contact(t.peer);
        if (!signedIn || c != null && !c.isOnline()) { finish(t, Transfer.State.FAILED); return; }
        withChat(t.peer, t, new ChatTask() { public void run(Switchboard s) throws IOException {
            if (t.state == Transfer.State.WAITING) s.p2p.offerFile(t);
        } });
    }

    void acceptFile(final Transfer t, final String destination) {
        onChatOf(t, new ChatTask() { public void run(Switchboard s) throws IOException {
            try {
                s.p2p.acceptFile(t, destination);
            } catch (IOException e) {
                s.p2p.cancelFile(t);
                if (t.state != Transfer.State.DECLINED && t.state != Transfer.State.CANCELLED) finish(t, Transfer.State.FAILED);
            }
        } });
    }

    void cancelFile(final Transfer t) {
        onChatOf(t, new ChatTask() { public void run(Switchboard s) throws IOException {
            s.p2p.cancelFile(t);
            if (t.state == Transfer.State.WAITING) finish(t, Transfer.State.CANCELLED); // not offered yet
        } });
    }

    private void onChatOf(final Transfer t, final ChatTask task) {
        final Switchboard s;
        synchronized (this) { s = transfers.get(t); }
        if (s == null || !submit(pool, new Runnable() { public void run() {
            try {
                task.run(s);
            } catch (IOException e) {
                Log.warn("File transfer", e);
            }
        } })) finish(t, t.incoming ? Transfer.State.FAILED : Transfer.State.CANCELLED);
    }

    // --- Switchboard.Owner ---------------------------------------------------------------------------------------

    @Override public String self() { return self.email; }
    @Override public byte[] ownPicture() { return picture; }
    @Override public void onMessage(Message m) { listener.onMessage(m); }
    @Override public void onTyping(String peer) { listener.onTyping(peer); }
    @Override public void onPicture(String peer, byte[] data) { listener.onDisplayPicture(peer, data); }
    @Override public void run(Runnable r) { submit(pool, r); }

    @Override public void onTransfer(Switchboard s, Transfer t) {
        synchronized (this) {
            if (isFinal(t)) transfers.remove(t);
            else transfers.put(t, s);
        }
        listener.onTransfer(t);
    }

    @Override public void onUndelivered(List<Message> messages) {
        for (Message m : messages) {
            Contact c = contact(m.peer);
            if (signedIn && m.type == Message.Type.TEXT && c != null && !c.isOnline()) { // they went offline in between
                m.offline = true;
                sendOffline(m);
            } else {
                failed(m);
            }
        }
    }

    @Override public void onClosed(Switchboard s) {
        List<Transfer> lost = new ArrayList<Transfer>();
        synchronized (this) {
            if (chats.get(s.peer) == s) chats.remove(s.peer);
            for (Map.Entry<Transfer, Switchboard> e : transfers.entrySet()) if (e.getValue() == s) lost.add(e.getKey());
            for (Transfer t : lost) transfers.remove(t);
        }
        for (Transfer t : lost) if (!isFinal(t)) finish(t, Transfer.State.FAILED);
    }

    private static boolean isFinal(Transfer t) {
        return t.state != Transfer.State.OFFERED && t.state != Transfer.State.WAITING && t.state != Transfer.State.RUNNING;
    }

    static String address(String s) { return s.split(";")[0].trim().toLowerCase(Locale.US); }
    private static String or(String s, String other) { return s == null || s.trim().length() == 0 ? other : s; }
}
