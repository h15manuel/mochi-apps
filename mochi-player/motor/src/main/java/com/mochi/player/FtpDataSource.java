package com.mochi.player;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** FTP en modo pasivo y binario, con REST para saltar dentro del archivo. ftp://usuario:clave@servidor/ruta */
final class FtpDataSource extends BaseDataSource {
    private Socket ctrl, data;
    private BufferedReader in;
    private OutputStream out;
    private InputStream stream;
    private Uri uri;
    private long remaining;
    private boolean opened;

    FtpDataSource() { super(true); }

    private String reply() throws IOException {
        String line = in.readLine();
        if (line == null) throw new IOException("FTP: el servidor cortó la conexión");
        if (line.length() > 3 && line.charAt(3) == '-') {
            String code = line.substring(0, 3);
            String l;
            do { l = in.readLine(); if (l == null) throw new IOException("FTP: respuesta incompleta"); } while (!(l.startsWith(code) && l.length() > 3 && l.charAt(3) == ' '));
            line = l;
        }
        return line;
    }

    private String cmd(String c) throws IOException {
        out.write((c + "\r\n").getBytes("UTF-8"));
        out.flush();
        return reply();
    }

    private static boolean hasNewline(String x) { return x != null && (x.indexOf('\r') >= 0 || x.indexOf('\n') >= 0 || x.indexOf('\0') >= 0); }

    private static void expect(String r, String... codes) throws IOException {
        for (String c : codes) if (r.startsWith(c)) return;
        throw new IOException("FTP: " + r);
    }

    @Override public long open(DataSpec s) throws IOException {
        uri = s.uri;
        transferInitializing(s);
        String host = uri.getHost();
        int port = uri.getPort() > 0 ? uri.getPort() : 21;
        String user = "anonymous", pass = "mochi@player";
        String ui = uri.getEncodedUserInfo();
        if (ui != null && !ui.isEmpty()) {
            int i = ui.indexOf(':');
            user = Uri.decode(i < 0 ? ui : ui.substring(0, i));
            pass = i < 0 ? "" : Uri.decode(ui.substring(i + 1));
        }
        String path = uri.getPath();
        if (host == null || path == null) throw new IOException("FTP: enlace incompleto");
        // Un salto de línea (%0D / %0A) en la ruta, el usuario o la clave colaría otro comando FTP
        if (hasNewline(path) || hasNewline(user) || hasNewline(pass)) throw new IOException("FTP: enlace no válido");
        ctrl = new Socket();
        ctrl.connect(new InetSocketAddress(host, port), 12000);
        ctrl.setSoTimeout(20000);
        in = new BufferedReader(new InputStreamReader(ctrl.getInputStream(), "UTF-8"));
        out = ctrl.getOutputStream();
        expect(reply(), "220");
        String r = cmd("USER " + user);
        if (r.startsWith("331")) r = cmd("PASS " + pass);
        expect(r, "230", "202");
        cmd("OPTS UTF8 ON");
        expect(cmd("TYPE I"), "200");
        long size = -1;
        r = cmd("SIZE " + path);
        if (r.startsWith("213")) { try { size = Long.parseLong(r.substring(4).trim()); } catch (Exception ignored) {} }
        r = cmd("PASV");
        expect(r, "227");
        Matcher m = Pattern.compile("(\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)").matcher(r);
        if (!m.find()) throw new IOException("FTP: " + r);
        int dport = Integer.parseInt(m.group(5)) * 256 + Integer.parseInt(m.group(6));
        data = new Socket();
        data.connect(new InetSocketAddress(host, dport), 12000);   // misma máquina del control (sirve detrás de NAT)
        data.setSoTimeout(20000);
        if (s.position > 0) expect(cmd("REST " + s.position), "350");
        expect(cmd("RETR " + path), "150", "125");
        stream = data.getInputStream();
        remaining = s.length != C.LENGTH_UNSET ? s.length : size >= 0 ? Math.max(0, size - s.position) : C.LENGTH_UNSET;
        opened = true;
        transferStarted(s);
        return remaining;
    }

    @Override public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (remaining == 0) return C.RESULT_END_OF_INPUT;
        int n = stream.read(b, off, remaining == C.LENGTH_UNSET ? len : (int) Math.min(len, remaining));
        if (n < 0) return C.RESULT_END_OF_INPUT;
        if (remaining != C.LENGTH_UNSET) remaining -= n;
        bytesTransferred(n);
        return n;
    }

    @Override public Uri getUri() { return uri; }

    @Override public void close() {
        try { if (data != null) data.close(); } catch (Exception ignored) {}
        try { if (ctrl != null) ctrl.close(); } catch (Exception ignored) {}
        data = null; ctrl = null; stream = null;
        if (opened) { opened = false; transferEnded(); }
    }
}
