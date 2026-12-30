package github.redsonbr140.msnmessenger.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Conversation;
import github.redsonbr140.msnmessenger.compat.MenuButton;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.ui.chat.MessageAdapter;
import github.redsonbr140.msnmessenger.ui.chat.Work;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Saved messages with one contact: today's first, then earlier ones, twenty rows to a page. */
public class HistoryActivity extends BaseActivity {
    private static final String EXTRA_PEER = "peer", EXTRA_ID = "id", EXTRA_TIME = "time";
    private static final int MENU_SEARCH = 40, MENU_EXPORT = 41;
    private static final int FOUND = 0x66ffcc00;
    private static final int PAGE = 20;
    /** Store cannot count or page by position, so everything is read at once, up to a safe number. */
    private static final int MAX_MESSAGES = 5000;
    /** How many later messages to show with a found one that is too old to be among those. */
    private static final int LATER = 500;
    /** As in chat bubbles: the original used a resource id as a colour, which gave half transparent black. */
    private static final int OWN_TEXT = 0x7f070001;

    private final SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
    private final Page page = new Page();
    /** Messages, and null-peer entries as headings. */
    private List<Message> rows = new ArrayList<Message>();
    private String peer;
    private int current;
    /** Id of the message a search led to, or 0. */
    private long found;
    private ListView list;
    private ImageButton delete, previous, next;

    public static void start(Context context, String peer) { start(context, peer, null); }

    /** Opens at the given message, if there is one. */
    static void start(Context context, String peer, Message at) {
        Intent i = new Intent(context, HistoryActivity.class).putExtra(EXTRA_PEER, peer.toLowerCase(Locale.US));
        if (at != null) i.putExtra(EXTRA_ID, at.id).putExtra(EXTRA_TIME, at.time);
        if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }

    @Override protected boolean needsSession() { return true; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        peer = getIntent().getStringExtra(EXTRA_PEER);
        if (peer == null) { finish(); return; }
        setContentView(R.layout.history);
        MenuButton.attach(this);
        list = (ListView) findViewById(R.id.listView1);
        list.setAdapter(page);
        delete = (ImageButton) findViewById(R.id.history_btn_del);
        previous = (ImageButton) findViewById(R.id.history_bar2);
        next = (ImageButton) findViewById(R.id.history_bar3);
        delete.setOnClickListener(v -> confirmDelete());
        previous.setOnClickListener(v -> turnTo(current - 1));
        next.setOnClickListener(v -> turnTo(current + 1));
        findViewById(R.id.history_btn_back).setOnClickListener(v -> finish());
        String account = app.account();
        Work.run(() -> arrange(app.store.history(account, peer, Long.MAX_VALUE, MAX_MESSAGES)), arranged -> {
            rows = arranged;
            long id = getIntent().getLongExtra(EXTRA_ID, 0);
            if (id != 0) jump(id, getIntent().getLongExtra(EXTRA_TIME, 0)); else turnTo(0);
        });
        turnTo(0);
    }

    private void jump(long id, long time) {
        found = id;
        if (showFound()) return;
        String account = app.account();
        boolean[] more = new boolean[1];
        Work.run(() -> {
            List<Message> around = app.store.page(account, peer, time, id + 1, false, MAX_MESSAGES - LATER), later = app.store.page(account, peer, time, id, true, LATER);
            more[0] = later.size() == LATER;
            Collections.reverse(around);
            around.addAll(later);
            return arrange(around);
        }, arranged -> {
            rows = arranged;
            if (!showFound()) turnTo(0);
            if (more[0]) Toast.makeText(this, R.string.lock_search_old, Toast.LENGTH_LONG).show();
        });
    }

