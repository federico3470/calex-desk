package ar.calex.desk;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Deja que otra app lea un archivo puntual cuando lo abrís o lo compartís. No está abierto a nadie más. */
public class Prestar extends ContentProvider {
    static Uri uri(File f) { return new Uri.Builder().scheme("content").authority("ar.calex.desk.prestar").path(f.getAbsolutePath()).build(); }

    private static File archivo(Uri u) throws FileNotFoundException {
        try {
            File f = new File(String.valueOf(u.getPath())).getCanonicalFile();
            if (f.getPath().startsWith(Environment.getExternalStorageDirectory().getCanonicalPath() + "/")) return f;
        } catch (IOException e) {
            // ruta inválida
        }
        throw new FileNotFoundException();
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri u, String modo) throws FileNotFoundException {
        if (!"r".equals(modo)) throw new SecurityException("solo lectura");
        return ParcelFileDescriptor.open(archivo(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri u) {
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(Filtro.extension(String.valueOf(u.getLastPathSegment())));
        return m == null ? "application/octet-stream" : m;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        String[] col = p == null ? new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE } : p;
        MatrixCursor c = new MatrixCursor(col);
        try {
            File f = archivo(u);
            Object[] v = new Object[col.length];
            for (int i = 0; i < v.length; i++) v[i] = OpenableColumns.DISPLAY_NAME.equals(col[i]) ? f.getName() : OpenableColumns.SIZE.equals(col[i]) ? (Object) f.length() : null;
            c.addRow(v);
        } catch (FileNotFoundException e) {
            // vacío
        }
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
