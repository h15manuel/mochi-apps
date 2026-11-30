package com.casita.ebook;

import android.content.Context;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Almacenamiento: raíces, volúmenes, formatos y tipos de archivo. */
final class Fs {
    static final Locale ES = new Locale("es", "AR");

    static final class Root {
        final String label;
        final File dir;
        final boolean fixed;
        Root(String label, File dir, boolean fixed) { this.label = label; this.dir = dir; this.fixed = fixed; }
    }

    static final class Volume {
        final String label;
        final File dir;
        Volume(String label, File dir) { this.label = label; this.dir = dir; }
    }

    private Fs() {}

    static File internal() { return Environment.getExternalStorageDirectory(); }

    /** Interno y tarjetas SD montadas. */
    static List<Volume> volumes(Context c) {
        ArrayList<Volume> l = new ArrayList<>();
        l.add(new Volume("Interno", internal()));
        try {
            StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            for (StorageVolume v : sm.getStorageVolumes()) {
                if (v.isPrimary() || !Environment.MEDIA_MOUNTED.equals(v.getState())) continue;
                File d = v.getDirectory();
                if (d == null) continue;
                String name = v.isRemovable() ? "Tarjeta SD" : v.getDescription(c);
                l.add(new Volume(name, d));
            }
        } catch (Exception ignored) { }
        return l;
    }

    /** Todas las raíces posibles (fijas + agregadas). Las apagadas se filtran con Store.rootsOff(). */
    static List<Root> allRoots(Context c, Store st) {
        ArrayList<Root> l = new ArrayList<>();
        File in = internal();
        l.add(new Root("Almacenamiento interno", in, true));
        l.add(new Root("Descargas", new File(in, Environment.DIRECTORY_DOWNLOADS), true));
        l.add(new Root("Documentos", new File(in, Environment.DIRECTORY_DOCUMENTS), true));
        l.add(new Root("Books", new File(in, "Books"), true));
        l.add(new Root("Manga", new File(in, "Manga"), true));
        for (Volume v : volumes(c)) if (!v.dir.equals(in)) l.add(new Root(v.label, v.dir, true));
        for (String s : st.extraRoots()) {
            File f = new File(s);
            l.add(new Root(f.getName(), f, false));
        }
        return l;
    }

    static List<Root> roots(Context c, Store st) {
        ArrayList<Root> l = new ArrayList<>();
        java.util.Set<String> off = st.rootsOff();
        for (Root r : allRoots(c, st)) {
            if (off.contains(r.dir.getAbsolutePath())) continue;
            if (!r.dir.isDirectory()) continue;
            l.add(r);
        }
        return l;
    }

    static Volume volumeOf(Context c, File f) {
        String p = f.getAbsolutePath();
        Volume best = null;
        for (Volume v : volumes(c)) {
            String vp = v.dir.getAbsolutePath();
            if ((p.equals(vp) || p.startsWith(vp + "/")) && (best == null || vp.length() > best.dir.getAbsolutePath().length())) best = v;
        }
        return best;
    }

    // ---------- Formatos ----------

    static String size(long b) {
        if (b < 1024) return b + " B";
        double k = b / 1024.0;
        if (k < 1024) return String.format(ES, "%.0f KB", k);
        double m = k / 1024.0;
        if (m < 1024) return String.format(ES, m < 10 ? "%.1f MB" : "%.0f MB", m);
        return String.format(ES, "%.1f GB", m / 1024.0);
    }

    static String date(long t) {
        return new SimpleDateFormat("d MMM yyyy", ES).format(new Date(t)).replace(".", "");
    }

    static String dateTime(long t) {
        return new SimpleDateFormat("d 'de' MMMM yyyy, HH:mm", ES).format(new Date(t));
    }

    static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(ES) + s.substring(1);
    }

    /** Sin tildes y en minúsculas, para buscar. */
    static String fold(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    static String ext(File f) { return ext(f.getName()); }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String baseName(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 ? name : name.substring(0, i);
    }

    static boolean readable(File f) {
        String e = ext(f);
        return e.equals("pdf") || e.equals("cbz");
    }

    static boolean image(String e) {
        return e.equals("jpg") || e.equals("jpeg") || e.equals("png") || e.equals("webp") || e.equals("gif") || e.equals("bmp");
    }

    static String iconFor(File f) {
        if (f.isDirectory()) return "folder";
        String e = ext(f);
        if (e.equals("pdf")) return "pdf";
        if (e.equals("cbz") || e.equals("cbr") || e.equals("epub") || e.equals("mobi") || e.equals("azw3") || e.equals("fb2")) return "book";
        if (image(e)) return "image";
        if (e.equals("zip") || e.equals("rar") || e.equals("7z") || e.equals("tar") || e.equals("gz")) return "zip";
        if (e.equals("mp3") || e.equals("flac") || e.equals("ogg") || e.equals("m4a") || e.equals("wav") || e.equals("opus")) return "music";
        if (e.equals("mp4") || e.equals("mkv") || e.equals("webm") || e.equals("avi")) return "video";
        if (e.equals("txt") || e.equals("md") || e.equals("html") || e.equals("htm") || e.equals("doc") || e.equals("docx") || e.equals("rtf")) return "text";
        if (e.equals("apk")) return "apk";
        return "file";
    }

    static String mime(File f) {
        String e = ext(f);
        if (e.equals("cbz")) return "application/vnd.comicbook+zip";
        if (e.equals("epub")) return "application/epub+zip";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return m == null ? "*/*" : m;
    }

    static long[] stat(File dir) {
        try {
            StatFs s = new StatFs(dir.getAbsolutePath());
            return new long[]{s.getTotalBytes(), s.getAvailableBytes()};
        } catch (Exception e) {
            return new long[]{0, 0};
        }
    }

    static boolean deleteTree(File f) {
        if (f.isDirectory()) {
            File[] k = f.listFiles();
            if (k != null) for (File x : k) if (!deleteTree(x)) return false;
        }
        return f.delete();
    }

    static String key(File f) { return "file:" + f.getAbsolutePath(); }
}
