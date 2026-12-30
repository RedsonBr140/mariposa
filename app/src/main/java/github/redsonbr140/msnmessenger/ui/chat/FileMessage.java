package github.redsonbr140.msnmessenger.ui.chat;

import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.Transfer;

/** A chat entry for a transfer made in this session. Entries read back from history are plain messages. */
public final class FileMessage extends Message {
    public Transfer transfer;
    boolean cancelledHere;
    boolean finished;
    /** Being accepted without having asked the user. */
    boolean automatic;

    /** The other side still has to act, or data is moving. */
    public boolean isActive() {
        if (transfer == null) return false;
        Transfer.State s = transfer.state;
        return s == Transfer.State.OFFERED || s == Transfer.State.WAITING || s == Transfer.State.RUNNING;
    }

    public int percent() {
        return transfer == null || transfer.size <= 0 ? 0 : (int) Math.min(100, transfer.done * 100 / transfer.size);
    }
}
