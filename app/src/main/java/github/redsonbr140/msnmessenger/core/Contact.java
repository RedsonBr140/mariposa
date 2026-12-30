package github.redsonbr140.msnmessenger.core;

import java.util.ArrayList;
import java.util.List;

/** A contact, or the signed-in user. Mutated only by the protocol, which publishes changes through MsnListener. */
public class Contact {
    /** Lower-case account address; the identity of a contact everywhere in the app. */
    public final String email;
    /** Address book GUID, or null if the contact is not in the address book. */
    public volatile String contactId;
    public volatile String displayName;
    public volatile String personalMessage = "";
    public volatile Presence presence = Presence.OFFLINE;
    public volatile boolean blocked;
    /** Whether this person has the user as a contact; null when the server did not tell. */
    public volatile Boolean hasUser;
    public volatile long capabilities;
    /** Raw MSNObject XML for the display picture, or null. */
    public volatile String msnObject;
    /** Group GUIDs; replaced as a whole, never modified in place. */
    public volatile List<String> groupIds = new ArrayList<String>();

    public Contact(String email) {
        this.email = email.toLowerCase(java.util.Locale.US);
        this.displayName = this.email;
    }

    public boolean isOnline() { return presence != Presence.OFFLINE && presence != Presence.HIDDEN; }
}
