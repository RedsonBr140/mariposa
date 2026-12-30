package github.redsonbr140.msnmessenger.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** Opens imto://msn/someone@example.com links, for example from the phone's address book. */
public class ImUrlActivity extends BaseActivity {
    private boolean followed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!AppLock.isLocked()) follow();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!followed && !AppLock.isLocked()) follow();
    }

    private void follow() {
        followed = true;
        if (!app.session.open()) { startActivity(new Intent(this, SplashActivity.class)); finish(); return; }
        Uri link = getIntent().getData();
        String email = link == null ? null : link.getLastPathSegment();
        if (email == null || !email.matches("[^@\\s]+@[^@\\s]+")) { finish(); return; }
        String address = email.toLowerCase(java.util.Locale.US);
        if (app.msn.contact(address) != null) {
            ConversationActivity.start(this, address);
            finish();
            return;
        }
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(R.string.add_roster_from_android)
                .positive(R.string.dialog_str_add, () -> { AddRosterActivity.start(this, address); finish(); })
                .negative(R.string.dialog_str_refuse, this::finish).onCancel(this::finish).show();
    }

    @Override public boolean canPrompt() { return false; }
}
