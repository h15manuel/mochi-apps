import http.client, json, base64, os, ssl, time
H=os.environ["MOCHI_CONECTOR"]  # dirección de tu conector, sin https://
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def req(method, path, headers=None, body=None):
    c=http.client.HTTPSConnection(H, timeout=20, context=ssl.create_default_context())
    c.request(method, path, body=body, headers=headers or {})
    r=c.getresponse(); d=r.read(300); c.close(); return r.status, d
ws={"Upgrade":"websocket","Connection":"Upgrade","Sec-WebSocket-Key":b64(os.urandom(16))+"==","Sec-WebSocket-Version":"13"}
res=[]
def caso(nombre, esperado, st):
    ok = st in esperado
    res.append(ok); print(("BLOQUEADO" if ok else "FALLA").ljust(10), nombre, "->", st)
# nonce real
st, d = req("POST","/tele/v1/nonce"); nonce=json.loads(d)["nonce"] if st==200 else "x"
caso("nonce por GET", (405,), req("GET","/tele/v1/nonce")[0])
caso("tele sin nada", (401,), req("GET","/tele/v1", ws)[0])
fake={"v":1,"n":10**12,"tele":"tcl","nombre":"x","pub":b64(os.urandom(91)),"defecto":True,"apps_ok":[],"host":H,"desde":int(time.time())-60,"hasta":int(time.time())+3600}
bol=b64(json.dumps(fake).encode())
h=dict(ws); h.update({"X-Mochi-Boleto":bol,"X-Mochi-Firma-Mama":b64(os.urandom(64)),"X-Mochi-Nonce":nonce,"X-Mochi-Firma-Tele":b64(os.urandom(64))})
caso("boleto inventado + firmas falsas", (401,), req("GET","/tele/v1", h)[0])
h2=dict(h); h2["X-Mochi-Nonce"]="abc.%d.def"%int(time.time())
caso("nonce inventado", (401,), req("GET","/tele/v1", h2)[0])
h3=dict(h); h3["X-Mochi-Boleto"]="A"*5000
caso("boleto gigante", (401,431,400), req("GET","/tele/v1", h3)[0])
h4=dict(h); del h4["Upgrade"]
caso("sin WebSocket", (426,), req("GET","/tele/v1", h4)[0])
caso("celular sin clave", (401,), req("GET","/telefono", ws)[0])
caso("celular con clave falsa", (401,), req("GET","/telefono", dict(ws, Authorization="Bearer "+"x"*40))[0])
caso("MCP con clave falsa", (404,), req("POST","/mcp/"+"y"*40, {"content-type":"application/json"}, '{"jsonrpc":"2.0","id":1,"method":"tools/list"}')[0])
caso("ruta inventada", (404,), req("GET","/tele/v2")[0])
sts=[req("POST","/tele/v1/nonce")[0] for _ in range(40)]
caso("ráfaga de 40 nonces (tope por IP)", (429,), 429 if 429 in sts else sts[-1])
print("%d/%d bloqueados" % (sum(res), len(res)))
