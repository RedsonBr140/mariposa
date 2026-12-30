package github.redsonbr140.msnmessenger.ui;

import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.core.LockCode;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** The rows of settings_privacy: app lock and typing notices. */
final class PrivacySettings {
    /** The other person is not told when the user is typing. */
    static final String NO_TYPING = "noTyping";
    static final int[] TEXTS = { R.id.lock_label, R.id.lock_state, R.id.no_typing_label };

    private final BaseActivity screen;

    PrivacySettings(BaseActivity screen) {
        this.screen = screen;
        CheckBox typing = (CheckBox) screen.findViewById(R.id.no_typing);
        typing.setChecked(screen.app.prefs.is(NO_TYPING, false));
        typing.setOnClickListener(v -> screen.app.prefs.set(NO_TYPING, typing.isChecked()));
        screen.findViewById(R.id.lock_row).setOnClickListener(v -> lockClicked());
        showState();
    }

    private void showState() { ((TextView) screen.findViewById(R.id.lock_state)).setText(AppLock.enabled() ? R.string.lock_on : R.string.lock_off); }

    private void lockClicked() {
        if (!AppLock.enabled()) { choosePassword(); return; }
        new MsnDialog(screen, R.string.lock_setting, R.drawable.pop_icon_choose)
                .items(new String[] { screen.getString(R.string.lock_change), screen.getString(R.string.lock_turn_off) }, which -> askCurrent(() -> {
                    if (which == 0) { choosePassword(); return; }
                    AppLock.turnOff();
                    showState();
                    screen.info(screen.getString(R.string.lock_is_off));
                })).show();
    }

    private void askCurrent(Runnable next) {
        View form = screen.getLayoutInflater().inflate(R.layout.lock_password, null);
        ((TextView) form.findViewById(R.id.lock_explanation)).setText(R.string.lock_current_first);
        form.findViewById(R.id.lock_repeat).setVisibility(View.GONE);
        EditText field = (EditText) form.findViewById(R.id.lock_new);
        field.setHint(R.string.lock_current);
        new MsnDialog(screen, R.string.lock_setting, R.drawable.pop_icon_modify).view(form).positive(R.string.dialog_str_ensure, () ->
                AppLock.tryPassword(field.getText().toString(), screen.main((ok, error) -> {
                    int wait = AppLock.waitSeconds();
                    if (ok) next.run();
                    else screen.info(wait > 0 ? screen.getString(R.string.lock_wait, wait) : screen.getString(R.string.lock_wrong));
                }))).negative(R.string.cancel, null).show();
    }

    private void choosePassword() {
        View form = screen.getLayoutInflater().inflate(R.layout.lock_password, null);
        EditText first = (EditText) form.findViewById(R.id.lock_new), second = (EditText) form.findViewById(R.id.lock_repeat);
        new MsnDialog(screen, R.string.lock_setting, R.drawable.pop_icon_modify).view(form).positive(R.string.dialog_str_ensure, () -> {
            String password = first.getText().toString();
            if (password.length() < LockCode.MIN_LENGTH) again(screen.getString(R.string.lock_too_short, LockCode.MIN_LENGTH));
            else if (!password.equals(second.getText().toString())) again(screen.getString(R.string.lock_different));
            else AppLock.set(password, screen.main((ok, error) -> {
                screen.secure();
                showState();
                screen.info(screen.getString(R.string.lock_is_on));
            }));
        }).negative(R.string.cancel, null).show();
    }

    private void again(String problem) {
        new MsnDialog(screen, R.string.lock_setting, R.drawable.pop_icon_about).message(problem)
                .positive(R.string.dialog_str_ensure, this::choosePassword).show();
    }
}
