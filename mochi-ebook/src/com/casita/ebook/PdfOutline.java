package com.casita.ebook;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.zip.Inflater;

/**
 * Índice (marcadores) de un PDF. PdfRenderer no lo expone, así que se lee la estructura del PDF a mano:
 * tabla xref (clásica o en stream), objetos comprimidos, árbol de páginas y /Outlines.
 * Lee el archivo a trozos (nunca entero). Ante cualquier cosa rara devuelve una lista vacía.
 */
final class PdfOutline {
    static final class Item {
        final String title;
        final int page;
        final int level;
        Item(String t, int p, int l) { title = t; page = p; level = l; }
    }

    private static final class Ref { final int num; Ref(int n) { num = n; } }
    private static final class Name { final String n; Name(String s) { n = s; } }
    private static final class PStr { final byte[] b; PStr(byte[] x) { b = x; } }
    private static final class Kw { final String w; Kw(String s) { w = s; } }
    private static final class Stream { final Map<String, Object> dict; final long off; Stream(Map<String, Object> d, long o) { dict = d; off = o; } }
    @SuppressWarnings("serial")
    private static final class Eof extends RuntimeException { Eof() { super(null, null, false, false); } }

    private final RandomAccessFile raf;
    private final long len;
    private final HashMap<Integer, long[]> xref = new HashMap<>();
    private Map<String, Object> trailer;
    private final HashMap<Integer, Object> cache = new HashMap<>();
    private final HashMap<Integer, Object[]> stms = new HashMap<>();
    private final HashMap<Integer, Integer> pageIndex = new HashMap<>();
    private HashMap<String, Object> named;
    private final HashSet<Integer> seen = new HashSet<>();
    private final ArrayList<Item> items = new ArrayList<>();
    private int pageCount = 0;

    private PdfOutline(File f) throws Exception {
        raf = new RandomAccessFile(f, "r");
        len = raf.length();
    }

    static List<Item> read(File f) {
        PdfOutline o = null;
        try {
            o = new PdfOutline(f);
            return o.run();
        } catch (Throwable t) {
            return Collections.emptyList();
        } finally {
            if (o != null) try { o.raf.close(); } catch (Exception ignored) { }
        }
    }

    private List<Item> run() throws Exception {
        int tail = (int) Math.min(len, 2048);
        byte[] t = readAt(len - tail, tail);
        String s = new String(t, StandardCharsets.ISO_8859_1);
        int k = s.lastIndexOf("startxref");
        if (k < 0) return items;
        Lex lx = new Lex(t, k + 9);
        long start = Long.parseLong(lx.word());
        loadXref(start, new HashSet<>());
        if (trailer == null || trailer.containsKey("Encrypt")) return items;
        Object root = res(trailer.get("Root"));
        if (!(root instanceof Map)) return items;
        Map<?, ?> cat = (Map<?, ?>) root;
        walkPages(cat.get("Pages"), -1, 0);
        Object outlines = res(cat.get("Outlines"));
        if (!(outlines instanceof Map)) return items;
        walk(((Map<?, ?>) outlines).get("First"), 0, cat);
        // Solo vale la pena si al menos una entrada lleva a una página.
        for (Item it : items) if (it.page >= 0) return items;
        return Collections.emptyList();
    }

    // ---------- Archivo ----------

    private byte[] readAt(long off, int n) throws Exception {
        if (off < 0 || off >= len) throw new Eof();
        n = (int) Math.min(n, len - off);
        byte[] b = new byte[n];
        raf.seek(off);
        raf.readFully(b);
        return b;
    }

    private interface Parse<T> { T at(byte[] b, boolean whole) throws Exception; }

    /** Lee desde off con trozos cada vez más grandes hasta que el objeto entra completo. */
    private <T> T chunked(long off, Parse<T> p) throws Exception {
        for (int size = 16384; ; size *= 4) {
            byte[] b = readAt(off, size);
            boolean whole = off + b.length >= len;
            try {
                return p.at(b, whole);
            } catch (Eof e) {
                if (whole || size > (32 << 20)) throw e;
            }
        }
    }

