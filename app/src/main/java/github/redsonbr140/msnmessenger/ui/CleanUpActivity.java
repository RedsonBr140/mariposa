package github.redsonbr140.msnmessenger.ui;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.AutoAccept;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.MsnClient;
import github.redsonbr140.msnmessenger.ui.chat.Work;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Helps to find contacts that are no longer of use, and deletes or blocks several at once. */
public class CleanUpActivity extends AlertListActivity {
    private static final int BY_NAME = 0, BY_SEEN = 1, BY_CHAT = 2, BY_HAS_USER = 3;
    private static final int NAMES_SHOWN = 10;
    private static final String STATE_SORT = "sort", STATE_SELECTED = "selected";

    private static final class Row {
        Contact contact;
        String name;
        /** Null when not known. */
        Long seen, chat;
    }

    private final SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
    private final Set<String> selected = new HashSet<String>();
    private List<Row> rows = new ArrayList<Row>();
    private int sort = BY_SEEN;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        if (state != null) {
            sort = state.getInt(STATE_SORT);
            selected.addAll(state.getStringArrayList(STATE_SELECTED));
        }
        ListView list = setUp(R.string.cleanup_title, new Rows());
        list.setOnItemClickListener((parent, view, i, id) -> {
            String email = rows.get(i).contact.email;
            if (!selected.remove(email)) selected.add(email);
            refresh();
        });
        list.setOnItemLongClickListener((parent, view, i, id) -> { ContactInfoActivity.start(this, rows.get(i).contact.email); return true; });
        show(R.id.alerts_hint, true);
        action(R.id.alerts_action1, R.string.cleanup_sort, this::chooseSorting);
        action(R.id.alerts_action2, R.string.cleanup_delete, this::confirmDelete);
        action(R.id.alerts_action3, R.string.cleanup_block, this::confirmBlock);
        refresh();
        listen(new Events.Adapter() {
            @Override public void onSignedIn() { load(); }
            @Override public void onContactListChanged() { load(); }
            @Override public void onContactChanged(Contact c) { adapter.notifyDataSetChanged(); }
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_SORT, sort);
        out.putStringArrayList(STATE_SELECTED, new ArrayList<String>(selected));
    }

    @Override protected void onResume() {
        super.onResume();
        if (adapter != null) load();
    }

    private void load() {
        // While reconnecting the list is empty for a moment; what is on screen stays.
        if (app.msn.contacts().isEmpty() && !app.msn.isSignedIn()) return;
        String account = app.account();
        Work.run(() -> {
            List<Map<String, Long>> out = new ArrayList<Map<String, Long>>();
            out.add(app.contactEvents.store.lastSeen(account));
            out.add(app.store.lastChats(account));
            return out;
        }, times -> show(times.get(0), times.get(1)));
    }

    private void show(Map<String, Long> seen, Map<String, Long> chats) {
        List<Contact> contacts = app.msn.contacts();
        if (contacts.isEmpty() && !app.msn.isSignedIn()) return;
        rows = new ArrayList<Row>();
        Set<String> listed = new HashSet<String>();
        for (Contact c : contacts) {
            if (c.email.equals(app.account())) continue;
            Row r = new Row();
            r.contact = c; r.name = ContactNames.plain(c); r.seen = seen.get(c.email); r.chat = chats.get(c.email);
            rows.add(r);
            listed.add(c.email);
        }
        selected.retainAll(listed);
        sortRows();
    }

    private void sortRows() {
        Collections.sort(rows, (a, b) -> {
            int d = sort == BY_SEEN ? compare(seenRank(a), seenRank(b)) : sort == BY_CHAT ? compare(a.chat == null ? 0 : a.chat, b.chat == null ? 0 : b.chat)
                    : sort == BY_HAS_USER ? compare(hasUserRank(a), hasUserRank(b)) : 0;
            return d != 0 ? d : a.name.compareToIgnoreCase(b.name);
        });
        refresh();
    }

    /** Longest ago first; then those not known, and those who are online. */
    private static long seenRank(Row r) { return r.contact.isOnline() ? Long.MAX_VALUE : r.seen == null ? Long.MAX_VALUE - 1 : r.seen; }
    /** No, unknown, yes. */
    private static long hasUserRank(Row r) { Boolean has = r.contact.hasUser; return has == null ? 1 : has ? 2 : 0; }
    private static int compare(long a, long b) { return a < b ? -1 : a > b ? 1 : 0; }

    private void refresh() {
        text(R.id.history_title).setText(busy ? getString(R.string.cleanup_busy) : selected.isEmpty() ? getString(R.string.cleanup_title) : getString(R.string.cleanup_selected, selected.size()));
        text(R.id.alerts_action3).setText(unblocks() ? R.string.cleanup_unblock : R.string.cleanup_block);
        empty(rows.isEmpty() ? R.string.cleanup_none : null);
        adapter.notifyDataSetChanged();
    }

