package github.redsonbr140.msnmessenger.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import github.redsonbr140.msnmessenger.core.ContactWatch.Change;
import github.redsonbr140.msnmessenger.core.ContactWatch.Kind;
import github.redsonbr140.msnmessenger.core.ContactWatch.Seen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What contacts did, and when they were last online, kept per signed-in account. A file of its own, apart from the messages. */
public final class EventStore extends SQLiteOpenHelper {
    private static final int MAX_EVENTS = 1000;

    EventStore(Context c) { super(c, "events.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE event (_id INTEGER PRIMARY KEY AUTOINCREMENT, account TEXT NOT NULL, email TEXT NOT NULL, name TEXT,"
                + " kind TEXT NOT NULL, value TEXT, live INTEGER NOT NULL, time INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX event_account ON event (account, _id)");
        db.execSQL("CREATE TABLE person (account TEXT NOT NULL, email TEXT NOT NULL, name TEXT, message TEXT, seen INTEGER NOT NULL,"
                + " PRIMARY KEY (account, email))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    synchronized void add(String account, List<Change> changes) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Change c : changes) {
                ContentValues v = new ContentValues();
                v.put("account", account); v.put("email", c.email); v.put("name", c.name); v.put("kind", c.kind.name());
                v.put("value", c.value); v.put("live", c.live ? 1 : 0); v.put("time", c.time);
                db.insert("event", null, v);
            }
            db.execSQL("DELETE FROM event WHERE account=? AND _id<=(SELECT _id FROM event WHERE account=? ORDER BY _id DESC LIMIT 1 OFFSET " + MAX_EVENTS + ")",
                    new Object[] { account, account });
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    /** These people were online at this time. */
    synchronized void saw(String account, List<Seen> people, long time) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Seen s : people) {
                ContentValues v = new ContentValues();
                if (s.name != null) v.put("name", s.name);
                if (s.message != null) v.put("message", s.message);
                v.put("seen", time);
                if (db.update("person", v, "account=? AND email=?", new String[] { account, s.email }) > 0) continue;
                v.put("account", account); v.put("email", s.email);
                db.insert("person", null, v);
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    /** Newest first. */
    public synchronized List<Change> events(String account) {
        List<Change> out = new ArrayList<Change>();
        Cursor c = getReadableDatabase().rawQuery("SELECT email, name, kind, value, live, time FROM event WHERE account=? ORDER BY _id DESC", new String[] { account });
        try {
            while (c.moveToNext()) {
                Change e = new Change();
                e.email = c.getString(0); e.name = c.getString(1); e.kind = Kind.valueOf(c.getString(2)); e.value = c.getString(3);
                e.live = c.getInt(4) == 1; e.time = c.getLong(5);
                out.add(e);
            }
        } finally { c.close(); }
        return out;
    }

    /** email: null for everyone. */
    public synchronized void clear(String account, String email) {
        if (email == null) getWritableDatabase().delete("event", "account=?", new String[] { account });
        else getWritableDatabase().delete("event", "account=? AND email=?", new String[] { account, email });
    }

    /** Only the people seen online since this is being recorded. */
    public synchronized Map<String, Long> lastSeen(String account) {
        Map<String, Long> out = new HashMap<String, Long>();
        Cursor c = getReadableDatabase().rawQuery("SELECT email, seen FROM person WHERE account=?", new String[] { account });
        try { while (c.moveToNext()) out.put(c.getString(0), c.getLong(1)); } finally { c.close(); }
        return out;
    }

    /** Address, name and personal message. */
    synchronized List<String[]> known(String account) {
        List<String[]> out = new ArrayList<String[]>();
        Cursor c = getReadableDatabase().rawQuery("SELECT email, name, message FROM person WHERE account=?", new String[] { account });
        try { while (c.moveToNext()) out.add(new String[] { c.getString(0), c.getString(1), c.getString(2) }); } finally { c.close(); }
        return out;
    }
}
