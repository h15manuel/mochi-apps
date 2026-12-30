# Mochi Hija — una sola app para todas las teles

> **3.18.1 (versionCode 68, proto 25), 30/12/2026: apagar y prender la tele con el control** (reportado por Nacho en una tele compartida).
> - Con la tele en espera y el aparato despierto, el botón de encendido prende la tele al primer toque. Android sigue diciendo que el
>   aparato es la «fuente activa» aunque la tele esté apagada: ahora se mira el estado que informó la tele antes del toque.
> - Al desactivar «Tele compartida» se devuelve One Touch Play a 1 (`otp_apagado`). Si quedaba en 0, el control no volvía a prender la tele.
> - `tv_volume` y el despertador ya no dejan apagado un HDMI‑CEC que estaba prendido, y si Android no contesta no se supone que está apagado.
> - **Control por IA (MCP):** sin cambios.
>
> **3.18.0 (versionCode 67, proto 25), 30/12/2026: botón «Actualizar» en la tele, como el de Mochi Play** (pedido de Nacho).
> `Actualizar` y `Versiones`: lee la ficha `mochi-hija-versiones/estable.json` que deja cada compilación oficial (respaldo: la lista de
> GitHub), muestra qué traen la versión nueva y las saltadas, baja el APK y comprueba tamaño, SHA‑256, paquete, versión y firma antes de
> instalarlo por el mismo camino que Mochi TV. Pruebas: `sh pruebas/versiones/correr.sh`. **No hay orden remota ni herramienta MCP para
> esto:** instalar sigue fuera del alcance de la IA; con la pantalla de la Hija a la vista, `tecla_tele` no puede mover el foco ni
> apretar OK. Además, cuando vuelve la red o el internet (`Core.vigilarRed`) la tele se reconecta al tiro y manda
> su dirección nueva al celular; antes podía esperar 6 minutos.
>
> **3.17.2 (versionCode 66, proto 25), 29/12/2026: el Chromecast vuelve solo tras un corte de luz, sin Shizuku** (pedido de Nacho).
> - En teles sin ADB de puerto fijo, la Hija prende la depuración inalámbrica un momento, entra cifrada (`AdbTls`), lanza el núcleo y la
>   apaga (`Inalambrica`). Las teles con puerto ADB fijo lo siguen usando.
> - **Una sola vez por tele:** con un computador conectado, `adb tcpip 5555`, y en la tele «Permitir siempre» a `mochi-hija@tele`.
> - En esas teles pone `adb_allowed_connection_time=0` (las autorizaciones no vencen). Para volver atrás: `settings put global
>   adb_allowed_connection_time 604800000`.
> - Android pregunta una vez por cada red y por cada banda del router (2,4 y 5 GHz). Si nadie contesta, Mochi TV avisa.
> - Si alguien apaga la depuración USB, se respeta: la Hija no la vuelve a prender para esto.
> - **Control por IA (MCP):** sin cambios.

> **3.15.0 (versionCode 62, proto 25), 24/12/2026: sin Telegram** (pedido de Nacho).
> - Se fueron los bots (`Telegram.java`, `Bot.java`), sus tarjetas y sus ajustes. Al abrirse por primera vez, la tele borra el token, el canal
>   y el chat que tenía guardados. Lo que más abajo hable del bot es historia.
> - **TMPlayer no cambia:** los enlaces `t.me/<canal>/<número>` se siguen abriendo ahí.
> - Los avisos quedan guardados hasta que el conector confirma que los tiene (antes, con la conexión recién caída, se podían perder).
> - Si el despertador no logra prender la tele por HDMI‑CEC, ahora llega como aviso a Mochi TV (antes solo lo decía el bot).
> - La guía de tele nueva pide reiniciar **una** vez. Si después la depuración por red sigue cerrada, dice que esa tele necesita otro camino
>   (activar la depuración por red, o Shizuku). Con la tele ya vinculada no se esconde «Vincular» ni «Dar permiso».
> - «Pedir permiso» vuelve a preguntar siempre, aunque el aviso anterior se haya cerrado con Atrás.
> - **Control por IA (MCP):** sin cambios.

> **3.14.0 (versionCode 61, proto 24), 24/12/2026: pantalla nueva, vincular más fácil y Cloudflare** (pedido de Nacho).
> - Pantalla con el Mochi Diseño: de una mirada, si la tele está bien (motor, Wi‑Fi, fuera de casa, control por IA, automático).
> - Vincular: el mismo número en la tele y en el celular, y «Sí» en los dos. Solo con esta pantalla abierta, 2 minutos.
> - Fuera de casa por Cloudflare (`Casa.java`), al lado de Telegram mientras exista. `Buzon.java` hace lo mismo para los dos caminos.
> - El aviso de directo lleva una foto chica de la pantalla. APK por Cloudflare en trozos, hasta 60 MB.
> - Sale BouncyCastle: la app ya no usa librerías aparte de las de Shizuku.
> - **Tele nueva (sin nada configurado):** la pantalla guía en 3 pasos y avanza sola. 1) Activar la depuración: 7 toques en
>   «Compilación» y prender «Depuración USB». 2) Permiso: marcar «Permitir siempre» (muestra la huella para comparar).
>   3) Vincular: mismo número en la tele y el celular. Sin «Permitir siempre», la tele deja de obedecer al reiniciarse. Si con
>   la depuración prendida el puerto 5555 sigue cerrado (teles solo con depuración inalámbrica), ver 3.15.0.
> - **Control por IA (MCP):** no cambia. La IA sigue sin poder vincular, instalar ni ver claves, y nada de lo suyo pasa por Casa.

