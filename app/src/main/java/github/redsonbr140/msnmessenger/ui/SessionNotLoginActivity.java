package github.redsonbr140.msnmessenger.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;

/** The chats tab while there is nothing in it: signed out, or no chat open. */
public class SessionNotLoginActivity extends BaseActivity {
    private static final int NIGHT_TITLE = 0xff2a2a2a;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.session_not_login);
    }

    @Override protected void onResume() {
        super.onResume();
        ((TextView) findViewById(R.id.notLoginTV)).setText(app.session.open() ? R.string.login_nochats : R.string.not_login);
    }

    @Override protected void applyNightMode(boolean night) {
        ((ImageView) findViewById(R.id.u1_img)).setImageResource(night ? R.drawable.u1_night : R.drawable.u1);
        findViewById(R.id.notLoginTV).setBackgroundColor(night ? Color.BLACK : Color.TRANSPARENT);
        textColor(night ? Color.WHITE : Color.BLACK, R.id.notLoginTV);
        if (night) {
            findViewById(R.id.session_not_titlebar).setBackgroundColor(NIGHT_TITLE);
            findViewById(R.id.session_notlogin_bg).setBackgroundColor(Color.BLACK);
        } else {
            background(R.drawable.login_title, R.id.session_not_titlebar);
            background(R.drawable.contacts_background, R.id.session_notlogin_bg);
        }
    }
}
