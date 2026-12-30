package github.redsonbr140.msnmessenger.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.WindowManager;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.Accounts;
import github.redsonbr140.msnmessenger.app.Prefs;
import github.redsonbr140.msnmessenger.compat.Compat;

/** Logo at start-up. Signs in by itself if the last account asks for it, then opens MainActivity. */
public class SplashActivity extends BaseActivity {
    private static final long LOGO_TIME = 1000;

    private final Handler handler = new Handler();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!app.session.idle()) { enter(); return; }
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setContentView(R.layout.welcome_index);
        if (!Compat.atLeast(26)) addShortcut();   // later versions ignore the request and manage icons themselves
        handler.postDelayed(this::enter, LOGO_TIME);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public boolean canPrompt() { return false; }
    @Override protected boolean behindLock() { return false; }

    private void enter() {
        if (!app.session.restore()) {
            Accounts.Account last = app.accounts.last();
            if (last != null && last.autoLogin && last.password != null) app.session.signIn(last, true);
        }
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    /** Puts an icon on the home screen, once. */
    private void addShortcut() {
        if (app.prefs.is(Prefs.SHORTCUT, false)) return;
        app.prefs.set(Prefs.SHORTCUT, true);
        Intent open = new Intent(this, SplashActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        sendBroadcast(new Intent("com.android.launcher.action.INSTALL_SHORTCUT")
                .putExtra(Intent.EXTRA_SHORTCUT_NAME, getString(R.string.app_name))
                .putExtra(Intent.EXTRA_SHORTCUT_INTENT, open)
                .putExtra("duplicate", false)
                .putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, Intent.ShortcutIconResource.fromContext(this, R.drawable.msn)));
    }
}
