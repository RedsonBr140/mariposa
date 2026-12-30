package github.redsonbr140.msnmessenger.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.AnimationDrawable;
import android.os.Bundle;
import android.text.ClipboardManager;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.ImageView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.online.Bookmarks;
import github.redsonbr140.msnmessenger.online.BookmarkDialog;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;
import github.redsonbr140.msnmessenger.online.PageClient;
import github.redsonbr140.msnmessenger.online.ServiceConfig;
import github.redsonbr140.msnmessenger.online.WebPages;

/** The browser tab: news page, tool bar and bookmarks. */
public class WebInfoActivity extends BaseActivity {
    /** Extra for MainActivity: which tab to show. */
    public static final String TAB = "tab";
    public static final int BROWSER_TAB = 2;

    private static final int BACK = 1, FORWARD = 2, REFRESH = 3, HOME = 4, BOOKMARKS = 5, COPY = 6;

    /** Page requested by another screen, taken by the tab when it comes to the front. */
    private static String requested;

    private WebView web;
    private PageClient client;
    private AnimationDrawable loading;

    /** Shows a page in the browser tab. */
    public static void open(Activity from, String url) {
        requested = url;
        from.startActivity(new Intent(from, MainActivity.class).putExtra(TAB, BROWSER_TAB));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.msn_bar);
        findViewById(R.id.icon_retreat).setOnClickListener(v -> goBack());
        findViewById(R.id.icon_advance).setOnClickListener(v -> goForward());
        findViewById(R.id.icon_cancel).setOnClickListener(v -> web.stopLoading());
        findViewById(R.id.icon_refresh).setOnClickListener(v -> refresh());
        findViewById(R.id.icon_home).setOnClickListener(v -> goHome());
        findViewById(R.id.icon_markpage).setOnClickListener(v -> showBookmarkMenu());

        ImageView frame = (ImageView) findViewById(R.id.downloadFrame);
        frame.setBackgroundResource(R.anim.update_white_frame);
        loading = (AnimationDrawable) frame.getBackground();
        findViewById(R.id.download_bar).getBackground().setAlpha(100);

        web = (WebView) findViewById(R.id.wv);
        WebPages.setUp(web);
        web.getSettings().setBuiltInZoomControls(true);
        client = new PageClient(this) {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                colourText();
                showProgress(100);
            }
        };
        web.setWebViewClient(client);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int percent) { showProgress(percent); }
        });
        web.setDownloadListener((url, agent, disposition, type, length) -> WebPages.openOutside(this, url));
        updateButtons();
        if (requested == null) goHome();
    }

    @Override protected void onResume() {
        super.onResume();
        if (requested != null) {
            load(requested);
            requested = null;
        }
    }

    @Override protected void onDestroy() {
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }

    private void load(String url) {
        if (url.indexOf(':') < 0) url = "http://" + url;
        if (WebPages.isWeb(url)) web.loadUrl(url);
        else WebPages.openOther(this, url);
    }

    private void goHome() {
        String home = ServiceConfig.get(this, ServiceConfig.NEWS_URL);
        if (home.length() > 0) load(home);
        else client.fail(web, "", getString(R.string.web_error_not_set));
    }

    private void refresh() {
        String failed = client.failedUrl();
        if (failed == null) web.reload();
        else if (failed.length() == 0) goHome();
        else load(failed);
    }

    private void goForward() {
        if (web.canGoForward()) web.goForward();
        else Toast.makeText(this, R.string.to_latest_page, Toast.LENGTH_SHORT).show();
    }

    private void goBack() {
        int steps = stepsBack();
        if (steps > 0) web.goBackOrForward(-steps);
    }

    /** How far back the previous real page is, passing over error pages and the address that failed; 0 when there is none. */
    private int stepsBack() {
        WebBackForwardList pages = web.copyBackForwardList();
        int current = pages.getCurrentIndex();
        for (int i = current - 1; i >= 0; i--) {
            String url = pages.getItemAtIndex(i).getUrl();
            if (WebPages.isWeb(url) && !url.equals(client.failedUrl())) return current - i;
        }
        return 0;
    }

    private String currentUrl() {
        String url = client.failedUrl() != null ? client.failedUrl() : web.getOriginalUrl();
        return url == null ? "" : url;
    }

    private void showBookmarkMenu() {
        new MsnDialog(this, R.string.web_mark, R.drawable.pop_icon_choose)
                .items(new String[] { getString(R.string.save_mark), getString(R.string.check_mark) }, which -> {
                    if (which == 0) BookmarkDialog.show(this, new Bookmarks(app.prefs), null, web.getTitle(), currentUrl(), null);
                    else startActivity(new Intent(this, BookMarkActivity.class));
                }).show();
    }

    private void showProgress(int percent) {
        boolean busy = percent < 80;
        findViewById(R.id.download_bar).setVisibility(busy ? View.VISIBLE : View.GONE);
        findViewById(R.id.icon_cancel).setVisibility(busy ? View.VISIBLE : View.GONE);
        findViewById(R.id.icon_refresh).setVisibility(busy ? View.GONE : View.VISIBLE);
        if (busy) loading.start(); else loading.stop();
        updateButtons();
    }

    private void updateButtons() {
        findViewById(R.id.icon_advance).setEnabled(web.canGoForward());
        findViewById(R.id.icon_retreat).setEnabled(stepsBack() > 0);
    }

    @Override protected void applyNightMode(boolean night) {
        findViewById(R.id.msn_bar_liner_foot).setBackgroundResource(night ? R.drawable.toolbar : R.drawable.title);
        findViewById(R.id.webview_bg).setBackgroundColor(night ? 0xff000000 : 0xffffffff);
        web.setBackgroundColor(night ? 0xff000000 : 0xffffffff);
        colourText();
    }

    /** Grey text on the night background; by day the page keeps its own colour. */
    private void colourText() {
        web.loadUrl("javascript:(function(){if(document.body)document.body.style.color='" + (app.prefs.night() ? "gray" : "") + "';})()");
    }

    @Override public void onBackPressed() {
        if (stepsBack() > 0) goBack();
        else if (getParent() != null) getParent().onBackPressed();
        else super.onBackPressed();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, BACK, 0, R.string.web_retreat).setIcon(R.drawable.retreat);
        menu.add(0, FORWARD, 0, R.string.web_advance).setIcon(R.drawable.advance);
        menu.add(0, REFRESH, 0, R.string.web_refresh).setIcon(R.drawable.refresh);
        menu.add(0, HOME, 0, R.string.web_backhome).setIcon(R.drawable.home);
        menu.add(0, BOOKMARKS, 0, R.string.web_mark).setIcon(R.drawable.mark);
        menu.add(0, COPY, 0, R.string.web_copy).setIcon(R.drawable.copy);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case BACK: goBack(); return true;
            case FORWARD: web.goForward(); return true;
            case REFRESH: refresh(); return true;
            case HOME: goHome(); return true;
            case BOOKMARKS: showBookmarkMenu(); return true;
            case COPY:
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setText(currentUrl());
                Toast.makeText(this, R.string.add_clipboard, Toast.LENGTH_SHORT).show();
                return true;
            default: return super.onOptionsItemSelected(item);
        }
    }
}
