package github.redsonbr140.msnmessenger.ui.chat;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.util.Linkify;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.App;
import github.redsonbr140.msnmessenger.app.Avatars;
import github.redsonbr140.msnmessenger.core.Contact;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.core.Presence;
import github.redsonbr140.msnmessenger.core.Transfer;
import github.redsonbr140.msnmessenger.ui.Emoticons;
import github.redsonbr140.msnmessenger.ui.Status;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * Chat bubbles. The frames come from the conversation_item layouts; what goes inside is built here, as in the original,
 * whose pixel sizes were drawn for a density of 1 and are used as dp.
 */
public final class MessageAdapter extends BaseAdapter {
    public interface Actions {
        void play(Message m);
        void saveAs(Message m);
        void delete(Message m);
        void open(Message m);
        void accept(FileMessage m);
        void cancel(FileMessage m);
    }

    /** The original passed a resource id where a colour belonged, so its links came out as half transparent black. */
    private static final int LINK = 0x7f070003;
    private static final int ROW_WIDTH = 230;

    private final Activity activity;
    private final Actions actions;
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss", Locale.US);
    private final SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
    private List<Message> messages = Collections.emptyList();

    public MessageAdapter(Activity activity, Actions actions) { this.activity = activity; this.actions = actions; }

    /** The list stays the caller's; call notifyDataSetChanged after changing it. */
    public void show(List<Message> list) { messages = list; notifyDataSetChanged(); }

    @Override public int getCount() { return messages.size(); }
    @Override public Message getItem(int i) { return messages.get(i); }
    @Override public long getItemId(int i) { return i; }
    @Override public int getViewTypeCount() { return 2; }
    @Override public int getItemViewType(int i) { return messages.get(i).incoming ? 1 : 0; }

    private static final class Holder {
        ImageView frame, picture;
        TextView time;
        LinearLayout bubble;
        /** Set while the bubble shows a running transfer. */
        FileMessage transfer;
        ProgressBar bar;
        TextView percent;
    }

    @Override public View getView(int position, View view, ViewGroup parent) {
        Message m = messages.get(position);
        Holder h;
        if (view == null) {
            view = activity.getLayoutInflater().inflate(m.incoming ? R.layout.conversation_item_others
                    : R.layout.conversation_item_myself, parent, false);
            h = new Holder();
            h.frame = (ImageView) view.findViewById(m.incoming ? R.id.item_head_2 : R.id.item_head);
            h.picture = (ImageView) view.findViewById(m.incoming ? R.id.item_head_2_image : R.id.item_head_image);
            h.time = (TextView) view.findViewById(m.incoming ? R.id.item_time_2 : R.id.item_time);
            h.bubble = (LinearLayout) view.findViewById(m.incoming ? R.id.parentlinear_2 : R.id.parentlinear);
            view.setTag(h);
        } else {
            h = (Holder) view.getTag();
        }

        boolean night = night();
        h.bubble.removeAllViews();
        h.bubble.setOrientation(LinearLayout.VERTICAL);
        h.bubble.setBackgroundResource(m.incoming ? night ? R.drawable.chat_left_night : R.drawable.chat_left
                : night ? R.drawable.chat_right_night : R.drawable.chat_right);
        h.bubble.setPadding(dp(m.incoming ? 20 : 8), 0, dp(m.incoming ? 8 : 15), dp(5));
        h.transfer = null;
        h.bar = null;
        h.percent = null;
        if (m.type == Message.Type.VOICE) voice(h, m);
        else if (m.type == Message.Type.FILE) file(h, m);
        else text(h, m);

        App app = App.get();
        Contact who = m.incoming ? app.msn.contact(m.peer) : app.msn.self();
        h.frame.setImageResource(Status.rowFrame(who == null ? Presence.OFFLINE : who.presence));
        Avatars.load(h.picture, m.incoming ? m.peer : app.account());
        h.time.setText(stamp(m));
        h.time.setTextColor(night ? Color.WHITE : Color.BLACK);
        return view;
    }

    /** What to show for a message. Nudges carry no text of their own. */
    public static String textOf(Context context, Message m) {
        if (m.type == Message.Type.NUDGE) return context.getString(m.incoming ? R.string.shake_coming : R.string.chat_nudge_sent);
        return m.text == null ? "" : m.text;
    }

