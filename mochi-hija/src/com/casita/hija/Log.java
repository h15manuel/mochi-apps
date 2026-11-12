package com.casita.hija;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Registro: va a logcat (etiqueta «hija») y a una memoria corta que la app del celular puede pedir. */
final class Log {
    private static final ArrayDeque<String> recent = new ArrayDeque<>();
    private static final SimpleDateFormat fmt = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US);

    static void i(String tag, String msg) { add("I", tag, msg); android.util.Log.i("hija", "[" + tag + "] " + msg); }
    static void w(String tag, String msg) { add("W", tag, msg); android.util.Log.w("hija", "[" + tag + "] " + msg); }

    private static synchronized void add(String level, String tag, String msg) {
        recent.addLast(fmt.format(new Date()) + " [" + tag + "] " + msg);
        while (recent.size() > 200) recent.removeFirst();
    }

    static synchronized String tail(int n) {
        StringBuilder sb = new StringBuilder();
        int skip = Math.max(0, recent.size() - n), i = 0;
        for (String s : recent) if (i++ >= skip) sb.append(s).append('\n');
        return sb.toString();
    }
}
