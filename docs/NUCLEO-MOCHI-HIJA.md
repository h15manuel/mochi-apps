# Núcleo de Mochi Hija: la Hija hace sola lo que hoy hace Shizuku

Plan acordado con Nacho el 20/12/2026. Etapas 1 (idea) y 2 (diseño) del `CLAUDE.md` general.
Antes de tocar código, leer también `protocolo/CLAUDE.md`: el cambio toca Mochi Hija **y** Mochi TV (Mamá).

## 0. Estado al 20/12/2026

- **Tarde del 20/12 (TV-Box, pedido de Nacho):**
  - Hija desinstalada y reinstalada **desde cero** (3.4.1): arrancó sola, pidió la autorización ADB (la propia pantalla
    de la Hija tapa ese aviso si se abre encima: hay que volver atrás), y con la llave se dio sola WRITE_SECURE_SETTINGS,
    accesibilidad (sin tocar Monet ni Mochi Home Box) y batería. El núcleo viejo murió solo al desinstalar.
  - Reinicio: la Hija vuelve sola al encender, núcleo a los ~67 s, en primer plano.
  - **Hija 3.4.2:** si el núcleo se cae, vuelve en **2 s** (antes 115 s). Instalada en TCL y TV-Box.
  - **Shizuku desinstalado de la TV-Box** (adelanto de la fase 3, pedido de Nacho). La TCL nunca lo tuvo.
    Pendiente la limpieza de llaves ADB (la de «shizuku», la de la Hija 3.3 y dos «@localhost» viejas): exige revocar
    todas y volver a autorizar la Hija y el teléfono. `adb_allowed_connection_time=0` (puesto por Shizuku) se deja:
    sin él la llave de la Hija vencería si la tele pasa más de 7 días sin reiniciar.
  - Prueba de atacante 2 (rutas corregidas, `NO_APLICA` donde no se puede ejercer): **TCL y TV-Box, 9 BLOQUEADOS y
    1 NO_APLICA** (Puente: Mochi TV no está en las teles).
  - Mochi TV 5.4 en el A55: el bot de Mochi TV ya se puede poner desde Ajustes → Vincular.
- **Hija 3.3 (build b87)** con núcleo propio corriendo en:
  - **TCL** (192.168.1.8, Android 11): lanzado por ADB fijo en 5555.
  - **TV-Box** (Android 14): lanzado por ADB fijo en 5555.
- **Autoconcesión de permisos** por la Hija: `WRITE_SECURE_SETTINGS`, `deviceidle`, `standby` y `appops`, incluido un
  barrido genérico de `AUTO_START`, `BOOT` y `RUN_*`.
- **Si Android mata la Hija, el núcleo la vuelve a abrir.**
- **Arranque en primer plano:** el núcleo pide `am start-foreground-service` para `HijaService`. El servicio solo
  queda exportado con `DUMP`.
- **TCL, `start_foreground` bloqueado (`TclAppBoot`, `default_forbid`) y la Hija congelada (`FreezeManager`): causa
  encontrada y arreglo en la Hija 3.4.** Las dos cosas se saltan si el paquete está en `enabled_accessibility_services`
  (código de `tcl-service.jar`; la lista blanca normal viene de la nube de TCL). La Hija trae un servicio de accesibilidad
  vacío (`Acceso`) y se activa sola. **✅ Probado con reinicio (Hija 3.4 b88, 20/12/2026):** tras encender, la Hija
  vuelve sola, el núcleo se lanza solo y a los 8 min sigue en primer plano y sin congelar; ningún `default_forbid`.
- **Las IP de las teles cambian** (DHCP): el 20/12/2026 la TCL pasó de 192.168.1.8 a 192.168.1.5. Pendiente: que Mochi TV
  no dependa de la IP guardada (`cfg_lan`) y la vuelva a encontrar sola. Las IP de esta tabla son solo de referencia.
- **Pruebas:** se hacen en la TCL y la TV-Box. El Chromecast queda para la **prueba final**: se formatea y se prueba
  instalar la Hija desde cero (la meta: instalar y usar, nada más).
- **Prueba de atacante** (`pruebas/atacante`, workflow `prueba-atacante.yml`), corrida en la TV-Box: **10 de 10
  intentos BLOQUEADOS.** Probados: core falso por provider, búsqueda en `ServiceManager`, claves de `SetupReceiver`,
  orden Wi-Fi sin firma (401), Puente falso y permisos `INTERACT_ACROSS_USERS_FULL`, `DUMP` y `PUENTE` (denegados).