    /** The time; for offline messages also the date. Undelivered texts say so. */
    private CharSequence stamp(Message m) {
        SpannableStringBuilder s = new SpannableStringBuilder((m.offline ? dateTime : time).format(new Date(m.time)));
        if (m.failed && !m.incoming && (m.type == Message.Type.TEXT || m.type == Message.Type.NUDGE)) {
            int start = s.length();
            s.append("  ").append(activity.getString(R.string.chat_not_delivered));
            s.setSpan(new ForegroundColorSpan(0xffcc0000), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private void text(Holder h, Message m) {
        TextView t = label("");
        t.setMaxWidth(dp(222));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setAutoLinkMask(Linkify.WEB_URLS);
        t.setText(Emoticons.format(activity, textOf(activity, m)));
        h.bubble.addView(t, margins(8, 0, 8, m.incoming ? 4 : 0));
    }

    private void voice(Holder h, Message m) {
        FileMessage f = m instanceof FileMessage ? (FileMessage) m : null;
        if (f != null && f.isActive()) {
            LinearLayout row = new LinearLayout(activity);
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.loudspeaker);
            row.addView(icon, margins(8, 0, 8, 0));
            LinearLayout.LayoutParams p = margins(0, 5, 0, 0);
            p.width = dp(160);
            p.height = dp(15);
            row.addView(progressBar(h, f), p);
            h.bubble.addView(row);
            controls(h, f, 50);
        } else if (m.failed || unsuccessful(f)) {
            announce(h, outcome(f, R.string.send_fail));
        } else if (m.filePath == null) {
            announce(h, R.string.del_file_success);
        } else {
            h.bubble.setOrientation(LinearLayout.HORIZONTAL);
            h.bubble.addView(button(R.string.play, () -> actions.play(m)), margins(7, 0, 3, 0));
            h.bubble.addView(button(R.string.save, () -> actions.saveAs(m)), margins(7, 0, 3, 0));
            h.bubble.addView(button(R.string.del, () -> actions.delete(m)), margins(7, 0, 3, 0));
        }
    }

    private void file(Holder h, Message m) {
        FileMessage f = m instanceof FileMessage ? (FileMessage) m : null;
        boolean image = ChatFiles.isImage(m.text);
        if (f != null && f.transfer != null && f.transfer.state == Transfer.State.RUNNING && image && !m.incoming) {
            ImageView photo = new ImageView(activity);
            Images.load(photo, m.filePath, dp(200));
            LinearLayout.LayoutParams p = margins(15, 10, 8, 3);
            p.width = dp(200);
            p.height = dp(140);
            h.bubble.addView(photo, p);
        } else {
            description(h, m, f, image);
        }

        if (f != null && f.isActive()) {
            LinearLayout.LayoutParams p = margins(0, 5, 5, 5);
            p.width = dp(ROW_WIDTH);
            p.height = dp(15);
            h.bubble.addView(progressBar(h, f), p);
            controls(h, f, 0);
        } else if (m.failed || unsuccessful(f)) {
            h.bubble.addView(label(activity.getString(outcome(f, R.string.network_cause_failure))), margins(10, 0, 0, 0));
        } else {
            LinearLayout row = row();
            row.addView(label(activity.getString(m.incoming ? R.string.receive_success : R.string.send_success)), stretch(10));
            row.addView(link(R.string.check_file, () -> actions.open(m)));
            h.bubble.addView(row);
        }
    }

    /** Thumbnail or icon, name and size. */
    private void description(Holder h, Message m, FileMessage f, boolean image) {
        RelativeLayout box = new RelativeLayout(activity);
        ImageView icon = new ImageView(activity);
        icon.setId(1);
        if (!image) icon.setImageResource(R.drawable.pop_icon_terms);
        else if (m.incoming || m.filePath == null) icon.setImageResource(R.drawable.image);
        else Images.load(icon, m.filePath, dp(35));
        RelativeLayout.LayoutParams p = new RelativeLayout.LayoutParams(dp(35), dp(35));
        p.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
        p.setMargins(0, dp(7), dp(10), 0);
        box.addView(icon, p);

        TextView name = small(activity.getString(R.string.file_name) + " " + m.text);
        name.setId(2);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        p = new RelativeLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        p.addRule(RelativeLayout.RIGHT_OF, 1);
        p.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        p.setMargins(dp(2), dp(3), dp(5), 0);
        box.addView(name, p);

        if (f != null && f.transfer != null) {
            TextView size = small(activity.getString(R.string.file_size) + " " + (f.transfer.size + 1023) / 1024 + "k");
            p = new RelativeLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
            p.addRule(RelativeLayout.RIGHT_OF, 1);
            p.addRule(RelativeLayout.BELOW, 2);
            p.setMargins(dp(2), 0, 0, 0);
            box.addView(size, p);
        }
        h.bubble.addView(box, new LinearLayout.LayoutParams(dp(ROW_WIDTH), WRAP_CONTENT));
    }

    /** "Accept", "waiting" or a percentage on the left, "Cancel" on the right. */
    private void controls(Holder h, FileMessage f, int indent) {
        LinearLayout row = row();
        Transfer.State s = f.transfer.state;
        if (s == Transfer.State.OFFERED && f.incoming && f.filePath == null) {
            LinearLayout left = new LinearLayout(activity); // keeps the touch area to the word itself
            left.addView(link(R.string.receive, () -> actions.accept(f)));
            row.addView(left, stretch(indent));
        } else {
            TextView left = label(s == Transfer.State.RUNNING || f.incoming ? f.percent() + "%" : activity.getString(R.string.wait_receive));
            if (s == Transfer.State.RUNNING) h.percent = left;
            row.addView(left, stretch(indent));
        }
        row.addView(link(R.string.cancel, () -> actions.cancel(f)));
        h.bubble.addView(row);
    }

    private ProgressBar progressBar(Holder h, FileMessage f) {
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(f.percent());
        h.transfer = f;
        h.bar = bar;
        return bar;
    }

    /** Moves the bar of a running transfer without rebuilding the list. */
    public void updateProgress(ViewGroup list, Transfer t) {
        for (int i = 0; i < list.getChildCount(); i++) {
            Object tag = list.getChildAt(i).getTag();
            if (!(tag instanceof Holder)) continue;
            Holder h = (Holder) tag;
            if (h.transfer == null || h.transfer.transfer != t) continue;
            h.bar.setProgress(h.transfer.percent());
            if (h.percent != null) h.percent.setText(h.transfer.percent() + "%");
        }
    }

    private static boolean unsuccessful(FileMessage f) { return f != null && (f.transfer == null || f.transfer.state != Transfer.State.DONE); }

    private static int outcome(FileMessage f, int failure) {
        if (f == null || f.transfer == null || f.transfer.state == Transfer.State.FAILED) return failure;
        return f.cancelledHere ? R.string.cancel_send_file : R.string.your_contact_cancel_file;
    }

    /** A crossed-out loudspeaker and a sentence: what became of a voice clip. */
    private void announce(Holder h, int text) {
        h.bubble.setOrientation(LinearLayout.HORIZONTAL);
        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.loudspeaker2);
        h.bubble.addView(icon);
        TextView t = label(activity.getString(text));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMaxWidth(dp(200));
        h.bubble.addView(t);
    }

    private TextView label(CharSequence text) {
        TextView t = new TextView(activity);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTextColor(night() ? Color.WHITE : Color.BLACK);
        t.setText(text);
        return t;
    }

    private TextView small(String text) {
        TextView t = new TextView(activity);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        t.setTextColor(Color.GRAY);
        t.setSingleLine();
        t.setText(text);
        return t;
    }

    private TextView link(int text, Runnable action) {
        TextView t = label(Html.fromHtml("<u>" + activity.getString(text) + "</u>"));
        if (!night()) t.setTextColor(LINK);
        t.setSingleLine();
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private Button button(int text, Runnable action) {
        Button b = new Button(activity);
        b.setBackgroundResource(R.drawable.btn_send);
        b.setTextColor(Color.WHITE);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(activity);
        row.setLayoutParams(new LinearLayout.LayoutParams(dp(ROW_WIDTH), WRAP_CONTENT));
        return row;
    }

    private LinearLayout.LayoutParams stretch(int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        p.setMargins(dp(left), 0, dp(5), 0);
        return p;
    }

    private LinearLayout.LayoutParams margins(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        p.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return p;
    }

    private boolean night() { return App.get().prefs.night(); }

    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
}
