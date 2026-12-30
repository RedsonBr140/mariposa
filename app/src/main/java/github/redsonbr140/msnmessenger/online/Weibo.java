package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.CookieSyncManager;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.Prefs;
import github.redsonbr140.msnmessenger.ui.WeiboAssistActivity;
import github.redsonbr140.msnmessenger.ui.WeiboLoginActivity;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sina Weibo, over its OAuth 2 API. The implicit flow gives the phone a token without an App Secret, which could not be
 * kept secret in a published application. Tokens are kept per messenger account.
 */
public final class Weibo {
    public static final int MAX_LENGTH = 140;
    /** Extras of the Weibo screens: what to offer for posting. */
    public static final String TEXT = "text", IMAGE = "image";

    /** A bubble in the assistant. */
    public static final class Line {
        public final boolean own;
        public final String text;

        Line(boolean own, String text) { this.own = own; this.text = text; }
    }

    /** The assistant's conversation, for as long as the process lives. Main thread only. */
    public static final List<Line> LINES = new ArrayList<Line>();

    private static final String API = "https://api.weibo.com/";
    private static final int MAX_ANSWER = 256 * 1024;

    private Weibo() { }

    /** Opens the assistant, or the link dialog when no account is linked. */
    public static void open(Activity activity) { share(activity, null, null); }

    /** Opens the assistant with this text and picture ready; the user decides whether to post them. */
    public static void share(Activity activity, String text, String imagePathOrNull) {
        activity.startActivity(new Intent(activity, isLinked() ? WeiboAssistActivity.class : WeiboLoginActivity.class)
                .putExtra(TEXT, text).putExtra(IMAGE, imagePathOrNull));
    }

    public static boolean isConfigured(Context context) {
        return ServiceConfig.get(context, ServiceConfig.WEIBO_APP_KEY).length() > 0
                && ServiceConfig.get(context, ServiceConfig.WEIBO_REDIRECT_URI).length() > 0;
    }

    public static boolean isLinked() {
        Prefs prefs = App.get().prefs;
        return prefs.get(tokenKey(), "").length() > 0 && prefs.getLong(expiresKey()) > System.currentTimeMillis();
    }

    public static String authorizeUrl(Context context, String state) {
        Uri.Builder url = Uri.parse(API + "oauth2/authorize").buildUpon()
                .appendQueryParameter("client_id", ServiceConfig.get(context, ServiceConfig.WEIBO_APP_KEY))
                .appendQueryParameter("redirect_uri", ServiceConfig.get(context, ServiceConfig.WEIBO_REDIRECT_URI))
                .appendQueryParameter("response_type", "token")
                .appendQueryParameter("display", "mobile")
                .appendQueryParameter("state", state);
        // The page is in Chinese unless it is told otherwise.
        if (!"zh".equals(Locale.getDefault().getLanguage())) url.appendQueryParameter("language", "en");
        return url.build().toString();
    }

    /** Whether this is the registered redirect address, whose parameters hold the outcome. */
    public static boolean isRedirect(Context context, String url) {
        String redirect = ServiceConfig.get(context, ServiceConfig.WEIBO_REDIRECT_URI);
        if (url == null || !url.startsWith(redirect)) return false;
        return url.length() == redirect.length() || "?#".indexOf(url.charAt(redirect.length())) >= 0;
    }

    /** Stores the token found in a redirect. Returns null, or what went wrong in words for the user. */
    public static String finishLinking(Context context, String redirect, String state) {
        Uri uri = Uri.parse(redirect);
        // Tokens arrive in the fragment and errors in the query; read both the same way.
        String parameters = (uri.getEncodedQuery() == null ? "" : uri.getEncodedQuery())
                + "&" + (uri.getEncodedFragment() == null ? "" : uri.getEncodedFragment());
        Uri answer = Uri.parse("https://answer/?" + parameters);
        String token = answer.getQueryParameter("access_token"), expires = answer.getQueryParameter("expires_in");
        if (token == null || token.length() == 0) {
            if (answer.getQueryParameter("code") != null) return context.getString(R.string.weibo_no_implicit);
            String description = answer.getQueryParameter("error_description");
            return description != null ? description : context.getString(R.string.weibo_link_failed);
        }
        String returned = answer.getQueryParameter("state");
        if (returned != null && !returned.equals(state)) return context.getString(R.string.weibo_link_failed);
        long seconds;
        try { seconds = Long.parseLong(expires); } catch (NumberFormatException e) { seconds = 24 * 3600; }
        Prefs prefs = App.get().prefs;
        prefs.set(tokenKey(), token);
        prefs.set(expiresKey(), System.currentTimeMillis() + seconds * 1000);
        return null;
    }

