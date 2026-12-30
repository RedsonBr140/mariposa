package github.redsonbr140.msnmessenger.core;

/** Protocol events. Called on protocol threads: UI code uses app.Events, which re-posts them to the main thread. */
public interface MsnListener {
    void onSignInProgress(SignInStep step);
    /** Contact list is complete and presence has been sent. */
    void onSignedIn();
    /** error is null after a requested sign-out. detail is for logs, never contains secrets. */
    void onSignedOut(SignInError error, String detail);
    void onContactListChanged();
    void onContactChanged(Contact contact);
    /** Someone added us and is awaiting a decision. */
    void onAddRequest(String email, String displayName);
    void onMessage(Message message);
    void onTyping(String peer);
    void onSendFailed(Message message);
    /** Also called after signing in, with the picture the server keeps for the user. */
    void onDisplayPicture(String email, byte[] image);
    void onTransfer(Transfer transfer);

    enum SignInStep { CONNECTING, AUTHENTICATING, SYNCING, LOADING_CONTACTS }
}
