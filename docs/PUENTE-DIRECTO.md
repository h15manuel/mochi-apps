# Mochi Puente directo a las teles

Acordado con Nacho el 20/12/2026. Etapas 1 (idea) y 2 (diseño) del `CLAUDE.md` general.
Toca Mochi Hija, Mochi TV (Mamá), el conector de Mochi Puente (Cloudflare) y el protocolo: leer también
`protocolo/CLAUDE.md` y `docs/NUCLEO-MOCHI-HIJA.md` (3.7).

## 1. Idea

Nacho le habla a Claude («prende la TCL», «pon South Park en Pluto en la TCL», «pon una de Ado en la TCL») y la tele
obedece, **en casa y fuera de casa**.

Hoy el camino es largo: Claude → Cloudflare → Mochi Puente (celular) → Mochi TV → Mochi Hija (Wi‑Fi o Telegram).
Si el celular está sin internet, ahorrando batería o con Mochi TV dormida, la tele no responde; por Telegram es lento.

**Decisiones de Nacho:**
- **Conexión directa:** cada Mochi Hija se conecta sola a Cloudflare. El celular no queda en el camino de las órdenes.
- **Mochi TV es la que manda (administrador con veto):** aunque Puente esté encendido y Claude tenga permiso, si
  Mochi TV dice «no», la tele no obedece. Mochi TV da y quita el permiso tele por tele.
- **Tele por defecto: la TCL** (para lo que se comparta desde el celular y cuando Claude no sabe a cuál).

## 2. Etapas

1. **Conexión directa y veto** (este documento, en detalle): encender, apagar, abrir app/canal/enlace, teclas,
   volumen, brillo, captura, estado, apps instaladas. Las mismas 12 herramientas de hoy, por el camino nuevo.
2. **Contenido:** Pluto TV (canales en vivo por nombre, p. ej. «South Park»), música con Mochy Music en la tele,
   búsquedas en Twitch y YouTube.
3. **«Enviar a la tele»** en el menú Compartir del celular (Mochi Puente), a la tele por defecto.
4. **Enlaces de redes sociales** (Facebook, Instagram, TikTok en vivo) en el reproductor HLS de la tele, cuando se
   pueda sacar el enlace directo del video. Lo más frágil: se avisa cuando no se puede.

Mientras tanto, el camino viejo (por el celular) sigue funcionando como respaldo.

## 3. Diseño de la etapa 1 (revisado con `architect` y `security-reviewer` de ECC, 20/12)

```
Claude ─MCP─▶ Cloudflare /mcp ──▶ DO Telefono (uno solo, sockets con etiquetas) ◀── Mochi Hija (la tele llama)
                                         ▲  etiqueta "tele:<id>"                     ◀── Mochi Puente (celular, "telefono")
Mochi TV (celular) ── firma boletos ──▶ Mochi Hija (por el canal de siempre) ──▶ los presenta al conectarse
```

### 3.1 Identidades y llaves (nada secreto en el repo ni en Cloudflare)
- **Llave de Mamá:** Mochi TV crea una vez un par **ECDSA P‑256 en el Android Keystore** (StrongBox si hay, si no
  TEE; **nunca** archivo). Su llave pública (SPKI, base64) va al conector como variable `MAMA_PUB`.
- **Llave de cada tele:** la Hija crea su par **ECDSA P‑256 en el Keystore** de la tele (sin respaldo en archivo; si el
  Keystore falla, Puente directo queda apagado y se avisa en el estado).
- **Boleto:** Mochi TV firma
  `{v:1, n, tele, nombre, pub, defecto, apps_ok:[...], host, desde, hasta}`.
  - `n`: contador que solo sube (la Hija y Cloudflare guardan el mayor visto y rechazan los menores: no se puede
    reusar un boleto viejo).
  - **Solo comandos, nada visual** (decisión de Nacho, 20/12): Puente es para un agente de IA o comandos, no para
    «manejar la pantalla». Por el camino directo **no hay teclas ni captura**: solo estado, abrir app de `apps_ok`,
    abrir enlace/contenido, volumen, brillo, encender/apagar, modo automático. Sin niveles.
  - `host`: el conector al que vale (un boleto no sirve para otro servidor).
  - Dura **48 h**. La Hija informa en su pulso `puente={hasta, conectada, n}`; Mochi TV vuelve a firmar cuando
    quedan < 36 h (en la práctica cada 6–12 h).
