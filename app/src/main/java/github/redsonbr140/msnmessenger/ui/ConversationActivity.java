package github.redsonbr140.msnmessenger.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Permissions;
import github.redsonbr140.msnmessenger.app.AppLock;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.app.Conversation;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.app.QuickTexts;
import github.redsonbr140.msnmessenger.compat.MenuButton;
import github.redsonbr140.msnmessenger.core.ChatCommand;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.QuickText;
import github.redsonbr140.msnmessenger.core.SignInError;
import github.redsonbr140.msnmessenger.core.Transfer;
import github.redsonbr140.msnmessenger.online.Weibo;
import github.redsonbr140.msnmessenger.ui.chat.ChatFiles;
import github.redsonbr140.msnmessenger.ui.chat.FileMessage;
import github.redsonbr140.msnmessenger.ui.chat.FileTransfers;
import github.redsonbr140.msnmessenger.ui.chat.MessageAdapter;
import github.redsonbr140.msnmessenger.ui.chat.VoicePlayer;
import github.redsonbr140.msnmessenger.ui.chat.VoiceRecorder;
import github.redsonbr140.msnmessenger.ui.chat.Work;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;
import github.redsonbr140.msnmessenger.ui.view.ResizeLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** A chat with one contact. One instance serves all chats: opening another contact's switches it over. */
public class ConversationActivity extends BaseActivity implements MessageAdapter.Actions {
    private static final String EXTRA_PEER = "peer";
    private static final int REQUEST_PHOTO = 1, REQUEST_FILE = 2;
    private static final int MENU_RECORD = 1, MENU_NUDGE = 2, MENU_RECEIVED = 3, MENU_WEIBO = 4;
    private static final int MENU_QUICK = 20;
    private static final int MENU_FIND = 40;
    private static final int RECENT = 30;
    private static final long TYPING_INTERVAL = 5000, TYPING_SHOWN = 8000, NUDGE_INTERVAL = 10000;

    /** Chats that already include what was saved earlier. */
    private static final Map<Conversation, Boolean> withHistory = new WeakHashMap<Conversation, Boolean>();

    private final Handler handler = new Handler();
    private final Runnable hideTyping = () -> showTyping(false);
    private String peer;
    private Conversation conversation;
    private MessageAdapter adapter;
    private VoicePlayer player;
    private VoiceRecorder recorder;
    private long lastTyping, lastNudge;

    private EditText input;
    private ListView list;
    private TextView infoBar;
    private View emoticonButton, sendButton, photoButton, fileButton, toolBar;

    public static void start(Context context, String peer) { context.startActivity(intent(context, peer)); }