> **3.13.0 (versionCode 60, proto 23), 24/12/2026: limpieza** (pedido de Nacho).
> - El registro guarda una semana (tope de 16 MB en total: si se llena, borra lo más viejo).
> - Núcleo propio siempre activado y órdenes escritas en el bot siempre apagadas: ya no son ajustes.
> - «Cerrar sesión» de Twitch borra la sesión, las rachas y los puntos en el momento. Antes, con el navegador cerrado,
>   las cookies quedaban en la tele hasta la próxima vez que se abría.
> - Los avisos ya no hablan de Shizuku. Su código sigue: el Chromecast todavía puede necesitarlo para arrancar el núcleo.

> **3.12.0 (versionCode 59, proto 22), 22/12/2026: anime de Mochi Player por IA en la tele** (pedido de Nacho: «Pon Serial Experiments Lain»).
> - La orden `player` ahora también busca y pone anime, dice qué se ve y lo controla (pausa, siguiente, saltar opening, audio, velocidad,
>   dormir…). Necesita Mochi Player 5.7 en la tele y que esté en «Apps que Claude puede abrir» de Mochi TV.
> - **Con Mochi Player cerrada también responde:** la TCL prohíbe despertar una app por su puerta de datos («forbid start Provider»), así que la
>   Hija la despierta con un aviso interno, sin mostrar nada. Esto también arregla los canales y «seguir viendo» por IA con la app cerrada.
>
> **3.11.1 (versionCode 58), 22/12/2026:** los clips y videos guardados de Twitch ya no abren un canal equivocado: avisa que solo abre canales.
>
> **3.11.0 (versionCode 57, proto 21), 22/12/2026: compartir videos de redes a la tele** (pedido de Nacho).
> - `open_url`: Facebook, TikTok, Instagram, X, Vimeo, Dailymotion, `.m3u8`, videos sueltos y otras webs se abren en **Mochi Player**
>   (antes: «Ese enlace no es de YouTube…»). YouTube, Pluto, Twitch, Kick y Telegram siguen en sus apps.
> - La IA solo puede mandar esas redes, por https; nunca un enlace cualquiera.

> **3.9.0 (versionCode 55, proto 19), 21/12/2026: órdenes más rápidas** (pedido de Nacho).
> - **Volumen exacto en la TCL sin bajar a 0:** lee el volumen actual de Android y, si está en la misma escala 0-100,
>   aprieta solo la diferencia en un proceso (de 15 a 4 = 11 toques) y lo comprueba; si no cuadra, usa el camino de la
>   3.8. Si las teclas movieron justo eso, la Hija aprende que el volumen de Android es el de la tele (`vol_api` en su
>   estado) y desde ahí `tv_volume` y `vol_pasos` lo ponen **directo por la API de audio**, sin teclas ni procesos
>   (milisegundos); si alguna vez no cuadra, lo olvida y vuelve a las teclas. Además `tv_volume` en la propia tele
>   contesta cuando ya quedó (antes «unos 15 s…» sin confirmar). Referencia de Nacho antes del cambio: bajar 2 puntos
>   tardó ~15 s en verse.
> - **`key` acepta `veces` (1-30):** la tecla se repite en un solo `input keyevent` (antes una orden por toque).
> - **Cada orden responde `_ms`** (lo que tardó en la tele), para medir dónde se va el tiempo.
> - Pantalla delicada en una sola orden de shell (antes tres `dumpsys`, ~1 s cada una en la TCL): abrir algo responde antes.

> **3.8.0 (versionCode 54, proto 18), 21/12/2026: qué hay en pantalla y volumen en la TCL.** `state.now.media`
> = lo que suena según Android (MediaSession: app, título, reproduciendo/en pausa), así Claude sabe qué capítulo o
> video se está viendo (TMPlayer, SmartTube, Mochy…). Orden nueva `vol_pasos {pasos}` (−100 a 100): todas las teclas de
> volumen en un solo `input keyevent`. En la propia tele (TCL), `tv_volume` ya no usa HDMI-CEC: baja a 0 y sube punto
> por punto hasta el número pedido (la TCL sube 1 punto por tecla en su escala 0-100).

> **3.7.0 (versionCode 53, proto 17), 21/12/2026: TMPlayer por comandos.** Orden nueva `tmplayer {accion}`:
> `lista` lee las tarjetas de TMPlayer de la pantalla de inicio («Seguir viendo» y «Recién agregados»: título, chat,
> cuándo) con `content query`; `poner {id}` reproduce una de esa lista con la orden que publica TMPlayer
> (`com.tmplayer.action.PLAY_FROM_HOME`, respeta sus bloqueos); `seguir` abre TMPlayer en «Seguir viendo». Exige
> TMPlayer en las apps permitidas de Mochi TV y revisa la pantalla delicada. Ver `docs/PUENTE-APPS.md`.

> **3.6.3 (versionCode 52), 21/12/2026: capturas en la TCL.** El núcleo lanzaba cada orden con `setsid`; en la TCL
> (Android 11) el proceso ya encabeza su grupo, así que `setsid` se duplicaba, el original terminaba al tiro y Java
> cortaba la salida: la captura llegaba con 8–62 bytes. Ahora usa `setsid -w` (espera al proceso real). Probado a mano
> en la TCL: `screencap` entrega 8 MB completos.

