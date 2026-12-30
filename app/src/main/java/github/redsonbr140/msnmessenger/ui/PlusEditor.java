package github.redsonbr140.msnmessenger.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** The formatting buttons and the preview of the profile and nickname dialogs. A button formats the selected text, or all of it. */
final class PlusEditor {
    private interface Picked { void onColour(int number); }

    private final BaseActivity screen;
    private final EditText name, message;
    private final TextView preview;

    PlusEditor(BaseActivity screen, View form) {
        this.screen = screen;
        name = (EditText) form.findViewById(R.id.modify_et_nickname);
        message = (EditText) form.findViewById(R.id.modify_et_profile);
        preview = (TextView) form.findViewById(R.id.plus_preview);
        form.findViewById(R.id.plus_bold).setOnClickListener(v -> wrap("[b]", "[/b]"));
        form.findViewById(R.id.plus_italic).setOnClickListener(v -> wrap("[i]", "[/i]"));
        form.findViewById(R.id.plus_underline).setOnClickListener(v -> wrap("[u]", "[/u]"));
        form.findViewById(R.id.plus_strike).setOnClickListener(v -> wrap("[s]", "[/s]"));
        form.findViewById(R.id.plus_colour).setOnClickListener(v -> pick(R.string.plus_pick_colour, c -> wrap("[c=" + c + "]", "[/c]")));
        form.findViewById(R.id.plus_gradient).setOnClickListener(v -> pick(R.string.plus_pick_first,
                from -> pick(R.string.plus_pick_last, to -> wrap("[c=" + from + "]", "[/c=" + to + "]"))));
        form.findViewById(R.id.plus_background_gradient).setOnClickListener(v -> pick(R.string.plus_pick_background_first,
                from -> pick(R.string.plus_pick_background_last, to -> wrap("[a=" + from + "]", "[/a=" + to + "]"))));
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { showPreview(); }
        };
        name.addTextChangedListener(watcher);
        message.addTextChangedListener(watcher);
        showPreview();
    }

    private void showPreview() {
        SpannableStringBuilder text = new SpannableStringBuilder(Emoticons.formatSmall(screen, name.getText().toString()));
        // Hidden in dialogs that edit a single name.
        if (message.getVisibility() == View.VISIBLE) text.append("\n").append(Emoticons.formatSmall(screen, message.getText().toString()));
        preview.setText(text);
    }

    private void wrap(String open, String close) {
        EditText field = message.isFocused() ? message : name;
        int a = field.getSelectionStart(), b = field.getSelectionEnd(), start = Math.min(a, b), end = Math.max(a, b);
        if (start < 0 || start == end) { start = 0; end = field.length(); }
        String chosen = field.getText().toString().substring(start, end);
        field.getText().replace(start, end, open + chosen + close);
        // Keeps the same text selected, so that formats can be combined.
        if (field.length() >= start + open.length() + chosen.length()) field.setSelection(start + open.length(), start + open.length() + chosen.length());
    }

    private void pick(int title, Picked picked) {
        GridView grid = new GridView(screen);
        int gap = dp(4);
        grid.setNumColumns(8);
        grid.setHorizontalSpacing(gap);
        grid.setVerticalSpacing(gap);
        grid.setPadding(gap, gap, gap, gap);
        grid.setBackgroundColor(Color.LTGRAY);
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return PlusText.COLOURS.length; }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                View cell = old == null ? new View(screen) : old;
                cell.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
                cell.setBackgroundColor(0xff000000 | PlusText.COLOURS[i]);
                return cell;
            }
        });
        AlertDialog dialog = new MsnDialog(screen, title, R.drawable.pop_icon_modify).view(grid).negative(R.string.cancel, null).show();
        grid.setOnItemClickListener((parent, view, i, id) -> { dialog.dismiss(); picked.onColour(i); });
    }

    private int dp(int n) { return Math.round(n * screen.getResources().getDisplayMetrics().density); }
}