    /** For notifications; start() is enough elsewhere. */
    public static Intent intent(Context context, String peer) {
        Intent i = new Intent(context, ConversationActivity.class).putExtra(EXTRA_PEER, peer.toLowerCase(Locale.US));
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (!(context instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    @Override protected boolean needsSession() { return true; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        if (getIntent().getStringExtra(EXTRA_PEER) == null) { finish(); return; }
        setContentView(R.layout.conversation);
        input = (EditText) findViewById(R.id.cons_et_input);
        list = (ListView) findViewById(R.id.dialogue_list);
        infoBar = (TextView) findViewById(R.id.chatRoom_ad);
        toolBar = findViewById(R.id.cons_toolsbar);
        emoticonButton = click(R.id.cons_iv_emoticon, this::pickEmoticon);
        sendButton = click(R.id.cons_btn_send, this::sendText);
        ((TextView) sendButton).setText(R.string.chat_send); // the original layout has it in Chinese only
        photoButton = click(R.id.bottom_photo, this::takePhoto);
        fileButton = click(R.id.button_sendfile, this::chooseFile);
        click(R.id.bottom_news, () -> { MainActivity.showChats(this); finish(); });
        click(R.id.bottom_history, () -> HistoryActivity.start(this, peer));
        click(R.id.bottom_back, this::leave);
        click(R.id.cons_btn_close, this::confirmClose);
        View menu = MenuButton.attach(this);
        // The menu button takes the corner where the close button is; make room for both.
        if (menu != null) findViewById(R.id.cons_title).setPadding(dp(5), 0, dp(34), 0);

        player = new VoicePlayer(this);
        adapter = new MessageAdapter(this, this);
        list.setAdapter(adapter);
        list.setDivider(null);
        list.setOnTouchListener((v, event) -> { hideKeyboard(); return false; });
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { if (count > before && !s.toString().equals("/") && ChatCommand.parse(s.toString()).kind == ChatCommand.Kind.TEXT) tellTyping(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        // The tool bar makes way for the keyboard. Posted, because this arrives in the middle of a layout pass.
        int threshold = dp(80);
        ((ResizeLayout) findViewById(R.id.cons_root)).setOnHeightChangedListener((height, old) -> {
            if (old == 0 || Math.abs(height - old) < threshold) return;
            handler.post(() -> toolBar.setVisibility(height < old ? View.GONE : View.VISIBLE));
        });

        FileTransfers.start(app);
        listen(events);
        showPeer(getIntent().getStringExtra(EXTRA_PEER));
    }

    /** Back to the chats, also when a notification opened this screen on its own. */
    private void leave() {
        if (isTaskRoot()) MainActivity.showChats(this);
        finish();
    }

    @Override public void onBackPressed() { leave(); }

    private View click(int id, Runnable action) {
        View v = findViewById(id);
        v.setOnClickListener(x -> {
            if (id != R.id.cons_btn_send) hideKeyboard();
            action.run();
        });
        return v;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String next = intent.getStringExtra(EXTRA_PEER);
        if (next == null || peer == null || next.equals(peer)) return;
        setIntent(intent);
        conversation.draft = input.getText().toString();
        player.stop();
        showPeer(next);
    }

    /** onNewIntent only runs while paused, so onResume follows and marks the chat as visible. */
    private void showPeer(String address) {
        peer = address;
        conversation = app.open(peer);
        lastTyping = 0;
        input.setText(conversation.draft);
        input.setSelection(input.length());
        showTyping(false);
        refresh();
        loadRecent();
    }

    private void loadRecent() {
        Conversation c = conversation;
        if (withHistory.put(c, true) != null) return;
        String account = app.account();
        long before = c.messages.isEmpty() ? Long.MAX_VALUE : c.messages.get(0).time;
        Work.run(() -> app.store.history(account, c.peer, before, RECENT), older -> {
            Set<Long> present = new HashSet<Long>();
            for (Message m : c.messages) present.add(m.id);
            int at = 0;
            for (Message m : older) if (!present.contains(m.id)) c.messages.add(at++, m);
            if (c == conversation) refreshMessages();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (peer == null || AppLock.isLocked()) return;   // comes again once unlocked
        app.visiblePeer = peer;
        conversation = app.open(peer); // replaced if the user signed out and in again meanwhile
        conversation.unread = 0;
        loadRecent();
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        if (peer == null) return;
        if (peer.equals(app.visiblePeer)) app.visiblePeer = null;
        conversation.draft = input.getText().toString();
        player.stop();
        if (recorder != null) { recorder.cancel(); recorder = null; }
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final Events.Adapter events = new Events.Adapter() {
        @Override public void onSignedIn() { refresh(); }
        @Override public void onSignedOut(SignInError error, String detail) { showTyping(false); refresh(); }
        @Override public void onContactListChanged() { refresh(); }
        @Override public void onContactChanged(Contact c) {
            Contact self = app.msn.self();
            if (c.email.equals(peer) || self != null && c.email.equals(self.email)) refresh();
        }
        @Override public void onMessage(Message m) {
            if (m.peer.equals(peer)) {
                conversation = app.open(peer);
                if (m.incoming) showTyping(false);
                refreshMessages();
            }
            refreshBadge();
        }
        @Override public void onSendFailed(Message m) {
            if (!m.peer.equals(peer)) return;
            refreshMessages();
            notice(getString(m.offline ? R.string.fail_sendOffMsg : R.string.chat_send_failed));
        }
        @Override public void onTyping(String who) { if (who.equals(peer)) showTyping(true); }
        @Override public void onTransfer(Transfer t) {
            if (t.peer.equals(peer)) {
                if (t.state == Transfer.State.RUNNING && t == running) adapter.updateProgress(list, t);
                else refresh();
                running = t.state == Transfer.State.RUNNING ? t : null;
            }
            refreshBadge();
        }
        /** The transfer whose progress bar is already on screen. */
        private Transfer running;
    };

    private void refresh() {
        Contact c = app.msn.contact(peer);
        ((ImageView) findViewById(R.id.cons_status)).setImageResource(Status.dot(c == null ? Presence.OFFLINE : c.presence));
        ((TextView) findViewById(R.id.cons_tv_dispaly)).setText(c == null ? peer : Emoticons.formatSmall(this, ContactNames.name(c)));
        boolean online = app.msn.isSignedIn();
        input.setEnabled(online);
        sendButton.setEnabled(online);
        emoticonButton.setEnabled(online);
        photoButton.setEnabled(canTransfer());
        fileButton.setEnabled(canTransfer());
        refreshMessages();
        refreshBadge();
    }

    private void refreshMessages() { adapter.show(conversation.messages); }

    /** The number of chats with something new. */
    private void refreshBadge() {
        int n = app.unreadConversations();
        TextView badge = (TextView) findViewById(R.id.sessionNumber_con);
        badge.setText(String.valueOf(n));
        badge.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
    }

    private boolean contactOnline() {
        Contact c = app.msn.contact(peer);
        return app.msn.isSignedIn() && c != null && c.isOnline();
    }

    /** Files need both sides online, and go one at a time. */
    private boolean canTransfer() { return contactOnline() && !FileTransfers.busy(peer); }

    private void showTyping(boolean typing) {
        handler.removeCallbacks(hideTyping);
        Contact c = app.msn.contact(peer);
        infoBar.setText(typing ? SpareFont.plain(getString(R.string.chat_typing, c == null ? peer : ContactNames.plain(c))) : "");
        if (typing) handler.postDelayed(hideTyping, TYPING_SHOWN);
    }

    private void tellTyping() {
        if (app.prefs.is(PrivacySettings.NO_TYPING, false)) return;
        long now = SystemClock.elapsedRealtime();
        if (peer == null || !peer.equals(app.visiblePeer) || !contactOnline() || lastTyping != 0 && now - lastTyping < TYPING_INTERVAL) return;
        lastTyping = now;
        app.msn.sendTyping(peer);
    }

    private void sendText() {
        String text = input.getText().toString();
        if (text.trim().length() == 0 || !run(QuickText.resolve(text, QuickTexts.all()))) return;
        input.setText("");
        lastTyping = 0;
        refreshMessages();
    }

    /** False if nothing was done, so that the text stays to be corrected. */
    private boolean run(ChatCommand command) {
        String text = command.argument;
        switch (command.kind) {
            case TEXT: case ME: case NOICON: case PLAIN: return send(command);
            case ALL: return sendToAll(command);
            case UNKNOWN: toast(getString(R.string.cmd_unknown, text)); return false;
            case MISUSED: toast(getString(ChatCommand.needsText(text) ? R.string.cmd_needs_text : R.string.cmd_takes_no_text, text)); return false;
            case NUDGE:
                if (contactOnline()) return sendNudge();
                toast(getString(R.string.cmd_offline));
                return false;
            case ONLINE: return choose(Presence.ONLINE);
            case BUSY: return choose(Presence.BUSY);
            case AWAY: return choose(Presence.AWAY);
            case INVISIBLE: return choose(Presence.HIDDEN);
            case BRB: return choose(Presence.BE_RIGHT_BACK);
            case LUNCH: return choose(Presence.LUNCH);
            case CALL: return choose(Presence.ON_PHONE);
            case CLOSE:
                hideKeyboard();
                if (FileTransfers.busy(peer)) confirmClose(); else closeChat();
                return true;
            case SIGNOUT:
                hideKeyboard();
                app.signOut();
                MainActivity.showTab(this, MainActivity.CONTACTS);
                finish();
                return true;
            case NAME: app.session.setDisplayName(text.replaceAll("\\s+", " ")); toast(getString(R.string.cmd_name_changed)); return true;
            case PSM: app.session.setPersonalMessage(text.replaceAll("\\s+", " ")); toast(getString(R.string.cmd_psm_changed)); return true;
            case CLEAR: clear(); return true;
            case FIND: hideKeyboard(); find(text); return true;
            case LOCK: hideKeyboard(); lockNow(); return true;
            case BLOCK: return block(true);
            case UNBLOCK: return block(false);
            default: hideKeyboard(); info(getString(R.string.cmd_help)); return true;
        }
    }

    private boolean send(ChatCommand message) {
        String text = QuickTexts.compose(message, peer);
        if (text.trim().length() == 0) { toast(getString(R.string.quick_empty)); return false; }
        app.send(peer, text);
        return true;
    }

    /** Asks first, so the text stays until the answer. */
    private boolean sendToAll(ChatCommand all) {
        ChatCommand message = all.inner;
        if (message.kind == ChatCommand.Kind.UNKNOWN || message.kind == ChatCommand.Kind.MISUSED) return run(message); // which only says so
        if (!message.isMessage()) { toast(getString(R.string.all_only_text)); return false; }
        List<String> peers = new ArrayList<String>(app.conversations.keySet());
        peers.remove(Conversation.SYSTEM);
        for (Iterator<String> i = peers.iterator(); i.hasNext(); ) {
            Contact c = app.msn.contact(i.next());
            if (c != null && c.blocked) i.remove();
        }
        if (peers.isEmpty()) { toast(getString(R.string.all_nobody)); return false; }
        hideKeyboard();
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(getString(R.string.all_question, peers.size(), message.typed()))
                .positive(R.string.dialog_str_ensure, () -> {
                    boolean sent = false;
                    for (String to : peers) {
                        String text = QuickTexts.compose(message, to);
                        if (text.trim().length() == 0 || !app.conversations.containsKey(to)) continue;
                        app.send(to, text);
                        sent = true;
                    }
                    if (!sent) { toast(getString(R.string.quick_empty)); return; }
                    ChatCommand typed = QuickText.resolve(input.getText().toString(), QuickTexts.all());
                    if (typed.kind == ChatCommand.Kind.ALL && typed.argument.equals(all.argument)) input.setText("");
                    refreshMessages();
                }).negative(R.string.cancel, null).show();
        return false;
    }

    private void quickTexts() {
        String to = peer;
        new QuickTextDialogs(this, new QuickTextDialogs.Target() {
            @Override public void send(String text) {
                if (!to.equals(peer)) return; // a notification opened another chat meanwhile
                if (!app.msn.isSignedIn()) notice(getString(R.string.chat_send_failed));
                else if (run(ChatCommand.parse(text))) refreshMessages();
            }
            @Override public void insert(String text) { if (to.equals(peer)) insertText(text); }
        }).show();
    }

    private void insertText(String text) {
        int start = Math.max(0, input.getSelectionStart()), end = Math.max(0, input.getSelectionEnd());
        input.getText().replace(Math.min(start, end), Math.max(start, end), text);
    }

    /** Searches the history of this chat; asks what for if text is empty. */
    private void find(String text) {
        String from = peer;
        ChatSearch.Found found = m -> HistoryActivity.start(this, from, m);
        if (text.length() == 0) ChatSearch.ask(this, from, found); else ChatSearch.run(this, from, text, found);
    }

    private boolean choose(Presence presence) {
        app.session.setPresence(presence);
        toast(getString(R.string.cmd_status, getString(presence == Presence.LUNCH ? R.string.quick_lunch : Status.text(presence))));
        return true;
    }

    /** Empties the screen; the history keeps everything. Transfers under way stay, since they are controlled from here. */
    private void clear() {
        player.stop();
        for (Iterator<Message> i = conversation.messages.iterator(); i.hasNext(); ) {
            Message m = i.next();
            if (!(m instanceof FileMessage) || !((FileMessage) m).isActive()) i.remove();
        }
    }

    private boolean block(boolean wanted) {
        Contact c = app.msn.contact(peer);
        if (c == null) { toast(getString(R.string.cmd_not_contact)); return false; }
        if (c.blocked == wanted) { toast(getString(wanted ? R.string.cmd_blocked : R.string.cmd_not_blocked)); return true; }
        hideKeyboard();
        new ContactActions(this).toggleBlock(c);
        return true;
    }

    private void toast(CharSequence text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    /** False if it is too soon after the last one. */
    private boolean sendNudge() {
        long now = SystemClock.elapsedRealtime();
        if (lastNudge != 0 && now - lastNudge < NUDGE_INTERVAL) {
            Toast.makeText(this, R.string.chat_nudge_wait, Toast.LENGTH_SHORT).show();
            return false;
        }
        lastNudge = now;
        Message m = new Message();
        m.type = Message.Type.NUDGE;
        m.peer = peer;
        m.sender = app.account();
        conversation.messages.add(m);
        app.save(m);
        app.autoReply.forget(peer);
        app.msn.sendNudge(peer);
        refreshMessages();
        return true;
    }

    private void pickEmoticon() {
        GridView grid = (GridView) getLayoutInflater().inflate(R.layout.gridview, null);
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return Emoticons.LARGE.length; }
            @Override public Object getItem(int i) { return Emoticons.GRID_CODES[i]; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View view, ViewGroup parent) {
                ImageView image = view != null ? (ImageView) view : new ImageView(ConversationActivity.this);
                image.setImageResource(Emoticons.LARGE[i]);
                return image;
            }
        });
        AlertDialog dialog = new MsnDialog(this, R.string.emotion, R.drawable.pop_icon_choose).view(grid).show();
        grid.setOnItemClickListener((parent, view, i, id) -> {
            insertText(Emoticons.GRID_CODES[i]);
            dialog.dismiss();
        });
    }

    private void takePhoto() {
        if (ChatFiles.checkSpace(this)) startActivityForResult(new Intent(this, ConversationCameraActivity.class), REQUEST_PHOTO);
    }

    private void chooseFile() {
        if (!ChatFiles.checkCard(this)) return;
        new MsnDialog(this, R.string.send_file, R.drawable.pop_icon_choose)
                .items(new CharSequence[] { getString(R.string.all_file) },
                        i -> startActivityForResult(LocalFileActivity.choose(this), REQUEST_FILE)).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (peer == null || data == null) return;
        boolean photo = request == REQUEST_PHOTO && result == ConversationCameraActivity.RESULT_PHOTO;
        boolean file = request == REQUEST_FILE && result == LocalFileActivity.RESULT_FILE;
        if (photo) sendFile(data.getStringExtra(ConversationCameraActivity.EXTRA_PATH), false);
        else if (file) sendFile(data.getStringExtra(LocalFileActivity.EXTRA_PATH), false);
    }

    private void sendFile(String path, boolean voice) {
        if (path == null) return;
        String to = peer;
        Work.run(() -> new File(path).length(), size -> {
            if (isFinishing()) return;
            if (size == 0) { MsnDialog.info(this, getString(R.string.filesizeerror)); return; }
            if (!to.equals(peer) || !canTransfer()) { notice(getString(R.string.chat_cannot_send_file)); return; }
            FileTransfers.send(to, path, voice);
            conversation = app.open(peer);
            refresh();
        });
    }

    private void confirmClose() {
        new MsnDialog(this, R.string.close_session, R.drawable.pop_icon_about).message(R.string.are_you_sure_close)
                .positive(R.string.dialog_str_ensure, () -> closeChat()).negative(R.string.cancel, null).show();
    }

    private void closeChat() {
        FileTransfers.cancelAll(peer);
        app.close(peer);
        leave();
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_RECORD, 0, R.string.text_bottom_record).setIcon(R.drawable.record);
        menu.add(0, MENU_NUDGE, 0, R.string.chat_nudge).setIcon(android.R.drawable.ic_popup_reminder);
        menu.add(0, MENU_QUICK, 0, R.string.quick_texts).setIcon(R.drawable.emotion);
        menu.add(0, MENU_RECEIVED, 0, R.string.chat_received_files).setIcon(R.drawable.directory);
        menu.add(0, MENU_FIND, 0, R.string.lock_search).setIcon(android.R.drawable.ic_menu_search);
        if (Weibo.isConfigured(this)) menu.add(0, MENU_WEIBO, 0, R.string.chat_share_weibo).setIcon(R.drawable.sina_icon_logo);
        return true;
    }

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        if (peer == null) return false;
        menu.findItem(MENU_RECORD).setEnabled(canTransfer());
        menu.findItem(MENU_NUDGE).setEnabled(contactOnline());
        return super.onPrepareOptionsMenu(menu);
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_RECORD:
                if (ChatFiles.checkSpace(this)) ask(Permissions.MICROPHONE, () -> recorder = new VoiceRecorder(this, clip -> sendFile(clip.getPath(), true)));
                return true;
            case MENU_NUDGE: sendNudge(); return true;
            case MENU_QUICK: quickTexts(); return true;
            case MENU_FIND: hideKeyboard(); find(""); return true;
            case MENU_RECEIVED:
                if (ChatFiles.checkCard(this)) startActivity(new Intent(this, FileBrowserActivity.class));
                return true;
            case MENU_WEIBO: Weibo.share(this, input.getText().toString(), null); return true;
            default: return super.onOptionsItemSelected(item);
        }
    }

    @Override public void play(Message m) { player.play(m.filePath); }
    @Override public void saveAs(Message m) { startActivity(LocalFileActivity.saveAs(this, m.filePath)); }
    @Override public void open(Message m) { ChatFiles.open(this, m.filePath); }
    @Override public void cancel(FileMessage m) { FileTransfers.cancel(m); }

    @Override public void delete(Message m) {
        player.stop();
        String path = m.filePath;
        Work.run(() -> { File f = new File(path); return f.delete() || !f.exists(); }, gone -> {
            if (!gone) { Toast.makeText(this, R.string.del_failure, Toast.LENGTH_LONG).show(); return; }
            m.filePath = null;
            app.save(m);
            refreshMessages();
        });
    }

    @Override public void accept(FileMessage m) {
        if (!ChatFiles.checkCard(this)) return;
        ask(Permissions.STORAGE, () -> FileTransfers.accept(m, ok -> {
            if (!ok) Toast.makeText(this, R.string.chat_save_failed, Toast.LENGTH_LONG).show();
            refresh();
        }));
    }

    /** Links in messages start activities through here; on a phone without a browser that must not be fatal. */
    @Override public void startActivity(Intent intent) {
        try {
            super.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.chat_no_app, Toast.LENGTH_LONG).show();
        }
    }

    private void hideKeyboard() { hideKeyboard(input); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void applyNightMode(boolean night) {
        super.applyNightMode(night);
        if (peer == null) return;
        input.setBackgroundResource(night ? R.drawable.edittext_style_night : R.drawable.edittext_style);
        input.setTextColor(night ? Color.WHITE : Color.BLACK);
        View title = findViewById(R.id.cons_title), bar = findViewById(R.id.ad_linear);
        if (night) { title.setBackgroundColor(0xff3a3a3a); bar.setBackgroundColor(Color.BLACK); }
        else { title.setBackgroundResource(R.drawable.title); bar.setBackgroundResource(R.drawable.ad); }
        ((TextView) findViewById(R.id.cons_tv_dispaly)).setTextColor(night ? Color.WHITE : Color.BLACK);
        findViewById(R.id.NightCover_conversation).setVisibility(night ? View.VISIBLE : View.GONE);
        findViewById(R.id.cons_root).setBackgroundColor(night ? 0xff1a1a1a : Color.WHITE);
        findViewById(R.id.conv_bar).setBackgroundResource(night ? R.drawable.session_bar_night : R.drawable.session_bar);
        adapter.notifyDataSetChanged();
    }
}
