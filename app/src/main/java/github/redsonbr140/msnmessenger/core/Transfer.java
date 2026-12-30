package github.redsonbr140.msnmessenger.core;

/** A file transfer. Updated by the protocol; observe through MsnListener.onTransfer. */
public class Transfer {
    public enum State { OFFERED, WAITING, RUNNING, DONE, DECLINED, CANCELLED, FAILED }

    public String id;
    public String peer;
    public boolean incoming;
    public String fileName;
    public long size;
    public volatile long done;
    /** Source when sending, destination when receiving. */
    public String path;
    public volatile State state = State.OFFERED;
}
