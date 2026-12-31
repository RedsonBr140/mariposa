package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;

/** Adds a contact by address. */
public class AddRosterActivity extends BaseActivity {
    private static final String EXTRA_EMAIL = "email";
    private static final long TIMEOUT = 20 * 1000;

    private final Handler handler = new Handler();
    private EditText account;
    private Button domain;
    /** Counts attempts, so that an answer after the timeout is not taken for that of the next one. */
    private int attempt;

    /** Opens the screen and adds this address at once. */
    static void start(Context context, String email) {
        context.startActivity(new Intent(context, AddRosterActivity.class).putExtra(EXTRA_EMAIL, email));
    }

    @Override protected boolean needsSession() { return true; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.addroster);
        column(R.id.add_form);
        ((TextView) findViewById(R.id.TextView01)).setText(R.string.shell_add_contact_title);
        account = (EditText) findViewById(R.id.account_edit);
        domain = (Button) findViewById(R.id.show_domain);
        account.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable text) {
                if (text.toString().indexOf('@') >= 0) domain.setText(Domains.other(AddRosterActivity.this));
            }
        });
        domain.setOnClickListener(v -> { hideKeyboard(account); Domains.choose(this, domain, which -> { }); });
        findViewById(R.id.add_button).setOnClickListener(v -> add());
        findViewById(R.id.back_button).setOnClickListener(v -> finish());
        String email = getIntent().getStringExtra(EXTRA_EMAIL);
        if (state == null && email != null) { account.setText(email); add(); }
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void add() {
        hideKeyboard(account);
        if (account.length() == 0) { info(getString(R.string.add_roster_friend)); return; }
        String email = Domains.address(this, account, domain);
        if (email == null) { info(getString(R.string.add_roster_error)); return; }
        if (email.equals(app.account())) { info(getString(R.string.operationremind)); return; }
        int current = ++attempt;
        adding(true);
        handler.postDelayed(() -> { attempt++; adding(false); info(getString(R.string.timeout_addContact)); }, TIMEOUT);
        app.msn.addContact(email, null, main((ok, error) -> {
            if (current != attempt) return;
            adding(false);
            if (ok) account.setText("");
            info(ok ? getString(R.string.addcontact_suc) : getString(R.string.fail_addContact) + (error == null ? "" : "\n" + error));
        }));
    }

    private void adding(boolean active) {
        handler.removeCallbacksAndMessages(null);
        findViewById(R.id.add_button).setVisibility(active ? View.INVISIBLE : View.VISIBLE);
        View strip = findViewById(R.id.updateView);
        strip.getBackground().mutate().setAlpha(100);
        strip.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        ((TextView) findViewById(R.id.progresstext)).setText(R.string.friendadding);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        hideKeyboard(account);
        return super.onTouchEvent(event);
    }

    @Override protected void applyNightMode(boolean night) {
        if (account == null) return;
        textColor(night ? Color.WHITE : Color.BLACK, R.id.account_edit, R.id.show_domain, R.id.TextView01);
        background(night ? R.drawable.edittext_style_night : R.drawable.edittext_style, R.id.account_edit, R.id.show_domain);
        if (night) findViewById(R.id.up).setBackgroundColor(Color.BLACK); else background(R.drawable.title, R.id.up);
        findViewById(R.id.rost_bg).setBackgroundColor(night ? Color.BLACK : Color.WHITE);
        show(R.id.NightCover_addRoster, night);
    }
}