    // ---------- xref ----------

    private void loadXref(long off, HashSet<Long> done) throws Exception {
        if (off <= 0 || !done.add(off) || done.size() > 64) return;
        Map<String, Object> dict = chunked(off, (b, whole) -> {
            Lex lx = new Lex(b, 0);
            lx.skip();
            if (lx.startsWith("xref")) {
                lx.i += 4;
                HashMap<Integer, long[]> got = new HashMap<>();
                while (true) {
                    String w = lx.word();
                    if (w.equals("trailer")) break;
                    int first = Integer.parseInt(w);
                    int count = Integer.parseInt(lx.word());
                    for (int i = 0; i < count; i++) {
                        long o = Long.parseLong(lx.word());
                        long g = Long.parseLong(lx.word());
                        String ty = lx.word();
                        got.put(first + i, ty.equals("n") ? new long[]{1, o, g} : new long[]{0, 0, 0});
                    }
                }
                Object tr = lx.value();
                for (Map.Entry<Integer, long[]> e : got.entrySet()) xref.putIfAbsent(e.getKey(), e.getValue());
                return asMap(tr);
            }
            return null;
        });
        if (dict != null) {
            if (trailer == null) trailer = dict;
            Object xs = dict.get("XRefStm");
            if (xs instanceof Number) loadXref(((Number) xs).longValue(), done);
        } else {
            Object o = parseIndirect(off);
            if (!(o instanceof Stream)) return;
            Stream st = (Stream) o;
            dict = st.dict;
            if (trailer == null) trailer = dict;
            byte[] data = decode(st);
            List<?> w = (List<?>) dict.get("W");
            int w0 = num(w.get(0)), w1 = num(w.get(1)), w2 = num(w.get(2));
            int rec = w0 + w1 + w2;
            List<?> index = dict.get("Index") instanceof List ? (List<?>) dict.get("Index") : null;
            ArrayList<int[]> secs = new ArrayList<>();
            if (index == null) secs.add(new int[]{0, num(dict.get("Size"))});
            else for (int i = 0; i + 1 < index.size(); i += 2) secs.add(new int[]{num(index.get(i)), num(index.get(i + 1))});
            int p = 0;
            for (int[] sec : secs) {
                for (int i = 0; i < sec[1] && p + rec <= data.length; i++, p += rec) {
                    long t = w0 == 0 ? 1 : field(data, p, w0);
                    long a = field(data, p + w0, w1);
                    long c = field(data, p + w0 + w1, w2);
                    int n = sec[0] + i;
                    if (t == 1) xref.putIfAbsent(n, new long[]{1, a, c});
                    else if (t == 2) xref.putIfAbsent(n, new long[]{2, a, c});
                    else xref.putIfAbsent(n, new long[]{0, 0, 0});
                }
            }
        }
        Object prev = dict.get("Prev");
        if (prev instanceof Number) loadXref(((Number) prev).longValue(), done);
    }

    private static long field(byte[] d, int p, int w) {
        long v = 0;
        for (int i = 0; i < w; i++) v = (v << 8) | (d[p + i] & 0xFF);
        return v;
    }

    // ---------- Objetos ----------

    private Object parseIndirect(long off) throws Exception {
        return chunked(off, (b, whole) -> {
            Lex lx = new Lex(b, 0);
            Integer.parseInt(lx.word());
            Integer.parseInt(lx.word());
            if (!lx.word().equals("obj")) throw new IllegalStateException("obj");
            Object v = lx.value();
            lx.skip();
            if (v instanceof Map && lx.startsWith("stream")) {
                lx.i += 6;
                if (lx.i < b.length && b[lx.i] == '\r') lx.i++;
                if (lx.i < b.length && b[lx.i] == '\n') lx.i++;
                return new Stream(asMap(v), off + lx.i);
            }
            return v;
        });
    }

