package github.redsonbr140.msnmessenger.compat;

import android.annotation.TargetApi;
import android.net.Uri;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.util.Locale;

/** A WebViewClient that can load chosen sites through the application's own https code on Android 3.0 to 4.4. */
public abstract class PageLoader extends WebViewClient {

    /** Hosts to load this way, separated by spaces; their subdomains are included. */
    protected abstract String ownHosts();

    /** {Content-Type or null, body}, or null to leave the request to the WebView. Not on the main thread. */
    protected abstract Object[] load(String url);

    @TargetApi(11)
    @Override public WebResourceResponse shouldInterceptRequest(WebView web, String url) {
        if (!Compat.atLeast(11) || Compat.atLeast(21) || !url.startsWith("https://")) return null;
        String host = String.valueOf(Uri.parse(url).getHost()).toLowerCase(Locale.US);
        boolean ours = false;
        for (String h : ownHosts().split(" ")) if (h.length() > 0 && (host.equals(h) || host.endsWith("." + h))) ours = true;
        if (!ours) return null;
        Object[] answer = load(url);
        if (answer == null) return null;
        String type = answer[0] == null ? "text/html" : (String) answer[0], charset = "UTF-8";
        int at = type.toLowerCase(Locale.US).indexOf("charset=");
        if (at >= 0) charset = type.substring(at + 8).split(";")[0].replace("\"", "").trim();
        return new WebResourceResponse(type.split(";")[0].trim(), charset, new ByteArrayInputStream((byte[]) answer[1]));
    }
}