> **3.6.2 (versionCode 51), 21/12/2026:** textos del bot y de la pantalla de vincular en «tú» (sin voseo). Sin cambios de comportamiento.

> **3.6.1 (versionCode 50), 21/12/2026: arreglos de la revisión de seguridad de la 3.6.0.**
> - **Pantalla delicada más estricta:** se revisan a la vez el foco, lo reanudado y TODAS las ventanas. Un aviso de
>   ADB, USB, permisos, instalador, VPN o administrador de dispositivo abierto en cualquier parte (aunque la tele
>   duerma) bloquea todo `open_*`. systemui con el foco bloquea siempre. Si no se sabe qué hay, se niega.
> - **Enlaces y canales respetan las apps de Mochi TV:** `open_url` mira en qué app se abriría el enlace (SmartTube,
>   Mochy Music, TMPlayer, Twitch, Kick…) y la exige en `apps_ok`; `open` exige Twitch y `open_kick` exige Kick.
> - Búsquedas y listados de YouTube ya no dicen «no empezó a reproducirse» (basta con que la app quede adelante).
> - `pluto_find`: tope de 8 MB y 25 s; con muchas coincidencias guarda las mejores en vez de cortar la lectura.
> - Ojo (desde 3.6.0): con SmartTube instalado, los enlaces de YouTube van a SmartTube en todos los aparatos.

> **3.6.0 (versionCode 49, proto 16), 21/12/2026: abrir apps en la TCL como corresponde** (revisión de Mochi Puente del 20/12).
> - **Enlaces de YouTube → SmartTube** (`org.smarttube.stable`) si está instalado; si no, la app oficial. La TCL no tiene
>   YouTube oficial. SmartTube entiende `watch?v=<id>`, `results?search_query=<texto>` (buscar) y
>   `results?search_query=<texto>&method=play` (buscar y poner el primero).
> - **`music.youtube.com/watch?v=<id>` → Mochy Music** (`com.mochy.mochymusic`) si está; si no, YouTube Music.
> - **Posts de Telegram con video (`t.me/<canal>/<número>`) → TMPlayer** (`com.tmplayer`). Invitaciones, bots y
>   enlaces sin número se rechazan.
> - **`open_url` revisa antes de contestar** que alguna app de la tele reciba el enlace (Android lo resuelve sin abrir
>   nada). Si ninguna, responde el error («Ninguna app de la tele abre ese enlace (no está SmartTube ni YouTube)») en vez
>   de «Abriendo…». La respuesta dice con qué app se abre (`app`).
> - **Pluto TV solo por id:** un enlace `pluto.tv/live-tv/<nombre>` se rechaza (por nombre Pluto muestra «crear cuenta»).
>   Orden nueva **`pluto_find {q, limit?}`** → `{results: [{id, name, number, category}]}`: busca el canal por nombre en la
>   lista de Pluto (la pide la tele porque depende del país), leída de a poco sin guardarla. Tope del Puente directo: 5
>   búsquedas por minuto.
> - **Pantalla delicada sin falsos positivos:** con la TCL en su inicio se negaba a abrir. Ahora el launcher nunca es
>   delicado, con la tele dormida no hay nada que tapar, de systemui solo cuentan los avisos de permiso (ADB, USB, grabar
>   pantalla) y, si `topResumedActivity` no aparece, se mira `ResumedActivity` y la ventana enfocada. Sigue negando
>   ajustes, instalador, Play Store y permisos, y también cuando de verdad no sabe qué hay con la pantalla prendida.
> - **Captura («La captura llegó dañada»):** se espera toda la salida de la orden (antes se cortaba a los 5 s después de
>   terminar, y en la TCL la imagen seguía llegando); se tolera texto antes del PNG o de la imagen cruda; la cruda acepta
>   RGBX y BGRA además de RGBA. Si igual falla, el error dice el motivo (código, bytes y llave) para arreglarlo.
> - Sin servicio de accesibilidad nuevo ni dependencias: la Hija sigue liviana.

> **3.5.1 (versionCode 48), 20/12/2026: prender y apagar en la propia tele.** En una tele con Android (TCL,
> `ro.hdmi.device_type=0`) no hay HDMI-CEC hacia sí misma: `tv_on`/`tv_off` usan WAKEUP/SLEEP directo. Antes `apagar_tele`
> decía «Apagando…» y no hacía nada.

> **3.5.0 (versionCode 47, proto 15), 20/12/2026: Puente directo (en prueba).** Ver `docs/PUENTE-DIRECTO.md`.
> - La tele se conecta sola al conector de Mochi Puente (Cloudflare) si Mochi TV le dio un **boleto** firmado
>   (`puente_boleto`). Su llave ECDSA vive en el Keystore de la tele (`puente_pub` la entrega); nunca sale.
> - Por ahí solo entran comandos (`PUENTE_DIRECTO_OK`: abrir canal/enlace/app permitida, volumen, brillo, prender,
>   apagar, estado, automático). Sin teclas ni capturas. Apps solo de la lista del boleto (`apps_ok`). No abre nada
>   sobre ajustes, instalador, permisos ni el aviso de ADB. Topes: 30 órdenes y 5 búsquedas por minuto.
> - **Veto de Mochi TV:** el ajuste `claude` (solo Mamá) apaga a Claude en esta tele por los dos caminos (directo y
>   por el celular). `puente_off` borra el boleto y corta al tiro. El boleto vence solo (48 h) si Mamá no lo renueva.
> - `state` y el pulso suman `puente {on, conectada, hasta, n, claude, error}`. `WsMin.java`: WebSocket mínimo nuevo.