- **Wi-Fi:** una orden sin firma o con firma falsa da 401 en las dos teles.
- **Módulo de Puente:**
  - Mochi TV tiene `PuenteProvider`, protegido con permiso de firma y solo para el paquete `com.mochi.puente`.
  - Lista cerrada de acciones en Mamá y en la Hija.
  - `open_app` no puede abrir ajustes, instalador, Shizuku ni Mochi.
  - Worker `tele.js` con 12 herramientas.
- **Vinculación sin pantalla:** Mochi TV 5.3 puede vincular una tele por ADB sin interfaz (`SetupReceiver`,
  `VINCULAR`); solo pide el código de 6 dígitos.

## 1. Idea

**Problema de Nacho:** cada tele nueva obliga a instalar Shizuku, darle permiso, configurarlo y cuidar que arranque.
Mucho tanteo.

**Meta:** en una tele nueva solo se hace esto:
1. Instalar Mochi Hija.
2. Darle el permiso de ADB **una sola vez** (aviso «¿Permitir la depuración?» o código de vinculación).
3. Poner el token del bot de Telegram y el código de vinculación de Mochi TV.

Nada más. Sin Shizuku. La Hija tiene que seguir haciendo **todo** lo que hace hoy con Shizuku.

**Prioridad 1, seguridad:** solo Mochi Hija puede usar los permisos de ADB. Ninguna otra app (ni el proceso `:web`
de la misma Hija) puede usarlos, imitarla ni robarle la llave. Esta tele también la va a manejar Claude a través de
Mochi Puente, así que nada de lo que entra por la red se ejecuta como orden libre.

## 2. Qué hace Shizuku de verdad (verificado en los aparatos)

Shizuku **no** crea un puerto falso. Usa ADB una vez por encendido para lanzar un proceso propio, `shizuku_server`, que
corre como el usuario `shell` (los mismos permisos que ADB). Las apps le piden cosas a ese proceso. Después apaga la
depuración inalámbrica y el proceso sigue vivo hasta el próximo reinicio.

| Aparato | Android | Lo que se vio (20/12/2026) |
|---|---|---|
| TV-Box MundoGoTV (192.168.1.15) | 14, 32 bits, 2 GB | **El 5555 viene del arranque, no de Shizuku:** `adbd` arrancó con el sistema (23:06:31, junto a `zygote`), con `service.adb.tcp.port=5555` ya puesto, y nunca se reinició; `shizuku_server` recién apareció 57 s después. Shizuku corre como `shell` desde `/system/bin/app_process32` y entra por ADB normal con su llave RSA «shizuku». Lo que sí escribió Shizuku (historial de ajustes): `adb_wifi_enabled=0`, `adb_enabled=1` y `adb_allowed_connection_time=0` (las autorizaciones nunca vencen). La Hija instalada es la vieja `com.casita.hija` 2.26. |
| TCL (192.168.1.8) | 11, 32 bits | ADB en 5555 desde el arranque (lleva 4 días encendida, `adbd` nació con el sistema) y **sin Shizuku instalado**. Mochi Hija 3.2.1 (rama `hija-llave-adb-fijo`) ya maneja la tele sin Shizuku por ADB a `127.0.0.1:5555`: «Llave: ADB fijo (puerto 5555) ✓». |
| Chromecast (192.168.1.5) | 14 | Sin 5555. Depuración USB prendida, inalámbrica apagada por Shizuku. **Se deja para después.** |

Conclusión (corregida el 20/12/2026 con evidencia de los aparatos): **la TCL y la TV-Box tienen el ADB en el 5555
desde el arranque, sin depender de Shizuku.** Una app normal no puede haber abierto un puerto que ya estaba abierto
cuando ella arrancó. Por eso, en estas dos teles, **la Hija solo necesita lanzar su proceso con permisos usando el
ADB que ya está** (lo que `AdbLocal` ya hace en la TCL). La vinculación con código (TLS + SPAKE2) queda para el
Chromecast (sin 5555) y como respaldo si alguna tele pierde el puerto fijo.
(Una versión anterior de este plan suponía que Shizuku abría el 5555; era una hipótesis y los datos la descartan.)

