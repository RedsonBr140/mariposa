package github.redsonbr140.msnmessenger.ui;

import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.QuickTexts;
import github.redsonbr140.msnmessenger.core.QuickText;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.util.List;

/** Choosing, adding, changing and deleting saved messages. */
final class QuickTextDialogs {
    interface Target {
        void send(String text);
        void insert(String text);
    }

    private static final int SHOWN = 60;

    private final BaseActivity screen;
    private final Target target;

    QuickTextDialogs(BaseActivity screen, Target target) { this.screen = screen; this.target = target; }

    void show() {
        List<QuickText> all = QuickTexts.all();
        CharSequence[] labels = new CharSequence[all.size() + 1];
        for (int i = 0; i < all.size(); i++) labels[i] = SpareFont.plain(all.get(i).name + ": " + shortened(all.get(i).text));
        labels[all.size()] = screen.getString(R.string.quick_add);
        new MsnDialog(screen, R.string.quick_texts, R.drawable.pop_icon_choose)
                .items(labels, i -> { if (i == all.size()) edit(-1, new QuickText("", "", false)); else actions(i, all.get(i)); }).show();
    }

    private static String shortened(String text) {
        String line = text.replace('\n', ' ');
        return line.length() <= SHOWN ? line : line.substring(0, SHOWN) + "\u2026";
    }

    private void actions(int index, QuickText q) {
        CharSequence[] labels = { screen.getString(R.string.quick_send), screen.getString(R.string.quick_insert),
                screen.getString(R.string.quick_edit), screen.getString(R.string.del) };
        new MsnDialog(screen, q.name, R.drawable.pop_icon_choose).items(labels, i -> {
            if (i == 0) target.send(q.text);
            else if (i == 1) target.insert(q.text);
            else if (i == 2) edit(index, q);
            else delete(index, q);
        }).show();
    }

    private void delete(int index, QuickText q) {
        new MsnDialog(screen, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(screen.getString(R.string.quick_delete, q.name))
                .positive(R.string.dialog_str_ensure, () -> {
                    List<QuickText> all = QuickTexts.all();
                    all.remove(index);
                    QuickTexts.set(all);
                    show();
                }).negative(R.string.cancel, null).show();
    }

    /** index: -1 for a new one. */
    private void edit(int index, QuickText q) {
        View form = screen.getLayoutInflater().inflate(R.layout.quicktext_edit, null);
        EditText name = (EditText) form.findViewById(R.id.quick_name), text = (EditText) form.findViewById(R.id.quick_text);
        CheckBox automatic = (CheckBox) form.findViewById(R.id.quick_automatic);
        name.setText(q.name);
        text.setText(q.text);
        automatic.setChecked(q.automatic);
        new MsnDialog(screen, index < 0 ? R.string.quick_add : R.string.quick_edit, R.drawable.pop_icon_modify).view(form)
                .positive(R.string.dialog_str_ensure, () -> save(index, new QuickText(name.getText().toString().trim(),
                        text.getText().toString().trim(), automatic.isChecked()))).negative(R.string.cancel, null).show();
    }

    private void save(int index, QuickText q) {
        List<QuickText> all = QuickTexts.all();
        int problem = q.name.length() == 0 || q.text.length() == 0 ? R.string.quick_incomplete
                : q.automatic && !QuickText.isWord(q.name) ? R.string.quick_not_a_word : 0;
        for (int i = 0; i < all.size(); i++) if (i != index && all.get(i).name.equalsIgnoreCase(q.name)) problem = R.string.quick_name_taken;
        if (problem != 0) {
            Toast.makeText(screen, problem, Toast.LENGTH_LONG).show();
            edit(index, q); // the button has closed the form
            return;
        }
        if (index < 0) all.add(q); else all.set(index, q);
        QuickTexts.set(all);
        show();
    }
}
