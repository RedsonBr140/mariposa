package github.redsonbr140.msnmessenger.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;
import github.redsonbr140.msnmessenger.online.Weibo;

/** Posts texts and pictures to Sina Weibo, shown as a chat with an assistant. */
public class WeiboAssistActivity extends BaseActivity {
    private static final int TAKE_PICTURE = 61;
    /** Result code of ConversationCameraActivity when a picture was taken; its path is in the extra "path". */
    private static final int PICTURE_TAKEN = 2;

    private EditText input;
    private final Adapter adapter = new Adapter();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Weibo.isLinked()) {
            Weibo.open(this);
            finish();
            return;
        }
        setContentView(R.layout.weibo_assist);
        input = (EditText) findViewById(R.id.weibo_assist_send_content);
        findViewById(R.id.weibo_assist_close).setOnClickListener(v -> finish());
        findViewById(R.id.weibo_assist_send).setOnClickListener(v -> send());
        findViewById(R.id.weibo_assist_photo).setOnClickListener(v -> takePicture());
        ListView talk = (ListView) findViewById(R.id.weibo_assist_talk);
        talk.setAdapter(adapter);
        talk.setDivider(null);

        String text = getIntent().getStringExtra(Weibo.TEXT), image = getIntent().getStringExtra(Weibo.IMAGE);
        if (state != null) return;
        if (image != null) describePicture(image, text);
        else if (text != null) input.setText(text);
    }

    private void send() {
        String text = input.getText().toString();
        if (!isAcceptable(text)) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
        input.setText("");
        post(text, null, text);
    }

    private void post(String text, String image, String bubble) {
        Weibo.post(this, text, image, bubble, () -> adapter.notifyDataSetChanged());
        adapter.notifyDataSetChanged();
    }

    private boolean isAcceptable(String text) {
        int room = Weibo.MAX_LENGTH - (Weibo.withLink(this, text).length() - text.length());
        if (text.length() > room) {
            Toast.makeText(this, room == Weibo.MAX_LENGTH ? getString(R.string.weibo_release_restrict)
                    : getString(R.string.weibo_restrict_with_link, room), Toast.LENGTH_SHORT).show();
        } else if (text.trim().length() == 0) {
            Toast.makeText(this, R.string.weibo_release_null_restrict, Toast.LENGTH_SHORT).show();
        } else {
            return true;
        }
        return false;
    }

    private void takePicture() {
        if (Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState()))
            startActivityForResult(new Intent(this, ConversationCameraActivity.class), TAKE_PICTURE);
        else
            Toast.makeText(this, R.string.check_sd, Toast.LENGTH_LONG).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        String path = request == TAKE_PICTURE && result == PICTURE_TAKEN && data != null ? data.getStringExtra("path") : null;
        if (path != null) describePicture(path, null);
    }

    private void describePicture(String path, String text) {
        View form = getLayoutInflater().inflate(R.layout.weibo_photo, null);
        EditText status = (EditText) form.findViewById(R.id.weibo_photo_status);
        status.setText(text);
        String title = getString(R.string.weibo_release_photo);
        new MsnDialog(this, title, R.drawable.pop_icon_modify)
                .view(form)
                .positive(R.string.dialog_str_ensure, () -> {
                    String typed = status.getText().toString();
                    if (isAcceptable(typed)) post(typed, path, title + ":  " + typed);
                })
                .negative(R.string.dialog_str_cancel, null)
                .show();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(R.string.weibo_clear);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        new MsnDialog(this, R.string.weibo_clear, R.drawable.pop_icon_about)
                .message(R.string.weibo_clear_note)
                .positive(R.string.dialog_str_ensure, () -> {
                    Weibo.unlink(this);
                    finish();
                })
                .negative(R.string.dialog_str_cancel, null)
                .show();
        return true;
    }

    @Override protected void applyNightMode(boolean night) {
        if (input == null) return;
        input.setBackgroundResource(night ? R.drawable.edittext_style_night : R.drawable.edittext_style);
        input.setTextColor(night ? 0xffffffff : 0xff000000);
        View title = findViewById(R.id.weibo_assist_titlebar), bar = findViewById(R.id.weibo_assist_editbar);
        if (night) {
            title.setBackgroundColor(0xff000000);
            bar.setBackgroundColor(0xff000000);
        } else {
            title.setBackgroundResource(R.drawable.login_title);
            bar.setBackgroundResource(R.drawable.session_bar);
        }
        // Transparent by night, so the theme's black shows through.
        findViewById(R.id.weibo_content_area).setBackgroundColor(night ? 0 : 0xffffffff);
        findViewById(R.id.NightCover_weiboRobot).setVisibility(night ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return Weibo.LINES.size(); }
        @Override public Object getItem(int i) { return Weibo.LINES.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return Weibo.LINES.get(i).own ? 0 : 1; }

        @Override public View getView(int i, View row, ViewGroup parent) {
            Weibo.Line line = Weibo.LINES.get(i);
            if (row == null) row = getLayoutInflater().inflate(line.own ? R.layout.weibo_item_self : R.layout.weibo_item_other, parent, false);
            boolean night = app.prefs.night();
            View bubble = row.findViewById(line.own ? R.id.weibo_chat_self : R.id.weibo_chat_other);
            TextView text = (TextView) row.findViewById(line.own ? R.id.weibo_chat_self_text : R.id.weibo_chat_other_text);
            int left = bubble.getPaddingLeft(), top = bubble.getPaddingTop(), right = bubble.getPaddingRight(), bottom = bubble.getPaddingBottom();
            if (line.own) bubble.setBackgroundResource(night ? R.drawable.chat_right_night : R.drawable.chat_right);
            else bubble.setBackgroundResource(night ? R.drawable.chat_left_night : R.drawable.chat_left);
            bubble.setPadding(left, top, right, bottom);
            text.setTextColor(night ? 0xffffffff : 0xff000000);
            text.setText(line.text);
            return row;
        }
    }
}
