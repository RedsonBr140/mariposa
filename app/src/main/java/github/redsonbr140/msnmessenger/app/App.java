package github.redsonbr140.msnmessenger.app;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Notifications;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.MsnClient;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.msnp.MsnpClient;
import github.redsonbr140.msnmessenger.ui.BaseActivity;
import github.redsonbr140.msnmessenger.ui.chat.FileTransfers;

import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Process-wide state: the protocol client, the session, open conversations, history and settings. */
public class App extends Application {
    /** Something to tell the user on whichever screen is, or next comes, in front. */
    public interface Prompt { void show(BaseActivity screen); }

    private static App instance;

    public MsnClient msn;
    public Events events;
    public Prefs prefs;
    public Accounts accounts;
    public Session session;
    public Store store;
    public AutoReply autoReply;
    public Statuses statuses;
    public ContactEvents contactEvents;
    /** Open chats by peer address, most recently opened last. Main thread only. */
    public final LinkedHashMap<String, Conversation> conversations = new LinkedHashMap<String, Conversation>();
    /** Peer whose conversation is on screen, or null. Set by ConversationActivity in onResume/onPause. */
    public String visiblePeer;
    /** Peer of the message notification that is showing, or null. */
    String announcedPeer;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    private final LinkedList<Prompt> prompts = new LinkedList<Prompt>();
    private BaseActivity front;

    public static App get() { return instance; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        CrashScreen.install(this);
        prefs = new Prefs(this);
        accounts = new Accounts(this);
        store = new Store(this);
        events = new Events();
        autoReply = new AutoReply(this);
        statuses = new Statuses(this);
        session = new Session(this);
        msn = new MsnpClient(getResources().openRawResource(R.raw.ca_roots));
        msn.setListener(events);
        // Registered first, so screens see the session and the conversations already updated.
        events.add(session);
        events.add(statuses);
        events.add(new Events.Adapter() {
            @Override public void onMessage(Message m) { receive(m); }
            @Override public void onSendFailed(Message m) { m.failed = true; save(m); }
            @Override public void onDisplayPicture(String email, byte[] image) { Avatars.received(email, image); }
            @Override public void onAddRequest(String email, String name) { addRequest(email, name); }
            @Override public void onSignedOut(SignInError error, String detail) { if (error != null && session.idle()) explain(error); }
        });
        events.add(autoReply);   // after the message it answers has been recorded, and before any screen
        events.add(contactEvents = new ContactEvents(this));
        FileTransfers.start(this);
        EmulatorRepaint.start();
    }

    /** Address of the signed-in user, or of the last one. */
    public String account() {
        if (session.email() != null) return session.email();
        Contact self = msn.self();
        return self != null ? self.email : prefs.get(Prefs.EMAIL, "").toLowerCase(Locale.US);
    }

    /** Signs in with an account typed by the user, for example one just registered. Keeps the options it had before. */
    public void signIn(String email, String password, boolean hidden) {
        Accounts.Account account = accounts.find(email);
        if (account == null) account = new Accounts.Account(email);
        account.password = password;
        account.hidden = hidden;
        session.signIn(account, false);
    }

    public void signOut() { session.end(); msn.signOut(); }

    public Conversation open(String peer) {
        Conversation c = conversations.get(peer);
        if (c != null) return c;
        conversations.put(peer, c = new Conversation(peer));
        rememberOpenChats();
        return c;
    }

    public void close(String peer) {
        conversations.remove(peer);
        rememberOpenChats();
        if (!Conversation.SYSTEM.equals(peer)) msn.closeConversation(peer);
    }

    private void rememberOpenChats() {
        StringBuilder peers = new StringBuilder();
        for (String peer : conversations.keySet()) if (!Conversation.SYSTEM.equals(peer)) peers.append(peer).append('\n');
        prefs.set(Prefs.OPEN_CHATS + ":" + account(), peers.toString());
    }