## 3. Diseño

### 3.1 El núcleo (`mochi_nucleo`)
- Un proceso que la Hija lanza **desde su propio APK** con permisos de `shell`, como `shizuku_server`:
  `CLASSPATH=<apk> setsid app_process /system/bin --nice-name=mochi_nucleo com.mochi.twitch.tele.Nucleo --uid=<uid> --v=<versionCode>`.
- Vive hasta el próximo reinicio. Sobrevive a que la Hija se cierre, se fuerce a detener o se actualice.
  **Muere si se reinicia adbd** (`tcpip`, `usb`, apagar la depuración USB): mientras el núcleo viva, nunca se hace eso.
  Apagar `adb_wifi_enabled` sí se puede.
- **Actualizar la Hija no necesita ADB:** el núcleo instala el APK nuevo, la Hija nueva le pide `UPGRADE`, el núcleo viejo
  lanza al nuevo y recién cuando el nuevo responde se apaga. La tele nunca queda sin llave.
- Termina solo si la Hija se desinstala o se reinstala (cambia el uid) o si se lo pide la Hija (`EXIT`).
- No escribe registros de órdenes. Solo usa `android.util.Log` con la etiqueta `mochi-nucleo`, sin órdenes ni claves.
- Límites pensados para teles de 32 bits: pocos procesos a la vez, búferes chicos, sin juntar salidas grandes en memoria.

### 3.2 Cómo hablan la Hija y el núcleo: Binder, como Shizuku
- La Hija declara un `NucleoProvider` que solo el uid `shell` (2000) o `root` puede llamar. El núcleo lo llama al
  arrancar y le entrega su Binder. Cada lado vigila al otro (`linkToDeath`): si el núcleo muere, la Hija se entera al
  instante y lo relanza.
- Operaciones: `HELLO` (versión, uid, pid), `EXEC` (orden con stdin/stdout por tuberías, código de salida, matar con
  `KILL`), `UPGRADE`, `EXIT`.
- Del lado de la Hija, `Shell.java` cambia una línea: el núcleo pasa a ser el primer camino (núcleo → Shizuku → ADB local).
  `Touchpad` y `Teclas` usan `Shell.newProcess(...)`. De paso se arregla el touchpad de la TCL, que hoy llama a Shizuku
  directo (`Touchpad.java:149-151`).
- Semántica igual a la de hoy: stderr descartado, stdin cerrado si no hay entrada, salida binaria tal cual (capturas),
  códigos 124 (tiempo agotado) y 255 (sin llave).
- Por verificar en P3: si SELinux dejara a una app conectarse a un socket local de `shell`, sería una alternativa más
  simple; se asume que no (por eso Shizuku usa Binder).

### 3.3 Seguridad del núcleo (lo central)
1. **Solo Mochi Hija:** cada `EXEC` exige `getCallingUid()` = uid de la Hija (no se puede falsificar) **y** que el proceso
   que llama sea `com.mochi.twitch.tele` (no `:web`, el navegador de Twitch, que tiene el mismo uid).
2. **Nadie más lo puede pedir:** el provider solo responde al uid `shell`/`root`. Otra app no recibe el Binder.
3. **Sin red:** el núcleo no abre puertos. Se revisa con `ss -ltn` en cada prueba.
4. **Llave ADB de la Hija:** se crea en la tele y vive cifrada en `Vault` (`adb_local_key`). Nunca sale de la tele, ni
   en registros, avisos, Telegram ni copias de ajustes.
5. **Sin órdenes libres:** nada que llegue de Mamá, Telegram o Mochi Puente se ejecuta como shell libre; solo acciones
   con argumentos validados. Esta regla se agrega a `protocolo/CLAUDE.md`.
6. **Revisión diaria de llaves autorizadas:** como Shizuku dejó `adb_allowed_connection_time=0` (las autorizaciones nunca
   vencen), el núcleo revisa una vez al día qué llaves tiene autorizadas adbd y la Hija avisa a Mamá si aparece una
   desconocida (`need=llave_extra`). No se cambia ese ajuste: con el vencimiento de 7 días la Hija perdería su permiso.
7. **Limpieza al final:** en cada tele, Opciones de desarrollador → «Revocar autorizaciones de depuración» (borra la
   llave «shizuku» y la de computadores viejos) y se vuelve a autorizar solo la Hija.