> **3.4.3 (versionCode 46), 20/12/2026: sin Shizuku instalado, la Hija ya no abre la depuración inalámbrica.**
> - El código de «revivir Shizuku» (`Llave.revive`) encendía la inalámbrica cada vez que la Hija pasaba 90 s sin llave,
>   aunque Shizuku ya no estuviera (visto en la TV-Box al revocar las llaves ADB: salió «¿Permitir la depuración
>   inalámbrica en esta red?»). Ahora solo lo hace si Shizuku está instalado.

> **3.4.2 (versionCode 45), 20/12/2026: el núcleo vuelve en segundos si se cae.** Sin cambios de protocolo.
> - Antes, si el núcleo moría, la Hija esperaba su vuelta de 60 s; en esa vuelta recién reabría el ADB local y lanzaba
>   en la siguiente (115 s medidos en la TV-Box). Ahora, al caerse, reabre el ADB local y adelanta la vuelta: se relanza
>   en segundos. El lanzamiento sigue pasando solo por el mismo camino (nada de afuera entra a la orden).
> - Si el núcleo muere antes de 60 s de vida, se respeta la espera normal (no hay bucle de relanzamientos).

> **3.4.1 (versionCode 44), 20/12/2026: la TCL ya no bloquea ni congela a la Hija.** Sin cambios de protocolo.
> - **El problema:** en la TCL, `TclAppBoot` no dejaba que la Hija pusiera su notificación fija si había arrancado sola
>   (`start_foreground`, motivo `default_forbid`), y a los pocos minutos `FreezeManager` la congelaba. Congelada, no lanzaba el núcleo.
> - **La causa** (leída en el código de la tele, `tcl-service.jar`): las dos cosas se saltan si el paquete figura en
>   `enabled_accessibility_services`. La lista blanca normal de TCL llega desde su nube y no se puede tocar.
> - **El arreglo:** la Hija trae un servicio de accesibilidad **vacío** (`Acceso`): no recibe eventos, no lee la pantalla,
>   no hace gestos ni teclas, y solo el sistema lo puede conectar. La Hija se activa sola con `WRITE_SECURE_SETTINGS`
>   (al abrir su servicio y cuando el núcleo le da los permisos), por la API de ajustes y sin tocar las otras apps de la lista.
> - Probado a mano en la TCL antes de programarlo: con la Hija en la lista, `isForeground=true` y sin congelarse.
> - En las otras teles no cambia nada: el ajuste no les molesta y el sistema solo abre la Hija al encender.
> - 3.4.1 (revisión de seguridad): escritura del ajuste sin pisar cambios de otras apps, el interruptor general solo se
>   prende al agregarse, solo ve su propio paquete y trae descripción en Ajustes.
> - Si la apagas en Ajustes → Accesibilidad, vuelve sola en el próximo arranque (a propósito).