    private void chooseSorting() {
        String[] labels = { getString(R.string.cleanup_by_name), getString(R.string.cleanup_by_seen), getString(R.string.cleanup_by_chat), getString(R.string.cleanup_by_has_you) };
        new MsnDialog(this, R.string.cleanup_sort, R.drawable.pop_icon_choose).singleChoice(labels, sort, which -> { sort = which; sortRows(); }).show();
    }

    private List<Row> chosen() {
        List<Row> out = new ArrayList<Row>();
        for (Row r : rows) if (selected.contains(r.contact.email)) out.add(r);
        return out;
    }

    /** The block button unblocks when everyone selected is blocked. */
    private boolean unblocks() {
        List<Row> chosen = chosen();
        for (Row r : chosen) if (!r.contact.blocked) return false;
        return !chosen.isEmpty();
    }

    private void confirmDelete() {
        confirm(R.string.cleanup_delete_question, chosen(), emails -> {
            for (String email : emails) {
                if (app.conversations.containsKey(email)) app.close(email);
                Contact c = app.msn.contact(email);
                if (c != null) AutoAccept.set(c, false);
            }
            app.msn.removeContacts(emails, result(R.string.cleanup_deleted, R.string.cleanup_delete_failed));
        });
    }

    private void confirmBlock() {
        boolean block = !unblocks();
        List<Row> affected = new ArrayList<Row>();
        for (Row r : chosen()) if (r.contact.blocked != block) affected.add(r);
        confirm(block ? R.string.cleanup_block_question : R.string.cleanup_unblock_question, affected, emails ->
                app.msn.setBlocked(emails, block, result(block ? R.string.cleanup_blocked : R.string.cleanup_unblocked, R.string.cleanup_block_failed)));
    }

    private interface Confirmed { void on(List<String> emails); }

    private void confirm(int question, List<Row> people, Confirmed action) {
        if (busy) { info(getString(R.string.cleanup_busy)); return; }
        if (people.isEmpty()) { info(getString(R.string.cleanup_choose)); return; }
        if (!app.msn.isSignedIn()) { info(getString(R.string.cleanup_not_connected)); return; }
        List<String> emails = new ArrayList<String>();
        StringBuilder names = new StringBuilder();
        for (Row r : people) {
            emails.add(r.contact.email);
            if (emails.size() <= NAMES_SHOWN) names.append("\n").append(r.name).append(r.name.equals(r.contact.email) ? "" : " (" + r.contact.email + ")");
        }
        if (emails.size() > NAMES_SHOWN) names.append("\n").append(getString(R.string.cleanup_more, emails.size() - NAMES_SHOWN));
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(getString(question, emails.size()) + "\n" + names)
                .positive(R.string.dialog_str_ensure, () -> {
                    busy = true;
                    selected.clear();
                    refresh();
                    action.on(emails);
                }).negative(R.string.cancel, null).show();
    }

    /** The outcome is told on whichever screen is in front by then. */
    private MsnClient.Callback result(int done, int failed) {
        MsnClient.Callback here = main((ok, error) -> { busy = false; load(); refresh(); });
        return (ok, error) -> {
            here.onResult(ok, error);
            app.prompt(front -> front.info(front.getString(ok ? done : failed)));
        };
    }

    private String when(Long time, int unknown) { return time == null ? getString(unknown) : dateTime.format(new Date(time)); }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            if (view == null) view = getLayoutInflater().inflate(R.layout.cleanup_row, parent, false);
            Row r = rows.get(i);
            Boolean has = r.contact.hasUser;
            ((CheckBox) view.findViewById(R.id.cleanup_check)).setChecked(selected.contains(r.contact.email));
            ((TextView) view.findViewById(R.id.cleanup_name)).setText(Emoticons.formatSmall(CleanUpActivity.this, ContactNames.name(r.contact)));
            view.findViewById(R.id.cleanup_blocked).setVisibility(r.contact.blocked ? View.VISIBLE : View.GONE);
            TextView details = (TextView) view.findViewById(R.id.cleanup_details);
            details.setText(getString(R.string.cleanup_seen, r.contact.isOnline() ? getString(R.string.cleanup_online_now) : when(r.seen, R.string.cleanup_not_yet_known))
                    + "\n" + getString(R.string.cleanup_chat, when(r.chat, R.string.cleanup_no_chat))
                    + "\n" + getString(R.string.cleanup_has_you, getString(has == null ? R.string.cleanup_unknown : has ? R.string.cleanup_yes : R.string.cleanup_no)));
            details.setTextColor(textColour());
            return view;
        }
    }
}
