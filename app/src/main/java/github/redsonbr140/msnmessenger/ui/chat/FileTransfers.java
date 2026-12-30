package github.redsonbr140.msnmessenger.ui.chat;

import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.AutoAccept;
import github.redsonbr140.msnmessenger.app.Conversation;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.FileRules;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.core.Transfer;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Keeps a chat entry for every file transfer, whether or not its chat is on screen. Main thread only. */
public final class FileTransfers extends Events.Adapter {
    /** The original names every voice clip like this, and so do we; a file so named is shown as a clip. */
    static final String VOICE_PREFIX = "recorder_", VOICE_SUFFIX = ".amr";
    private static final Pattern VOICE_NAME = Pattern.compile("recorder_[^/\\\\]*\\.amr", Pattern.CASE_INSENSITIVE);
    /** Fifteen seconds of AMR is about 24 KB; anything much larger is not a clip and must be accepted by hand. */
    private static final long MAX_VOICE = 256 * 1024;

    private static FileTransfers instance;

    private final App app;
    private final Map<Transfer, FileMessage> entries = new IdentityHashMap<Transfer, FileMessage>();

    private FileTransfers(App app) { this.app = app; }

    /** Call once at startup, before any screen registers for events. Further calls do nothing. */
    public static void start(App app) {
        if (instance != null) return;
        instance = new FileTransfers(app);
        app.events.add(instance);
    }

    public static void send(String peer, String path, boolean voice) { instance.offer(peer, path, voice); }

    private void offer(String peer, String path, boolean voice) {
        FileMessage m = new FileMessage();
        m.peer = peer;
        m.sender = app.account();
        m.type = voice ? Message.Type.VOICE : Message.Type.FILE;
        m.text = new File(path).getName();
        m.filePath = path;
        m.transfer = app.msn.sendFile(peer, path);
        app.open(peer).messages.add(m);
        if (m.transfer == null) finish(m); else entries.put(m.transfer, m);
    }

    /** True while a transfer with this contact is waiting or running; the original allows one at a time. */
    public static boolean busy(String peer) { return !instance.active(peer).isEmpty(); }

    private List<FileMessage> active(String peer) {
        List<FileMessage> out = new ArrayList<FileMessage>();
        for (FileMessage m : entries.values()) if (m.isActive() && (peer == null || m.peer.equals(peer))) out.add(m);
        return out;
    }

    /** Picks a new file in the MSN folder and starts receiving. Reports false if it cannot be created. */
    public static void accept(FileMessage m, Work.Done<Boolean> done) {
        Transfer t = m.transfer;
        if (m.filePath != null) return;
        Work.run(() -> {
            try {
                return ChatFiles.create(ChatFiles.receivedDir(), t.fileName).getPath();
            } catch (IOException e) {
                return null;
            }
        }, path -> {
            if (path != null && t.state == Transfer.State.OFFERED && m.filePath == null) {
                m.filePath = path;
                App.get().msn.acceptFile(t, path);
            } else if (path != null) {
                delete(path);
            }
            done.on(path != null);
        });
    }

    public static void cancel(FileMessage m) {
        if (!m.isActive()) return;
        m.cancelledHere = true;
        App.get().msn.cancelFile(m.transfer);
    }

    /** Before a chat is closed. */
    public static void cancelAll(String peer) { for (FileMessage m : instance.active(peer)) cancel(m); }

    @Override public void onTransfer(Transfer t) {
        FileMessage m = entries.get(t);
        if (m == null) {
            if (!t.incoming || t.state != Transfer.State.OFFERED) return;
            m = received(t);
        }
        if (!m.isActive()) finish(m);
    }

    private FileMessage received(Transfer t) {
        FileMessage m = new FileMessage();
        m.peer = t.peer;
        m.sender = t.peer;
        m.incoming = true;
        m.text = ChatFiles.safeName(t.fileName);
        m.transfer = t;
        boolean voice = t.size > 0 && t.size <= MAX_VOICE && t.fileName != null && VOICE_NAME.matcher(t.fileName).matches();
        m.type = voice ? Message.Type.VOICE : Message.Type.FILE;
        entries.put(t, m);
        Conversation c = app.open(t.peer);
        c.messages.add(m);
        if (!t.peer.equals(app.visiblePeer)) c.unread++;
        // The original delivers clips without asking. Limited to small clips from people on the list.
        Contact from = app.msn.contact(t.peer);
        if (voice && from != null && from.contactId != null && !from.blocked && ChatFiles.mounted()) accept(m, ok -> { });
        else if (wanted(t, from)) {
            m.automatic = true;
            accept(m, ok -> m.automatic = ok);   // if it cannot be saved, the offer stays for the user to answer
        }
        return m;
    }

    /** Whether the user chose to receive this contact's files without being asked. They are only saved, never opened. */
    private boolean wanted(Transfer t, Contact from) {
        if (from == null || !AutoAccept.on(from)) return false;
        int arriving = 0;
        long bytes = 0;
        for (FileMessage m : active(null)) if (m.incoming && (m.automatic || m.filePath != null)) { arriving++; bytes += m.transfer.size - m.transfer.done; }
        return FileRules.acceptByItself(true, from, t.size, ChatFiles.free(), arriving, bytes);
    }

    private void finish(FileMessage m) {
        if (m.finished) return;
        m.finished = true;
        if (m.transfer != null) entries.remove(m.transfer);
        Transfer.State s = m.transfer == null ? Transfer.State.FAILED : m.transfer.state;
        m.failed = s == Transfer.State.FAILED;
        if (s != Transfer.State.DONE && m.incoming && m.filePath != null) {
            delete(m.filePath);
            m.filePath = null;
        }
        // Declined and cancelled offers are not kept: history has no way to tell them from failures.
        if (s == Transfer.State.DONE || m.failed) app.save(m);
    }

    static void delete(String path) { Work.run(() -> { new File(path).delete(); }); }

    @Override public void onSignedOut(SignInError error, String detail) {
        for (FileMessage m : active(null)) {
            m.transfer.state = Transfer.State.FAILED;
            finish(m);
        }
        entries.clear();
    }
}