    private Object obj(int n) throws Exception {
        if (cache.containsKey(n)) return cache.get(n);
        long[] e = xref.get(n);
        Object v = null;
        if (e != null && e[0] == 1) v = parseIndirect(e[1]);
        else if (e != null && e[0] == 2) v = fromStm((int) e[1], (int) e[2]);
        if (cache.size() > 4000) cache.clear();
        cache.put(n, v);
        return v;
    }

    private Object fromStm(int stm, int idx) throws Exception {
        Object[] s = stms.get(stm);
        if (s == null) {
            Object o = obj(stm);
            if (!(o instanceof Stream)) return null;
            Stream st = (Stream) o;
            byte[] data = decode(st);
            int n = num(st.dict.get("N")), first = num(st.dict.get("First"));
            Lex lx = new Lex(data, 0);
            int[] offs = new int[n];
            for (int i = 0; i < n; i++) {
                lx.word();
                offs[i] = Integer.parseInt(lx.word());
            }
            s = new Object[]{data, offs, first};
            if (stms.size() > 16) stms.clear();
            stms.put(stm, s);
        }
        int[] offs = (int[]) s[1];
        if (idx < 0 || idx >= offs.length) return null;
        return new Lex((byte[]) s[0], (int) s[2] + offs[idx]).value();
    }

    private Object res(Object o) throws Exception {
        for (int i = 0; i < 16 && o instanceof Ref; i++) o = obj(((Ref) o).num);
        return o instanceof Ref ? null : o;
    }

    private byte[] decode(Stream st) throws Exception {
        Object l = res(st.dict.get("Length"));
        int n = l instanceof Number ? ((Number) l).intValue() : -1;
        if (n < 0 || n > (64 << 20)) throw new IllegalStateException("largo");
        byte[] raw = readAt(st.off, n);
        Object f = res(st.dict.get("Filter"));
        Object parms = res(st.dict.get("DecodeParms"));
        if (f instanceof List) {
            List<?> fl = (List<?>) f;
            if (fl.isEmpty()) f = null;
            else if (fl.size() == 1) f = fl.get(0);
            else throw new IllegalStateException("filtros");
            if (parms instanceof List) parms = ((List<?>) parms).isEmpty() ? null : res(((List<?>) parms).get(0));
        }
        if (f == null) return raw;
        if (!(f instanceof Name) || !((Name) f).n.equals("FlateDecode")) throw new IllegalStateException("filtro");
        byte[] out = inflate(raw);
        if (parms instanceof Map) {
            Map<?, ?> p = (Map<?, ?>) parms;
            int pred = p.get("Predictor") instanceof Number ? num(p.get("Predictor")) : 1;
            if (pred >= 10) {
                int cols = p.get("Columns") instanceof Number ? num(p.get("Columns")) : 1;
                int colors = p.get("Colors") instanceof Number ? num(p.get("Colors")) : 1;
                int bpc = p.get("BitsPerComponent") instanceof Number ? num(p.get("BitsPerComponent")) : 8;
                out = png(out, cols, Math.max(1, colors * bpc / 8));
            } else if (pred != 1) throw new IllegalStateException("predictor");
        }
        return out;
    }

    private static byte[] inflate(byte[] in) {
        Inflater inf = new Inflater();
        inf.setInput(in);
        ByteArrayOutputStream o = new ByteArrayOutputStream(in.length * 3);
        byte[] buf = new byte[16384];
        try {
            while (!inf.finished()) {
                int k = inf.inflate(buf);
                if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                o.write(buf, 0, k);
            }
        } catch (Exception ignored) {
            // Datos cortados: se usa lo que salió.
        } finally {
            inf.end();
        }
        return o.toByteArray();
    }

