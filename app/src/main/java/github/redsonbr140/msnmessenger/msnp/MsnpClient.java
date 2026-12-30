package github.redsonbr140.msnmessenger.msnp;

import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Group;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.MsnClient;
import github.redsonbr140.msnmessenger.core.MsnListener;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.Transfer;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** MSNP15 client for CrossTalk. Delegates to the current Session; after a sign-out its contacts stay readable, all offline. */
public final class MsnpClient implements MsnClient {
    private final Tls tls;
    private volatile MsnListener listener;
    private volatile Session session;
    private volatile byte[] picture;

    /** caRoots: PEM certificates to trust in addition to the system's. */
    public MsnpClient(java.io.InputStream caRoots) { tls = new Tls(caRoots); }

    @Override public void setListener(MsnListener l) { listener = l; }

    @Override public synchronized void signIn(String email, String password, Presence initial) {
        Session old = session;
        if (old != null && !old.isEnded()) old.signOut();
        Session s = new Session(tls, listener, email.trim(), password, initial, picture);
        session = s;
        s.start();
    }

    @Override public synchronized void signOut() { if (session != null) session.signOut(); }

    @Override public boolean isSignedIn() { Session s = session; return s != null && s.isSignedIn(); }
    @Override public Contact self() { Session s = session; return s == null ? null : s.selfContact(); }
    @Override public List<Contact> contacts() { Session s = session; return s == null ? new ArrayList<Contact>() : s.contacts(); }
    @Override public List<Group> groups() { Session s = session; return s == null ? new ArrayList<Group>() : s.groups(); }
    @Override public Contact contact(String email) { Session s = session; return s == null ? null : s.contact(email); }

    @Override public void setPresence(Presence p) { Session s = session; if (s != null) s.setPresence(p); }
    @Override public void setDisplayName(String name) { Session s = session; if (s != null) s.setDisplayName(name); }
    @Override public void setPersonalMessage(String text) { Session s = session; if (s != null) s.setPersonalMessage(text); }

    @Override public void setDisplayPicture(byte[] image) {
        picture = image;
        Session s = session;
        if (s != null) s.setPicture(image);
    }

    @Override public void storeDisplayPicture(byte[] image) { Session s = session; if (s != null) s.storePicture(image); }
    @Override public void requestDisplayPicture(String email) { Session s = session; if (s != null) s.requestPicture(email); }

    @Override public void addContact(String email, String groupId, Callback cb) { if (ready(cb)) session.addContact(email, groupId, cb); }
    @Override public void removeContact(String email, Callback cb) { removeContacts(Collections.singletonList(email), cb); }
    @Override public void setBlocked(String email, boolean blocked, Callback cb) { setBlocked(Collections.singletonList(email), blocked, cb); }
    @Override public void removeContacts(List<String> emails, Callback cb) { if (ready(cb)) session.removeContacts(emails, cb); }
    @Override public void setBlocked(List<String> emails, boolean blocked, Callback cb) { if (ready(cb)) session.setBlocked(emails, blocked, cb); }
    @Override public void answerAddRequest(String email, boolean accept) { if (ready(null)) session.answerAddRequest(email, accept); }
    @Override public void addGroup(String name, Callback cb) { if (ready(cb)) session.addGroup(name, cb); }
    @Override public void renameGroup(String id, String name, Callback cb) { if (ready(cb)) session.renameGroup(id, name, cb); }
    @Override public void removeGroup(String id, Callback cb) { if (ready(cb)) session.removeGroup(id, cb); }
    @Override public void moveContact(String email, String from, String to, Callback cb) { if (ready(cb)) session.moveContact(email, from, to, cb); }

    private boolean ready(Callback cb) {
        if (isSignedIn()) return true;
        if (cb != null) cb.onResult(false, "Not signed in");
        return false;
    }

    @Override public void sendMessage(Message m) {
        Session s = session;
        if (s != null) { s.sendMessage(m); return; }
        m.failed = true;
        listener.onSendFailed(m);
    }

    @Override public void sendNudge(String peer) {
        Message m = new Message();
        m.type = Message.Type.NUDGE;
        m.peer = peer;
        Contact self = self();
        m.sender = self == null ? "" : self.email;
        sendMessage(m);
    }

    @Override public void sendTyping(String peer) { Session s = session; if (s != null) s.sendTyping(peer); }
    @Override public void closeConversation(String peer) { Session s = session; if (s != null) s.closeConversation(peer); }

    @Override public Transfer sendFile(String peer, String path) {
        File f = new File(path);
        Transfer t = new Transfer();
        t.id = UUID.randomUUID().toString();
        t.peer = Session.address(peer);
        t.fileName = f.getName();
        t.size = f.length();
        t.path = path;
        t.state = Transfer.State.WAITING;
        Session s = session;
        if (s == null || !f.isFile() || t.size == 0) {
            t.state = Transfer.State.FAILED;
            listener.onTransfer(t);
        } else {
            s.sendFile(t);
        }
        return t;
    }

    @Override public void acceptFile(Transfer t, String destination) { Session s = session; if (s != null) s.acceptFile(t, destination); }
    @Override public void cancelFile(Transfer t) { Session s = session; if (s != null) s.cancelFile(t); }
}
