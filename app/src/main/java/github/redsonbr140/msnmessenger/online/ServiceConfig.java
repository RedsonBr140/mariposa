package github.redsonbr140.msnmessenger.online;

import android.content.Context;
import android.util.Log;

import github.redsonbr140.msnmessenger.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Addresses and keys of the web services, read once from res/raw/defaultconfig.cfg, where each key is documented. */
public final class ServiceConfig {
    public static final String NEWS_URL = "news.url", ADS_URL = "ads.url", UPDATE_URL = "update.url",
            WEIBO_APP_KEY = "weibo.app_key", WEIBO_REDIRECT_URI = "weibo.redirect_uri", WEIBO_SHARE_URL = "weibo.share_url",
            REGISTER_URL = "register.url", REGISTER_TERMS_URL = "register.terms_url", FEEDBACK_URL = "feedback.url", WEB_HOSTS = "web.hosts";

    private static Map<String, String> values;

    private ServiceConfig() { }

    /** The value, or "" when it is not set. */
    public static synchronized String get(Context context, String key) {
        if (values == null) values = read(context);
        String value = values.get(key);
        return value == null ? "" : value;
    }

    private static Map<String, String> read(Context context) {
        Map<String, String> out = new HashMap<String, String>();
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getResources().openRawResource(R.raw.defaultconfig), "UTF-8"));
            try {
                for (String line; (line = in.readLine()) != null; ) {
                    int equals = line.indexOf('=');
                    if (line.startsWith("#") || equals < 1) continue;
                    out.put(line.substring(0, equals).trim(), line.substring(equals + 1).trim());
                }
            } finally { in.close(); }
        } catch (IOException e) {
            Log.w("ServiceConfig", "Cannot read the configuration", e);
        }
        return out;
    }
}