- **Firmas:** Android entrega DER; se convierte a P1363 (64 bytes r‖s) antes de enviarlo, porque WebCrypto pide
  P1363. Se firma el texto base64 exacto del boleto (no un JSON rearmado).
- **Si se pierde el celular:** Mamá nueva → `MAMA_PUB` nueva y `n_min` en Cloudflare → todo boleto viejo muere.

### 3.2 La conexión (`/tele/v1`)
1. `POST /tele/v1/nonce` → nonce de 32 bytes firmado con HMAC (sin estado, sin despertar ningún DO), vale 30 s.
   Tope de ritmo por IP.
2. La Hija abre `wss://<conector>/tele/v1` con encabezados `X-Mochi-Boleto`, `X-Mochi-Firma-Mama`,
   `X-Mochi-Nonce`, `X-Mochi-Firma-Tele` = firma de `nonce|tele|host|"mochi-puente-tele-v1"`.
3. El Worker revisa **antes** de tocar el DO: formato del id (`[a-z0-9-]{1,32}`), HMAC y hora del nonce, firma de
   Mamá, boleto vigente (hora del servidor), `n ≥ n_min`, firma de la tele. Falla → 401 sin detalle.
4. Pasa al DO `Telefono` con `acceptWebSocket(ws, ["tele", "tele:"+id])` y `serializeAttachment({id, hasta, n,
   apps_ok, defecto})` (≤ 2 KB). Una conexión por tele: la nueva cierra la vieja de esa misma etiqueta.
   `alarm()` a la hora `hasta`: cierra los sockets vencidos.
5. Ping de texto de la Hija cada 60–120 s (con variación al azar); `setWebSocketAutoResponse` contesta sin
   despertar el DO.
6. Antes de conectar, la Hija revisa el buzón (por si hay revocación). Reintentos: 5 s, 10 s, 30 s, 1 min, 5 min
   tope, con variación al azar.
7. **WebSocket mínimo compartido:** se saca `WsMin.java` del de EventSub y se arregla: largos de 16 y 64 bits,
   revisar `Sec-WebSocket-Accept`, máscara en cada envío, tope de 2 MB por mensaje.

### 3.3 Las órdenes
- Claude usa las mismas herramientas. `tele.js` tiene dos caminos con la misma forma: **directo** (socket
  `tele:<id>`) o **celular** (como hoy). Sin nombre: la tele con `defecto:true` (solo una puede serlo). Nunca adivina.
- Orden: `{t:"cmd", id, seq, cmd, args, hasta}`; respuesta `{t:"res", id, ok, data|error}`. `seq` sube siempre;
  la Hija descarta repetidas.
- **En la Hija, el origen no viaja en el JSON:** `Core.action(cmd, args, Origen.PUENTE)` es un parámetro Java.
  Todo lo que no sea Mamá entra filtrado por defecto (arreglo H1: hoy un `_via` en el JSON se puede omitir).
- Lista cerrada nueva `Core.PUENTE_DIRECTO_OK`: `state, open, open_kick, open_url, open_app, apps, search, tv_on,
  tv_off, tv_volume, media_volume, brightness, toggle(auto), resume_auto`. **Sin `key` ni `shot`.** `toggle` solo con
  `what=="auto"`.
- `open_app`: **solo** paquetes de `apps_ok` (lista blanca que pone Nacho en Mochi TV). `open_url`: solo https,
  máx. 2048 caracteres, sin usuario/clave en la URL, se normaliza antes.