    private boolean showFound() {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).id == found) {
            turnTo(i / PAGE);
            list.setSelection(i % PAGE);
            return true;
        }
        return false;
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_SEARCH, 0, R.string.lock_search).setIcon(android.R.drawable.ic_menu_search);
        menu.add(0, MENU_EXPORT, 0, R.string.lock_export).setIcon(android.R.drawable.ic_menu_save);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_SEARCH: ChatSearch.ask(this, peer, m -> jump(m.id, m.time)); return true;
            case MENU_EXPORT: ChatExport.ask(this, peer); return true;
            default: return super.onOptionsItemSelected(item);
        }
    }

    private List<Message> arrange(List<Message> all) {
        Calendar midnight = Calendar.getInstance();
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        List<Message> today = new ArrayList<Message>(), earlier = new ArrayList<Message>(), out = new ArrayList<Message>();
        for (Message m : all) (m.time >= midnight.getTimeInMillis() ? today : earlier).add(m);
        if (!today.isEmpty()) { out.add(heading(R.string.history_today)); out.addAll(today); }
        if (!earlier.isEmpty()) { out.add(heading(R.string.history_before)); out.addAll(earlier); }
        return out;
    }

    private Message heading(int text) {
        Message m = new Message();
        m.text = getString(text);
        return m;
    }

    private void turnTo(int number) {
        int pages = (rows.size() + PAGE - 1) / PAGE;
        current = Math.max(0, Math.min(number, pages - 1));
        ((TextView) findViewById(R.id.current_page)).setText(String.valueOf(current + 1));
        ((TextView) findViewById(R.id.total_page)).setText(String.valueOf(pages));
        page.rows = rows.subList(current * PAGE, Math.min(rows.size(), (current + 1) * PAGE));
        page.notifyDataSetChanged();
        list.setSelection(0);
        enable(delete, pages > 0, R.drawable.delete_all);
        enable(previous, current > 0, R.drawable.last_disabled);
        enable(next, current < pages - 1, R.drawable.next_disabled);
    }

    /** The disabled picture is laid over the button's normal background. */
    private static void enable(ImageButton button, boolean enabled, int disabledImage) {
        button.setEnabled(enabled);
        if (enabled) button.setImageDrawable(null); else button.setImageResource(disabledImage);
    }

    private void confirmDelete() {
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(R.string.history_del)
                .positive(R.string.dialog_str_ensure, () -> {
                    String account = app.account();
                    Work.run(() -> app.store.clear(account, peer));
                    Conversation open = app.conversations.get(peer);
                    if (open != null) { open.messages.clear(); open.unread = 0; }
                    rows = new ArrayList<Message>();
                    turnTo(0);
                }).negative(R.string.cancel, null).show();
    }

    @Override protected void applyNightMode(boolean night) {
        super.applyNightMode(night);
        if (peer == null) return;
        findViewById(R.id.history_bg).setBackgroundResource(night ? R.drawable.reg_translucent_night : R.drawable.reg_translucent);
        View root = findViewById(R.id.history_bg_color);
        TextView title = (TextView) findViewById(R.id.history_title);
        if (night) { root.setBackgroundColor(Color.BLACK); title.setBackgroundColor(Color.BLACK); }
        else { root.setBackgroundResource(R.drawable.contacts_background); title.setBackgroundResource(R.drawable.title); }
        title.setTextColor(night ? Color.WHITE : Color.BLACK);
        page.notifyDataSetChanged();
    }

    private final class Page extends BaseAdapter {
        List<Message> rows = Collections.emptyList();

        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            if (view == null) view = getLayoutInflater().inflate(R.layout.page_item, parent, false);
            TextView name = (TextView) view.findViewById(R.id.page_name), colon = (TextView) view.findViewById(R.id.page_colon);
            TextView date = (TextView) view.findViewById(R.id.page_date), content = (TextView) view.findViewById(R.id.page_content);
            Message m = rows.get(i);
            view.setBackgroundColor(found != 0 && m.id == found ? FOUND : Color.TRANSPARENT);
            boolean heading = m.peer == null, blue = heading || m.incoming;
            int colour = blue ? getResources().getColor(R.color.register_lightblue) : app.prefs.night() ? Color.WHITE : OWN_TEXT;
            name.setTextColor(colour);
            colon.setTextColor(colour);
            content.setTextColor(colour);
            content.setTextSize(heading ? 15 : 13);
            int shown = heading ? View.GONE : View.VISIBLE;
            name.setVisibility(shown);
            colon.setVisibility(shown);
            date.setVisibility(shown);
            content.setText(Emoticons.format(HistoryActivity.this, MessageAdapter.textOf(HistoryActivity.this, m)));
            if (heading) return view;
            Contact c = app.msn.contact(peer);
            name.setText(!m.incoming ? getString(R.string.me) : c == null ? peer : Emoticons.formatSmall(HistoryActivity.this, ContactNames.name(c)));
            date.setText(dateTime.format(new Date(m.time)));
            return view;
        }
    }
}
