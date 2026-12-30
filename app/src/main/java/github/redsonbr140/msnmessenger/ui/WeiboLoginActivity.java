package github.redsonbr140.msnmessenger.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.online.PageClient;
import github.redsonbr140.msnmessenger.online.WebPages;
import github.redsonbr140.msnmessenger.online.Weibo;

import java.math.BigInteger;
import java.security.SecureRandom;

/** Links a Sina Weibo account on Weibo's own sign-in page, then opens the assistant. */
public class WeiboLoginActivity extends BaseActivity {
    private final String state = new BigInteger(80, new SecureRandom()).toString(16);
    private WebView web;
    private boolean answered;

    @Override protected void onCreate(Bundle saved) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(saved);
        setContentView(R.layout.weibo_login);
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        findViewById(R.id.weibo_login_close).setOnClickListener(v -> finish());
        web = (WebView) findViewById(R.id.weibo_login_page);
        if (!Weibo.isConfigured(this)) {
            web.setVisibility(View.GONE);
            findViewById(R.id.weibo_login_progress).setVisibility(View.GONE);
            TextView message = (TextView) findViewById(R.id.weibo_login_message);
            message.setText(R.string.weibo_not_configured);
            message.setVisibility(View.VISIBLE);
            return;
        }
        WebPages.setUp(web);
        // Some keyboards do not appear for a page inside a dialog unless it takes the focus on touch.
        web.setOnTouchListener((v, event) -> {
            if (!v.hasFocus()) v.requestFocus();
            return false;
        });
        web.setWebViewClient(new PageClient(this) {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return finishWith(url) || super.shouldOverrideUrlLoading(view, url);
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
                if (finishWith(url)) return;
                super.onPageStarted(view, url, icon);
                findViewById(R.id.weibo_login_progress).setVisibility(View.VISIBLE);
            }

            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                findViewById(R.id.weibo_login_progress).setVisibility(View.GONE);
            }
        });
        web.loadUrl(Weibo.authorizeUrl(this, state));
    }

    /** Takes the answer when Weibo sends the page to the redirect address. */
    private boolean finishWith(String url) {
        if (!Weibo.isRedirect(this, url)) return false;
        web.stopLoading();
        if (answered) return true;
        answered = true;
        String problem = Weibo.finishLinking(this, url, state);
        if (problem != null) {
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show();
        } else {
            startActivity(new Intent(this, WeiboAssistActivity.class).putExtras(getIntent()));
        }
        finish();
        return true;
    }

    @Override protected void onDestroy() {
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