    private static byte[] png(byte[] d, int cols, int bpp) {
        int rowLen = cols * bpp;
        int rows = d.length / (rowLen + 1);
        byte[] out = new byte[rows * rowLen];
        byte[] prev = new byte[rowLen];
        for (int r = 0; r < rows; r++) {
            int type = d[r * (rowLen + 1)] & 0xFF;
            int base = r * (rowLen + 1) + 1;
            byte[] cur = new byte[rowLen];
            for (int i = 0; i < rowLen; i++) {
                int x = d[base + i] & 0xFF;
                int a = i >= bpp ? cur[i - bpp] & 0xFF : 0;
                int b = prev[i] & 0xFF;
                int c = i >= bpp ? prev[i - bpp] & 0xFF : 0;
                int v;
                switch (type) {
                    case 1: v = x + a; break;
                    case 2: v = x + b; break;
                    case 3: v = x + ((a + b) >> 1); break;
                    case 4: {
                        int p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
                        v = x + (pa <= pb && pa <= pc ? a : pb <= pc ? b : c);
                        break;
                    }
                    default: v = x;
                }
                cur[i] = (byte) v;
            }
            System.arraycopy(cur, 0, out, r * rowLen, rowLen);
            prev = cur;
        }
        return out;
    }

    // ---------- Páginas e índice ----------

    private void walkPages(Object node, int num, int depth) throws Exception {
        if (depth > 40 || pageCount > 200000) return;
        if (node instanceof Ref) num = ((Ref) node).num;
        Object o = res(node);
        if (!(o instanceof Map)) return;
        Map<?, ?> m = (Map<?, ?>) o;
        Object kids = res(m.get("Kids"));
        Object type = m.get("Type");
        boolean isPage = type instanceof Name ? ((Name) type).n.equals("Page") : !(kids instanceof List);
        if (isPage) {
            if (num >= 0) pageIndex.putIfAbsent(num, pageCount);
            pageCount++;
            return;
        }
        if (!(kids instanceof List)) return;
        for (Object k : (List<?>) kids) walkPages(k, -1, depth + 1);
    }

    private void walk(Object cur, int level, Map<?, ?> cat) throws Exception {
        int guard = 0;
        while (cur != null && items.size() < 5000 && guard++ < 10000) {
            if (cur instanceof Ref && !seen.add(((Ref) cur).num)) return;
            Object o = res(cur);
            if (!(o instanceof Map)) return;
            Map<?, ?> it = (Map<?, ?>) o;
            String title = text(res(it.get("Title")));
            int page = -1;
            try { page = dest(it, cat); } catch (Exception ignored) { }
            if (title != null && !title.isEmpty()) items.add(new Item(title, page, level));
            if (level < 8 && it.get("First") != null) walk(it.get("First"), level + 1, cat);
            cur = it.get("Next");
        }
    }

    private int dest(Map<?, ?> it, Map<?, ?> cat) throws Exception {
        Object d = res(it.get("Dest"));
        if (d == null) {
            Object a = res(it.get("A"));
            if (a instanceof Map) {
                Object s = ((Map<?, ?>) a).get("S");
                if (s instanceof Name && ((Name) s).n.equals("GoTo")) d = res(((Map<?, ?>) a).get("D"));
            }
        }
        if (d instanceof Name || d instanceof PStr) {
            String key = d instanceof Name ? ((Name) d).n : new String(((PStr) d).b, StandardCharsets.ISO_8859_1);
            d = res(named(cat).get(key));
        }
        if (d instanceof Map) d = res(((Map<?, ?>) d).get("D"));
        if (!(d instanceof List) || ((List<?>) d).isEmpty()) return -1;
        Object first = ((List<?>) d).get(0);
        if (first instanceof Ref) {
            Integer i = pageIndex.get(((Ref) first).num);
            return i == null ? -1 : i;
        }
        if (first instanceof Number) return ((Number) first).intValue();
        return -1;
    }

