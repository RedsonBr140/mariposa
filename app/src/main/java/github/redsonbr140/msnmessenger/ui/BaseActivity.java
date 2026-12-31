package github.redsonbr140.msnmessenger.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Permissions;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.MsnClient;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.util.ArrayList;
import java.util.List;

/** Common behaviour of every screen: access to App, event registration, night mode, notices and session checks. */
public abstract class BaseActivity extends Activity {
    private static final int PERMISSION = 9000;
    /** Widest a form gets, in dp. */
    private static final int COLUMN = 440;
    private static final long NOTICE_TIME = 20 * 1000;
    /** Screens that have a notice strip: its cover, which a tap dismisses, and its text. */
    private static final int[][] NOTICES = {
            { R.id.toEraseNotify, R.id.notify_errorInfo },
            { R.id.toEraseNotify_in_conversation, R.id.notify_errorInfo_in_conversation },
            { R.id.toEraseNotify_in_roster, R.id.notify_errorInfo_in_roster },
            { R.id.toEraseNotify_in_register, R.id.notify_errorInfo_in_register },
    };

    protected App app;
    private final List<Events.Adapter> listeners = new ArrayList<Events.Adapter>();
    private final List<Dialog> dialogs = new ArrayList<Dialog>();
    private final Handler handler = new Handler();
    private boolean destroyed;
    private Runnable afterAnswer;
    private View notice;
    private final Runnable hideNotice = new Runnable() {
        @Override public void run() { if (notice != null) notice.setVisibility(View.GONE); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        app = App.get();
        if (!needsSession() || getParent() != null) return;
        if (app.session.idle()) {
            // Android brought this screen back in a new process, or an old notification opened it.
            startActivity(new Intent(this, SplashActivity.class));
            finish();
            return;
        }
        listen(new Events.Adapter() {
            @Override public void onSignedOut(SignInError error, String detail) { if (app.session.idle()) finish(); }
        });
    }

    /** True for screens that make no sense while signed out. After super.onCreate they must return if isFinishing(). */
    protected boolean needsSession() { return false; }

    /** Call from onCreate. Events arrive on the main thread until the activity is destroyed. */
    protected final void listen(Events.Adapter l) {
        listeners.add(l);
        app.events.add(l);
    }

    @Override protected void onResume() {
        super.onResume();
        applyNightMode(app.prefs.night());
        boolean locked = AppLock.returned() && behindLock();
        secure();
        cover(locked);
        if (locked) startActivity(LockActivity.intent(this)); else app.setFront(this);
    }

    @Override protected void onPause() {
        app.leaveFront(this);
        if (!app.inFront()) AppLock.left();
        super.onPause();
    }

    /** False for screens that show nothing private and may appear while the app is locked. */
    protected boolean behindLock() { return true; }

    /** Hides what is on this screen and in its dialogs, so that nothing flashes up before the lock screen is there. */
    private void cover(boolean hidden) {
        int visibility = hidden ? View.INVISIBLE : View.VISIBLE;
        (getParent() != null ? getParent() : this).findViewById(android.R.id.content).setVisibility(visibility);
        for (Dialog d : dialogs) {
            View content = d.findViewById(android.R.id.content);
            if (content != null) content.setVisibility(visibility);
        }
    }

    /** With an app lock, keeps this screen out of the pictures in the list of recent apps, and out of screenshots. */
    final void secure() {
        if (!behindLock()) return;
        (getParent() != null ? getParent() : this).getWindow().setFlags(AppLock.enabled() ? WindowManager.LayoutParams.FLAG_SECURE : 0, WindowManager.LayoutParams.FLAG_SECURE);
    }

    /** For the menu entry and /lock. */
    final void lockNow() {
        if (!AppLock.enabled()) {
            new MsnDialog(this, R.string.lock_setting, R.drawable.pop_icon_about).message(R.string.lock_not_set)
                    .positive(R.string.settings, () -> startActivity(new Intent(this, SettingsActivity.class))).negative(R.string.cancel, null).show();
            return;
        }
        AppLock.lock();
        app.leaveFront(this);
        cover(true);
        startActivity(LockActivity.intent(this));
    }

    @Override protected void onDestroy() {
        destroyed = true;
        for (Events.Adapter l : listeners) app.events.remove(l);
        for (Dialog d : dialogs) if (d.isShowing()) d.dismiss();
        handler.removeCallbacks(hideNotice);
        super.onDestroy();
    }

    /** Inside MainActivity the back key belongs to it: it asks whether to quit. */
    @Override public void onBackPressed() {
        if (getParent() != null) getParent().onBackPressed(); else super.onBackPressed();
    }

    /** Swap backgrounds and text colours as the original does. Called on every resume. */
    protected void applyNightMode(boolean night) { }

    /** Closes the dialog together with this screen. MsnDialog does this by itself. */
    public final void own(Dialog dialog) { dialogs.add(dialog); }

    /** Runs an answer from MsnClient on the main thread, unless the screen has closed. */
    protected final MsnClient.Callback main(MsnClient.Callback callback) {
        return (ok, error) -> handler.post(() -> { if (!destroyed) callback.onResult(ok, error); });
    }

    public boolean canPrompt() { return !isFinishing(); }

    public final void info(CharSequence text) { MsnDialog.info(this, text); }

    /** Shows a message on the dark strip at the bottom until it is tapped or 20 seconds have passed. */
    public final void notice(CharSequence text) {
        Activity owner = getParent() != null ? getParent() : this;
        for (int[] ids : NOTICES) {
            View cover = owner.findViewById(ids[0]);
            if (cover == null) continue;
            notice = cover;
            ((TextView) cover.findViewById(ids[1])).setText(text);
            cover.setVisibility(View.VISIBLE);
            cover.setOnClickListener(v -> hideNotice.run());
            handler.removeCallbacks(hideNotice);
            handler.postDelayed(hideNotice, NOTICE_TIME);
            return;
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    /** Someone added the user: add them too, or refuse. */
    public final void askAboutAddRequest(String email, String name) {
        String shown = name == null || name.length() == 0 ? email : name;
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about)
                .message(getString(R.string.shell_add_request_question, shown, email))
                .positive(R.string.dialog_str_add, () -> {
                    app.msn.answerAddRequest(email, true);
                    for (Contact c : app.msn.contacts()) if (c.email.equalsIgnoreCase(email)) return;
                    app.msn.addContact(email, null, main((ok, error) -> { if (!ok) notice(getString(R.string.fail_addContact)); }));
                })
                .negative(R.string.dialog_str_refuse, () -> app.msn.answerAddRequest(email, false)).show();
    }

    /** Asks for a permission if it is missing, then carries on whatever the answer was: check with Permissions.has where it matters. */
    public final void ask(String permission, Runnable then) {
        if (Permissions.has(this, permission)) { then.run(); return; }
        afterAnswer = then;
        Permissions.request(this, permission, PERMISSION);
    }

    /** Android 6 and later. An empty answer means that the question is still open, for example after the screen was turned. */
    public void onRequestPermissionsResult(int code, String[] permissions, int[] granted) {
        if (code != PERMISSION || granted.length == 0 || afterAnswer == null) return;
        Runnable then = afterAnswer;
        afterAnswer = null;
        handler.post(() -> { if (!destroyed && !isFinishing()) then.run(); });   // after onResume
    }

    protected final void hideKeyboard(View field) {
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(field.getWindowToken(), InputMethodManager.HIDE_NOT_ALWAYS);
    }

    /**
     * Keeps these views, which fill the width of the screen, no wider than a form should be: on foldables and
     * tablets they become a column in the middle. Call after setContentView. Views the layout lacks are skipped.
     */
    protected final void column(int... ids) {
        final int widest = (int) (COLUMN * getResources().getDisplayMetrics().density);
        for (int id : ids) {
            final View v = findViewById(id);
            if (v == null) continue;
            final ViewGroup.MarginLayoutParams first = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            final int left = first.leftMargin, right = first.rightMargin;
            v.getViewTreeObserver().addOnPreDrawListener(() -> {
                ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                int spare = Math.max(0, (((View) v.getParent()).getWidth() - left - right - widest) / 2);
                if (p.leftMargin == left + spare) return true;
                p.leftMargin = left + spare;
                p.rightMargin = right + spare;
                v.setLayoutParams(p);
                return false;   // laid out again before anything is drawn
            });
        }
    }

    // Shorthands for applyNightMode.

    protected final void textColor(int color, int... ids) { for (int id : ids) ((TextView) findViewById(id)).setTextColor(color); }
    protected final void background(int drawable, int... ids) { for (int id : ids) findViewById(id).setBackgroundResource(drawable); }
    protected final void show(int id, boolean visible) { findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE); }
}
