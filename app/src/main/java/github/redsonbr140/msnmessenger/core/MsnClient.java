package github.redsonbr140.msnmessenger.core;

import java.util.List;

/**
 * The messenger protocol as the app sees it. No method blocks on the network: results arrive through
 * MsnListener. A mutation that fails is rolled back and re-published. Getters are safe on any thread
 * and return snapshots.
 */
public interface MsnClient {
    interface Callback { void onResult(boolean ok, String error); }

    void setListener(MsnListener listener);

    void signIn(String email, String password, Presence initial);
    void signOut();
    boolean isSignedIn();

    Contact self();
    /** Forward list only. */
    List<Contact> contacts();
    List<Group> groups();
    /** Null when unknown. */
    Contact contact(String email);

    void setPresence(Presence presence);
    void setDisplayName(String name);
    void setPersonalMessage(String text);
    /** Offers this picture to contacts for as long as we are signed in. PNG or JPEG bytes, or null for none. */
    void setDisplayPicture(byte[] image);
    /** Keeps the picture on the server, for people who see us offline and for our other devices. */
    void storeDisplayPicture(byte[] image);
    /** Asks the server, and also the contact when online. onDisplayPicture may be called for each, or not at all. */
    void requestDisplayPicture(String email);

    void addContact(String email, String groupId, Callback callback);
    void removeContact(String email, Callback callback);
    void setBlocked(String email, boolean blocked, Callback callback);
    /** Several at once, in order, stopping at the first failure. */
    void removeContacts(List<String> emails, Callback callback);
    void setBlocked(List<String> emails, boolean blocked, Callback callback);
    void answerAddRequest(String email, boolean accept);
    void addGroup(String name, Callback callback);
    void renameGroup(String groupId, String name, Callback callback);
    void removeGroup(String groupId, Callback callback);
    void moveContact(String email, String fromGroupId, String toGroupId, Callback callback);

    /** Sends as an offline message when the contact is offline. */
    void sendMessage(Message message);
    void sendTyping(String peer);
    void sendNudge(String peer);
    void closeConversation(String peer);

    Transfer sendFile(String peer, String path);
    void acceptFile(Transfer transfer, String destination);
    void cancelFile(Transfer transfer);
}