8. **Puerto 5555 abierto (riesgo aceptado, anotado):** en la TCL y la TV-Box el ADB queda abierto a la red local hasta el
   reinicio. Lo protege la autorización RSA, pero cualquiera en la red puede hacer aparecer el aviso. Cerrarlo reinicia
   adbd y mata el núcleo. La Hija **no** copia el truco de abrir `tcpip 5555` (queda como ajuste por tele `adb_tcp`,
   apagado por defecto).

### 3.4 Cómo se lanza el núcleo en cada encendido (se elige solo)
0. **¿Ya hay núcleo vivo?** No se hace nada.
1. **Atajo por puerto fijo:** si hay ADB normal en `127.0.0.1` (`adb_port`, `service.adb.tcp.port`,
   `persist.adb.tcp.port`, 5555), entra con la llave de la Hija (`AdbLocal`, ya probado en la TCL), lanza el núcleo y
   **cierra la conexión**. Si el núcleo no aparece, sigue como la 3.2.1 (ADB local para cada orden).
2. **Depuración inalámbrica con TLS** (Android 11+, lo que hace Shizuku):
   1. `adb_wifi_enabled=1` con `WRITE_SECURE_SETTINGS`.
   2. Busca el puerto (propiedad `service.adb.tls.port` o NSD `_adb-tls-connect._tcp`, solo con la IP propia).
   3. Conecta por TLS 1.3 con el certificado de la Hija (armado en DER con su misma llave RSA).
   4. Lanza el núcleo, espera su Binder (máx. 15 s) y vuelve a `adb_wifi_enabled=0`.
   La puerta inalámbrica queda abierta unos 10–20 s por encendido.
   Si adbd dice que la llave no está autorizada: `need=pairing` y Mamá pide el código.
3. **Shizuku**, solo mientras dure la transición: si responde, lanza el núcleo con él.

Reintentos: 0 s, 30 s, 2, 4, 8 min y después cada 15 min, y al instante si el núcleo muere.

### 3.5 La vinculación con código (una sola vez por tele)
- Protocolo de AOSP: TLS 1.3 al puerto de vinculación, material exportado de la conexión, SPAKE2 sobre Ed25519
  (compatible con BoringSSL), HKDF + AES-128-GCM, y se le entrega a adbd la llave pública de la Hija.
- **Corrección (20/12/2026):** antes se decía «sin librerías nuevas». Falso: `bcprov` no trae TLS. Hacen falta
  `bctls` y `bcutil` 1.78.1, fijadas por SHA-256. SPAKE2 sigue escrito a mano (unas 250 líneas, con `BigInteger`).
  Se prueba contra vectores generados con BoringSSL en GitHub Actions (`pruebas/spake2`).
- Detalle de los pasos en la sección 3.8.
- **El código se escribe en Mochi TV**, no en la tele: si la Hija se pone delante, la pantalla del código se cierra y la
  vinculación se corta. La interfaz de la Hija sigue mínima.
- Orden nueva `adb_pair`: **solo por Wi-Fi** (por Telegram se rechaza), cifrada como `twitch_session`
  (clave SHA-256(`"mochi-adb-pair-v1|"` + `mailbox_key`), dato asociado `"adbpair|"` + id). El código nunca se registra.
  Por eso primero se vincula la tele con Mochi TV y después se le pasa el código de ADB.

### 3.6 Cambios en Mochi TV (Mamá)
- Muestra la llave de cada tele: «Núcleo · ADB fijo / TLS / Shizuku» y qué falta (`need`).
- Interruptor por tele «Llave propia (núcleo)» mientras dure la transición.
- Hoja «Activar la llave» con los pasos (Opciones de desarrollador → Depuración inalámbrica → Vincular con código) y el
  campo para el código.
- Avisos nuevos: llave caída según el caso, falta vincular, llave desconocida autorizada.

### 3.7 Quién le puede dar órdenes a la Hija: Mochi TV y Mochi Puente, nadie más
Regla de Nacho (20/12/2026, también en el `CLAUDE.md` general, sección 8): toda app Mochi se maneja con Claude a través
de Mochi Puente. La Hija acepta órdenes **solo** de dos emisores:

