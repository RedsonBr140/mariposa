package github.redsonbr140.msnmessenger.compat;

import android.annotation.TargetApi;
import android.net.http.SslError;
import android.webkit.WebSettings;
import android.webkit.WebView;

/** Hardening that Android 2.3 does not have, or needs in another form. */
public final class WebViewSafety {
    private WebViewSafety() { }

    @TargetApi(21)
    public static void restrict(WebView web) {
        WebSettings s = web.getSettings();
        if (Compat.atLeast(11)) {
            s.setAllowContentAccess(false);
            // Objects that Android 3.0 to 4.1 add by themselves and that let a page run code.
            web.removeJavascriptInterface("searchBoxJavaBridge_");
            web.removeJavascriptInterface("accessibility");
            web.removeJavascriptInterface("accessibilityTraversal");
        }
        if (Compat.atLeast(16)) {
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
        }
        if (Compat.atLeast(21)) s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    }

    /** The address with the bad certificate, or null when this version does not tell (before Android 4.0). */
    @TargetApi(14)
    public static String url(SslError error) { return Compat.atLeast(14) ? error.getUrl() : null; }
}
