package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.WebViewSafety;

import java.util.Arrays;
import java.util.List;

/** What the browser tab and the Weibo sign-in page have in common. */
public final class WebPages {
    /** Links of these kinds are left to other applications; every other unknown kind is ignored. */
    private static final List<String> EXTERNAL = Arrays.asList("tel", "mailto", "sms", "smsto", "geo", "market", "irc", "ircs");

    private WebPages() { }

    /** Scripts on, access to local files and other applications' content off. */
    public static void setUp(WebView web) {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setSavePassword(false);
        s.setGeolocationEnabled(false);
        WebViewSafety.restrict(web);
    }

    public static boolean isWeb(String url) {
        return url != null && (url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8));
    }

    /** Offers a link that is not a web page to the phone's other applications. */
    public static void openOther(Activity activity, String url) {
        String scheme = Uri.parse(url).getScheme();
        if (scheme == null || !EXTERNAL.contains(scheme.toLowerCase(java.util.Locale.US))) return;
        openOutside(activity, url);
    }

    /** Opens an address in whatever application handles it, usually the phone's browser. */
    public static boolean openOutside(Activity activity, String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.web_no_app, Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    /** Replaces the page with a plain explanation. */
    public static void showError(WebView web, String url, String reason) {
        String html = "<html><head><meta name=\"viewport\" content=\"width=device-width\"></head>"
                + "<body style=\"font-family:sans-serif;margin:24px 16px\"><h3>" + web.getContext().getString(R.string.web_error_title) + "</h3><p>"
                + TextUtils.htmlEncode(reason) + "</p><p style=\"color:gray;word-wrap:break-word\">" + TextUtils.htmlEncode(url) + "</p></body></html>";
        web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }
}
