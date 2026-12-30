package github.redsonbr140.msnmessenger.app;

import github.redsonbr140.msnmessenger.core.Message;

import java.util.ArrayList;
import java.util.List;

/** An open chat. Main thread only. */
public final class Conversation {
    /** Peer of the conversation that collects system messages. */
    public static final String SYSTEM = "system";

    public final String peer;
    public final List<Message> messages = new ArrayList<Message>();
    public int unread;
    public String draft = "";

    Conversation(String peer) { this.peer = peer; }

    public Message last() { return messages.isEmpty() ? null : messages.get(messages.size() - 1); }
}
