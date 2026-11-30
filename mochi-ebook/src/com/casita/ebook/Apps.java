package com.casita.ebook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Apps con icono de inicio, en orden alfabético. */
final class Apps {
    static final class App {
        final String label, pkg, cls, folded;
        App(String l, String p, String c) { label = l; pkg = p; cls = c; folded = Fs.fold(l); }
        ComponentName cn() { return new ComponentName(pkg, cls); }
        String key() { return "app:" + cn().flattenToString(); }
    }

    private static final LruCache<String, Drawable> ICONS = new LruCache<>(96);

    private Apps() {}

    static List<App> load(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> l = pm.queryIntentActivities(i, 0);
        ArrayList<App> out = new ArrayList<>();
        for (ResolveInfo r : l) {
            if (r.activityInfo == null || r.activityInfo.packageName.equals(c.getPackageName())) continue;
            CharSequence lb = r.loadLabel(pm);
            out.add(new App(lb == null ? r.activityInfo.packageName : lb.toString(), r.activityInfo.packageName, r.activityInfo.name));
        }
        Collator col = Collator.getInstance(Fs.ES);
        col.setStrength(Collator.PRIMARY);
        Collections.sort(out, (a, b) -> col.compare(a.label, b.label));
        return out;
    }

    static Drawable cachedIcon(ComponentName cn) { return ICONS.get(cn.flattenToString()); }

    /** Icono de la actividad (con caché). Puede tardar: mejor fuera del hilo principal. */
    static Drawable icon(Context c, ComponentName cn) {
        String k = cn.flattenToString();
        Drawable d = ICONS.get(k);
        if (d != null) return d;
        try {
            d = c.getPackageManager().getActivityIcon(cn);
        } catch (Exception e) {
            return null;
        }
        if (d != null) ICONS.put(k, d);
        return d;
    }
}
