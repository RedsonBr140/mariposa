package github.redsonbr140.msnmessenger.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.AutoAccept;
import github.redsonbr140.msnmessenger.app.Avatars;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.app.Nicknames;
import github.redsonbr140.msnmessenger.compat.MenuButton;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.FileRules;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Profile of one contact, with chat, history, block and delete. */
public class ContactInfoActivity extends BaseActivity {
    private static final String EXTRA_EMAIL = "email";
    private static final int NIGHT_BACKGROUND = 0xff3a3a3a;
    private static final int MENU_AUTO_ACCEPT = 40;

    private String email;

    public static void start(Context context, String email) {
        Intent i = new Intent(context, ContactInfoActivity.class).putExtra(EXTRA_EMAIL, email);
        if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    @Override protected boolean needsSession() { return true; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        email = getIntent().getStringExtra(EXTRA_EMAIL);
        if (email == null) { finish(); return; }
        setContentView(R.layout.details);
        column(R.id.profile_bg_email, R.id.profile_bg_profile, R.id.profile_btn_talk, R.id.profile_btn_history, R.id.profile_btn_block,
                R.id.profile_btn_del);
        MenuButton.attach(this);
        ((TextView) findViewById(R.id.profile_btn_talk)).setText(R.string.shell_start_chat);
        ((TextView) findViewById(R.id.profile_btn_history)).setText(R.string.shell_view_history);
        ((TextView) findViewById(R.id.profile_btn_del)).setText(R.string.shell_delete);
        ContactActions actions = new ContactActions(this);
        findViewById(R.id.profile_btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.profile_btn_talk).setOnClickListener(v -> { ConversationActivity.start(this, email); finish(); });
        findViewById(R.id.profile_btn_history).setOnClickListener(v -> HistoryActivity.start(this, email));
        findViewById(R.id.profile_btn_block).setOnClickListener(v -> actions.toggleBlock(contact()));
        findViewById(R.id.profile_btn_nickname).setOnClickListener(v -> actions.nickname(contact()));
        findViewById(R.id.profile_btn_del).setOnClickListener(v -> actions.delete(contact(), this::finish));
        listen(new Events.Adapter() {
            @Override public void onContactChanged(Contact c) { if (c.email.equalsIgnoreCase(email)) refresh(); }
            @Override public void onContactListChanged() { refresh(); }
            @Override public void onSignedIn() { refresh(); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    /** Someone who is chatting with us need not be in the contact list. */
    private Contact contact() {
        Contact c = app.msn.contact(email);
        return c != null ? c : new Contact(email);
    }

    private boolean listed() {
        for (Contact c : app.msn.contacts()) if (c.email.equalsIgnoreCase(email)) return true;
        return false;
    }

    private void refresh() {
        Contact c = email.equalsIgnoreCase(app.account()) && app.msn.self() != null ? app.msn.self() : contact();
        boolean self = c.email.equals(app.account());
        String name = ContactNames.name(c);
        text(R.id.profile_tv_title).setText(SpareFont.plain(getString(R.string.shell_profile_title, ContactNames.plain(c))));
        text(R.id.profile_tv_name).setText(Emoticons.formatSmall(this, name));
        text(R.id.profile_tv_status).setText(Status.text(c.presence));
        text(R.id.profile_tv_email).setText(getString(R.string.detail_str_mail).trim() + " " + c.email);
        SpannableStringBuilder profile = new SpannableStringBuilder();
        if (Nicknames.get(c) != null) profile.append(getString(R.string.nickname_own_name)).append(" ").append(Emoticons.formatSmall(this, ContactNames.own(c))).append("\n");
        profile.append(getString(R.string.detail_str_profile).trim()).append(" ").append(Emoticons.formatSmall(this, ContactNames.message(c)));
        text(R.id.profile_tv_profile).setText(profile);
        show(R.id.profile_btn_nickname, !self);
        ((ImageView) findViewById(R.id.profile_iv_status)).setImageResource(Status.dot(c.presence));
        ((ImageView) findViewById(R.id.details_icon)).setImageResource(Status.largeFrame(c.presence));
        Avatars.load((ImageView) findViewById(R.id.details_icon_image), c.email);
        Button block = (Button) findViewById(R.id.profile_btn_block);
        block.setText(c.blocked ? R.string.remove_block : R.string.block);
        block.setEnabled(!self);
        findViewById(R.id.profile_btn_talk).setEnabled(!self && !c.blocked);
        findViewById(R.id.profile_btn_history).setEnabled(!self);
        findViewById(R.id.profile_btn_del).setEnabled(!self && listed());
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_AUTO_ACCEPT, 0, R.string.lock_accept_on).setIcon(R.drawable.directory);
        return true;
    }

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        if (email == null) return false;
        Contact c = contact();
        menu.findItem(MENU_AUTO_ACCEPT).setTitle(AutoAccept.on(c) ? R.string.lock_accept_off : R.string.lock_accept_on)
                .setEnabled(AutoAccept.on(c) || listed() && !c.blocked && !email.equalsIgnoreCase(app.account()));
        return super.onPrepareOptionsMenu(menu);
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() != MENU_AUTO_ACCEPT) return super.onOptionsItemSelected(item);
        Contact c = contact();
        if (AutoAccept.on(c)) {
            AutoAccept.set(c, false);
            Toast.makeText(this, R.string.lock_accept_is_off, Toast.LENGTH_LONG).show();
        } else {
            new MsnDialog(this, R.string.lock_accept_on, R.drawable.pop_icon_about)
                    .message(getString(R.string.lock_accept_question, ContactNames.plain(c), FileRules.MAX_AUTOMATIC / 1024 / 1024))
                    .positive(R.string.dialog_str_ensure, () -> AutoAccept.set(c, true)).negative(R.string.cancel, null).show();
        }
        return true;
    }

    private TextView text(int id) { return (TextView) findViewById(id); }

    @Override protected void applyNightMode(boolean night) {
        if (email == null) return;
        int color = night ? Color.WHITE : Color.BLACK;
        // Small screens have a layout of their own, where the texts carry the backgrounds.
        boolean small = findViewById(R.id.profile_bg_email) == null;
        background(night ? R.drawable.email_bk_night : R.drawable.email_bk, small ? R.id.profile_tv_email : R.id.profile_bg_email);
        background(night ? R.drawable.profile_bk_night : R.drawable.profile_bk, small ? R.id.profile_tv_profile : R.id.profile_bg_profile);
        background(night ? R.drawable.btn1_style_night : R.drawable.btn1_style,
                R.id.profile_btn_talk, R.id.profile_btn_history, R.id.profile_btn_block, R.id.profile_btn_del);
        textColor(color, R.id.profile_tv_email, R.id.profile_tv_profile,
                R.id.profile_btn_talk, R.id.profile_btn_history, R.id.profile_btn_block, R.id.profile_btn_del);
        if (findViewById(R.id.detail_bg) != null) {
            if (night) findViewById(R.id.detail_bg).setBackgroundColor(NIGHT_BACKGROUND); else background(R.drawable.background, R.id.detail_bg);
        }
        if (night) findViewById(R.id.title_bar).setBackgroundColor(Color.BLACK); else background(R.drawable.title, R.id.title_bar);
        if (findViewById(R.id.nightCover_detail) != null) show(R.id.nightCover_detail, night);
    }
}
