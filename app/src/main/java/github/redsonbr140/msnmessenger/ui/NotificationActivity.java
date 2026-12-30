package github.redsonbr140.msnmessenger.ui;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.app.Conversation;
import github.redsonbr140.msnmessenger.app.Events;
import github.redsonbr140.msnmessenger.core.Message;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** The system messages of this session, in the layout of the history screen. */
public class NotificationActivity extends BaseActivity {
    private List<Message> messages;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return messages.size(); }
        @Override public Object getItem(int position) { return messages.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View view, ViewGroup parent) {
            if (view == null) view = getLayoutInflater().inflate(R.layout.notification, null);
            Message m = messages.get(position);
            ((TextView) view.findViewById(R.id.notification_tv_content)).setText(m.text);
            ((TextView) view.findViewById(R.id.notification_tv_time)).setText(DateFormat.getDateTimeInstance().format(new Date(m.time)));
            return view;
        }
    };

    @Override protected boolean needsSession() { return true; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.history);
        ((TextView) findViewById(R.id.history_title)).setText(R.string.notification_title);
        for (int id : new int[] { R.id.history_layout_number, R.id.history_left, R.id.history_right }) show(id, false);
        messages = app.open(Conversation.SYSTEM).messages;
        ListView list = (ListView) findViewById(R.id.listView1);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> open(messages.get(position)));
        list.setOnItemLongClickListener((parent, view, position, id) -> { Message m = messages.get(position); delete(R.string.deleteSysMsgConfirm, () -> messages.remove(m)); return true; });
        findViewById(R.id.history_btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.history_btn_del).setOnClickListener(v -> delete(R.string.deleteAllSysMsgConfirm, () -> messages.clear()));
        listen(new Events.Adapter() {
            @Override public void onMessage(Message m) { refresh(); }
            @Override public void onAddRequest(String email, String name) { refresh(); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (messages != null) refresh();
    }

    private void refresh() {
        app.open(Conversation.SYSTEM).unread = 0;
        adapter.notifyDataSetChanged();
    }

    /** A message about someone who added the user leads to that question again; the others are only text. */
    private void open(Message m) {
        if (m.sender == null) return;
        messages.remove(m);
        refresh();
        askAboutAddRequest(m.sender, null);
    }

    private void delete(int question, Runnable action) {
        new MsnDialog(this, R.string.dialog_title_prompt, R.drawable.pop_icon_about).message(question)
                .positive(R.string.dialog_str_ensure, () -> { action.run(); refresh(); }).negative(R.string.cancel, null).show();
    }
}
