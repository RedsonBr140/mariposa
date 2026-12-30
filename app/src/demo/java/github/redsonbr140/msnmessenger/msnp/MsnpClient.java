package github.redsonbr140.msnmessenger.msnp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.HandlerThread;

import github.redsonbr140.msnmessenger.core.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** DEMO=1 builds only: made-up contacts that answer by themselves, to look at the screens without a server. */
public final class MsnpClient implements MsnClient {
    private final Handler h;
    private MsnListener l;
    private Contact self;
    private boolean in;
    private final Map<String, Contact> contacts = new LinkedHashMap<String, Contact>();
    private final Map<String, Group> groups = new LinkedHashMap<String, Group>();

    public MsnpClient(java.io.InputStream roots) {
        HandlerThread t = new HandlerThread("demo");
        t.start();
        h = new Handler(t.getLooper());
        groups.put("g1", new Group("g1", "Friends"));
        groups.put("g2", new Group("g2", "Work"));
        add("alice", "Alice (L) music", Presence.ONLINE, "Listening to the rain :)", "g1");
        add("bruno", "Bruno", Presence.BUSY, "", "g1");
        add("chen", "\u5c0f\u9648", Presence.AWAY, "BRB", "g2");
        add("dora", "Dora with a very long display name that does not fit on one line", Presence.ON_PHONE, "a long personal message that should be cut at the end", "g2");
        add("emil", "Emil", Presence.OFFLINE, "", null);
        add("fay", "Fay", Presence.OFFLINE, "", "g1");
        contacts.get("fay@demo.test").blocked = true;
        contacts.get("alice@demo.test").hasUser = contacts.get("bruno@demo.test").hasUser = true;
        contacts.get("dora@demo.test").hasUser = contacts.get("emil@demo.test").hasUser = false;
    }

    private void add(String id, String name, Presence p, String psm, String group) {
        Contact c = new Contact(id + "@demo.test");
        c.contactId = id; c.displayName = name; c.presence = p; c.personalMessage = psm;
        if (group != null) c.groupIds = Arrays.asList(group);
        if (id.equals("alice")) c.msnObject = "<msnobj SHA1D=\"demo\"/>";
        contacts.put(c.email, c);
    }

    public void setListener(MsnListener x) { l = x; }

    public void signIn(final String email, final String password, final Presence p) {
        self = new Contact(email);
        self.displayName = "Demo user";
        self.presence = p;
        l.onSignInProgress(MsnListener.SignInStep.CONNECTING);
        h.postDelayed(new Runnable() { public void run() {
            if (password.equals("wrong")) { l.onSignedOut(SignInError.BAD_CREDENTIALS, "demo"); return; }
            in = true;
            l.onSignedIn();
        } }, 800);
        h.postDelayed(new Runnable() { public void run() { if (in) text("alice@demo.test", "Hi! :) Are you there? (L)", Message.Type.TEXT); } }, 4000);
        later(20000, "emil", Presence.BUSY, "[c=4]Emil[/c=12] (L)", "back again");
        later(35000, "emil", Presence.ONLINE, "[c=4]Emil[/c=12] (L)", "back again");
        later(40000, "alice", Presence.ONLINE, "[b]Alice[/b] :)", "Listening to the rain :)");
        later(45000, "alice", Presence.ONLINE, "[b]Alice[/b] :)", "The [c=3]sun[/c] is out");
        later(50000, "emil", Presence.OFFLINE, "[c=4]Emil[/c=12] (L)", "back again");
        h.postDelayed(new Runnable() { public void run() { if (in) l.onAddRequest("gil@demo.test", "Gil"); } }, 60000);
    }

    private void later(int delay, final String id, final Presence p, final String name, final String psm) {
        h.postDelayed(new Runnable() { public void run() {
            Contact c = contacts.get(id + "@demo.test");
            if (!in || c == null) return;
            c.presence = p; c.displayName = name; c.personalMessage = psm;
            l.onContactChanged(c);
        } }, delay);
    }

