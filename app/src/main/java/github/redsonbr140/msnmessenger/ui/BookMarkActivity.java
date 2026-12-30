package github.redsonbr140.msnmessenger.ui;

import android.os.Bundle;
import android.view.ContextMenu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.online.Bookmarks;
import github.redsonbr140.msnmessenger.online.BookmarkDialog;

/** The list of bookmarks. A tap opens one in the browser tab; a long press offers to delete or edit it. */
public class BookMarkActivity extends BaseActivity {
    private static final int DELETE = 1, EDIT = 2;

    private Bookmarks bookmarks;
    private final Adapter adapter = new Adapter();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.bookmark_mgr);
        bookmarks = new Bookmarks(app.prefs);
        findViewById(R.id.backtobrowser).setOnClickListener(v -> finish());
        ListView list = (ListView) findViewById(R.id.bookmark_list);
        list.setSelector(R.drawable.highlight);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, row, position, id) -> {
            WebInfoActivity.open(this, bookmarks.all().get(position).url);
            finish();
        });
        registerForContextMenu(list);
    }

    @Override public void onCreateContextMenu(ContextMenu menu, View view, ContextMenu.ContextMenuInfo info) {
        View header = getLayoutInflater().inflate(R.layout.title, null);
        ((TextView) header.findViewById(R.id.title)).setText(R.string.web_mark_operation);
        ((ImageView) header.findViewById(R.id.title_icon)).setImageResource(R.drawable.pop_icon_choose);
        menu.setHeaderView(header);
        menu.add(0, DELETE, 0, R.string.delete_bookmark);
        menu.add(0, EDIT, 0, R.string.edit_bookmark);
    }

    @Override public boolean onContextItemSelected(MenuItem item) {
        Bookmarks.Bookmark b = bookmarks.all().get(((AdapterView.AdapterContextMenuInfo) item.getMenuInfo()).position);
        if (item.getItemId() == DELETE) {
            bookmarks.remove(b);
            adapter.notifyDataSetChanged();
        } else {
            BookmarkDialog.show(this, bookmarks, b, b.title, b.url, () -> adapter.notifyDataSetChanged());
        }
        return true;
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return bookmarks.all().size(); }
        @Override public Object getItem(int i) { return bookmarks.all().get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View row, ViewGroup parent) {
            if (row == null) row = getLayoutInflater().inflate(R.layout.bookmark_ele, parent, false);
            Bookmarks.Bookmark b = bookmarks.all().get(i);
            ((ImageView) row.findViewById(R.id.bookmark_icon)).setImageResource(R.drawable.space);
            ((TextView) row.findViewById(R.id.bookmark_name)).setText(b.title);
            ((TextView) row.findViewById(R.id.bookmark_url)).setText(b.url);
            ((TextView) row.findViewById(R.id.bookmark_createtime)).setText(b.created);
            return row;
        }
    }
}
