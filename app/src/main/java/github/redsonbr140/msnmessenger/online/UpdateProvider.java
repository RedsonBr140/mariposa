package github.redsonbr140.msnmessenger.online;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import github.redsonbr140.msnmessenger.compat.ApkInstaller;

import java.io.File;
import java.io.FileNotFoundException;

/** Lets the system installer of Android 7 and later read the one downloaded update. Not exported; access is granted per intent. */
public class UpdateProvider extends ContentProvider {
    private File file(Uri uri) throws FileNotFoundException {
        if (!("/" + Update.FILE).equals(uri.getPath())) throw new FileNotFoundException();
        return Update.file(getContext());
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return ApkInstaller.TYPE; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        MatrixCursor c = new MatrixCursor(new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE });
        try { c.addRow(new Object[] { Update.FILE, file(uri).length() }); } catch (FileNotFoundException e) { /* no row */ }
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String where, String[] args) { throw new UnsupportedOperationException(); }
}