| Emisor | Cómo se autentica | Qué puede pedir |
|---|---|---|
| **Mochi TV (Mamá)** | Como hoy: vinculación J-PAKE y `mailbox_key` (Wi-Fi firmado con HMAC, Telegram firmado). | Todo lo del protocolo. Es la dueña: vincula, cambia claves, instala APK, `adb_pair`. |
| **Módulo de Mochi Puente** | Identidad propia: Mamá la autoriza para cada tele (como agregar un dispositivo), con su propia clave guardada cifrada en la Hija y en Puente. Se puede revocar desde Mamá sin tocar la vinculación de Mamá. | Solo una lista cerrada de acciones de uso diario: abrir una app o un canal, poner música o un video (Mochy, Mochi Tube, YouTube…), teclas del control, volumen, prender/apagar, captura y estado. **Nunca:** vincular, cambiar claves, instalar o desinstalar APK, `adb_pair`, ajustes de la llave ni nada del núcleo. |

- Cualquier otra cosa (otra app de la tele, otro aparato de la red, alguien con el bot) se rechaza y se anota en el registro.
- Ninguna de las dos llega como shell libre: la Hija traduce cada acción a una orden fija con argumentos validados
  (paquetes con `Apps.checkPkg`, números con rango, enlaces con lista blanca), y recién eso pasa al núcleo.
- Cada orden de Puente queda en el registro de la Hija con su origen («Puente»), y Mamá puede ver las últimas.
- **Decidido con Nacho (20/12/2026): las órdenes escritas a mano en el bot de Telegram no se usan.** Nacho maneja todo
  desde Mochi TV; Telegram es solo uno de los canales por donde Mamá le habla a la Hija (junto con el Wi-Fi), y las
  órdenes viajan firmadas. Por eso, en la Fase 1:
  - `Bot.java` deja de ejecutar órdenes escritas por una persona (`/apagar`, `/encender`, `/adb`, `/llave`, `/twitch_agregar`,
    `/auto`, etc.; hoy son unas 25). Si alguien escribe en el chat, la Hija no hace nada: como mucho responde que
    ahora todo se maneja desde Mochi TV.
  - Se mantiene solo lo que usa Mamá: los mensajes firmados y cifrados (órdenes, estado, capturas, avisos).
  - Así, quien consiga el token del bot o entre al chat ya no puede manejar la tele a mano. El único camino son los
    mensajes firmados con la `mailbox_key`, que solo tienen Mamá y, con su clave propia, el módulo de Puente.
  - Si algún día hace falta una consulta a mano (`/estado`), se agrega aparte y de solo lectura.

### 3.8 Plan de la fase 1b (Chromecast: lanzador propio, TLS + SPAKE2)
Corrección: las librerías son `bctls` y `bcutil` 1.78.1 (fijadas por SHA-256); `bcprov` no trae TLS.

Pasos:
1. **Vinculación (una vez):**
   - Busca el servicio NSD `_adb-tls-pairing._tcp`.
   - TLS 1.3 con el certificado RSA de la Hija.
   - Material exportado (EKM) con etiqueta `"adb-label"`, 64 bytes.
   - Contraseña = código ASCII + EKM.
   - Paquetes `[versión=1][tipo][largo, big-endian]`.
   - SPAKE2 con los nombres `"adb pair client\0"` y `"adb pair server\0"`.
   - HKDF-SHA256 con info `"adb pairing_auth aes-128-gcm key"` (16 bytes).
   - AES-128-GCM con nonces de contador.
   - Se envía `PeerInfo` de 8192 bytes, tipo 0, con la llave RSA.
2. **Conexión en cada encendido:**
   - `adb_wifi_enabled=1`.
   - Busca `_adb-tls-connect._tcp`, solo en la IP propia.
   - `CNXN` → `STLS` → TLS 1.3 → `CNXN`.
   - Ejecuta `app_process`, espera el Binder hasta 15 s y al final pone `adb_wifi_enabled=0`.
   - Se reconecta cada 3 días para no vencer el `adb_allowed_connection_time` de 7 días.

Archivos (unas 1000 líneas, +150 a 350 KB de dex):
- `AdbTls` (~220), `AdbPair` (~200), `Spake2` (~250, escrito a mano; interoperabilidad en CI contra BoringSSL en
  `pruebas/spake2`), `Der` (~50), `AdbMdns` (~90).
- Cambios en `AdbLocal`, `NucleoLauncher` y `Lan`; hoja «Activar la llave» en Mamá.

