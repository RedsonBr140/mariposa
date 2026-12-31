package github.redsonbr140.msnmessenger.ui;

import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.util.DisplayMetrics;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.Accounts;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.app.Avatars;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.util.ArrayList;
import java.util.List;

/** Sign-in, inside the first tab. MainActivity replaces it with the contact list once signed in. */
public class LoginActivity extends BaseActivity {
    private static final int REGISTER = 1, RECOMMEND = 2, NETWORK = 3, CLEAR = 4, EXIT = 5, HELP = 7, ABOUT = 8, FEEDBACK = 9;

    private AutoCompleteTextView account;
    private EditText password;
    private Button domain, signIn;
    private CheckBox remember, autoLogin, hidden, silent;
    private ProgressDialog progress;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.login);
        column(R.id.login_form);
        // On square screens the buttons matter more than the picture.
        DisplayMetrics screen = getResources().getDisplayMetrics();
        show(R.id.login_picture, screen.heightPixels >= 400 * screen.density);
        account = (AutoCompleteTextView) findViewById(R.id.account_edit);
        password = (EditText) findViewById(R.id.password_edit);
        domain = (Button) findViewById(R.id.show_domain);
        signIn = (Button) findViewById(R.id.BtnLogin);
        remember = (CheckBox) findViewById(R.id.login_remember);
        autoLogin = (CheckBox) findViewById(R.id.auto_login);
        hidden = (CheckBox) findViewById(R.id.login_visible);
        silent = (CheckBox) findViewById(R.id.login_quite);
        ((TextView) findViewById(R.id.password_view)).setText(R.string.shell_password);
        password.setFilters(new InputFilter[0]);   // the layout stops at 16 characters; CrossTalk does not

        // The keyboard stays away until a field is touched.
        account.setFocusableInTouchMode(false);
        password.setFocusableInTouchMode(false);
        account.setOnTouchListener((v, event) -> { focus(account); return openHistory(event); });
        password.setOnTouchListener((v, event) -> { focus(password); return false; });
        account.setOnFocusChangeListener((v, focused) -> { if (!focused) accountTyped(); });
        account.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_NEXT) focus(password);
            return true;
        });
        domain.setOnClickListener(v -> {
            hideKeyboard(account);
            Domains.choose(this, domain, which -> {
                if (Domains.isOther(this, domain)) {
                    Toast.makeText(this, R.string.domain_other_toast, Toast.LENGTH_LONG).show();
                    focus(account);
                }
                showPicture();
            });
        });
        signIn.setOnClickListener(v -> signIn());
        findViewById(R.id.BtnRegister).setOnClickListener(v -> register());
        remember.setOnClickListener(v -> rememberClicked());
        autoLogin.setOnClickListener(v -> autoLoginClicked());

        listen(new Events.Adapter() {
            @Override public void onSignedIn() { finished(); }
            @Override public void onSignedOut(SignInError error, String detail) { if (app.session.idle()) finished(); }
        });
        Accounts.Account last = app.accounts.last();
        if (last != null) fill(last);
    }

    @Override protected void onResume() {
        super.onResume();
        if (AppLock.takeErased()) { password.setText(""); remember.setChecked(false); autoLogin.setChecked(false); }
        account.setAdapter(new History(emails()));
        showPicture();
    }

    @Override protected void onDestroy() {
        finished();
        super.onDestroy();
    }

    // Accounts used before

    private List<String> emails() {
        List<String> out = new ArrayList<String>();
        for (Accounts.Account a : app.accounts.all()) out.add(a.email);
        return out;
    }

    private final class History extends ArrayAdapter<String> {
        History(List<String> emails) { super(LoginActivity.this, R.layout.login_text_item, R.id.login_names, emails); }

        @Override public View getView(int position, View old, ViewGroup parent) {
            View row = super.getView(position, old, parent);
            String email = getItem(position);
            row.setOnClickListener(v -> {
                account.dismissDropDown();
                Accounts.Account chosen = app.accounts.find(email);
                if (chosen != null) fill(chosen);
            });
            row.findViewById(R.id.login_delete).setOnClickListener(v -> { account.dismissDropDown(); askToForget(email); });
            return row;
        }
    }

    /** The arrow at the end of the field shows every account; typing filters them. */
    private boolean openHistory(MotionEvent event) {
        if (event.getAction() != MotionEvent.ACTION_UP || event.getX() < account.getWidth() - account.getCompoundPaddingRight()) return false;
        History all = new History(emails());
        if (all.getCount() == 0) return false;
        account.setAdapter(all);
        account.showDropDown();
        return false;
    }

    private void fill(Accounts.Account a) {
        // Setting the text would open the drop-down again.
        account.setAdapter((History) null);
        Domains.show(this, a.email, account, domain);
        account.setSelection(account.length());
        account.setAdapter(new History(emails()));
        password.setText(a.password == null ? "" : a.password);
        remember.setChecked(a.remember);
        autoLogin.setChecked(a.autoLogin);
        hidden.setChecked(a.hidden);
        silent.setChecked(a.silent);
        showPicture();
    }

    private void askToForget(String email) {
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(R.string.del_account_prompt)
                .positive(R.string.dialog_str_ensure, () -> {
                    app.accounts.remove(email);
                    domain.setText(R.string.domain_hot);
                    account.setText("");
                    password.setText("");
                    for (CheckBox box : new CheckBox[] { remember, autoLogin, hidden, silent }) box.setChecked(false);
                    account.setAdapter(new History(emails()));
                    showPicture();
                }).negative(R.string.cancel, null).show();
    }

    // The form

    private void focus(EditText field) {
        field.setFocusableInTouchMode(true);
        field.requestFocus();
    }

    /** Moves a listed domain that was typed over to the button. */
    private void accountTyped() {
        String text = account.getText().toString().trim();
        if (text.indexOf('@') > 0) {
            account.setAdapter((History) null);
            Domains.show(this, text, account, domain);
            account.setAdapter(new History(emails()));
        }
        showPicture();
    }

    private void showPicture() {
        String email = Domains.address(this, account, domain);
        ImageView icon = (ImageView) findViewById(R.id.login_icon);
        Avatars.load(icon, email != null && app.accounts.find(email) != null ? email : null);
    }

    private void rememberClicked() {
        if (remember.isChecked()) {
            MsnDialog.info(this, getString(R.string.dialog_remember));
            return;
        }
        autoLogin.setChecked(false);
        // Taking the tick away must forget the password now, whether or not a sign-in follows.
        String email = Domains.address(this, account, domain);
        if (email != null) app.accounts.forgetPassword(email);
    }

    private void autoLoginClicked() {
        if (!autoLogin.isChecked()) return;
        remember.setChecked(true);
        MsnDialog.info(this, getString(R.string.dialog_autoLogin));
    }

    private void signIn() {
        hideKeyboard(account);
        String email = Domains.address(this, account, domain), secret = password.getText().toString();
        if (email == null) { Toast.makeText(this, R.string.invalid_email, Toast.LENGTH_LONG).show(); return; }
        if (secret.length() == 0) { Toast.makeText(this, R.string.password_edit, Toast.LENGTH_LONG).show(); return; }
        Accounts.Account a = new Accounts.Account(email);
        a.password = secret;
        a.remember = remember.isChecked();
        a.autoLogin = autoLogin.isChecked();
        a.hidden = hidden.isChecked();
        a.silent = silent.isChecked();
        signIn.setEnabled(false);
        progress = ProgressDialog.show(getParent() != null ? getParent() : this, null, getString(R.string.login_wait), true, true, dialog -> {
            signIn.setEnabled(true);
            app.signOut();
        });
        app.session.signIn(a, false);
    }

    private void finished() {
        signIn.setEnabled(true);
        if (progress != null && progress.isShowing()) progress.dismiss();
        progress = null;
    }

    private void register() { startActivity(new Intent(this, RegisterActivity.class)); }

    // Menu

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, REGISTER, 0, R.string.register_account).setIcon(R.drawable.login_menu_reg);
        menu.add(0, RECOMMEND, 0, R.string.recommend_page_title).setIcon(R.drawable.login_menu_recommend);
        menu.add(0, NETWORK, 0, R.string.access_points).setIcon(R.drawable.login_menu_apn);
        menu.add(0, CLEAR, 0, R.string.clear_accounts).setIcon(R.drawable.login_menu_clear);
        menu.add(0, EXIT, 0, R.string.exit).setIcon(R.drawable.login_menu_exit);
        menu.add(0, ABOUT, 0, R.string.about).setIcon(R.drawable.about);
        menu.add(0, HELP, 0, R.string.help);
        menu.add(0, FEEDBACK, 0, R.string.feedback);
        return true;
    }

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        super.onPrepareOptionsMenu(menu);
        menu.findItem(CLEAR).setVisible(account.length() > 0);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case REGISTER: register(); return true;
            case RECOMMEND:
                open(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", getString(R.string.shell_recommend)));
                return true;
            case NETWORK: open(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); return true;
            case CLEAR:
                String email = Domains.address(this, account, domain);
                askToForget(email == null ? account.getText().toString() : email);
                return true;
            case EXIT: ((MainActivity) getParent()).askToQuit(); return true;
            case HELP: CommonMenu.help(this); return true;
            case ABOUT: CommonMenu.about(this); return true;
            case FEEDBACK: CommonMenu.feedback(this); return true;
            default: return super.onOptionsItemSelected(item);
        }
    }

    private void open(Intent intent) {
        try { startActivity(intent); }
        catch (ActivityNotFoundException e) { notice(getString(R.string.shell_no_app)); }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        hideKeyboard(account);
        return super.onTouchEvent(event);
    }

    @Override protected void applyNightMode(boolean night) {
        int color = night ? Color.WHITE : Color.BLACK;
        textColor(color, R.id.account_edit, R.id.password_edit, R.id.show_domain, R.id.login_remember, R.id.login_quite, R.id.auto_login,
                R.id.login_visible, R.id.password_view, R.id.account_view, R.id.BtnRegister, R.id.BtnLogin);
        background(night ? R.drawable.edittext_style_night : R.drawable.edittext_style, R.id.account_edit, R.id.show_domain, R.id.password_edit);
        background(night ? R.drawable.btn2_style_night : R.drawable.btn2_style, R.id.BtnRegister, R.id.BtnLogin);
        background(night ? R.drawable.loadingbg1_night : R.drawable.loadingbg1, R.id.linearLayout1);
        // The layout for small screens has no title bar.
        if (findViewById(R.id.login_titlebar) != null) background(night ? R.drawable.login_title_night : R.drawable.login_title, R.id.login_titlebar);
    }
}