- **Pantalla sensible:** si la app en primer plano es Play Store, instalador, ajustes, permisos, systemui o el
  diálogo de ADB, se rechaza `open_*` (no se tapa ni se interrumpe un diálogo de seguridad).
- Topes: 30 órdenes/min en total, 5 búsquedas/min.
- `apps_ok` de la TCL: Twitch, Pluto TV, SmartTube, Mochi Player, Mochy Music (Mochi Home va en la TV‑Box,
  `com.casita.box`; no está en la TCL). Por tele, lo edita Nacho en Mochi TV.
- Registro: en la Hija se anota origen, comando y resultado; **nunca** argumentos, boletos ni enlaces. Los rechazos
  se ven en Mochi TV.

### 3.4 El veto de Mochi TV (lo central)
Un solo interruptor por tele, **`claude`**, que solo Mamá cambia (orden firmada del buzón). Vale para los **dos**
caminos: directo y por el celular (la revisión encontró que el camino del celular se saltaba el veto).
- `Core.action` lo revisa para todo lo que venga de Puente, venga por donde venga.
- `PuenteProvider` de Mochi TV también lo revisa tele por tele.
- La Hija obedece a Puente solo si: `claude=true`, boleto vigente con `n ≥ n_max` y sin revocación.

Cuando Nacho apaga «Claude» para una tele:
- Mamá manda `claude=false` + revocación → la Hija corta al tiro y borra el boleto.
- Si la tele está sin internet: Mamá deja de renovar → el boleto muere en ≤ 48 h, y Mamá puede subir `n_min` en
  Cloudflare para matarlo antes.
- En Mochi TV: «Claude puede manejar esta tele» (por tele), «Apps permitidas»,
  «Tele por defecto», y estado («Conectada directo» / «Sin conexión» / «Sin permiso»).

### 3.5 Qué cambia en cada pieza (orden de trabajo)
| # | Pieza | Cambios |
|---|---|---|
| 1 | **Conector 1.2** | `/tele/v1/nonce` y `/tele/v1` con revisión previa; DO `Telefono` con etiquetas (`fetch` y `ejecutar` dejan de usar «todos los sockets» y filtran por etiqueta); `alarm`; `tele.js` con dos caminos; `MAMA_PUB`, `NONCE_KEY` (secreto), `n_min`. `new_sqlite_classes`, sin `setInterval`. |
| 2 | **Mochi Hija 3.5** | `WsMin.java`, `PuenteDirecto.java`, `Origen` en `Core.action`, veto `claude`, lista `PUENTE_DIRECTO_OK`, `apps_ok`, pantalla sensible, topes, `seq`. Órdenes nuevas (solo Mamá): `puente_pub`, `puente_boleto`, `puente_off`. Pulso con `puente`. Protocolo 16. |
| 3 | **Mochi TV 5.5** | Llave de Mamá, firma y renovación por pulso, interruptor `claude`, apps permitidas, tele por defecto, veto en `PuenteProvider`, ver `MAMA_PUB`. |
| – | **Mochi Puente (app)** | Sin cambios en la etapa 1. |

### 3.6 Riesgos y respuestas
- **Roban la cuenta de Cloudflare:** pueden cambiar el conector y mandar órdenes a teles conectadas. Queda acotado
  por la lista sin teclas ni captura, `apps_ok`, la pantalla sensible y los topes de la Hija. No pueden dar permisos nuevos (no tienen la
  llave de Mamá). **Recomendado: 2FA en la cuenta de Cloudflare.**
- **Roban la llave de Mamá:** no se puede sacar del Keystore. Celular perdido → llave nueva + `n_min`.
- **Reenvío de conexión u orden grabada:** nonce de un uso con HMAC y hora; `n` y `seq` solo suben.
- **Claude pide algo fuera de lista o en pantalla sensible:** la Hija lo rechaza y Mochi TV lo muestra.
- **Tele sin internet:** «La TCL no está conectada» y prueba el camino del celular (que también respeta el veto).
- **Ataque de cantidad al conector:** revisión sin estado antes del DO + tope por IP.

