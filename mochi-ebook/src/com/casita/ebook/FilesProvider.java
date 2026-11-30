package com.casita.ebook;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Entrega archivos a otras apps («Abrir con…») por content://, de solo lectura y solo con permiso
 * concedido por intent (no exportado). Hace lo mismo que FileProvider de AndroidX, sin la dependencia.
 */
public class FilesProvider extends ContentProvider {
    static final String AUTH = "com.casita.ebook.files";

    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority(AUTH).encodedPath(Uri.encode(f.getAbsolutePath(), "/")).build();
    }

    private static File file(Uri u) throws FileNotFoundException {
        String p = u.getPath();
        if (p == null) throw new FileNotFoundException();
        File f = new File(p);
        try {
            f = f.getCanonicalFile();
        } catch (Exception e) {
            throw new FileNotFoundException();
        }
        if (!f.isFile()) throw new FileNotFoundException(p);
        String c = f.getAbsolutePath();
        if (!c.startsWith("/storage/") && !c.startsWith("/sdcard/") && !c.startsWith("/mnt/")) throw new FileNotFoundException();
        return f;
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public String getType(Uri u) {
        String p = u.getPath();
        return p == null ? "*/*" : Fs.mime(new File(p));
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (mode != null && !mode.equals("r")) throw new SecurityException("solo lectura");
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
        File f;
        try { f = file(u); } catch (FileNotFoundException e) { return null; }
        if (proj == null) proj = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(proj, 1);
        Object[] row = new Object[proj.length];
        for (int i = 0; i < proj.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(proj[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(proj[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
