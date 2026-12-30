package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.http.SslError;
import android.webkit.SslErrorHandler;
import android.webkit.WebView;


import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.PageLoader;
import github.redsonbr140.msnmessenger.compat.WebViewSafety;

import java.io.IOException;

/** Keeps web pages inside the view, hands other links to the phone, and explains failures. Bad certificates are never accepted. */
public class PageClient extends PageLoader {
    private static final int MAX_FILE = 4 * 1024 * 1024;

    private final Activity activity;
    private String mainUrl;
    private boolean contentSeen;
    private String failedUrl;

    public PageClient(Activity activity) { this.activity = activity; }

    @Override protected String ownHosts() { return ServiceConfig.get(activity, ServiceConfig.WEB_HOSTS); }

    @Override protected Object[] load(String url) {
        try {
            Http.Response r = Http.get(activity, url, MAX_FILE);
            return r.ok() ? new Object[] { r.type, r.body } : null;
        } catch (IOException e) {
            return null; // the WebView tries for itself and reports the error
        }
    }

    /** The address whose error page is on show, or null. */
    public final String failedUrl() { return failedUrl; }

    /** Shows the error page for an address. */
    public final void fail(WebView web, String url, String reason) {
        if (url.equals(failedUrl)) return;
        failedUrl = url;
        // Posted, so that the view's own error page does not come after this one.
        web.post(() -> WebPages.showError(web, url, reason));
    }

    @Override public boolean shouldOverrideUrlLoading(WebView web, String url) {
        if (WebPages.isWeb(url)) return false;
        WebPages.openOther(activity, url);
        return true;
    }

    @Override public void onPageStarted(WebView web, String url, Bitmap icon) {
        if (!WebPages.isWeb(url)) return;
        mainUrl = url;
        contentSeen = false;
        failedUrl = null;
    }

    @Override public void onPageFinished(WebView web, String url) { contentSeen = true; }

    @Override public void onReceivedError(WebView web, int code, String description, String url) {
        fail(web, url == null ? "" : url, description);
    }

    @Override public void onReceivedSslError(WebView web, SslErrorHandler handler, SslError error) {
        handler.cancel();
        String url = WebViewSafety.url(error);
        // Android 2.3 does not say which address it was; before anything has loaded it can only be the page itself.
        boolean page = url == null ? !contentSeen : mainUrl == null || url.equals(mainUrl);
        if (page) fail(web, url != null ? url : mainUrl != null ? mainUrl : "", activity.getString(R.string.web_error_certificate));
    }
}