### 3.7 Pruebas (etapas 5 y 6)
- **Primero, prueba de riesgo:** ¿la conexión de la Hija sobrevive al standby de la TCL? Decide si `encender_tele`
  puede ir por el camino directo (si no, encender sigue por el celular/CEC).
- TCL: conectar, 12 herramientas, apagar el permiso en Mochi TV (corta al tiro), boleto vencido, reinicio, Wi‑Fi
  cortado y vuelto, camino del celular con veto apagado (debe negar).
- Prueba de atacante 3: sin boleto, boleto de otra tele, boleto vencido, `n` viejo, firma de tele falsa, nonce
  repetido, orden fuera de lista (`key`, `shot`), app fuera de `apps_ok`, abrir sobre pantalla sensible, ráfaga, `_via` falso en JSON,
  mensaje gigante. Todo debe fallar.
- Revisión `security-reviewer` + `code-reviewer` de ECC antes de instalar.

## 4. Resultados (20/12/2026)

Versiones: Conector 1.2.0, Mochi Hija 3.5.0 (TCL «Pieza» y TV-Box), Mochi TV 5.5. Revisión `security-reviewer` de ECC
del conector y de la Hija: sin críticos; altos y medios corregidos antes de instalar.

- ✅ La TCL se conecta sola con el boleto que firmó Mochi TV (`[PUENTE] Conectada directo`).
- ✅ `teles` muestra «conectada directo (por defecto)»; `estado_tele` sin nombre va a la por defecto, sin el celular.
- ✅ App fuera de `apps_ok` (Play Store): rechazada en el conector, la tele no hace nada.
- ✅ **Veto:** apagar «Claude puede manejar esta tele» → la Hija corta al tiro; por el celular también se niega
  («Mochi TV no deja que Claude maneje Pieza»). La TV-Box sigue normal.
  - Falla encontrada y arreglada: el DO seguía listando la tele como conectada después de que ella cerró. Ahora una
    tele sin ping en 150 s se da por desconectada (`viva()` con `getWebSocketAutoResponseTimestamp`).
- ✅ El camino viejo por el celular (Mochy Music, Mochi Tube, Mochi TV) sigue igual.
- **Prueba de atacante 3** (`pruebas/atacante/conector.py`, desde fuera): 10/11 bloqueados (nonce por GET, sin
  boleto, boleto inventado con firmas falsas, nonce inventado, boleto gigante, sin WebSocket, celular sin clave o con
  clave falsa, MCP con clave falsa, ruta inventada).
  - ⚠️ El tope por IP (`[[ratelimits]]`) no frenó 40 pedidos seguidos de nonce. Riesgo bajo: el nonce no toca el
    DO ni da acceso a nada; la entrada de una tele igual exige las dos firmas. Pendiente revisar el binding.
- **Standby de la TCL (10 min):** la conexión directa **no sobrevive**: Android duerme la CPU, la Hija deja de hacer ping y
  el conector la da por desconectada. La tarjeta Wi‑Fi sigue respondiendo ping.
  - **Wake-on-LAN funciona:** el paquete mágico a `48:9e:9d:f5:3a:dc` (broadcast, puertos 9/7) despierta la CPU unos
    segundos (ADB responde) y luego se vuelve a dormir. WoL + una orden en esos segundos (WAKEUP) prende la TCL.
  - Por eso `encender_tele` con la TCL dormida falla hoy por los dos caminos. Próximo paso (Hija 3.6 / Mochi TV 5.6):
    en casa, Mochi TV manda WoL y enseguida `tv_on` por Wi‑Fi; fuera de casa, probar que la Hija mantenga la conexión
    en standby (wakelock parcial mientras haya permiso) o que otro aparato despierto de la casa mande el WoL.
- **Hija 3.5.1:** `apagar_tele`/`encender_tele` en la propia tele (TCL, `ro.hdmi.device_type=0`) usan SLEEP/WAKEUP;
  antes `apagar_tele` decía «Apagando…» y no hacía nada. Probado: la TCL se apaga.
