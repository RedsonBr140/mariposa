package github.redsonbr140.msnmessenger.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.compat.Permissions;
import github.redsonbr140.msnmessenger.ui.chat.ChatFiles;
import github.redsonbr140.msnmessenger.ui.chat.Work;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Files received from contacts. Tap to open, hold to delete. */
public class FileBrowserActivity extends BaseActivity {
    private final Files files = new Files();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.file_browser_layout);
        ((TextView) findViewById(R.id.title_text)).setText(R.string.chat_received_files);
        findViewById(R.id.backward).setVisibility(View.GONE);
        findViewById(R.id.btn_sendfile).setVisibility(View.GONE);
        Button back = (Button) findViewById(R.id.btn_back);
        back.setText(R.string.text_bottom_back);
        back.setOnClickListener(v -> finish());
        ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(files);
        list.setOnItemClickListener((parent, view, i, id) -> ChatFiles.open(this, files.found.get(i).getPath()));
        list.setOnItemLongClickListener((parent, view, i, id) -> { confirmDelete(files.found.get(i)); return true; });
        ask(Permissions.STORAGE, this::reload);
    }

    private void reload() {
        Work.run(() -> {
            List<File> out = new ArrayList<File>();
            for (File folder : ChatFiles.folders()) {
                File[] all = folder.listFiles();
                if (all != null) for (File f : all) if (f.isFile()) out.add(f);
            }
            return out;
        }, out -> {
            files.found = out;
            files.notifyDataSetChanged();
            if (out.isEmpty()) Toast.makeText(this, R.string.chat_no_received_files, Toast.LENGTH_SHORT).show();
        });
    }

    private void confirmDelete(File f) {
        new MsnDialog(this, R.string.del, R.drawable.pop_icon_about).message(f.getName())
                .positive(R.string.dialog_str_ensure, () -> Work.run(() -> f.delete(), gone -> {
                    if (!gone) Toast.makeText(this, R.string.del_failure, Toast.LENGTH_LONG).show();
                    reload();
                })).negative(R.string.cancel, null).show();
    }

    @Override protected void applyNightMode(boolean night) {
        super.applyNightMode(night);
        TextView title = (TextView) findViewById(R.id.title_text);
        title.setTextColor(night ? Color.WHITE : Color.BLACK);
        ((View) findViewById(R.id.list).getParent()).setBackgroundColor(night ? Color.BLACK : Color.WHITE);
        files.notifyDataSetChanged();
    }

    private final class Files extends BaseAdapter {
        List<File> found = new ArrayList<File>();

        @Override public int getCount() { return found.size(); }
        @Override public Object getItem(int i) { return found.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            if (view == null) {
                view = getLayoutInflater().inflate(R.layout.file_item, parent, false);
                view.getLayoutParams().height = Math.round(50 * getResources().getDisplayMetrics().density);
            }
            String name = found.get(i).getName();
            ((ImageView) view.findViewById(R.id.fileicon)).setImageResource(ChatFiles.icon(name, false));
            TextView label = (TextView) view.findViewById(R.id.filename);
            label.setTextSize(16);
            label.setSingleLine();
            label.setText(name);
            label.setTextColor(app.prefs.night() ? Color.WHITE : Color.BLACK);
            return view;
        }
    }
}
