package tr.dosyagezgini.app;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;

/** Seçilen dosyayı başka uygulamaya açar. Dışa kapalıdır; yalnız izin verilen dosya okunur. */
public class FilesProvider extends ContentProvider {
    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority("tr.dosyagezgini.app.files").path(f.getAbsolutePath()).build();
    }
    static String mime(String name) {
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(FileOps.ext(name));
        return m == null ? "application/octet-stream" : m;
    }
    private static File file(Uri u) { return new File(u.getPath()); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return mime(file(u).getName()); }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.parseMode(mode));
    }
    @Override public Cursor query(Uri u, String[] proj, String s, String[] a, String o) {
        if (proj == null) proj = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(proj, 1);
        Object[] r = new Object[proj.length];
        File f = file(u);
        for (int i = 0; i < proj.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(proj[i])) r[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(proj[i])) r[i] = f.length();
        }
        c.addRow(r);
        return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