> **3.3 (versionCode 42), 20/12/2026: núcleo propio, la Hija deja de necesitar Shizuku** (pedido de Nacho). Protocolo 14
> (solo se agregan datos al estado; Mochi TV no cambia todavía). Plan completo en `docs/NUCLEO-MOCHI-HIJA.md`.
> - **El núcleo** es un proceso de la propia Hija que corre con los permisos de ADB (usuario shell), como hacía el servidor
>   de Shizuku. La Hija lo lanza sola **una vez por encendido** con la llave que tenga: ADB de puerto fijo (TCL, TV-Box)
>   o Shizuku mientras dure la transición. Después ya no necesita a ninguno de los dos.
> - **Solo obedece a la Hija:** revisa en cada pedido el usuario de Android y el nombre del proceso (el navegador de
>   Twitch, `:web`, queda fuera). No abre puertos ni guarda órdenes en el registro. Si la Hija muere, mata lo que ella
>   había lanzado; si la Hija se actualiza, el núcleo nuevo reemplaza al viejo.
> - Todo lo de la Hija pasa por el núcleo cuando está: órdenes, `getevent` del control y el touchpad (que antes solo
>   andaba con Shizuku).
> - **Se deja sola lo que necesita para volver a abrirse, en cualquier aparato y sin lista de marcas:** con el núcleo
>   revisa qué le bloquea Android ahí y lo desbloquea para su propio paquete: WRITE_SECURE_SETTINGS, fuera del ahorro
>   de batería, segundo plano, y cualquier permiso del fabricante negado que hable de autoinicio o segundo plano (en la
>   TCL, `APP_AUTO_START`, que impedía que la Hija volviera sola). El registro dice qué cambió en cada aparato.
> - Si la Hija se cierra, el núcleo la vuelve a abrir (y arranca su servicio).
> - **El bot de Telegram ya no acepta órdenes escritas** (todo se maneja desde Mochi TV, y con Claude por Mochi Puente):
>   contesta que las órdenes se dan desde Mochi TV y el menú «/» queda vacío. Los avisos y sus botones siguen igual.
>   Para volver a tenerlas: ajuste `bot_orders` en true.
> - **Mochi Puente (Claude):** las órdenes que llegan de Puente vienen por Mochi TV marcadas «puente»; la Hija solo
>   acepta las de uso diario (estado, abrir, teclas, volumen, prender/apagar, capturas) y anota cada una en el registro.
> - Órdenes nuevas `media_volume` y `brightness` (porcentaje, 0 a 100): volumen del aparato y brillo por comando, sin abrir Ajustes.
> - Ajuste `nucleo` (encendido por defecto). Para apagarlo: `--ez nucleo false` en `SetupReceiver`.
> - Estado: «Llave: núcleo propio» en la pantalla de la Hija; `security.nucleo_on` / `nucleo_via` en el estado.
>
> **3.2.1 (versionCode 41), 20/12/2026: arreglo de la llave ADB en la TCL**, sin cambios de funciones ni de protocolo (sigue en el 14).
> - En la TCL la 3.2 se quedaba «sin llave» con `ADB local: ClassCastException`: el Android de la tele no entrega la llave RSA
>   con la clase que esperaba el código. Ahora se leen el módulo y el exponente sin depender de esa clase.
> - Por ADB, igual que con Shizuku: stderr se descarta y, si la orden no recibe entrada, stdin queda cerrado (nada se cuelga esperando).
> - Si la llave ADB vuelve a fallar, el registro dice en qué archivo y línea.
>
> **3.2 (versionCode 40), 19/12/2026: la Hija funciona sin Shizuku en teles con ADB de puerto fijo** (pedido de Nacho, para
> instalarla también en la TCL). Protocolo 14, junto con Mochi TV 5.2.
> - **Detecta sola qué ADB tiene la tele.** Se conecta por ADB a su propia tele (`127.0.0.1`), al puerto que diga Android
>   (`service.adb.tcp.port`), al de `adb_port` si está puesto, y al 5555:
>   - **puerto fijo** (responde ADB normal, como la TCL con la depuración por red): maneja la tele por ahí, sin Shizuku ni su código;
>   - **puerto dinámico** (pide TLS: depuración inalámbrica de Android 11+) o cerrado: sigue con Shizuku, igual que antes.
>   Si Shizuku responde se usa Shizuku, así el Chromecast y la TV-Box no cambian en nada.
> - **La primera vez** la tele muestra «¿Permitir la depuración?»: marca **«Permitir siempre»** y toca Permitir (la huella
>   sale en la pantalla de la Hija). La llave RSA se crea en la tele y se guarda cifrada (Vault); nunca se registra.
> - Con ADB fijo la Hija no toca la depuración inalámbrica (esa conexión es su llave). Si la tele se reinicia y pierde el
>   ADB por red, la Hija avisa por el bot: hay que volver a activarlo en las opciones de desarrollador.
> - Estado: «Llave: ADB fijo (puerto 5555)» en `/estado`, en la pantalla de la Hija y en Mochi TV. Orden nueva **`/llave`**.
>
> **Instalar en la TCL** (una sola vez, por ADB desde otro equipo):
> ```
> adb connect <IP>:<puerto>
> adb install MochiHija-3.2-b<n>.apk
> adb shell pm grant com.mochi.twitch.tele android.permission.WRITE_SECURE_SETTINGS
> adb shell monkey -p com.mochi.twitch.tele 1
> ```
> Acepta el aviso de depuración en la tele y vincúlala desde Mochi TV: Ajustes → Teles → **Agregar otra tele** (con su
> propio bot de Telegram) y el código. No hace falta instalar Shizuku ni darle `shizuku_auth`.

