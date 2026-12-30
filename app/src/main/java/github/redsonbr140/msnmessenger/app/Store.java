package github.redsonbr140.msnmessenger.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import github.redsonbr140.msnmessenger.core.Message;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Conversation history, kept per signed-in account. */
public final class Store extends SQLiteOpenHelper {
    Store(Context c) { super(c, "history.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE message (_id INTEGER PRIMARY KEY AUTOINCREMENT, account TEXT NOT NULL, peer TEXT NOT NULL,"
                + " sender TEXT NOT NULL, incoming INTEGER NOT NULL, type TEXT NOT NULL, body TEXT, path TEXT, time INTEGER NOT NULL,"
                + " offline INTEGER NOT NULL, failed INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX message_peer ON message (account, peer, time)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    public synchronized void save(String account, Message m) {
        ContentValues v = new ContentValues();
        v.put("account", account); v.put("peer", m.peer); v.put("sender", m.sender == null ? account : m.sender);
        v.put("incoming", m.incoming ? 1 : 0); v.put("type", m.type.name()); v.put("body", m.text); v.put("path", m.filePath);
        v.put("time", m.time); v.put("offline", m.offline ? 1 : 0); v.put("failed", m.failed ? 1 : 0);
        if (m.id == 0) m.id = getWritableDatabase().insert("message", null, v);
        else getWritableDatabase().update("message", v, "_id=?", new String[] { String.valueOf(m.id) });
    }

    /**
     * For reading a long history in parts: the messages next to a point in time, nearest first; later ones, or else earlier ones.
     * Give the time and id of the last one read to go on from there.
     */
    public synchronized List<Message> page(String account, String peer, long time, long id, boolean later, int limit) {
        List<Message> out = new ArrayList<Message>();
        String than = later ? ">" : "<", order = later ? "" : " DESC", at = String.valueOf(time);
        Cursor c = getReadableDatabase().query("message", null, "account=? AND peer=? AND time" + than + "=? AND (time" + than + "? OR _id" + than + "?)",
                new String[] { account, peer, at, at, String.valueOf(id) }, null, null, "time" + order + ", _id" + order, String.valueOf(limit));
        try {
            while (c.moveToNext()) out.add(read(c, peer));
        } finally { c.close(); }
        return out;
    }

    /** Oldest first; the newest `limit` messages before `before` (exclusive, use Long.MAX_VALUE for the latest). */
    public synchronized List<Message> history(String account, String peer, long before, int limit) {
        List<Message> out = new ArrayList<Message>();
        Cursor c = getReadableDatabase().query("message", null, "account=? AND peer=? AND time<?",
                new String[] { account, peer, String.valueOf(before) }, null, null, "time DESC, _id DESC", String.valueOf(limit));
        try {
            while (c.moveToNext()) {
                out.add(0, read(c, peer));
            }
        } finally { c.close(); }
        return out;
    }

    /** When the newest message with each contact was sent or received. */
    public synchronized Map<String, Long> lastChats(String account) {
        Map<String, Long> out = new HashMap<String, Long>();
        Cursor c = getReadableDatabase().rawQuery("SELECT peer, MAX(time) FROM message WHERE account=? GROUP BY peer", new String[] { account });
        try { while (c.moveToNext()) out.put(c.getString(0), c.getLong(1)); } finally { c.close(); }
        return out;
    }

    private static Message read(Cursor c, String peer) {
        Message m = new Message();
        m.id = c.getLong(c.getColumnIndex("_id")); m.peer = peer; m.sender = c.getString(c.getColumnIndex("sender"));
        m.incoming = c.getInt(c.getColumnIndex("incoming")) == 1;
        m.type = Message.Type.valueOf(c.getString(c.getColumnIndex("type")));
        m.text = c.getString(c.getColumnIndex("body")); m.filePath = c.getString(c.getColumnIndex("path"));
        m.time = c.getLong(c.getColumnIndex("time")); m.offline = c.getInt(c.getColumnIndex("offline")) == 1;
        m.failed = c.getInt(c.getColumnIndex("failed")) == 1;
        return m;
    }

    public synchronized void clear(String account, String peer) {
        getWritableDatabase().delete("message", "account=? AND peer=?", new String[] { account, peer });
    }
}
