package github.redsonbr140.msnmessenger.ui;

import android.os.Bundle;
import android.text.ClipboardManager;
import android.text.Html;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;
import github.redsonbr140.msnmessenger.online.ServiceConfig;
import github.redsonbr140.msnmessenger.online.WebPages;

/**
 * Registration. CrossTalk only creates accounts on its website, so this screen checks the address and then opens the
 * official page in the phone's browser. It never asks for a password: the original's password and code fields are hidden.
 */
public class RegisterActivity extends BaseActivity {
    private static final int MIN_LENGTH = 3, MAX_LENGTH = 64;

    private EditText address;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.register);
        column(R.id.main_linearLayout);
        for (int id : new int[] { R.id.register_email, R.id.register_password, R.id.register_confirm_password_title,
                R.id.register_confirm_password, R.id.register_security_code, R.id.linearLayout2, R.id.defaultUrl })
            findViewById(id).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.register_page_title)).setText(R.string.online_register_title);
        ((TextView) findViewById(R.id.register_password_title)).setText(R.string.online_register_password_note);
        showAddressTitle(R.string.online_register_address);

        address = (EditText) findViewById(R.id.register_username);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        address.setOnFocusChangeListener((v, focused) -> {
            String text = typedAddress();
            if (!focused) showAddressTitle(text.length() == 0 || isAddress(text) ? R.string.online_register_address : R.string.online_register_wrong_address);
        });

        View register = findViewById(R.id.register_button);
        register.setOnClickListener(v -> register());
        findViewById(R.id.register_back_button).setOnClickListener(v -> finish());
        ((CheckBox) findViewById(R.id.regiter_box)).setOnCheckedChangeListener((box, checked) -> register.setEnabled(checked));
        TextView terms = (TextView) findViewById(R.id.register_check);
        terms.setText(Html.fromHtml("<u>" + terms.getText() + "</u>"));
        terms.setOnClickListener(v -> showTerms());
    }

    private String typedAddress() { return address.getText().toString().trim(); }

    private static boolean isAddress(String s) {
        return s.length() <= MAX_LENGTH && s.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s.]+");
    }

    /** The part in brackets is red, as in the original. */
    private void showAddressTitle(int text) {
        String title = getString(text);
        SpannableString s = new SpannableString(title);
        s.setSpan(new ForegroundColorSpan(0xffff0000), title.indexOf('(') + 1, title.length() - 1, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        ((TextView) findViewById(R.id.register_username_title)).setText(s);
    }

    private void register() {
        String text = typedAddress();
        if (text.length() < MIN_LENGTH || text.length() > MAX_LENGTH) {
            Toast.makeText(this, R.string.online_register_length, Toast.LENGTH_LONG).show();
            return;
        }
        if (!isAddress(text)) {
            showAddressTitle(R.string.online_register_wrong_address);
            return;
        }
        showAddressTitle(R.string.online_register_address);
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about)
                .message(R.string.online_register_open)
                .positive(R.string.dialog_str_ensure, () -> {
                    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setText(text);
                    WebPages.openOutside(this, ServiceConfig.get(this, ServiceConfig.REGISTER_URL));
                })
                .negative(R.string.cancel, null)
                .show();
    }

    private void showTerms() {
        String url = ServiceConfig.get(this, ServiceConfig.REGISTER_TERMS_URL);
        new MsnDialog(this, R.string.register_look_provision, R.drawable.pop_icon_terms)
                .message(getString(R.string.online_register_terms, url))
                .positive(R.string.online_register_read, () -> WebPages.openOutside(this, url))
                .negative(R.string.cancel, null)
                .show();
    }

    /** A tap outside the field hides the keyboard. */
    @Override public boolean onTouchEvent(MotionEvent event) {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(address.getWindowToken(), 0);
        return super.onTouchEvent(event);
    }
}
