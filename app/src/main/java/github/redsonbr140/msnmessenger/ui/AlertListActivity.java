package github.redsonbr140.msnmessenger.ui;

import android.graphics.Color;
import android.view.View;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;

/** What the event history and the contact clean-up have in common: a list in the look of the history screen, with a bar of actions. */
abstract class AlertListActivity extends BaseActivity {
    /** As in HistoryActivity. */
    private static final int DAY_TEXT = 0x7f070001;

    protected BaseAdapter adapter;

    @Override protected boolean needsSession() { return true; }

    protected final ListView setUp(int title, BaseAdapter rows) {
        setContentView(R.layout.alerts_list);
        text(R.id.history_title).setText(title);
        findViewById(R.id.history_btn_back).setOnClickListener(v -> finish());
        adapter = rows;
        ListView list = (ListView) findViewById(R.id.listView1);
        list.setAdapter(rows);
        return list;
    }

    protected final void action(int id, int label, Runnable action) {
        show(id, true);
        text(id).setText(label);
        findViewById(id).setOnClickListener(v -> action.run());
    }

    /** Shown in place of an empty list; null for none. */
    protected final void empty(Integer text) {
        show(R.id.alerts_empty, text != null);
        if (text != null) text(R.id.alerts_empty).setText(text);
    }

    protected final TextView text(int id) { return (TextView) findViewById(id); }
    protected final int textColour() { return app.prefs.night() ? Color.WHITE : DAY_TEXT; }

    @Override protected void applyNightMode(boolean night) {
        if (adapter == null) return;
        background(night ? R.drawable.reg_translucent_night : R.drawable.reg_translucent, R.id.history_bg);
        View root = findViewById(R.id.history_bg_color);
        if (night) { root.setBackgroundColor(Color.BLACK); text(R.id.history_title).setBackgroundColor(Color.BLACK); }
        else { root.setBackgroundResource(R.drawable.contacts_background); background(R.drawable.title, R.id.history_title); }
        textColor(night ? Color.WHITE : Color.BLACK, R.id.history_title, R.id.alerts_hint, R.id.alerts_empty);
        adapter.notifyDataSetChanged();
    }
}