    private void text(String peer, String s, Message.Type type) {
        Message m = new Message();
        m.peer = m.sender = peer; m.incoming = true; m.text = s; m.type = type;
        l.onMessage(m);
    }

    public void signOut() { in = false; l.onSignedOut(null, null); }
    public boolean isSignedIn() { return in; }
    public Contact self() { return self; }
    public List<Contact> contacts() { return new ArrayList<Contact>(contacts.values()); }
    public List<Group> groups() { return new ArrayList<Group>(groups.values()); }
    public Contact contact(String e) { return contacts.get(e); }
    public void setPresence(Presence p) { self.presence = p; l.onContactChanged(self); }
    public void setDisplayName(String n) { self.displayName = n; l.onContactChanged(self); }
    public void setPersonalMessage(String t) { self.personalMessage = t; l.onContactChanged(self); }
    public void setDisplayPicture(byte[] b) { }
    public void storeDisplayPicture(byte[] b) { }

    public void requestDisplayPicture(final String e) {
        h.postDelayed(new Runnable() { public void run() {
            Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(Color.rgb(230, 120, 60));
            Paint p = new Paint();
            p.setColor(Color.WHITE);
            c.drawCircle(48, 48, 30, p);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
            l.onDisplayPicture(e, o.toByteArray());
        } }, 500);
    }

    private void done(Callback c) { if (c != null) c.onResult(true, null); l.onContactListChanged(); }
    public void addContact(String e, String g, Callback c) { add(e.split("@")[0], e, Presence.ONLINE, "", g); done(c); }
    public void removeContact(String e, Callback c) { contacts.remove(e); done(c); }
    public void setBlocked(String e, boolean b, Callback c) { contacts.get(e).blocked = b; done(c); }
    public void removeContacts(List<String> all, Callback c) { for (String e : all) contacts.remove(e); done(c); }
    public void setBlocked(List<String> all, boolean b, Callback c) { for (String e : all) contacts.get(e).blocked = b; done(c); }
    public void answerAddRequest(String e, boolean a) { if (a) addContact(e, null, null); }
    public void addGroup(String n, Callback c) { groups.put(n, new Group(n, n)); done(c); }
    public void renameGroup(String g, String n, Callback c) { groups.get(g).name = n; done(c); }
    public void removeGroup(String g, Callback c) { groups.remove(g); done(c); }
    public void moveContact(String e, String f, String t, Callback c) { contacts.get(e).groupIds = t == null ? new ArrayList<String>() : Arrays.asList(t); done(c); }

    public void sendMessage(final Message m) {
        if (m.text.equals("fail")) { l.onSendFailed(m); return; }
        l.onTyping(m.peer);
        h.postDelayed(new Runnable() { public void run() { text(m.peer, "You said: " + m.text, Message.Type.TEXT); } }, 1500);
    }

    public void sendTyping(String p) { }
    public void sendNudge(final String p) { h.postDelayed(new Runnable() { public void run() { text(p, "", Message.Type.NUDGE); } }, 1000); }
    public void closeConversation(String p) { }

    public Transfer sendFile(String peer, String path) {
        final Transfer t = new Transfer();
        t.id = "d" + System.nanoTime(); t.peer = peer; t.path = path; t.fileName = new File(path).getName(); t.size = new File(path).length(); t.state = Transfer.State.WAITING;
        for (int i = 1; i <= 5; i++) {
            final int n = i;
            h.postDelayed(new Runnable() { public void run() { t.done = t.size * n / 5; t.state = n == 5 ? Transfer.State.DONE : Transfer.State.RUNNING; l.onTransfer(t); } }, i * 500);
        }
        return t;
    }
    public void acceptFile(Transfer t, String d) { t.state = Transfer.State.FAILED; l.onTransfer(t); }
    public void cancelFile(Transfer t) { t.state = Transfer.State.CANCELLED; l.onTransfer(t); }
}
