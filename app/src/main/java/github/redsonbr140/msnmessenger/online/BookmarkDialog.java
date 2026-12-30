package github.redsonbr140.msnmessenger.online;

import android.app.Activity;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import github.redsonbr140.msnmessenger.R;
import github.redsonbr140.msnmessenger.ui.view.MsnDialog;

/** The form to add a bookmark or edit an existing one. */
public final class BookmarkDialog {
    private BookmarkDialog() { }

    /** The existing bookmark is null when adding one; the saved callback may be null. */
    public static void show(Activity activity, Bookmarks bookmarks, Bookmarks.Bookmark existing, String title, String url, Runnable saved) {
        View form = activity.getLayoutInflater().inflate(R.layout.alert_dialog_text_entry, null);
        EditText titleBox = (EditText) form.findViewById(R.id.mark_title), urlBox = (EditText) form.findViewById(R.id.mark_url);
        titleBox.setText(title);
        urlBox.setText(url);
        new MsnDialog(activity, existing == null ? R.string.save_mark : R.string.edit_bookmark, R.drawable.pop_icon_mark)
                .view(form)
                .positive(R.string.dialog_str_ensure, () -> {
                    if (store(activity, bookmarks, existing, titleBox.getText().toString().trim(), urlBox.getText().toString().trim())
                            && saved != null) saved.run();
                })
                .negative(R.string.cancel, null)
                .show();
    }

    private static boolean store(Activity activity, Bookmarks bookmarks, Bookmarks.Bookmark existing, String title, String url) {
        if (existing != null && title.equals(existing.title) && url.equals(existing.url)) return false;
        int problem = title.length() == 0 ? R.string.mark_title_null : url.length() == 0 ? R.string.mark_url_null
                : bookmarks.hasTitle(title, existing) ? R.string.mark_exist : 0;
        if (problem != 0) {
            Toast.makeText(activity, problem, Toast.LENGTH_LONG).show();
            return false;
        }
        if (existing == null) {
            bookmarks.add(title, url);
        } else {
            existing.title = title;
            existing.url = url;
            bookmarks.save();
        }
        Toast.makeText(activity, existing == null ? R.string.mark_save_success : R.string.mark_edit_success, Toast.LENGTH_LONG).show();
        return true;
    }
}
