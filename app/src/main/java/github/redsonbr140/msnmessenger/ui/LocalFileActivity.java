package github.redsonbr140.msnmessenger.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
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
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Browses the storage card, either to choose a file to send or to choose where to save a voice clip. */
public class LocalFileActivity extends BaseActivity {
    /** Result of choose(), with the file in EXTRA_PATH. */
    public static final int RESULT_FILE = 1;
    public static final String EXTRA_PATH = "path";
    private static final String EXTRA_SAVE = "save", STATE_DIR = "dir";

    private static final class Entry {
        final File file;
        final boolean directory;
        Entry(File f) { file = f; directory = f.isDirectory(); }
    }

    private final Files files = new Files();
    /** The clip to save, or null when choosing. */
    private String source;
    private File root, dir;
    private TextView path;

    public static Intent choose(Context context) { return new Intent(context, LocalFileActivity.class); }

    public static Intent saveAs(Context context, String clip) {
        return new Intent(context, LocalFileActivity.class).putExtra(EXTRA_SAVE, clip);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isFinishing()) return;
        setContentView(R.layout.localfile);
        source = getIntent().getStringExtra(EXTRA_SAVE);
        path = (TextView) findViewById(R.id.mPath);
        ListView list = (ListView) findViewById(R.id.locallist);
        list.setAdapter(files);
        list.setOnItemClickListener((parent, view, i, id) -> pick(files.entries.get(i)));
        findViewById(R.id.file_back).setOnClickListener(v -> { if (!dir.equals(root)) show(dir.getParentFile()); });
        findViewById(R.id.savebtn).setOnClickListener(v -> save());
        if (source == null) for (int id : new int[] { R.id.savefile, R.id.savebtn, R.id.tv001 }) findViewById(id).setVisibility(View.GONE);
        root = Environment.getExternalStorageDirectory();
        String last = state == null ? null : state.getString(STATE_DIR);
        dir = last == null ? root : new File(last);
        ask(Permissions.STORAGE, () -> {
            show(dir);
            if (!Permissions.has(this, Permissions.STORAGE)) Toast.makeText(this, R.string.files_not_permitted, Toast.LENGTH_LONG).show();
        });
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (dir != null) out.putString(STATE_DIR, dir.getPath());
    }

    private void show(File directory) {
        dir = directory;
        path.setText(directory.getPath());
        files.entries = new ArrayList<Entry>();
        files.notifyDataSetChanged();
        Work.run(() -> read(directory), entries -> {
            if (dir != directory) return;
            files.entries = entries;
            files.notifyDataSetChanged();
        });
    }

    /** Folders first, then by name. Empty if the directory cannot be read. */
    private static List<Entry> read(File directory) {
        List<Entry> out = new ArrayList<Entry>();
        File[] found = directory.listFiles();
        if (found != null) for (File f : found) out.add(new Entry(f));
        Collections.sort(out, (a, b) -> a.directory != b.directory ? (a.directory ? -1 : 1)
                : a.file.getName().compareToIgnoreCase(b.file.getName()));
        return out;
    }

    private void pick(Entry e) {
        if (e.directory) { show(e.file); return; }
        if (source != null) return;
        if (e.file.getName().toLowerCase(Locale.US).endsWith(".exe")) { MsnDialog.info(this, getString(R.string.send_file_warn)); return; }
        long size = e.file.length();
        if (size > ChatFiles.MAX_SIZE) { Toast.makeText(this, R.string.exceed_cap, Toast.LENGTH_LONG).show(); return; }
        if (size == 0) { MsnDialog.info(this, getString(R.string.filesizeerror)); return; }
        setResult(RESULT_FILE, new Intent().putExtra(EXTRA_PATH, e.file.getPath()));
        finish();
    }

    private void save() {
        String name = ((EditText) findViewById(R.id.savefile)).getText().toString().trim();
        if (name.length() == 0) { Toast.makeText(this, R.string.chat_enter_name, Toast.LENGTH_SHORT).show(); return; }
        File target = dir;
        Work.run(() -> ChatFiles.saveCopy(source, target, name + ".amr"), ok -> {
            if (ok) finish(); else Toast.makeText(this, R.string.chat_save_failed, Toast.LENGTH_LONG).show();
        });
    }

    @Override protected void applyNightMode(boolean night) {
        super.applyNightMode(night);
        View background = findViewById(R.id.filebrowser_bg);
        if (night) background.setBackgroundColor(Color.BLACK); else background.setBackgroundResource(R.drawable.contacts_background);
        path.setTextColor(night ? Color.WHITE : Color.BLACK);
        findViewById(R.id.nightcover_file).setVisibility(night ? View.VISIBLE : View.GONE);
        files.notifyDataSetChanged();
    }

    private final class Files extends BaseAdapter {
        List<Entry> entries = new ArrayList<Entry>();

        @Override public int getCount() { return entries.size(); }
        @Override public Object getItem(int i) { return entries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View view, ViewGroup parent) {
            TextView row = (TextView) (view != null ? view : getLayoutInflater().inflate(R.layout.localfile_row, parent, false));
            Entry e = entries.get(i);
            row.setText(e.file.getName());
            row.setTextColor(app.prefs.night() ? Color.WHITE : Color.BLACK);
            row.setCompoundDrawablesWithIntrinsicBounds(ChatFiles.icon(e.file.getName(), e.directory), 0, 0, 0);
            return row;
        }
    }
}