> **3.1 (versionCode 39), 17/12/2026: arreglos de seguridad**, sin cambios de funciones ni de protocolo (sigue hablando igual con Mochi TV 5.0).
> - **Touchpad (puerto 8769):** el saludo tiene tope (256 bytes y 5 s en total); cada conexión va en su propio hilo,
>   como mucho 2 a la vez, así alguien sin la clave ya no deja colgado al celular. Primero revisa la firma y después el id.
> - **Wi‑Fi (puerto 8767):** como mucho 8 conexiones a la vez; encabezados con tope (64 líneas, 16 kB, 10 s en total).
>   Las APK por Wi‑Fi llegan de a una, con tope de 300 MB y de tiempo; si la firma no calza, se borran.
> - **EventSub:** revisa que el certificado sea de Twitch y solo acepta direcciones de reconexión `wss://…twitch.tv`.
>   Al mudarse cierra la conexión vieja (bucle, no se llama a sí misma). Renovar el token ya no frena al resto de la app.
> - **Navegador de Twitch:** solo abre enlaces `https://` de twitch.tv.
> - **Enlaces:** `open_url` reconoce YouTube, Pluto TV y Twitch solo con su dominio real (no «otroyoutube.com»).
>
> **3.0 (versionCode 38), 17/12/2026: paquete nuevo `com.mochi.twitch.tele`** (antes `com.casita.hija`), junto con
> **Mochi TV 5.0 → `com.mochi.twitch`** (antes `com.casita.tele`). Trae todo lo de la 2.26 / 4.13; sin cambios de funciones ni de protocolo.
> Android las toma como apps nuevas: cada una se instala una vez a mano y la vieja se desinstala.
> Mochi TV 5.0 sigue hablando con la Hija 2.26, pero **no** le manda la 3.0 encima (quedarían dos Hijas en la
> misma tele): en Inicio avisa «Mochi Hija con el paquete viejo».
>
> ### Cómo pasar todo sin perder nada (en este orden)
> **A. Celular (Mamá)**
> 1. En la Mochi TV vieja: Ajustes → **Exportar copia cifrada** (guarda el archivo y la contraseña).
> 2. Instala Mochi TV 5.0 (queda al lado de la vieja). Ábrela → **Importar copia cifrada**. Si no tienes la copia:
>    «Traer las claves desde mi tele» y, en la tele, «Vincular un celular».
> 3. En la Mochi TV nueva, para **cada tele**: Ajustes → Esta tele → Copia de ajustes → **Guardar** (la Hija 2.26
>    todavía responde; así quedan las listas, el despertador y los horarios en el celular nuevo).
> 4. Desinstala la Mochi TV vieja (`com.casita.tele`).
>
> **B. Cada tele** (por ADB). Desde la 2.26 la depuración inalámbrica queda cerrada mientras Shizuku anda: primero
> ábrela por un rato con `/adb 60` en el bot de esa tele, y después `adb connect <IP de la tele>:<puerto>`.
> ```
> adb install MochiHija-3.0-b<n>.apk
> adb uninstall com.casita.hija
> adb shell pm grant com.mochi.twitch.tele android.permission.WRITE_SECURE_SETTINGS
> adb shell am broadcast -n com.mochi.twitch.tele/.SetupReceiver --es shizuku_auth <código de Shizuku → Automatización>
> adb shell monkey -p com.mochi.twitch.tele 1
> ```
> Primero se desinstala la vieja y recién después se abre la nueva, para que nunca haya dos Hijas en el mismo bot.
> En la tele, Mochi Hija pide el **permiso de Shizuku** (acéptalo) y muestra el código para vincular.
>
> **C. Claves y ajustes de cada tele** (desde la Mochi TV nueva, en el Wi‑Fi de casa)
> - **Tele principal (Chromecast):** Ajustes → Vincular → **Vincular tele nueva** y escribe el código. Recibe las
>   mismas claves que tenía. Después: Esta tele → Copia de ajustes → **Restaurar**.
> - **TV-Box:** Ajustes → Teles → **Agregar otra tele**, con el token de su bot (está en @BotFather) y el
>   código. Queda como tele nueva: en ella, Copia de ajustes → trae las listas y el despertador de la **TV-Box vieja**;
>   activa otra vez **Tele compartida**, el guardián de memoria y el nombre; y al final quita la TV-Box vieja de la lista.
> - Prueba en cada una: `/estado` en su bot, abrir un directo y una captura.

---

> **2.24 (versionCode 35): Twitch en el navegador de Mochi** (`twitch_web`, por aparato). La app de Twitch para TV no
> contaba bien la racha ni los puntos; ahora los directos se pueden ver en `TwitchWeb`, un navegador propio que carga
> twitch.tv como un Chrome de escritorio con tu sesión. Activarlo: Mochi TV → Ajustes → Esta tele, o `/navegador on`.
> Por defecto **modo celular** (m.twitch.tv) y **sin chat**; se cambia en Mochi TV o con `/navegador celular|escritorio|chat|sinchat`.
> No reclama el cofre ni toca botones de Twitch: solo **escucha** los avisos de Twitch (racha, puntos, cofre, Drops) y se los
> pasa a Mochi TV (aviso `twitch`). Registro: logcat `I/hija [TWITCH WEB]`.
>
> **Sesión de Twitch.** Twitch no deja iniciar sesión dentro de la tele (su control antibots no termina en un WebView).
> Se trae de otro navegador, una sola vez (hasta que Twitch cierre la sesión):
> 1. En el teléfono, con twitch.tv abierto y la sesión iniciada: Cookie-Editor → Export → JSON (queda en el portapapeles).
> 2. Guardarla en un archivo sin pegarla en ningún chat: en Termux `cat > /sdcard/Download/twitch-sesion.txt`, pegar, Enter, Ctrl+D.
> 3. Pasarla a la tele y borrar el archivo (no se muestra nunca):
>    `B=$(base64 -w0 < archivo); adb shell "am start -n com.mochi.twitch.tele/.TwitchWeb -d https://www.twitch.tv/ --es session_b64 $B"`,
>    después sobrescribir y borrar el archivo. Para cerrar la sesión: `--ez clear_session true`.
> Solo se aceptan cookies de twitch.tv y nunca se registran los valores. Depurar la página: `--ez devtools true` y
> `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid de com.mochi.twitch.tele:web>`.

> **2.22 (versionCode 33): si Shizuku se cae, la tele funciona normal y la Hija intenta revivirlo.**
> Una sola vez por aparato, por ADB:
> ```
> adb shell pm grant com.mochi.twitch.tele android.permission.WRITE_SECURE_SETTINGS
> adb shell am broadcast -n com.mochi.twitch.tele/.SetupReceiver --es shizuku_auth <código de Shizuku → Automatización>
> ```
> Con Tele compartida y Shizuku caído >90 s: One Touch Play en 1 (el control y Google Home prenden la tele); al volver
> Shizuku, otra vez en 0. Reintentos de inicio a los 2, 4, 8 y cada 15 min (registro `SHIZUKU`).
>
> **2.9 (versionCode 20):** capturas con Kick en pantalla. Kick protege su video y la captura lo deja como un
> recuadro gris; ahora ese recuadro se rellena con la miniatura del directo que publica Kick (se renueva cada ~1 min), con el
> cartel «Vista previa (~1 min) · 🔊/🔇». Se respetan los controles y el chat que están encima, y si algo falla sale la
> captura de siempre. Vale para `/captura`, la captura de Mochi TV y la tarjeta «en vivo».
>
> **2.8 (versionCode 19):** arregla la vinculación con código, que fallaba con «Round1 payload already created for
> mochi-hija». En cada ronda del J‑PAKE la Hija ahora crea su parte antes de validar la del celular, que es el orden que
> exige BouncyCastle. Mochi TV no cambia.

