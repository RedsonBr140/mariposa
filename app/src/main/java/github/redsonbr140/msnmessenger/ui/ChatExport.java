package github.redsonbr140.msnmessenger.ui;

import android.app.ProgressDialog;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Permissions;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.core.ChatLog;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.ui.chat.ChatFiles;
import github.redsonbr140.msnmessenger.ui.chat.MessageAdapter;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Saves the history with one contact as a file in the MSN folder. */
final class ChatExport {
    private static final int PAGE = 500;

    private final App app = App.get();
    private final AtomicBoolean stop = new AtomicBoolean();
    private final String account = app.account(), peer, me, name;
    private final boolean html;

    private ChatExport(BaseActivity screen, String peer, boolean html) {
        this.peer = peer;
        this.html = html;
        Contact self = app.msn.self(), c = app.msn.contact(peer);
        me = self == null ? screen.getString(R.string.me) : ContactNames.plain(self);
        name = c == null ? peer : ContactNames.plain(c);
    }

    static void ask(BaseActivity screen, String peer) {
        if (!ChatFiles.checkCard(screen)) return;
        new MsnDialog(screen, R.string.lock_export, R.drawable.pop_icon_choose)
                .items(new String[] { screen.getString(R.string.lock_export_text), screen.getString(R.string.lock_export_html) },
                        which -> screen.ask(Permissions.STORAGE, () -> new ChatExport(screen, peer, which == 1).start(screen))).show();
    }

    private void start(BaseActivity screen) {
        ProgressDialog wait = ProgressDialog.show(screen, null, screen.getString(R.string.lock_exporting), true, true);
        wait.setOnDismissListener(d -> stop.set(true));   // cancelled, or the screen has closed
        screen.own(wait);
        String[] result = new String[1];
        // Not on the chats' own thread, which a long history would hold up.
        new Thread(() -> {
            try {
                File f = write();
                result[0] = f == null ? app.getString(R.string.lock_export_empty) : app.getString(R.string.lock_exported, f.getPath());
            } catch (IOException e) {
                result[0] = app.getString(ChatFiles.mounted() ? R.string.lock_export_failed : R.string.nosdcarderror);
            }
            screen.runOnUiThread(() -> {
                if (stop.get()) return;
                wait.dismiss();
                screen.info(result[0]);
            });
        }, "export").start();
    }

    /** Null if there is nothing to save. Leaves no incomplete file behind. */
    private File write() throws IOException {
        List<Message> page = app.store.page(account, peer, Long.MIN_VALUE, 0, true, PAGE);
        if (page.isEmpty()) return null;
        SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        String fileName = peer.replaceAll("[/\\\\]", "_") + " " + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + (html ? ".html" : ".txt");
        File file = ChatFiles.create(ChatFiles.receivedDir(), fileName);
        boolean complete = false;
        try {
            FileOutputStream bytes = new FileOutputStream(file);
            try {
                Writer out = new BufferedWriter(new OutputStreamWriter(bytes, "UTF-8"));
                ChatLog log = new ChatLog(out, html);
                log.begin(app.getString(R.string.lock_export_title, name, peer));
                while (!stop.get()) {
                    for (Message m : page) log.entry(dateTime.format(new Date(m.time)), m.incoming ? name : me, m.incoming, text(m));
                    if (page.size() < PAGE) break;
                    Message last = page.get(PAGE - 1);
                    page = app.store.page(account, peer, last.time, last.id, true, PAGE);
                }
                log.end();
                out.flush();
                bytes.getFD().sync();   // a full or removed card may only show here
            } finally { bytes.close(); }
            complete = !stop.get();
        } finally { if (!complete) file.delete(); }
        return file;
    }

    private String text(Message m) {
        String text = MessageAdapter.textOf(app, m);
        if (m.type == Message.Type.TEXT) text = PlusText.plainMessage(text);
        else if (m.type != Message.Type.NUDGE) text = app.getString(R.string.lock_export_file, text);
        return m.failed && !m.incoming ? text + " (" + app.getString(R.string.chat_not_delivered) + ")" : text;
    }
}
