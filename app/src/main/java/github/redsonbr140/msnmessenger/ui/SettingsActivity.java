package github.redsonbr140.msnmessenger.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Prefs;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Contact list, sound and night mode options. Each takes effect at once. */
public class SettingsActivity extends BaseActivity {
    private static final int NIGHT_BACKGROUND = 0xff3a3a3a;
    private static final int MAX_REPLY = 300;

    private interface Change { void to(boolean checked); }

    private boolean ready;

    @Override protected boolean needsSession() { return true; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.settings);
        column(R.id.setting_bubble);
        ready = true;
        findViewById(R.id.settings_btn_back).setOnClickListener(v -> finish());
        option(R.id.settings_update_icon, Prefs.KEEP_AVATARS, false, on -> { });
        option(R.id.settings_update_profile, Prefs.KEEP_NAMES, false, ContactNames::setKept);
        option(R.id.only_online, Prefs.ONLY_ONLINE, false, on -> { });
        option(R.id.upline_ringing, Prefs.RING_ONLINE, true, on -> { });
        option(R.id.news_ringing, Prefs.RING_MESSAGE, true, on -> { });
        option(R.id.auto_reply, Prefs.AUTO_REPLY, false, on -> app.autoReply.reset());
        findViewById(R.id.auto_reply_row).setOnClickListener(v -> editReply());
        showReply();
        new PrivacySettings(this);
        option(R.id.nightmode, Prefs.NIGHT, false, this::applyNightMode);
    }

    private void showReply() { ((TextView) findViewById(R.id.auto_reply_message)).setText(app.autoReply.text()); }

    private void editReply() {
        EditText field = new EditText(this);
        field.setText(app.autoReply.text());
        field.setMaxLines(4);
        field.setFilters(new InputFilter[] { new InputFilter.LengthFilter(MAX_REPLY) });
        new MsnDialog(this, R.string.auto_reply_text, R.drawable.pop_icon_modify).view(field)
                .positive(R.string.dialog_str_ensure, () -> {
                    app.prefs.set(Prefs.AUTO_REPLY_TEXT, field.getText().toString().trim());   // empty brings back the standard text
                    showReply();
                }).negative(R.string.cancel, null).show();
    }

    private void option(int id, String key, boolean initial, Change change) {
        CheckBox box = (CheckBox) findViewById(id);
        box.setChecked(app.prefs.is(key, initial));
        box.setOnClickListener(v -> { app.prefs.set(key, box.isChecked()); change.to(box.isChecked()); });
    }

    @Override protected void applyNightMode(boolean night) {
        if (!ready) return;
        show(R.id.nightcover_setting, night);
        background(night ? R.drawable.reg_translucent_night : R.drawable.reg_translucent, R.id.setting_bubble);
        if (night) {
            findViewById(R.id.setting_bg).setBackgroundColor(NIGHT_BACKGROUND);
            findViewById(R.id.setting_title_bar).setBackgroundColor(Color.BLACK);
        } else {
            background(R.drawable.background, R.id.setting_bg);
            background(R.drawable.title, R.id.setting_title_bar);
        }
        textColor(night ? Color.WHITE : Color.BLACK, R.id.settings_title, R.id.settings_update_icon_text, R.id.settings_update_profile_text,
                R.id.only_online_text, R.id.upline_ringing_text, R.id.news_ringning_text, R.id.nightmode_text,
                R.id.auto_reply_label, R.id.auto_reply_text_label, R.id.auto_reply_message);
        textColor(night ? Color.WHITE : Color.BLACK, PrivacySettings.TEXTS);
    }
}
