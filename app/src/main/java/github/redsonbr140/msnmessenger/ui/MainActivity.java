package github.redsonbr140.msnmessenger.ui;

import android.app.Activity;
import android.app.ActivityGroup;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.MessengerService;
import github.redsonbr140.msnmessenger.compat.Compat;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.compat.MenuButton;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.core.Transfer;
import github.redsonbr140.msnmessenger.online.UpdateChecker;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** The three tabs: contacts (or sign-in), chats and the browser. */
@SuppressWarnings("deprecation")
public class MainActivity extends ActivityGroup {
    public static final int CONTACTS = 0, CHATS = 1, BROWSER = 2;
    /** Int extra: the tab to show. WebInfoActivity.open uses it too. */
    private static final String EXTRA_TAB = "tab";

    private static final int[] NORMAL = { R.drawable.bottombar_1_1_unselected, R.drawable.bottombar_2_unselected, R.drawable.bottombar_3_unselected };
    private static final int[] SELECTED = { R.drawable.bottombar_1_1_selected, R.drawable.bottombar_2_selected, R.drawable.bottombar_3_selected };
    private static final int[] IMAGES = { R.id.bottom_1_1, R.id.bottom_2, R.id.bottom_3 };

    private App app;
    private int tab;
    private boolean updateChecked;
    private View menuButton;

    private final Events.Adapter events = new Events.Adapter() {
        @Override public void onSignedIn() {
            if (tab != BROWSER) select(tab);
            if (!updateChecked) { updateChecked = true; UpdateChecker.check(MainActivity.this, false); }
        }
        @Override public void onSignedOut(SignInError error, String detail) { if (app.session.idle()) sessionEnded(); }
        @Override public void onMessage(Message message) { conversationsChanged(); }
        @Override public void onTransfer(Transfer transfer) { conversationsChanged(); }
        @Override public void onAddRequest(String email, String name) { conversationsChanged(); }
        @Override public void onContactListChanged() { conversationsChanged(); }
    };

    /** Brings the tabs to the front, closing what is above them, with the given one selected. */
    public static void showTab(Context context, int tab) {
        Intent i = new Intent(context, MainActivity.class).putExtra(EXTRA_TAB, tab);
        if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    /** The chats tab, which explains itself when no chat is open. */
    public static void showChats(Context context) { showTab(context, CHATS); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        app = App.get();
        setContentView(R.layout.main);
        findViewById(R.id.bottom_1_1).setOnClickListener(v -> select(CONTACTS));
        findViewById(R.id.main_toolbar_session).setOnClickListener(v -> select(CHATS));
        findViewById(R.id.bottom_3).setOnClickListener(v -> select(BROWSER));
        menuButton = MenuButton.attach(this);
        app.events.add(events);
        if (app.session.idle()) app.session.restore();   // Android ended the process and now brings this screen back
        select(state != null ? state.getInt(EXTRA_TAB) : getIntent().getIntExtra(EXTRA_TAB, CONTACTS));
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.hasExtra(EXTRA_TAB)) select(intent.getIntExtra(EXTRA_TAB, CONTACTS));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(EXTRA_TAB, tab);
    }

    @Override protected void onResume() {
        // The last chat may have been opened or closed on another screen.
        if (tab == CHATS) select(CHATS);
        super.onResume();
        boolean night = app.prefs.night();
        findViewById(R.id.main_body).setBackgroundColor(night ? Color.BLACK : Color.WHITE);
        findViewById(R.id.NightCover).setVisibility(night ? View.VISIBLE : View.GONE);
        updateBadge();
        // Android 13 and later hide the status until the user has allowed notifications, which may have been just now.
        if (Compat.atLeast(33) && !app.session.idle()) startService(new Intent(this, MessengerService.class));
    }

    @Override protected void onDestroy() {
        app.events.remove(events);
        super.onDestroy();
    }

    private void select(int wanted) {
        tab = wanted;
        View focus = getCurrentFocus();
        if (focus != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(), 0);
        for (int i = 0; i < IMAGES.length; i++) ((ImageView) findViewById(IMAGES[i])).setImageResource(i == tab ? SELECTED[i] : NORMAL[i]);
        Class<? extends Activity> screen = screen();
        ViewGroup body = (ViewGroup) findViewById(R.id.main_body);
        View content = getLocalActivityManager().startActivity(screen.getName(), new Intent(this, screen)).getDecorView();
        if (body.getChildCount() != 1 || body.getChildAt(0) != content) {
            body.removeAllViews();
            body.addView(content);
        }
        if (menuButton != null) menuButton.setVisibility(screen == WebInfoActivity.class || screen == SessionNotLoginActivity.class ? View.GONE : View.VISIBLE);
        updateBadge();
    }

    private Class<? extends Activity> screen() {
        if (tab == BROWSER) return WebInfoActivity.class;
        if (tab == CHATS) return app.session.open() && !app.conversations.isEmpty() ? SessionListActivity.class : SessionNotLoginActivity.class;
        return app.session.open() ? ContactListActivity.class : LoginActivity.class;
    }

    private void sessionEnded() {
        updateChecked = false;
        select(CONTACTS);
    }

    private void conversationsChanged() {
        updateBadge();
        if (tab == CHATS && getLocalActivityManager().getCurrentActivity() instanceof SessionNotLoginActivity) select(CHATS);
    }

    private void updateBadge() {
        int unread = app.unreadConversations();
        TextView badge = (TextView) findViewById(R.id.sessionNumber);
        badge.setText(String.valueOf(unread));
        badge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
    }

    /** Signs out and returns to the sign-in tab. */
    void signOut() {
        app.signOut();
        sessionEnded();
    }

    @Override public void onBackPressed() { askToQuit(); }

    void askToQuit() {
        Activity current = getLocalActivityManager().getCurrentActivity();
        new MsnDialog(current == null ? this : current, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(R.string.are_you_sure_quit)
                .positive(R.string.dialog_str_ensure, () -> { app.signOut(); AppLock.lock(); finish(); }).negative(R.string.cancel, null).show();
    }

    // The options menu is that of the current tab.

    @Override public boolean onCreateOptionsMenu(Menu menu) { return true; }

    /** Android passes a tab's unhandled menu calls on to its parent, which is this screen: those must not go back to the tab. */
    private boolean askingTab;

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        Activity current = getLocalActivityManager().getCurrentActivity();
        if (askingTab || current == null) return true;
        menu.clear();
        askingTab = true;
        try {
            return current.onCreateOptionsMenu(menu) && current.onPrepareOptionsMenu(menu) && menu.hasVisibleItems();
        } finally {
            askingTab = false;
        }
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        Activity current = getLocalActivityManager().getCurrentActivity();
        if (askingTab || current == null) return false;
        askingTab = true;
        try {
            return current.onOptionsItemSelected(item);
        } finally {
            askingTab = false;
        }
    }
}
