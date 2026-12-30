package github.redsonbr140.msnmessenger.ui.chat;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Lets another application read the one chat file that the user opens in it. Not exported; access is granted per intent. */
public class ChatFileProvider extends ContentProvider {
    static Uri uri(String packageName, File file) {
        return new Uri.Builder().scheme("content").authority(packageName + ".files").path(file.getPath()).build();
    }

    /** Only files in the folders for chat files. */
    private static File file(Uri uri) throws FileNotFoundException {
        try {
            File f = new File(String.valueOf(uri.getPath())).getCanonicalFile();
            for (File folder : ChatFiles.folders()) if (f.getPath().startsWith(folder.getCanonicalPath() + "/") && f.isFile()) return f;
        } catch (IOException e) { /* the same as missing */ }
        throw new FileNotFoundException();
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return ChatFiles.mimeType(String.valueOf(uri.getLastPathSegment())); }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        MatrixCursor c = new MatrixCursor(new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE });
        try { File f = file(uri); c.addRow(new Object[] { f.getName(), f.length() }); } catch (FileNotFoundException e) { /* no row */ }
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String where, String[] args) { throw new UnsupportedOperationException(); }
}