    /** Forgets the account, here and in the browser, and tells Weibo to withdraw the permission. */
    public static void unlink(Context context) {
        String token = App.get().prefs.get(tokenKey(), "");
        forgetToken();
        LINES.clear();
        CookieSyncManager.createInstance(context);
        CookieManager.getInstance().removeAllCookie();
        if (token.length() == 0) return;
        Context app = context.getApplicationContext();
        Background.run(null, () -> Http.post(app, API + "oauth2/revokeoauth2", "application/x-www-form-urlencoded",
                form(Collections.singletonMap("access_token", token)), MAX_ANSWER), (r, e) -> { });
    }

    /** What is posted: the text and the link that Weibo demands, unless the text already has it. */
    public static String withLink(Context context, String text) {
        String link = ServiceConfig.get(context, ServiceConfig.WEIBO_SHARE_URL);
        return link.length() == 0 || text.contains(link) ? text : text + " " + link;
    }

    /** Adds the user's bubble to LINES, posts in the background and adds the answer. `done` runs on the main thread, if the activity is still there. */
    public static void post(Activity activity, String text, String imagePath, String bubble, Runnable done) {
        LINES.add(new Line(true, bubble));
        Context app = activity.getApplicationContext();
        String token = App.get().prefs.get(tokenKey(), "");
        String status = withLink(app, text);
        Background.run(null, () -> send(app, token, status, imagePath), (error, failure) -> {
            String line = failure != null ? app.getString(R.string.connerror) : error != null ? error : app.getString(R.string.weibo_release_success);
            LINES.add(new Line(false, line));
            if (!activity.isFinishing()) done.run();
        });
    }

    /** Returns null on success, or the message to show. */
    private static String send(Context context, String token, String status, String imagePath) throws Exception {
        Map<String, String> fields = new LinkedHashMap<String, String>();
        fields.put("access_token", token);
        fields.put("status", status);
        fields.put("rip", ownAddress());
        String type = "application/x-www-form-urlencoded";
        byte[] body;
        if (imagePath == null) {
            body = form(fields);
        } else {
            byte[] picture = Pictures.jpeg(imagePath);
            if (picture == null) return context.getString(R.string.weibo_bad_picture);
            String boundary = "----messenger" + Long.toHexString(System.nanoTime());
            type = "multipart/form-data; boundary=" + boundary;
            body = multipart(boundary, fields, picture);
        }
        Http.Response r = Http.post(context, API + "2/statuses/share.json", type, body, MAX_ANSWER);
        return r.ok() ? null : describe(context, r);
    }

    private static String describe(Context context, Http.Response r) throws IOException {
        int code = 0;
        String message = "HTTP " + r.status;
        try {
            JSONObject o = new JSONObject(r.text());
            code = o.optInt("error_code");
            message = o.optString("error", message);
        } catch (JSONException e) { /* not an API answer: the status says it all */ }
        switch (code) {
            case 10014: return context.getString(R.string.weibo_error_10014);
            case 20012: return context.getString(R.string.weibo_error_20012);
            case 20016: return context.getString(R.string.weibo_error_20016);
            case 20019: return context.getString(R.string.weibo_error_20019);
            case 20032: return context.getString(R.string.weibo_error_20032);
            case 20033: return context.getString(R.string.weibo_error_20033);
            // The token is wrong, expired, withdrawn or no longer valid after a password change.
            case 21314: case 21315: case 21316: case 21317: case 21319: case 21327: case 21332:
                forgetToken();
                return context.getString(R.string.weibo_link_again);
            default: return context.getString(R.string.weibo_refused, message, code);
        }
    }

    private static byte[] form(Map<String, String> fields) throws IOException {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> f : fields.entrySet())
            s.append(s.length() == 0 ? "" : "&").append(f.getKey()).append('=').append(URLEncoder.encode(f.getValue(), "UTF-8"));
        return s.toString().getBytes("UTF-8");
    }

    private static byte[] multipart(String boundary, Map<String, String> fields, byte[] picture) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(picture.length + 1024);
        for (Map.Entry<String, String> f : fields.entrySet())
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f.getKey() + "\"\r\n\r\n"
                    + f.getValue() + "\r\n").getBytes("UTF-8"));
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"pic\"; filename=\"picture.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes("UTF-8"));
        out.write(picture);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
        return out.toByteArray();
    }

    /** Weibo requires the poster's address; this is the one the phone knows, which may be a private one. */
    private static String ownAddress() throws IOException {
        for (NetworkInterface i : Collections.list(NetworkInterface.getNetworkInterfaces()))
            for (InetAddress a : Collections.list(i.getInetAddresses()))
                if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
        return "127.0.0.1";
    }

    private static void forgetToken() {
        Prefs prefs = App.get().prefs;
        prefs.remove(tokenKey());
        prefs.remove(expiresKey());
    }

    private static String tokenKey() { return Prefs.WEIBO_TOKEN + ":" + App.get().account(); }
    private static String expiresKey() { return Prefs.WEIBO_EXPIRES + ":" + App.get().account(); }
}
