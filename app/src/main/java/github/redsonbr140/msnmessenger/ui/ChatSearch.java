package github.redsonbr140.msnmessenger.ui;

import android.app.ProgressDialog;
import android.widget.EditText;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.ContactNames;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.PlusText;
import github.redsonbr140.msnmessenger.core.TextSearch;
import github.redsonbr140.msnmessenger.ui.chat.Work;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Searches the saved messages with one contact and lists the matches, newest first. */
final class ChatSearch {
    interface Found { void chosen(Message m); }

    private static final int MAX_MATCHES = 100, PAGE = 500, EXCERPT = 80;

    private ChatSearch() { }

    static void ask(BaseActivity screen, String peer, Found found) {
        EditText field = new EditText(screen);
        field.setSingleLine();
        field.setHint(R.string.lock_search_hint);
        new MsnDialog(screen, R.string.lock_search, R.drawable.pop_icon_choose).view(field)
                .positive(R.string.lock_search_do, () -> run(screen, peer, field.getText().toString(), found)).negative(R.string.cancel, null).show();
    }

    static void run(BaseActivity screen, String peer, String text, Found found) {
        TextSearch search = new TextSearch(text);
        if (search.isEmpty()) return;
        String account = App.get().account();
        AtomicBoolean stop = new AtomicBoolean();
        ProgressDialog wait = ProgressDialog.show(screen, null, screen.getString(R.string.lock_searching), true, true);
        wait.setOnDismissListener(d -> stop.set(true));   // cancelled, or the screen has closed
        screen.own(wait);
        Work.run(() -> search(account, peer, search, stop), matches -> {
            if (stop.get()) return;
            wait.dismiss();
            show(screen, peer, search, matches, found);
        });
    }

    private static List<Message> search(String account, String peer, TextSearch search, AtomicBoolean stop) {
        List<Message> out = new ArrayList<Message>();
        long time = Long.MAX_VALUE, id = 0;
        while (!stop.get()) {
            List<Message> page = App.get().store.page(account, peer, time, id, false, PAGE);
            for (Message m : page) {
                if (search.matches(readable(m))) out.add(m);
                if (out.size() == MAX_MATCHES) return out;
            }
            if (page.size() < PAGE) break;
            time = page.get(PAGE - 1).time;
            id = page.get(PAGE - 1).id;
        }
        return out;
    }

    /** As it looks in the chat, without formatting codes. */
    private static String readable(Message m) {
        return m.text == null ? "" : m.type == Message.Type.TEXT ? PlusText.plainMessage(m.text) : m.text;
    }

    private static void show(BaseActivity screen, String peer, TextSearch search, List<Message> matches, Found found) {
        if (matches.isEmpty()) { screen.info(screen.getString(R.string.lock_search_nothing)); return; }
        SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        Contact c = App.get().msn.contact(peer);
        String name = c == null ? peer : ContactNames.plain(c);
        CharSequence[] labels = new CharSequence[matches.size()];
        for (int i = 0; i < labels.length; i++) {
            Message m = matches.get(i);
            labels[i] = SpareFont.plain(dateTime.format(new Date(m.time)) + "  " + (m.incoming ? name : screen.getString(R.string.me)) + "\n" + search.excerpt(readable(m), EXCERPT));
        }
        String title = screen.getString(labels.length == MAX_MATCHES ? R.string.lock_search_many : R.string.lock_search_results, labels.length);
        new MsnDialog(screen, title, R.drawable.pop_icon_choose).items(labels, which -> found.chosen(matches.get(which))).show();
    }
}
