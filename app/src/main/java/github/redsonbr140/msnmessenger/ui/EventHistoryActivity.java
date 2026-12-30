package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.ContactWatch.Change;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.ui.chat.Work;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Who signed in or out or changed something, and when; newest first. */
public class EventHistoryActivity extends AlertListActivity {
    private static final String EXTRA_EMAIL = "email";

    private final SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
    private final Runnable reload = this::load;
    private List<Change> all = new ArrayList<Change>(), rows = new ArrayList<Change>();
    /** Address of the only contact to show, or null. */
    private String filter;

    /** email: null for everyone. */
    static void start(Context context, String email) {
        context.startActivity(new Intent(context, EventHistoryActivity.class).putExtra(EXTRA_EMAIL, email));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        filter = state != null ? state.getString(EXTRA_EMAIL) : getIntent().getStringExtra(EXTRA_EMAIL);
        setUp(R.string.events_title, new Rows()).setOnItemClickListener((parent, view, i, id) -> ContactInfoActivity.start(this, rows.get(i).email));
        action(R.id.alerts_action1, R.string.events_filter, this::chooseFilter);
        action(R.id.alerts_action2, R.string.events_clear, this::confirmClear);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(EXTRA_EMAIL, filter);
    }

    @Override protected void onResume() {
        super.onResume();
        if (adapter == null) return;
        app.contactEvents.recorded = reload;
        load();
    }

    @Override protected void onPause() {
        if (app.contactEvents.recorded == reload) app.contactEvents.recorded = null;
        super.onPause();
    }

    private void load() {
        String account = app.account();
        Work.run(() -> app.contactEvents.store.events(account), found -> { all = found; showRows(); });
    }

    private void showRows() {
        rows = new ArrayList<Change>();
        for (Change c : all) if (filter == null || filter.equals(c.email)) rows.add(c);
        text(R.id.history_title).setText(filter == null ? getString(R.string.events_title) : SpareFont.plain(getString(R.string.events_title_of, plainName(filter, null))));
        empty(rows.isEmpty() ? R.string.events_none : null);
        adapter.notifyDataSetChanged();
    }

    /** With its codes. The contact may have been deleted since. */
    private String name(String email, String recorded) {
        Contact c = app.msn.contact(email);
        return c != null ? ContactNames.name(c) : recorded == null || recorded.trim().length() == 0 ? email : recorded;
    }

    private String plainName(String email, String recorded) {
        String name = PlusText.plainName(name(email, recorded));
        return name.trim().length() == 0 ? email : name;
    }

    private void chooseFilter() {
        Map<String, String> people = new LinkedHashMap<String, String>();
        if (filter != null) people.put(filter, plainName(filter, null));
        for (Change c : all) if (!people.containsKey(c.email) || people.get(c.email).equals(c.email)) people.put(c.email, plainName(c.email, c.name));
        List<String> emails = new ArrayList<String>(people.keySet());
        Collections.sort(emails, (a, b) -> people.get(a).compareToIgnoreCase(people.get(b)));
        CharSequence[] labels = new CharSequence[emails.size() + 1];
        labels[0] = getString(R.string.events_everyone);
        for (int i = 0; i < emails.size(); i++) labels[i + 1] = SpareFont.plain(people.get(emails.get(i)));
        new MsnDialog(this, R.string.events_filter, R.drawable.pop_icon_choose).singleChoice(labels, filter == null ? 0 : emails.indexOf(filter) + 1, which -> {
            filter = which == 0 ? null : emails.get(which - 1);
            showRows();
        }).show();
    }

    private void confirmClear() {
        String only = filter, account = app.account();
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about)
                .message(only == null ? getString(R.string.events_clear_all) : getString(R.string.events_clear_one, plainName(only, null)))
                .positive(R.string.dialog_str_ensure, () -> {
                    Work.run(() -> app.contactEvents.store.clear(account, only));
                    load();   // runs after it, on the same thread
                }).negative(R.string.cancel, null).show();
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            if (view == null) view = getLayoutInflater().inflate(R.layout.page_item, parent, false);
            Change c = rows.get(i);
            ((TextView) view.findViewById(R.id.page_name)).setText(Emoticons.formatSmall(EventHistoryActivity.this, name(c.email, c.name)));
            ((TextView) view.findViewById(R.id.page_colon)).setText("");
            ((TextView) view.findViewById(R.id.page_date)).setText(dateTime.format(new Date(c.time)));
            SpannableStringBuilder what = new SpannableStringBuilder(EventText.formatted(EventHistoryActivity.this, c));
            if (!c.live) what.append(" ").append(getString(R.string.events_noticed_later));
            TextView content = (TextView) view.findViewById(R.id.page_content);
            content.setText(what);
            content.setTextColor(textColour());
            return view;
        }
    }
}