Riesgos y mitigaciones:
- La orden `adb_pair` solo llega cifrada por Wi-Fi; expira a los 2 min; máximo 1 intento por minuto; el código nunca se registra.
- La llave queda solo en `Vault`. La Hija siempre es cliente.
- La revisión diaria de llaves debe incluir las llaves vinculadas por Wi-Fi.

## 4. Fases (ninguna tele queda sin control)

Estado: **Fase 1 en curso** (Hija 3.3 b87 y Mamá 5.3 probados en TCL y TV-Box; Hija 3.4 arregla el `start_foreground` de la TCL, probada con reinicio).
Fase 0 en curso (P1 a P4 hechas, P5 y P6 pendientes). Ninguna fase está cerrada todavía.

| Fase | Versión | Qué llega | Dónde se prueba |
|---|---|---|---|
| 0 | — | Pruebas en los aparatos (sección 6). Migrar la TV-Box de `com.casita.hija` 2.26 a `com.mochi.twitch.tele`. | TV-Box, TCL |
| 1 | Hija 3.3 + Mamá 5.3, protocolo 15 | Núcleo, Binder, lanzamiento por puerto fijo (TCL y TV-Box) y por Shizuku (respaldo), estado `llave`, pantallas de Mamá, bot sin órdenes escritas, módulo de Puente. Núcleo **apagado por defecto** (`set nucleo`). Shizuku sigue instalado como respaldo. **Sin TLS ni vinculación con código.** | TCL, después TV-Box |
| 2 | Hija 3.4 | Núcleo prendido por defecto. El núcleo le da `WRITE_SECURE_SETTINGS` a la Hija solo (una tele nueva ya no necesita ese paso). | TCL, TV-Box |
| 3 | — | Se desactiva el arranque de Shizuku (sin desinstalar): TV-Box primero, después la TCL. Dos semanas con reinicios. **El Chromecast queda fuera de esta fase.** Después se desinstala Shizuku y se hace la limpieza de llaves (3.3, punto 7). | TV-Box, TCL |
| 4 | Hija 3.6 + Mamá 5.6, protocolo 17 | **Variante segura:** Shizuku deja de ser camino de órdenes: se quitan `Shell.run`/`newProcess`/`stream`, el uso directo en `Touchpad`, los textos y el botón. Queda un `ShizukuLanzador` chico (~80 líneas: ping, pedir permiso una sola vez y lanzar **solo el núcleo**), con el ajuste por tele `llave_shizuku`. Mamá avisa si una tele perdería su lanzador. **No se publica la fase 4 en teles con `via=shizuku` hasta que la 1b haya funcionado una semana.** | Todas |
| 1b | Hija 3.3.x + Mamá 5.3.x | **Solo para el Chromecast** (y como respaldo): lanzamiento por depuración inalámbrica TLS, vinculación con código (`adb_pair`, solo Wi-Fi), hoja «Activar la llave» en Mamá. Pieza F. Detalle en 3.8. Antes hay que revisar el Chromecast. | Chromecast |

Para pasar de fase: una semana por tele con reinicios, autoactualización de la Hija y la tele con poca memoria.
Cada fase pasa por las etapas 4 (compilación), 5 (pruebas) y 6 (seguridad) del `CLAUDE.md` general.

## 5. Piezas de código (para repartir entre agentes)
Todo lo que toca Hija, Mamá y protocolo va en **un solo commit**, como pide `protocolo/CLAUDE.md`.