    private HashMap<String, Object> named(Map<?, ?> cat) throws Exception {
        if (named != null) return named;
        named = new HashMap<>();
        Object dests = res(cat.get("Dests"));
        if (dests instanceof Map) for (Map.Entry<?, ?> e : ((Map<?, ?>) dests).entrySet()) named.put((String) e.getKey(), e.getValue());
        Object names = res(cat.get("Names"));
        if (names instanceof Map) nameTree(((Map<?, ?>) names).get("Dests"), 0);
        return named;
    }

    private void nameTree(Object node, int depth) throws Exception {
        if (depth > 32 || named.size() > 100000) return;
        Object o = res(node);
        if (!(o instanceof Map)) return;
        Map<?, ?> m = (Map<?, ?>) o;
        Object ns = res(m.get("Names"));
        if (ns instanceof List) {
            List<?> l = (List<?>) ns;
            for (int i = 0; i + 1 < l.size(); i += 2) {
                Object k = res(l.get(i));
                if (k instanceof PStr) named.put(new String(((PStr) k).b, StandardCharsets.ISO_8859_1), l.get(i + 1));
            }
        }
        Object kids = res(m.get("Kids"));
        if (kids instanceof List) for (Object k : (List<?>) kids) nameTree(k, depth + 1);
    }

