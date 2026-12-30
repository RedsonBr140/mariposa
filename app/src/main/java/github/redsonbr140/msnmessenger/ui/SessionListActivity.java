package github.redsonbr140.msnmessenger.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.Avatars;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Conversation;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.Transfer;
import github.redsonbr140.msnmessenger.online.Weibo;
import github.redsonbr140.msnmessenger.ui.chat.FileTransfers;
import github.redsonbr140.msnmessenger.ui.chat.MessageAdapter;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The Chats tab: Sina Weibo if it is set up, then every open chat. */
public class SessionListActivity extends BaseActivity {
    private static final int MENU_HELP = 1, MENU_CLOSE_ALL = 2;

    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss", Locale.US);
    private final Rows rows = new Rows();
    private ListView list;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.session);
        list = (ListView) findViewById(R.id.session_list);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, i, id) -> open(rows.getItem(i)));
        list.setOnItemLongClickListener((parent, view, i, id) -> confirmClose(rows.getItem(i)));
        listen(new Events.Adapter() {
            @Override public void onMessage(Message m) { rows.reload(); }
            @Override public void onSendFailed(Message m) { rows.reload(); }
            @Override public void onTransfer(Transfer t) { if (t.state != Transfer.State.RUNNING) rows.reload(); }
            @Override public void onContactChanged(Contact c) { rows.reload(); }
            @Override public void onContactListChanged() { rows.reload(); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        rows.reload();
    }

    /** A null conversation is the Weibo row. */
    private void open(Conversation c) {
        if (c == null) { Weibo.open(this); return; }
        if (c.peer.equals(Conversation.SYSTEM)) { startActivity(new Intent(this, NotificationActivity.class)); return; }
        Contact contact = app.msn.contact(c.peer);
        c.unread = 0;
        if (contact != null && contact.blocked) {
            rows.reload();
            Toast.makeText(this, R.string.blockcontact, Toast.LENGTH_SHORT).show();
            return;
        }
        ConversationActivity.start(this, c.peer);
    }

    private boolean confirmClose(Conversation c) {
        if (c == null) return false;
        boolean system = c.peer.equals(Conversation.SYSTEM);
        new MsnDialog(this, system ? R.string.dialog_title_prompt : R.string.close_session, R.drawable.pop_icon_about)
                .message(system ? R.string.close_sys_info : R.string.are_you_sure_close)
                .positive(R.string.dialog_str_ensure, () -> { close(c); closed(); }).negative(R.string.cancel, null).show();
        return true;
    }

    private void close(Conversation c) {
        FileTransfers.cancelAll(c.peer);
        app.close(c.peer);
    }

    private void closed() {
        rows.reload();
        MainActivity.showChats(this); // updates the badge, and moves on when no chats are left
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        if (!app.conversations.isEmpty()) menu.add(0, MENU_CLOSE_ALL, 0, R.string.close_all_session).setIcon(R.drawable.close_all);
        menu.add(0, MENU_HELP, 0, R.string.help).setIcon(R.drawable.login_menu_help);
        return true;
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_HELP) {
            new MsnDialog(this, R.string.help, R.drawable.dialog_title_is).message(R.string.session_help_details)
                    .positive(R.string.dialog_str_ensure, null).show();
        } else if (item.getItemId() == MENU_CLOSE_ALL) {
            new MsnDialog(this, R.string.close_session, R.drawable.pop_icon_about).message(R.string.are_you_sure_close_all)
                    .positive(R.string.dialog_str_ensure, () -> {
                        for (Conversation c : new ArrayList<Conversation>(app.conversations.values())) close(c);
                        closed();
                    }).negative(R.string.cancel, null).show();
        }
        return true;
    }

    @Override protected void applyNightMode(boolean night) {
        super.applyNightMode(night);
        list.setDivider(new ColorDrawable(night ? Color.BLACK : 0xffb0e0e6));
        list.setDividerHeight(1);
        int background = night ? Color.BLACK : Color.WHITE;
        findViewById(R.id.sessiontop).setBackgroundColor(background);
        list.setBackgroundColor(background);
        list.setCacheColorHint(background);
        View bar = findViewById(R.id.session_topbar);
        if (night) bar.setBackgroundColor(Color.BLACK); else bar.setBackgroundResource(R.drawable.login_title);
        rows.notifyDataSetChanged();
    }

    private static final class Holder {
        ImageView frame, picture, blocked, fresh;
        TextView name, time, last;
    }

    private final class Rows extends BaseAdapter {
        private List<Conversation> chats = new ArrayList<Conversation>();

        void reload() {
            chats = new ArrayList<Conversation>();
            if (Weibo.isConfigured(SessionListActivity.this)) chats.add(null);
            chats.addAll(app.conversations.values());
            notifyDataSetChanged();
        }

        @Override public int getCount() { return chats.size(); }
        @Override public Conversation getItem(int i) { return chats.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            Holder h;
            if (view == null) {
                view = getLayoutInflater().inflate(R.layout.session_list_item, parent, false);
                h = new Holder();
                h.frame = (ImageView) view.findViewById(R.id.ses_iv_icon);
                h.picture = (ImageView) view.findViewById(R.id.ses_iv_image);
                h.blocked = (ImageView) view.findViewById(R.id.session_block);
                h.name = (TextView) view.findViewById(R.id.ses_tv_nickname);
                h.time = (TextView) view.findViewById(R.id.ses_tv_time);
                h.last = (TextView) view.findViewById(R.id.ses_tv_autograph);
                h.fresh = (ImageView) view.findViewById(R.id.session_new);
                view.setTag(h);
            } else {
                h = (Holder) view.getTag();
            }
            boolean night = app.prefs.night();
            int text = night ? Color.WHITE : Color.BLACK;
            h.name.setTextColor(text);
            h.time.setTextColor(text);
            h.last.setTextColor(text);
            view.setBackgroundColor(night ? 0xff3a3a3a : Color.WHITE);

            Conversation c = chats.get(i);
            Contact contact = c == null ? null : app.msn.contact(c.peer);
            Message last = c == null ? null : c.last();
            boolean system = c != null && c.peer.equals(Conversation.SYSTEM);
            h.picture.setVisibility(c == null ? View.GONE : View.VISIBLE);
            h.blocked.setVisibility(contact != null && contact.blocked ? View.VISIBLE : View.GONE);
            h.fresh.setVisibility(c != null && c.unread > 0 ? View.VISIBLE : View.GONE);
            h.time.setText(last == null ? "" : time.format(new Date(last.time)));
            h.last.setText(last == null ? "" : Emoticons.formatSummary(SessionListActivity.this, MessageAdapter.textOf(SessionListActivity.this, last)));
            if (c == null) {
                h.frame.setImageResource(R.drawable.sina_icon_logo);
                h.name.setText(R.string.weibo_assist_title);
            } else if (system) {
                Avatars.load(h.picture, null);
                h.frame.setImageResource(R.drawable.linkman_top);
                h.picture.setImageResource(R.drawable.sys_msg_icon);
                h.name.setText(R.string.sys_info);
            } else {
                h.frame.setImageResource(Status.rowFrame(contact == null ? Presence.OFFLINE : contact.presence));
                Avatars.load(h.picture, c.peer);
                h.name.setText(contact == null ? c.peer : Emoticons.formatSmall(SessionListActivity.this, ContactNames.name(contact)));
            }
            return view;
        }
    }
}
