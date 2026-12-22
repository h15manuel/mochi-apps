"""Teles de mentira para probar Mochi TV en el emulador: mismo protocolo que Mochi Hija por Wi-Fi (firma HMAC + sobre AES-GCM).
Uso: tele_falsa.py puerto:clave:proto [...]"""
import base64, hashlib, hmac, json, os, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

def tele(puerto, clave, proto):
    gcm = AESGCM(hashlib.sha256(("mochi-buzon-v1|" + clave).encode()).digest())
    class H(BaseHTTPRequestHandler):
        def sale(self, code, b):
            self.send_response(code); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
        def do_GET(self): self.sale(200, b"ok")
        def do_POST(self):
            cmd = self.path.rsplit("/", 1)[1]; h = self.headers; i, ts = h["X-Tele-Id"], h["X-Tele-Ts"]
            b = self.rfile.read(int(h.get("Content-Length", 0)))
            if not hmac.compare_digest(hmac.new(clave.encode(), f"{i}\n{ts}\n{cmd}\n".encode() + b, "sha256").hexdigest(), h["X-Tele-Sig"]):
                return self.sale(403, b'{"error":"firma"}')
            sello = h.get("X-Tele-Enc") == "g1"
            if sello:
                x = base64.b64decode(b[3:]); b = gcm.decrypt(x[:12], x[12:], f"lan-orden|{i}|{cmd}".encode())
            a = json.loads(b); print(puerto, cmd, a if cmd != "twitch_session" else "(sesión)", flush=True)
            r = {"message": "Listo"}
            if cmd == "state":
                r = {"proto": proto, "version": "hija 3.11.0" if proto > 20 else "hija 3.10.0", "now": {}, "auto": {"enabled": True}, "alarm": {}, "channels": [], "captures": True}
            if cmd == "open_url":
                time.sleep(4); u = a["url"]
                if "falla" in u: return self.sale(400, json.dumps({"error": "Para ver ese enlace falta Mochi Player en esta tele"}).encode())
                r = {"message": "▶️ Abriendo en " + ("SmartTube" if "youtu" in u else "Mochi Player") + "…", "app": "com.mochi.player"}
            o = json.dumps(r).encode()
            if sello:
                n = os.urandom(12); o = n + gcm.encrypt(n, o, f"lan|{i}|{cmd}".encode())
            self.sale(200, o)
        def log_message(self, *a): pass
    ThreadingHTTPServer(("0.0.0.0", puerto), H).serve_forever()

for x in sys.argv[1:]:
    p, k, v = x.split(":"); threading.Thread(target=tele, args=(int(p), k, int(v))).start()