Versión **2.7** (versionCode **18**), protocolo **8**. Mismo paquete (`com.mochi.twitch.tele`) y misma llave `casita`:
se instala **encima** de la 2.6 sin perder datos. En el Chromecast todo sigue igual: lo nuevo viene apagado y se
enciende por aparato.

## Qué cambió

### 1. Modo pieza (ajuste por aparato)
- **Apagado** en el Chromecast, **encendido** en la TV-Box (`pieza_mode`).
- Con la tele apagada, la TV-Box hace lo mismo que el Chromecast: Twitch/Kick automático, capturas, tarjetas, etc.
- **Nunca prende la tele.** En Modo pieza la Hija no toca HDMI‑CEC (no lo apaga ni lo prende), no manda
  «One Touch Play», el despertador y «volumen de la TV» quedan desactivados, y cada 10 minutos revisa que
  `hdmi_control_one_touch_play_enabled` siga en 0 (si alguien lo vuelve a 1, lo apaga y lo anota en el registro).
  Solo cambia ese ajuste hacia «apagado»; nunca lo activa.
- **Cómo se da cuenta de que prendieron la tele** (solo escuchando, cada ~5 s):
  - mensajes HDMI‑CEC que la tele le manda a la TV-Box: eligió esta entrada (Set Stream Path / Routing Change /
    Routing Information), apretaron el control de la tele estando en la TV-Box, la tele pregunta quién es la fuente y la
    TV-Box lo es;
  - Android marca la TV-Box como fuente activa;
  - la TV-Box se despertó sin que la Hija la despertara.
- **Cuando prenden la tele:** sale de Twitch o Kick al inicio, cierra todas las apps abiertas (menos Mochi Hija,
  Shizuku, Monet, Mochi Home Box, el teclado, el launcher y los servicios de Google/sistema) y no abre más
  directos mientras la tele siga prendida. Te avisa por el bot.
- **Cuando apagan la tele** (Standby de la tele, otra entrada, la TV-Box se durmió, o 3 min sin ser la fuente
  activa): elegí con el ajuste `pieza_resume`:
  - `auto` (**por defecto**): vuelve sola al automático al minuto (el minuto de gracia evita saltos si solo cambian
    de entrada);
  - `wait`: espera a que se lo pidas con `/auto reanudar`.
  Como en tu pedido quedó «[ELEGIR]», dejé **auto** por defecto; se cambia con `/pieza espera` o `/pieza auto`.
- Si la detección se equivoca: `/pieza libre` marca la tele como apagada. `/cec` muestra lo que la TV-Box ve por
  HDMI‑CEC (solo lectura).

### 2. Kick
- Lista de Kick **aparte** de la de Twitch (`kick_channels`, hasta 10, por prioridad).
- Automático: igual que Twitch (abre el primero en vivo, cambia por prioridad, reintenta, aviso de fin, tarjeta con
  captura). **Twitch tiene prioridad:** Kick se usa cuando no hay nadie de la lista de Twitch en vivo; si aparece uno de
  Twitch, cambia a Twitch.
- Abre los canales en la app **Kick para Android TV** (`com.kick.mobile`) con el enlace `https://kick.com/<canal>`.
  Si tu app de Kick usa otro paquete: `set kick_package`.
- Quién está en vivo: con la **API oficial de Kick**. Para eso creá una app de desarrollador en
  https://kick.com/settings/developer y cargá `kick_client_id` y `kick_client_secret` (abajo). Sin esas claves la Hija
  prueba la página de Kick, que a veces bloquea las consultas.
- Se maneja desde el bot: `/kick`, `/kick_agregar canal`, `/kick_quitar canal`, `/kick_abrir canal`.
  También `open_url` con un enlace `kick.com/<canal>`.
- **Desde Mochi TV 4.5:** Canales → «Mi lista de Kick» (agregar, ordenar, quitar, abrir), para la tele que elijas.

### 3. Bot propio para la TV-Box
- Cada aparato lee **su propio bot**. El token se carga con `SetupReceiver` y queda cifrado en el aparato, como siempre.
- Si dos aparatos usan el mismo token, la 2.7 lo detecta (Telegram responde «409 Conflict»), lo anota en el registro
  y lo muestra en `/estado`.
- Para que **no se pisen**, cargá en la TV-Box una `mailbox_key` **distinta** a la del Chromecast: así ninguna orden
  firmada para el Chromecast le sirve a la TV-Box (ni por Wi‑Fi ni por el buzón). Si no usás buzón en la TV-Box, no cargues
  `mailbox_channel` (o cargalo en 0).
- Los avisos llevan el id del aparato (`from`) y las órdenes del buzón aceptan `to` (para cuando Mochi TV maneje
  las dos teles).
