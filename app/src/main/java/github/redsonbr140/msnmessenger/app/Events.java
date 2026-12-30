package github.redsonbr140.msnmessenger.app;

import android.os.Handler;
import android.os.Looper;

import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.MsnListener;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.core.Transfer;

import java.util.concurrent.CopyOnWriteArrayList;

/** Fans protocol events out to screens, always on the main thread. Register in onResume/onCreate and remove symmetrically. */
public final class Events implements MsnListener {
    /** Convenience base so a screen overrides only what it needs. */
    public static class Adapter implements MsnListener {
        public void onSignInProgress(SignInStep step) { }
        public void onSignedIn() { }
        public void onSignedOut(SignInError error, String detail) { }
        public void onContactListChanged() { }
        public void onContactChanged(Contact contact) { }
        public void onAddRequest(String email, String displayName) { }
        public void onMessage(Message message) { }
        public void onTyping(String peer) { }
        public void onSendFailed(Message message) { }
        public void onDisplayPicture(String email, byte[] image) { }
        public void onTransfer(Transfer transfer) { }
    }

    private interface Call { void on(MsnListener l); }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<MsnListener> listeners = new CopyOnWriteArrayList<MsnListener>();

    public void add(MsnListener l) { listeners.addIfAbsent(l); }
    public void remove(MsnListener l) { listeners.remove(l); }

    private void post(final Call c) {
        main.post(new Runnable() {
            public void run() { for (MsnListener l : listeners) c.on(l); }
        });
    }

    public void onSignInProgress(SignInStep step) { post(l -> l.onSignInProgress(step)); }
    public void onSignedIn() { post(l -> l.onSignedIn()); }
    public void onSignedOut(SignInError error, String detail) { post(l -> l.onSignedOut(error, detail)); }
    public void onContactListChanged() { post(l -> l.onContactListChanged()); }
    public void onContactChanged(Contact contact) { post(l -> l.onContactChanged(contact)); }
    public void onAddRequest(String email, String name) { post(l -> l.onAddRequest(email, name)); }
    public void onMessage(Message message) { post(l -> l.onMessage(message)); }
    public void onTyping(String peer) { post(l -> l.onTyping(peer)); }
    public void onSendFailed(Message message) { post(l -> l.onSendFailed(message)); }
    public void onDisplayPicture(String email, byte[] image) { post(l -> l.onDisplayPicture(email, image)); }
    public void onTransfer(Transfer transfer) { post(l -> l.onTransfer(transfer)); }
}
