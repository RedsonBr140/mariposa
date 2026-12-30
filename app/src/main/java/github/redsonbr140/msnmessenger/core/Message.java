package github.redsonbr140.msnmessenger.core;

/** One entry in a conversation. */
public class Message {
    public enum Type { TEXT, NUDGE, FILE, VOICE, SYSTEM }

    public Type type = Type.TEXT;
    /** Local database id, or 0. */
    public long id;
    /** The other person's address: the conversation this belongs to. */
    public String peer;
    /** Who sent it; equals peer for incoming messages. */
    public String sender;
    public boolean incoming;
    public String text = "";
    /** Local path for FILE and VOICE. */
    public String filePath;
    public long time = System.currentTimeMillis();
    public boolean offline;
    public boolean failed;
}