    /** Brings back the chats that were open last time, each with its last message; ConversationActivity loads the rest. */
    void restoreOpenChats() {
        String account = account();
        String[] peers = prefs.get(Prefs.OPEN_CHATS + ":" + account, "").split("\n");
        disk.execute(() -> {
            LinkedHashMap<String, List<Message>> found = new LinkedHashMap<String, List<Message>>();
            // Android 4.3 adds spaces to a stored text that ends with a line break.
            for (String peer : peers) if (peer.trim().length() > 0) found.put(peer, store.history(account, peer, Long.MAX_VALUE, 1));
            main.post(() -> {
                if (found.isEmpty() || session.idle() || !account.equals(account())) return;
                for (String peer : found.keySet()) if (!conversations.containsKey(peer)) open(peer).messages.addAll(found.get(peer));
                events.onContactListChanged();
            });
        });
    }

    /** Sends a text the user wrote and records it. */
    public Message send(String peer, String text) {
        autoReply.forget(peer);
        return deliver(peer, text);
    }

    Message deliver(String peer, String text) {
        Message m = new Message();
        m.peer = peer; m.sender = account(); m.text = text;
        open(peer).messages.add(m);
        save(m);
        msn.sendMessage(m);
        return m;
    }

    /** Writes a message to the history in the background. */
    public void save(Message m) {
        String account = account();
        disk.execute(() -> store.save(account, m));
    }

    private void receive(Message m) {
        if (m.type == Message.Type.SYSTEM && (m.peer == null || m.peer.length() == 0)) { systemMessage(m.text, null); return; }
        Conversation c = open(m.peer);
        c.messages.add(m);
        if (m.type == Message.Type.SYSTEM) return;
        if (m.incoming && !m.peer.equals(visiblePeer)) c.unread++;
        save(m);
    }

    /** Adds to the list NotificationActivity shows. about: the contact it concerns, or null. */
    private void systemMessage(String text, String about) {
        if (!prefs.is(Prefs.SYSTEM_MESSAGES, true)) return;
        Message m = new Message();
        m.type = Message.Type.SYSTEM; m.peer = Conversation.SYSTEM; m.sender = about; m.incoming = true; m.text = text;
        Conversation c = open(Conversation.SYSTEM);
        c.messages.add(m);
        c.unread++;
    }

    private void addRequest(String email, String nameWithCodes) {
        String name = nameWithCodes == null ? null : github.redsonbr140.msnmessenger.core.PlusText.plainName(nameWithCodes);
        systemMessage(getString(R.string.shell_add_request, name == null || name.length() == 0 ? email : name, email), email);
        prompt(screen -> screen.askAboutAddRequest(email, name));
    }

    /** Tells why the session ended. */
    private void explain(SignInError error) {
        switch (error) {
            case SIGNED_IN_ELSEWHERE: prompt(screen -> screen.info(getString(R.string.shell_signed_in_elsewhere))); break;
            case SERVER: prompt(screen -> screen.info(getString(R.string.shell_server_error))); break;
            case CERTIFICATE: prompt(screen -> screen.info(getString(R.string.shell_bad_certificate))); break;
            case BAD_CREDENTIALS: prompt(screen -> screen.notice(getString(R.string.errcode_2802))); break;
            case NETWORK: prompt(screen -> screen.notice(getString(R.string.connerror))); break;
        }
    }

    /** Callable from any thread. */
    public void prompt(Prompt p) { main.post(() -> { prompts.add(p); showPrompts(); }); }

    /** Called by BaseActivity in onResume, and leaveFront in onPause. */
    public void setFront(BaseActivity screen) {
        front = screen;
        main.post(this::arrived);
    }

    public void leaveFront(BaseActivity screen) { if (front == screen) front = null; }

    /** Whether one of our screens is in front of the user. */
    public boolean inFront() { return front != null; }

    /** Runs after the screen's own onResume has finished, so visiblePeer is up to date. */
    private void arrived() {
        showPrompts();
        if (visiblePeer != null && visiblePeer.equals(announcedPeer)) { announcedPeer = null; Notifications.cancelMessage(this); }
    }

    private void showPrompts() {
        while (front != null && front.canPrompt() && !prompts.isEmpty()) prompts.removeFirst().show(front);
    }

    /** Conversations with something new: the number on the chats tab. */
    public int unreadConversations() {
        int n = 0;
        for (Conversation c : conversations.values()) if (c.unread > 0) n++;
        return n;
    }

    public int unreadTotal() {
        int n = 0;
        for (Conversation c : conversations.values()) n += c.unread;
        return n;
    }
}
