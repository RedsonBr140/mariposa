package github.redsonbr140.msnmessenger.online;

import github.redsonbr140.msnmessenger.app.Prefs;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The browser's bookmarks, oldest first. Main thread only. */
public final class Bookmarks {
    public static final class Bookmark {
        public String title, url;
        public final String created;

        Bookmark(String title, String url, String created) { this.title = title; this.url = url; this.created = created; }
    }

    private static final String KEY = "bookmarks";

    private final Prefs prefs;
    private final List<Bookmark> list = new ArrayList<Bookmark>();

    public Bookmarks(Prefs prefs) {
        this.prefs = prefs;
        try {
            JSONArray saved = new JSONArray(prefs.get(KEY, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject o = saved.getJSONObject(i);
                list.add(new Bookmark(o.getString("title"), o.getString("url"), o.optString("created")));
            }
        } catch (JSONException e) {
            list.clear();
        }
    }

    public List<Bookmark> all() { return list; }

    /** Whether a bookmark other than `except` already has this title. */
    public boolean hasTitle(String title, Bookmark except) {
        for (Bookmark b : list) if (b != except && b.title.equals(title)) return true;
        return false;
    }

    public void add(String title, String url) {
        list.add(new Bookmark(title, url, new SimpleDateFormat("yyyy-M-d-H-m", Locale.US).format(new Date())));
        save();
    }

    public void remove(Bookmark b) { list.remove(b); save(); }

    public void save() {
        JSONArray out = new JSONArray();
        try {
            for (Bookmark b : list)
                out.put(new JSONObject().put("title", b.title).put("url", b.url).put("created", b.created));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs.set(KEY, out.toString());
    }
}