| Pieza | Archivos | Qué |
|---|---|---|
| A | `mochi-hija/.../Nucleo.java` (nuevo) | El proceso con permisos: `main`, Binder, `EXEC`/`KILL`, límites, revisión de uid y proceso, `UPGRADE`/`EXIT`. Sin `Context`. |
| B | `NucleoProvider.java`, `NucleoClient.java` (nuevos), manifiesto | Entrega del Binder, revisión de uid, `linkToDeath`, `NucleoProcess extends Process`. |
| C | `NucleoLauncher.java` (nuevo), `AdbLocal.java` | Orden de lanzamiento 0 → 1 → 2 → 3. `AdbLocal` pasa a lanzador (con modo transporte de respaldo). |
| D | `Shell.java`, `Touchpad.java`, `Teclas.java` | Orden de caminos, `newProcess(argv)`, textos «Núcleo». |
| E | `Core.java`, `Llave.java`, `Bot.java`, `MainActivity.java`, `HijaService.java` | Estado `llave`, ajuste `nucleo`, avisos, revisión diaria de llaves, `Bot.java` sin órdenes escritas a mano (3.7), versión y `LEEME.md`. |
| F (fase 1b) | `AdbTls.java`, `AdbPair.java`, `Spake2.java`, `Der.java` (nuevos), `Lan.java` | TLS, certificado DER, SPAKE2, orden `adb_pair` solo por Wi-Fi, vectores de BoringSSL en Actions. |
| G | `mochi-tv/` (`AppState.kt`, `HomeScreen.kt`, `MochyHome.kt`, `Avisos.java`, `SettingsScreen.kt`, `LlaveSheet.kt` nuevo) | Estado, interruptor, hoja «Activar la llave», avisos, `PROTO`. |
| H | `protocolo/PROTOCOLO.md`, `protocolo/CLAUDE.md` | Protocolo 15, `state.llave`, `set nucleo`, `adb_pair`, regla «sin órdenes libres», emisor «Puente» con su lista de acciones. |
| I | `mochi-puente/` (rama `claude/mochi-puente`) + Hija + Mamá | Módulo «Mochi Hija» en Puente: autorización desde Mamá, clave propia, herramientas MCP para la tele (solo la lista de 3.7). |

## 6. Pruebas

### Antes de programar (fase 0), resultados del 20/12/2026
- **P1, quién abre el 5555 en la TV-Box: resuelta sin reiniciar.** `adbd` nació con el sistema y ya tenía el puerto;
  Shizuku apareció 57 s después. En la TCL (4 días encendida, sin Shizuku) pasa lo mismo. No hace falta desactivar Shizuku.
- **P2, cómo arranca Shizuku:** `BootCompleteReceiver` → tarea `AdbStartWorker` → `shizuku_server` como `shell`, y ajustes
  de ADB escritos por Shizuku. Con eso basta; no se repite.
- **P3, lanzar `app_process` desde el APK de la Hija como `shell`: ✅ pasó en la TCL (Android 11) y en la TV-Box
  (Android 14).** Cargó clases del APK; los únicos rechazos de SELinux son lecturas de propiedades del sistema
  (`device_config_runtime_native_boot_prop`), iguales a las de cualquier proceso de ADB. Desde el 20/12/2026 el
  núcleo real (Binder y provider) corre en ambas teles.
- **P4, ¿`dumpsys adb` muestra las llaves autorizadas?: ✅ sí, en Android 11 y 14.** Entrega las llaves en base64 y
  `last_key_received` con la huella MD5 (en la TCL coincide con la huella de la Hija). La revisión diaria de llaves
  (3.3, punto 6) es viable. Además `shell` tiene el grupo `readproc` (3009), necesario para revisar el proceso que llama.
- **P5, con el núcleo vivo: apagar y prender la inalámbrica (debe sobrevivir) y `tcpip 5555` (debe morir).** Pendiente:
  necesita el núcleo real.
- **P6, Chromecast:** pendiente hasta poder conectarlo.

### Con cada versión, en cada tele
- `/estado` dice «Núcleo · …». Captura, instalar APK, autoactualización de la Hija (pasa por `UPGRADE` sin ADB),
  touchpad, teclas, Tele compartida, guardián de memoria.
- 3 reinicios (uno con corte de luz). Forzar el cierre de la Hija (el núcleo sigue). Matar el núcleo (se relanza en
  menos de 1 min).

### Seguridad (agentes de ECC, obligatorio en cada fase)
- **Agente atacante:** una APK de prueba que intenta llamar al provider, conseguir el Binder, hacerse pasar por la Hija
  y leer su llave. Todo tiene que fallar con `SecurityException` o sin datos.
  - **Resultado 20/12/2026 (TV-Box): ✅ 10 de 10 BLOQUEADOS** (código en `pruebas/atacante`, workflow
    `prueba-atacante.yml`). Ver lista en la sección 0.
  - TCL: ✅ 20/12/2026 (prueba 2). Pendiente: repetirla después de cada cambio del núcleo.
- **Revisión de código** (`security-reviewer` + `code-reviewer`) antes de instalar en una tele.
- `logcat | grep mochi-nucleo` sin órdenes ni claves. `ss -ltn` sin puertos nuevos.
