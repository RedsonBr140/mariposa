package github.redsonbr140.msnmessenger.core;

/** Which offered files are received without asking. */
public final class FileRules {
    public static final long MAX_AUTOMATIC = 10 * 1024 * 1024;
    /** Stays free on the storage card. */
    static final long KEEP_FREE = 20 * 1024 * 1024;
    static final int MAX_AT_ONCE = 5;

    private FileRules() { }

    /**
     * chosen: the user turned this on for the contact. from: the sender's entry, or null for a stranger.
     * free: space on the card, 0 without one. arriving, arrivingBytes: accepted files from anyone that are not complete yet.
     */
    public static boolean acceptByItself(boolean chosen, Contact from, long size, long free, int arriving, long arrivingBytes) {
        return chosen && from != null && from.contactId != null && !from.blocked && size > 0 && size <= MAX_AUTOMATIC
                && arriving < MAX_AT_ONCE && free - arrivingBytes - size >= KEEP_FREE;
    }
}