- El bot de la TV-Box entiende (y aparecen en el menú «/»):
  `/estado`, `/captura`, `/twitch`, `/twitch_agregar`, `/twitch_quitar`, `/twitch_abrir`, `/kick`, `/kick_agregar`,
  `/kick_quitar`, `/kick_abrir`, `/auto on|off|reanudar`, `/pieza on|off|auto|espera|libre`,
  `/memoria on|off|<n>|cuidar <paquete>`, `/cec`, `/ayuda`. Solo responde a tu chat (`owner_chat`).
- Con **Mochi TV 4.5** se vincula con el código de 6 dígitos eligiendo **«Es otra tele»**: Mochi TV le da una clave nueva y el
  bot que escribas para ella (no el del Chromecast). Con «Reemplaza a…» (o con una Mochi TV vieja) le copiaría las claves del
  Chromecast, con su mismo bot: no lo uses para la TV-Box.

### 4. Guardián de memoria (ajuste por aparato)
- Apagado en el Chromecast, encendido en la TV-Box (`memory_guard`, máximo `memory_guard_max` = 3).
- Una vez por minuto mira las apps abiertas (`dumpsys activity lru`). Si hay más de 3 en segundo plano, cierra las que
  se usaron hace más tiempo.
- Nunca cierra: Mochi Hija, Shizuku, Monet (`com.klevico.monet`), Mochi Home Box (`com.casita.box`), los teclados, el
  launcher predeterminado, Play Store y los servicios de Google, ni procesos del sistema. Tampoco cierra la app que está en
  pantalla ni una que esté sonando (música). Para cuidar otra: `/memoria cuidar <paquete>`.

### Otros
- Los avisos y la tarjeta de reinicio usan el nombre del aparato (`device_name`) en vez de «el Chromecast».
- Todo lo de la 2.6 sigue igual (Twitch, EventSub, despertador del Chromecast, capturas, instalación de APK, registro
  de 48 h, vinculación, touchpad…).

## Mochi TV 4.5: manejar las dos teles

- Arriba de la app aparecen las teles (Chromecast, TV-Box…): tocá una para manejarla. Tocá la elegida para cambiarle
  el nombre o quitarla.
- **Agregar la TV-Box:** Ajustes → Teles → «Agregar otra tele» (o el aviso «Tele nueva encontrada» en Inicio). Ponele nombre,
  pegá el **token del bot nuevo** (queda cifrado en tu celular y en la tele) y escribí el código de 6 dígitos que muestra la
  TV-Box. Después agregá ese bot nuevo como **administrador del canal privado**, así la manejás también fuera de casa.
- Ajustes → «Esta tele»: Modo pieza, qué hace al apagar la tele y guardián de memoria de la tele elegida.
- Inicio muestra si la tele compartida está prendida (con «Está apagada» por si la detección se equivoca).
- Los avisos dicen de qué tele son.

## Instalar en la TV-Box — por Mochi TV o por ADB

**Por Mochi TV 4.5 (lo más fácil):** instalá Mochi Hija 2.7 en la TV-Box, abrila, dale el permiso de Shizuku y seguí
«Agregar otra tele» (arriba). Después, en Ajustes → «Esta tele», encendé Modo pieza y el guardián de memoria.

**Por ADB (respaldo):**

1. Instalá la APK (misma llave `casita`; en el Chromecast se instala encima de la 2.6 desde Mochi TV → Apps).
2. Abrí Mochi Hija una vez y dale el permiso de Shizuku.
3. Cargá las claves **de la TV-Box** por ADB (el bot nuevo, una `mailbox_key` nueva y los ajustes del aparato):

```sh
adb shell am broadcast -n com.mochi.twitch.tele/.SetupReceiver \
  --es telegram_token "<TOKEN DEL BOT NUEVO>" \
  --el owner_chat <TU ID DE TELEGRAM> \
  --es mailbox_key "$(openssl rand -hex 32)" \
  --es twitch_client_id "<…>" --es twitch_client_secret "<…>" \
  --es kick_client_id "<…>" --es kick_client_secret "<…>" \
  --ez pieza_mode true --ez memory_guard true --es device_name "TV-Box"
```

   Responde `ok: …` con los nombres de lo que se guardó (nunca los valores).
4. En Telegram, escribile `/estado` al bot nuevo. Agregá canales con `/twitch_agregar` y `/kick_agregar`, y encendé el
   automático con `/auto on`.
5. Probá el Modo pieza: con Twitch abierto, prendé la tele con su control → en unos segundos la TV-Box sale de Twitch,
   cierra las apps y te avisa. Si no reacciona, mandá `/cec` y pasame lo que responde.

## Lo que no pude probar
Esto se compiló, pero no se probó en los aparatos. Puede hacer falta un ajuste fino en:
- el formato del historial CEC de `dumpsys hdmi_control` en una TV-Box Amlogic. `/cec` y el registro (`PIEZA`)
  muestran lo que se ve;
- que la app de Kick para TV abra el canal con `https://kick.com/<canal>`. Si `/kick_abrir` dice que no reproduce, contame
  qué aparece en pantalla.

## Compilar
Lo compila GitHub Actions (`.github/workflows/mochi-hija.yml`) con la llave `mochi` (desde la 3.0; antes `casita`). Al unir en `main` se publica como
`mochi-hija-2.7-b<n>` y Mochi TV la ofrece como actualización. Si la compilación se lanza a mano desde otra rama, queda como
prerelease `prueba-mochi-hija-…`, que Mochi TV no ofrece.