    private static String text(Object o) {
        if (!(o instanceof PStr)) return null;
        byte[] b = ((PStr) o).b;
        String s;
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) s = new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        else if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) s = new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        else {
            StringBuilder sb = new StringBuilder(b.length);
            for (byte x : b) {
                int c = x & 0xFF;
                sb.append(c >= 0x80 && c <= 0xA0 ? PDFDOC.charAt(c - 0x80) : (char) c);
            }
            s = sb.toString();
        }
        return s.replaceAll("[\\p{Cntrl}]+", " ").trim();
    }

    /** PDFDocEncoding de 0x80 a 0xA0 (el resto coincide con Latin-1). */
    private static final String PDFDOC = "\u2022\u2020\u2021\u2026\u2014\u2013\u0192\u2044\u2039\u203A\u2212\u2030"
            + "\u201E\u201C\u201D\u2018\u2019\u201A\u2122\uFB01\uFB02\u0141\u0152\u0160\u0178\u017D\u0131\u0142"
            + "\u0153\u0161\u017E\u0020\u20AC";

    private static int num(Object o) { return o instanceof Number ? ((Number) o).intValue() : 0; }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        if (!(o instanceof Map)) throw new IllegalStateException("dict");
        return (Map<String, Object>) o;
    }

    // ---------- Léxico ----------

    private static final class Lex {
        final byte[] b;
        int i;

        Lex(byte[] b, int i) { this.b = b; this.i = i; }

        static boolean ws(int c) { return c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32; }

        static boolean delim(int c) {
            return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}' || c == '/' || c == '%';
        }

        int peek() {
            if (i >= b.length) throw new Eof();
            return b[i] & 0xFF;
        }

        void skip() {
            while (true) {
                int c = peek();
                if (ws(c)) i++;
                else if (c == '%') {
                    while (i < b.length && b[i] != '\n' && b[i] != '\r') i++;
                } else return;
            }
        }

        boolean startsWith(String s) {
            if (i + s.length() > b.length) throw new Eof();
            for (int k = 0; k < s.length(); k++) if (b[i + k] != s.charAt(k)) return false;
            return true;
        }

        String word() {
            skip();
            int s = i;
            while (i < b.length && !ws(b[i] & 0xFF) && !delim(b[i] & 0xFF)) i++;
            if (i >= b.length) throw new Eof();
            return new String(b, s, i - s, StandardCharsets.ISO_8859_1);
        }

        Object value() {
            skip();
            int c = peek();
            if (c == '<') {
                if (i + 1 >= b.length) throw new Eof();
                if (b[i + 1] == '<') {
                    i += 2;
                    HashMap<String, Object> d = new HashMap<>();
                    while (true) {
                        skip();
                        if (peek() == '>') {
                            i += 2;
                            return d;
                        }
                        Object k = value();
                        if (!(k instanceof Name)) throw new IllegalStateException("clave");
                        Object v = value();
                        d.put(((Name) k).n, v);
                    }
                }
                i++;
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                int hi = -1;
                while (true) {
                    int x = peek();
                    i++;
                    if (x == '>') break;
                    int v = Character.digit(x, 16);
                    if (v < 0) continue;
                    if (hi < 0) hi = v;
                    else { o.write(hi * 16 + v); hi = -1; }
                }
                if (hi >= 0) o.write(hi * 16);
                return new PStr(o.toByteArray());
            }
            if (c == '[') {
                i++;
                ArrayList<Object> l = new ArrayList<>();
                while (true) {
                    skip();
                    if (peek() == ']') { i++; return l; }
                    l.add(value());
                }
            }
            if (c == '(') return literal();
            if (c == '/') {
                i++;
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                while (true) {
                    int x = peek();
                    if (ws(x) || delim(x)) break;
                    i++;
                    if (x == '#' && i + 1 < b.length) {
                        int v = Character.digit(b[i], 16) * 16 + Character.digit(b[i + 1], 16);
                        if (v >= 0) { o.write(v); i += 2; continue; }
                    }
                    o.write(x);
                }
                return new Name(new String(o.toByteArray(), StandardCharsets.ISO_8859_1));
            }
            if (c == ')' || c == '>' || c == ']' || c == '{' || c == '}') {
                i++;
                return new Kw(String.valueOf((char) c));
            }
            String w = word();
            if (isInt(w)) {
                int save = i;
                try {
                    String w2 = word();
                    if (isInt(w2)) {
                        skip();
                        if (peek() == 'R' && (i + 1 >= b.length || ws(b[i + 1] & 0xFF) || delim(b[i + 1] & 0xFF))) {
                            i++;
                            return new Ref(Integer.parseInt(w));
                        }
                    }
                } catch (Eof e) {
                    throw e;
                } catch (RuntimeException ignored) { }
                i = save;
                try { return Long.parseLong(w); } catch (NumberFormatException e) { return 0L; }
            }
            if (w.equals("true")) return Boolean.TRUE;
            if (w.equals("false")) return Boolean.FALSE;
            if (w.equals("null")) return null;
            try { return Double.parseDouble(w); } catch (NumberFormatException e) { return new Kw(w); }
        }

        static boolean isInt(String w) {
            if (w.isEmpty() || w.length() > 18) return false;
            for (int k = 0; k < w.length(); k++) {
                char ch = w.charAt(k);
                if (!(ch >= '0' && ch <= '9') && !(k == 0 && (ch == '-' || ch == '+') && w.length() > 1)) return false;
            }
            return true;
        }

        private PStr literal() {
            i++;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int depth = 1;
            while (true) {
                int c = peek();
                i++;
                if (c == '\\') {
                    int d = peek();
                    i++;
                    switch (d) {
                        case 'n': o.write(10); break;
                        case 'r': o.write(13); break;
                        case 't': o.write(9); break;
                        case 'b': o.write(8); break;
                        case 'f': o.write(12); break;
                        case '\r': if (i < b.length && b[i] == '\n') i++; break;
                        case '\n': break;
                        default:
                            if (d >= '0' && d <= '7') {
                                int v = d - '0';
                                for (int k = 0; k < 2 && i < b.length && b[i] >= '0' && b[i] <= '7'; k++) v = v * 8 + (b[i++] - '0');
                                o.write(v & 0xFF);
                            } else o.write(d);
                    }
                } else if (c == '(') {
                    depth++;
                    o.write(c);
                } else if (c == ')') {
                    if (--depth == 0) break;
                    o.write(c);
                } else o.write(c);
            }
            return new PStr(o.toByteArray());
        }
    }
}
