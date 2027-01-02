# Mochi Play (antes Mochi Player) — anime, canales y videos de streams para la tele y el celular (com.mochi.player)

> **Mejoras del 2/1/2027 (en `main`):**
> - **Volumen estable** y **subtítulos a tu gusto** (tamaño, fondo, altura) en Ajustes › Sonido y subtítulos y en el reproductor. Dueño:
>   `GustosVideo`. Cada aparato guarda lo suyo. No cambia los subtítulos pegados a la imagen.
> - **Buscar en la tele desde el celular:** en Explorar, el ícono de la tele manda lo escrito a una tele vinculada que tenga Mochi Play a la
>   vista. **Buscar por voz** usa el dictado del aparato; si no hay, el micrófono no se muestra.
> - **Descargas (solo celular):** capítulo o temporada, en la memoria o en la SD, con tope de espacio. Dueño `Descargas`, baja `Bajada`.
>   Van en `files/descargas` o en `Android/data/…/files/.descargas` de la SD, aparte de la caché. Android las borra al desinstalar.
>   «Cargar el video entero» del reproductor es otra cosa: la carga del video abierto, que se limpia sola.
>
> | Herramienta de IA nueva (celular) | Qué hace |
> |---|---|
> | `player_gustos` | volumen estable y aspecto de los subtítulos |
> | `player_descargar` | pone UN capítulo en la cola |
> | `player_descargas` | dice qué hay y pausa o sigue la cola |
>
> Borrar descargas y pedir una temporada entera se hace solo en la app.
>
> **En prueba (rama `claude/mochi-play-62`): «Te toca».** En Viendo y Repitiendo, la tarjeta dice «Te toca el 8» o «Sale el jueves», y se puede
> ordenar por eso. Regla única: `Turno`, en el núcleo. `player_viendo` también lo entrega (`te_toca`), cuando se publique el conector.
>
> Estas tres herramientas ya las entiende la app, pero el conector de Mochi Puente que las ofrece **no está publicado** (rama `claude/mochi-play-62`).
>
> - **Borrado automático** de las descargas ya vistas: apagado de fábrica; espera un día y respeta «Conservar».
> - **Probado en el A55:** bajar un capítulo a la SD, pausar y seguir, verlo y saltar con la red de la app cortada, y borrar los vistos.
> - **Sin probar:** el borrado automático en uso real, la temporada completa, sacar y poner la SD, un corte real de Wi-Fi, cómo suena el
>   volumen estable y todo lo nuevo en la TCL (solo se vio en una tele virtual).

> **6.0 (en preparación, rama `claude/mochi-play`) — Mochi Player y Mochi Guide en una sola app:**
> - Se instala encima de la 5.7 (mismo paquete `com.mochi.player` y misma llave). El ícono abre la app con el diseño de Guide:
>   Inicio, Explorar, Calendario y Biblioteca. El reproductor es el mismo de la 5.7.
> - Los capítulos vistos en cada sitio pasan a la Biblioteca (un solo lugar). Al terminar un capítulo se marca solo, por número
>   de MyAnimeList; en privado no se marca. Avisa con «Deshacer».
> - Inicio muestra «Seguir viendo ▶» con lo que dejaste a medias en el reproductor. La ficha tiene «Reproducir ep. N».
> - Mochi Player ya no existe como app aparte adentro: su portada, cartelera, tendencias, capítulos nuevos, canales, videos y ajustes
>   son pantallas de Mochi Play. El reproductor solo reproduce.
> - Dispositivos (Ajustes › Dispositivos): el celular y la tele con la misma biblioteca, directo por el Wi-Fi (puerto 47811).
> - Actualizar (Ajustes › Actualizar): baja la versión publicada en GitHub, comprueba la firma y Android pregunta. Lo que cuenta
>   cada versión sale de `NOVEDADES.md`: cambiarlo en cada entrega.
> - TMPlayer: en Telegram, comparte `tmplayer-sync.json.gz` con Mochi Play y suma los capítulos vistos con su día y hora. Pregunta
>   antes; la IA no puede hacerlo.
> - Respaldo (Ajustes › Respaldo): el ZIP devuelve también portadas y logos, incluidos los elegidos a mano.
> - Detalle de los cambios: `docs/CAMBIOS.md`. Cómo está ordenado: `docs/ARQUITECTURA.md`.
>
> **IA nueva en la 6.0 (solo celular; necesita la 6.0 en `main` y una versión nueva de Mochi Puente):**
>
> | Herramienta | Qué hace |
> |---|---|
> | `player_viendo` | las series que estás viendo y en qué capítulo vas |
> | `player_proximos` | qué capítulos salen en los próximos días (1 a 14) |
> | `player_marcar` | marca hasta el capítulo N de una serie; solo sube, nunca baja. Si el nombre es dudoso, no marca y pregunta |
> | `player_ver_anime` + `temporada` / `en_que_voy` | «el 10 de la temporada 2 de X» o «el que me toca de X», ubicado con tu biblioteca y su número de MyAnimeList |
>
> `player_avisarme` no cambió de argumentos. Activar pone la serie en «Viendo», que es de lo que avisa la app; quitar la silencia.
>
> **Pendiente:** una herramienta `player_dispositivos` que solo diga cuándo se sincronizó cada aparato. Vincular, desvincular y
> actualizar quedan siempre fuera del alcance de la IA.
>
> Se apagan con el mismo interruptor de siempre. No borran, no importan, no sincronizan, no cambian ajustes ni ven claves.
>
> **5.7 (22/12/2026) — la IA también maneja Mochi Player en la tele:**
> - Por Mochi Hija 3.12 (`PuenteProvider`, permiso DUMP): anime, qué se ve y controles, igual que en el celular. Se apaga sacando
>   Mochi Player de «Apps que Claude puede abrir» en Mochi TV. Herramientas: `player_ver_anime_tele`, `player_control_tele`,
>   `player_estado_tele` (más `player_tele`, `canales_player_tele` y `seguir_player_tele`, que ya estaban).
> - Los enlaces cortos de «compartir» de Facebook abren (la app se presenta con su nombre). Si Facebook no deja ver un video afuera, lo dice al tiro.
> - TikTok no vuelve a empezar solo al terminar. En el celular se puede tocar la página mientras el video no parte.
> - Volver de Inicio o reintentar ya no deja una segunda entrada en «Seguir viendo». Los enlaces IPTV con otro enlace adentro no se cortan.
>
> **5.6 (22/12/2026) — videos de redes por enlace:**
> - Abre enlaces de **Facebook, TikTok, Instagram, X y Streamable** a toda la pantalla, solos y con sonido (`VideoRed`). OK pausa,
>   ← → 10 s (5 si dura menos de un minuto), Atrás sale; mantener OK o MENÚ saca el puntero. En el celular: un toque pausa, dos a un lado saltan.
> - Usa el reproductor oficial para insertar de cada red. Si el dueño del video no deja insertarlo, abre la página pública del video, sin
>   cuenta. Si la red pide iniciar sesión, lo dice: no se piden cuentas, no se copian cookies ni se finge otro navegador.
> - `Enlace` reconoce la red, el video y los enlaces cortos o de compartir (hasta 4 saltos, https, sin salir de esa red). Las salidas
>   (`l.facebook.com`, `/l.php`) no se siguen. Prueba sin Android: `qa/PruebaEnlace.java`.
> - Toma el primer enlace aunque venga con texto o pegado a otro. Compartir desde el celular hace lo mismo.
> - Una página web cualquiera va directo al navegador de Mochi (antes se intentaba dos veces como video).
> - Quedan en «Seguir viendo» con nombre e imagen si la red los da. Lo sacado de una página se guarda con la página, no con el enlace que vence.
> - Por IA no cambia nada: no hay herramienta para abrir enlaces.
> - Registro: `adb logcat -s VideoRed MochiPlayer`. Prueba sin Android: `motor/src/test/.../EnlaceTest.java` (corre en GitHub con `que=revisar`).
>
> **5.5 (22/12/2026) — una sola lógica de diseño:**
> - Lo que sube al desplazarse se desvanece bajo la cabecera, sin la franja con corte duro que había en la tele, en todas las pantallas.
> - Mismos radios, letras, foco, botones y separaciones en todas (reglas en la sección «Diseño»; componentes en `Ui`).
> - Celular: sin franjas negras arriba y abajo; el contenido pasa por detrás de la hora.
> - El globo de Airi elige el lugar donde no tape letras.
> - En las grillas (búsqueda, canales, capítulos) solo se marca lo que tiene el foco: `Ui.aro(grilla, radio)`.
> - El texto junto al título de cada fila y la ayuda del destacado se leen sobre cualquier fondo.
> - Celular: tocar «Saltar opening» o «Siguiente» dejaba el video pegado en 2×; ya no. Acostado, ese botón no se monta sobre los del medio.
> - Las fotos casi negras no se usan de miniatura: queda el afiche.
>
> **5.4 (22/12/2026) — Airi sabe lo que ves, y arreglos vistos en la TCL:**
> - **Airi**: cuenta por dónde vas y cuánto te falta, explica las funciones nuevas sin repetirse, tiene modo normal, callada o apagada,
>   looks de colores y versión chica en el celular (detalle en la sección «Airi»).
> - La TCL fotografía mal los cuadros AV1 (salían miniaturas con ruido): esas fotos se descartan y queda la imagen del sitio (`Images.ruido`).
> - **Caída arreglada en la TCL:** el chip Realtek a veces cerraba la app al sacarle una foto al video (cada 90 s y al salir). En esas
>   teles ya no se le saca foto (`Media.FOTO_PELIGROSA`): la tarjeta usa la imagen del sitio o el afiche, y las miniaturas de la lista
>   salen con decodificador por software. Lo que se pierde ahí: reconocer solo, mientras se ve, de qué anime es un enlace pegado.
> - El minuto también se guarda al pasar a ventana flotante.
> - Trae lo de la 5.3.1 (no publicada): «Seguir» lee la página del capítulo antes de tocarlo.
>
> **5.3 (22/12/2026) — mala red, tele más clara y más por IA:**
> - Al volver el internet ya no espera 12 s a una conexión muerta: a los 7 s sin respuesta abre otro navegador oculto (`PuenteWeb.renovar`).
> - **Tele:** los botones del video son Capítulos, Idioma, Velocidad, Opening y Más; lo demás (imagen, calidad, dormir, caché, enlaces,
>   buscar, información) está en Más. El buffer y la descarga se ven en Información.
> - **IA:** `player_control` suma `saltar` y `velocidad`; `player_avisarme` activa el aviso de capítulos nuevos («avísame cuando salga X»).
> - **5.3.1:** la página del capítulo que ofrece «Seguir» se lee antes de tocarlo, para que parta más rápido.
> - «Seguir viendo» usa la imagen del sitio mientras no hay foto propia.
>
> **5.2 (22/12/2026) — saltos exactos, zoom y otras páginas de verdad:**
> - **Saltar opening, resumen y ending** con los tiempos de AniSkip (gente que los anota por capítulo). Botón, automático o nada: celular,
>   Más › Opening y ending; tele, botón «Opening». Sin tiempos anotados queda el salto fijo de 85 s. A `api.aniskip.com` solo va el número
>   de MyAnimeList, el capítulo y su duración; con «No ofrecer» no se le pregunta nada.
> - **Siguiente capítulo** con cuenta regresiva; ocultarlo (✕, o Atrás en la tele) hace que no pase solo.
> - **Volver de un salto** de 30 s o más: 7 s para arrepentirse (en la tele, ↑).
> - **Velocidad** recordada por serie. **Zoom** con dos dedos hasta 4× en el celular (un dedo mueve, dos toques al centro lo quitan).
> - **Sumar otro sitio** ahora sí es una clase que extienda `FuenteWeb` y agregarla a `TODAS`: entra al reproductor, buscador, ficha,
>   «Capítulos nuevos», avisos e IA. Cada serie tiene una clave: AnimeAV1 usa el nombre a secas (lo ya guardado sirve igual) y los demás
>   `sitio:nombre`. Ejemplo y prueba: `qa/FuentePrueba.java` (solo entra con `QA=1`; la publicación falla si aparece).
>
> **5.1 (22/12/2026) — buscar anime, avisos y dormir:**
> - **Buscar** muestra primero el anime de AnimeAV1 y entiende nombres en español, inglés o japonés («boticaria»; el nombre japonés lo
>   da AniList). **Ficha de anime**: seguir donde ibas, todos los capítulos con lo visto marcado (mantener apretado lo cambia), otras
>   temporadas y orden. También desde «Capítulos nuevos» (mantener apretado) y «Capítulos» en la portada del celular.
> - **Avisarme** (celular, en series en emisión): un aviso por capítulo nuevo. Mira la portada de AnimeAV1 cada 3 h, solo si hay series
>   marcadas (`Avisos`).
> - **Temporizador para dormir**: 15 a 90 min o al terminar el capítulo; baja el volumen de a poco y pausa. En el celular está en «Más»;
>   en la tele, botón «Dormir»; por IA, `player_control` con `dormir` (minutos) o `dormir_al_terminar`.
> - Celular: lo último que veías en grande, canales en un panel sobre el video, «Saltar opening» flotante solo al principio.
> - Series de TMDB: botón «Ver T1 E1» / «Seguir T2 E5».
> - Arreglo: abrir una película de la cartelera cerraba la app en el celular.
> - **5.1.1:** el título de la portada se lee también sobre imágenes claras.
>
> **5.0 (22/12/2026) — anime en nuestro reproductor, y también en el celular (mismo APK):**
> - **AnimeAV1 ya no se ve en el navegador**: lo decodifica ExoPlayer, con reanudar, historial, descarga completa, reconexión y
>   monitor. El sitio entrega los trozos solo a un navegador, así que `PuenteWeb` los baja con un WebView sin ventana (una página
>   propia y vacía en ese sitio, sin navegar, sin copiar cookies ni fingir ser otro) y se los pasa al reproductor. Si algo falla:
>   dos reintentos → el otro audio → el navegador de Mochi en el mismo punto. Nunca en círculos.
> - El video viene en **AV1**: la TCL lo trae por hardware y el celular por software. Un equipo sin AV1 pasa solo al navegador.
> - **Doblado / subtitulado** en Idioma, en el mismo punto y recordado. **Capítulos** del sitio (Lista), anterior y siguiente,
>   **Saltar opening** (+85 s), el siguiente parte solo y ya viene preparado; tras 3 sin tocar nada pregunta «¿Sigues ahí?».
> - «Seguir viendo» muestra una tarjeta por serie (cada capítulo guarda su minuto); al terminar uno queda la del siguiente. Lo visto
>   en el navegador de Mochi también se guarda.
> - Tele: en los créditos, OK pasa al siguiente capítulo (▶❚❚ sigue pausando).
> - **Capítulos nuevos** de AnimeAV1 en Inicio. **Fuente automática** (lo normal): anime japonés en AnimeAV1, lo demás en BingeAPI.
> - **En el celular** (`Movil`, `Tactil`, `Sesion`): portada de pie con barra abajo, ajustes en el engranaje, ventana flotante,
>   botones de los audífonos y pausa si llaman. Gestos: un toque, controles · dos toques a un lado, ±10 s (y suma) · al centro,
>   pausa · mantener, 2× · a lo ancho, buscar · a lo alto, brillo (izquierda) o volumen (derecha) · pellizcar, llenar.
>   Los gestos siguen a TMPlayer (GPL-3.0; solo la idea, el código es propio). En la tele nada de esto existe.
> - Arreglos: volver del standby retoma el video (antes nunca lo hacía) y se guarda por dónde vas cada 20 s.
>
> **Sumar otro sitio:** una clase que extienda `FuenteWeb` (reconocer el enlace, leer la página, nombres de audio, otros capítulos)
> y agregarla a `FuenteWeb.TODAS`. El reproductor no cambia.
>
> **IA en el celular (MCP, vía Mochi Puente 1.10):** `ProveedorIA` (`content://com.mochi.player.ia`, permiso de firma + paquete),
> apagado hasta activar Ajustes › IA › «Permitir que la IA controle esta app» (6.0: único interruptor, solo en el celular). Nunca entrega enlaces: solo nombres e ids.
>
> | Herramienta | Qué hace |
> |---|---|
> | `player_estado` | qué se ve, minuto, audio |
> | `player_ver_anime` | último capítulo o uno exacto; si hay duda de temporada, no abre y lista |
> | `player_buscar_anime`, `player_anime_nuevo` | buscar sin abrir; lo recién salido |
> | `player_canales`, `player_ver_canal` | canales IPTV por nombre |
> | `player_seguir` | lo último que veías, o algo del historial |
> | `player_control` | pausa, seguir, siguiente, anterior, adelantar, retroceder, ir_a, doblado, subtitulado, dormir, dormir_al_terminar, saltar, velocidad |
> | `player_avisarme` | activar: pone la serie en «Viendo» y avisa de sus capítulos; quitar: la silencia, sin tocar tu avance |
> | `player_cartelera` | Muvix |
>
> **Falta probar (22/12):** la 5.0 en la TCL real (AV1 por hardware, arranque en frío). Probado en el celular y en emuladores.
>

> **4.6 (22/12/2026) — AnimeAV1 en el catálogo, y sin PlayLatin:**
> - **AnimeAV1 es fuente del catálogo** junto a BingeAPI (Fuente → AnimeAV1): solo anime japonés, subtitulado. Ubica el capítulo por su fecha
>   de emisión con AniList y comprueba el número de MyAnimeList que publica la página. Si no coincide o el capítulo no
>   está, lo dice y no abre nada parecido. Funciona con temporadas partidas y con la numeración corrida de TMDB.
> - **Se quitó PlayLatin**: no muestra el video si la red bloquea anuncios (p. ej. DNS de AdGuard en la tele). Si la tenías
>   elegida, queda BingeAPI. Las notas de versiones viejas que la nombran ya no aplican.
> - BingeAPI abre sin esperar el ID de IMDb (solo lo usaba PlayLatin).
> - **Audio en AnimeAV1:** ↓ abre Opciones: «Japonés con subtítulos» o «Doblado al español», cuando el capítulo trae los dos.
>   Sigue en el mismo punto y recuerda tu elección; si un capítulo no está doblado, avisa y va subtitulado. (↓ ya no atrasa 60 s.)
> - **Monitor de FPS y cortes** (Ajustes u Opciones): cuántas veces se detuvo a cargar y por cuánto tiempo, sin contar el
>   arranque ni los saltos. En BingeAPI solo cortes: el sitio no deja leer los FPS.
> - Si BingeAPI no parte en 25 s o no tiene el título, se explica y se ofrece **«Otro servidor»**.
> - BingeAPI sigue en el mismo punto al cambiar servidor o subtítulos (el sitio a veces volvía al inicio).
> - El reproductor web ya no escribe en el archivo de ajustes de la app (podía pisar historial y listas).
> - Por IA (Mochi Puente) no hay herramientas nuevas: la fuente se elige en la tele.
>
> **4.5 (22/12/2026) — AnimeAV1 y enlaces HLS dentro de páginas:**
> - Abre `animeav1.com/media/<nombre>/<número>` y `player.zilla-networks.com/m3u8/<id>`: parte solo, en pantalla completa y con
>   el título sacado del enlace («Psyren · 9»). El `.m3u8` que pide la página se ve en una página mínima propia dentro del
>   navegador de Mochi (`WebVideoActivity`); si falla, vuelve al reproductor del sitio, manejado con teclado (TAB, ESPACIO, flechas).
>   No copia cookies ni cambia el navegador. Corrige las barras duplicadas que impedían abrir enlaces directos desde la 4.4.
> - Control: OK pausa, ←/→ 10 s, ↑/↓ 60 s, MENÚ muestra el monitor de FPS. En una página: mantener OK alterna el puntero.
> - **Monitor de FPS** (Películas y series → Ajustes): FPS, resolución, cuadros perdidos y buffer.
> - **Páginas web · video en Mochi Player** (mismos Ajustes): según la red, siempre o nunca.
> - La clave de TMDB viene al compilar (secreto `TMDB_API_KEY`): ya no se pide, y la portada también la usa.
> - En AnimeAV1 y zilla ya no vale el aviso de la 4.2 sobre Cloudflare.

> **4.2 (22/12/2026, revisión de seguridad):** se ofrece para enlaces HLS sin extensión (`…/m3u8/<código>`, `…/hls/…`);
> un enlace que falla ya no se guarda como «lista de canales» basura; dentro de las listas solo se aceptan direcciones de red
> (nada de `file://` ni `content://`). Ojo: algunos sitios (p. ej. player.zilla-networks.com) protegen los segmentos con un
> desafío de Cloudflare: la lista entra pero el video no, y eso no lo puede resolver ningún reproductor.

## Versión actual: 4.1 (versionCode 26) — 17/12/2026
Arreglos de seguridad, sin cambios de funciones a la vista:
- **Listas IPTV protegidas:** `ListsProvider` ahora pide el permiso `com.mochi.player.permission.LISTS` (de firma):
  solo lo leen las apps firmadas con la llave `mochi`. **Mochi Home necesita declarar ese permiso** para seguir
  mostrando «Canales» (ver «Canales en el Panel Casita» abajo). Solo entrega listas que tengas guardadas.
- **Enlaces desde otras apps:** solo se aceptan `http`, `https`, `rtsp`, `rtmp` y `ftp` (nada de `file://` ni
  `content://`). Las cabeceras (`headers` o `url|Cabecera=valor`), `iptv_list` y `enqueue` solo valen si el enlace
  viene de una app `com.mochi.*` con la misma llave, del propio reproductor o de `adb`.
- **FTP:** se rechazan enlaces con saltos de línea escondidos (`%0D`/`%0A`) en la ruta, el usuario o la clave.
- **Cartelera de Muvix:** el WebView invisible solo carga cosas de `muvix.cl` (y subdominios) y de unas pocas
  bibliotecas públicas (jQuery, Bootstrap, cdnjs, jsDelivr, unpkg); lo demás se bloquea y nunca mezcla `http` en
  páginas `https`. Si la cartelera deja de armarse: `adb logcat -s MuvixRender` muestra qué se bloqueó.
- **Revisar señal:** usa 6 hilos (y 4 en la segunda pasada) en vez de 10 + 6, y se corta al cerrar la app o al
  borrar la lista que se estaba revisando.
- **Importar:** se saltan los archivos con nombres raros (`..`, `/`) o que apunten fuera de la carpeta.
- `allowBackup="false"`: los datos de esta app ya no salen con `adb backup`. El paso de la 3.2.2 a la 4.0 no cambia
  (respalda la app vieja `com.casita.player` y los datos entran por la carpeta `importar`).

## Versión 4.0 (versionCode 25) — 09/12/2026
- **Paquete nuevo: `com.mochi.player`** (antes `com.casita.player`) y **firma `casita`**, como las demás Mochi Apps
  (antes tenía llave propia). Android la toma como otra app: hay que **desinstalar la vieja una vez**.
- **Trae tus datos de la versión anterior:** listas, favoritos, historial, «Seguir viendo», logos y ajustes se pasan
  con `adb backup` (pasos abajo). Lo único que no pasa es la clave de TMDB (iba cifrada con la llave de la app
  vieja): se vuelve a cargar con `SetupReceiver`.
- Mochi Home 7.0 la abre con el paquete nuevo.
- Sin cambios de funciones.

### Pasar de la 3.2.2 a la 4.0 sin perder nada
Desde Termux o un PC con `adb` y `python3`. El `adb backup` pide confirmar en la tele (con el control).
```
adb connect <IP>:5555
adb backup -noapk -f player.ab com.casita.player
dd if=player.ab bs=24 skip=1 | python3 -c "import zlib,sys;sys.stdout.buffer.write(zlib.decompress(sys.stdin.buffer.read()))" | tar xf -
adb install MochiPlayer-4.0-b<n>.apk
adb shell mkdir -p /sdcard/Android/data/com.mochi.player/files/importar
adb push apps/com.casita.player/sp apps/com.casita.player/f /sdcard/Android/data/com.mochi.player/files/importar/
adb shell am force-stop com.mochi.player
adb shell monkey -p com.mochi.player 1          # al abrir, importa y borra la carpeta «importar»
adb shell am broadcast -n com.mochi.player/.SetupReceiver --es tmdb_key "TU_CLAVE"
adb uninstall com.casita.player
```
Revisa que estén tus listas y favoritos antes del `uninstall`. Si algo falla, la app vieja sigue instalada y la
carpeta `importar` se puede volver a subir. En el registro: `adb logcat -s Importar`.

## Versión 3.2.2 (versionCode 24) — 29/11/2026
- Sin el título de la sección arriba a la izquierda («Inicio», «IPTV»…): la barra lateral ya marca dónde estás.
- Brillo de fondo mucho más fuerte: la pantalla toma el color de la película elegida (antes casi negro).

## Versión 3.2.1 (versionCode 23) — 29/11/2026
- Arreglo: al bajar por las filas, el destacado («Ver ahora») se dibujaba encima del título «Inicio». Ahora las filas
  se recortan bajo la cabecera.
- Arreglo: el nombre del destino de la barra salía encima del ícono; ahora aparece a la derecha de la barra.

## Versión 3.2 (versionCode 22) — 29/11/2026
Nuevo aspecto con el lenguaje visual de la tele de **Mochy Music** (github.com/realidkroo/mochy-music, de realidkroo,
GPL‑3.0). Se tomó solo la idea visual (colores, foco, movimientos, desenfoque); el código es propio, en Java sin
Compose, y **no cambia ninguna función ni tecla**.
- **Colores**: fondo negro, tarjetas casi negras, grises para lo secundario y foco blanco. Celeste para «lo actual»
  (progreso, horarios). Los colores de estado (preventa, en vivo, error) siguen iguales.
- **Carátulas sin caja**: la imagen con el nombre debajo; al elegirla crece un 6 % con un muelle firme y aparece un
  **anillo blanco con separación** (se ve también sobre carátulas claras). Botones y píldoras: vidrio blanco al
  14 % (el principal al 30 %) y, con foco, blanco lleno con letras negras.
- **Fondo grande del Inicio**: la imagen de la película destacada queda arriba a la derecha y se funde a la
  izquierda y abajo, detrás de toda la portada (el destacado ya no es un recuadro). Al quedarte quieto 0,35 s en
  una carátula, su imagen pasa al fondo con un fundido de 0,7 s. Al bajar por las filas la imagen se hunde y se
  apaga, pero queda un **brillo desenfocado** de lo elegido en toda la pantalla.
- **Barra lateral flotante**: píldora de vidrio centrada a la izquierda, solo con íconos; el nombre del destino
  aparece en una píldora al lado mientras está elegido. Sigue a la izquierda y con las mismas teclas.
- **Movimiento**: una sola curva (sale rápido, aterriza suave). Las filas suben y aparecen una tras otra al entrar
  a una sección (no al refrescar); las páginas (Inicio, Buscar, Cartelera) entran creciendo desde el 96 %; en el
  destacado, el texto nuevo sube y aparece. Las filas se desvanecen al pasar bajo la cabecera.
- **Ventanas esmeriladas**: detrás de las ventanas y menús se ve la portada desenfocada y oscurecida (sobre un
  video queda el velo oscuro de siempre). Desenfoque propio y barato (imagen de 200 px difuminada), porque la TCL
  es Android 11 y no tiene el desenfoque del sistema.
- Títulos de las filas más chicos y grises con su flechita; letras un poco más juntas, como en Mochy.

## Versión 3.1 (versionCode 21) — 29/11/2026
PlayLatin más cómodo (solo con lo que documenta playlatinsrc.co/docs):
- **Arranca solo**: al quedar listo (`ready` / `loadedmetadata`), si no partió, la app le manda `play` (y reintenta).
- **Imagen limpia**: se abre con `controls=0` (sin los íconos del sitio encima); se maneja con la cruceta
  (OK pausa, ←/→ 10 s, ↑ info con el tiempo, ↓ opciones). En ↓ Opciones: «Controles de PlayLatin: visibles/ocultos»
  (se recuerda y retoma donde ibas).
- **Vigía de trabas**: si el tiempo no avanza 8 s mientras reproduce, manda `seek` al mismo punto y `play`; a la
  tercera sugiere otro audio o BingeAPI.
- Calidad: PlayLatin no documenta ningún parámetro de calidad o resolución (depende del servidor del sitio); para
  más calidad, ↓ Opciones → «Ver en BingeAPI (4K / HD)».

## Versión 3.0.2 (versionCode 20) — 29/11/2026
- Arreglo: la 3.0.1 se cerraba al abrir (la ficha se ocultaba antes de que existiera el área de contenido).

## Versión 3.0.1 (versionCode 19) — 29/11/2026
- Barra lateral sin el logo «M»; destinos centrados en la barra y nombres centrados bajo su ícono.
- **Ficha de película o serie al estilo de las tiendas de streaming**: la imagen de fondo ocupa toda la pantalla y
  se funde a la izquierda y abajo; arriba el tipo (PELÍCULA / SERIE), el título grande, año y nota, el resumen y los
  botones. Mientras se ve la ficha se esconden el buscador y el título (Atrás vuelve a los resultados). En las
  películas la información queda abajo a la izquierda; en las series, «Temporadas» al costado sin recuadro (la
  elegida con píldora tonal) y los capítulos en grilla con imagen, sin cajas.

## Versión 3.0 (versionCode 18) — 29/11/2026
Rediseño integral para Google TV con Material 3 Expressive (tema oscuro), sin quitar funciones.
- **Sistema de diseño central** (`Ui.java`): colores tonales, tipografía, espacios, radios, áreas seguras, foco y
  animación en un solo lugar. `PlayerActivity` (ACCENT, TEXT, CARD…) son alias de esos tokens; `button`, `surface`,
  `expressive` y `box` salen de ahí, y el reproductor web (`EmbedActivity`) usa los mismos.
- **Íconos vectoriales** (`Ui.Icon`, trazos al estilo Material Symbols) en la barra, los botones, las tarjetas de
  acción, los buscadores y las opciones (la elegida lleva ✓ de ícono).
- **Barra lateral (Navigation Rail)** en vez de las pestañas de arriba: Inicio · Buscar · IPTV · Videos. ↑ ↓ dentro
  de la barra, → entra al contenido (donde estabas), ← en la punta de una fila vuelve a la barra, Atrás: barra →
  Inicio → salir. La sección elegida queda marcada con su píldora.
- **Scroll alineado**: al subir o bajar, la fila elegida queda entera bajo la cabecera (título + tarjetas). ↑ ↓ en el
  contenido nunca saltan a la barra ni se pierden.
- **Destacado del Inicio sin ‹ ›**: ← → cambian la película (entra deslizándose), los puntos muestran la posición,
  OK = ver ahora, mantener OK = ficha.
- Ventanas con velo y entrada con muelle; avisos como snackbar (superficie inversa); botones principales rellenos y
  secundarios tonales. Se quitaron los accesos repetidos a «Películas y series» (ahora están en Buscar de la barra).
- Airi sigue igual: camina, mira lo elegido, se aparta para no taparlo y comenta cada sección.

## Versión 2.5 (versionCode 17) — 29/11/2026
- **Segunda fuente: PlayLatin** (`PlayLatin.java`, rutas de playlatinsrc.co/docs). En la ficha y en Ajustes: **Fuente**
  (BingeAPI / PlayLatin) y, para PlayLatin, **Audio** (latino, castellano, subtitulado). Usa el ID de IMDb que da TMDB.
  Dentro del video, ↓ Opciones cambia de fuente (o de audio) con el mismo título, temporada y capítulo.
  Control con su API de mensajes (play, pause, seek) y sus eventos (`playlatinsrc:…`).

## Versión 2.4.1 (versionCode 16) — 29/11/2026
- Arreglo: las flechas ←/→ quedaban atrapadas en las grillas y listas (capítulos ↔ temporadas, canales ↔ grupos de IPTV)
  por el freno de filas de la 2.2. Ahora las grillas y listas manejan sus propias flechas y en su borde pasan al lado.

## Versión 2.4 (versionCode 15) — 29/11/2026
- **Series:** la ficha deja la información compacta arriba; abajo, ocupando todo el espacio, las **temporadas en una
  columna lateral** (con su número de capítulos) y los **capítulos en una grilla de 3 columnas** con su imagen de TMDB,
  número, nombre y duración. Al recorrer las temporadas se carga la que queda quieta. Airi cuenta el resumen de cada
  capítulo al pararse en él.

## Versión 2.3.1 (versionCode 14) — 29/11/2026
- Arreglo: las funciones no aparecían porque la ficha que manda el servidor viene envuelta distinto de la guardada por el
  navegador. Ahora, si no se encuentra el bloque, se leen los **enlaces de compra** (`cinemacode=02`, con su hora) y la
  sala/formato que los preceden (`MuvixParse.sessionsByLinks`). Si aun así no hay, la ficha muestra qué trajo la página.

## Versión 2.3 (versionCode 13) — 29/11/2026
- **Cartelera unificada:** cada película aparece una vez con todas sus versiones (2D, 3D, Aera, Infinity Vision…).
  La carátula dice cuándo hay funciones («Hoy 16:00 · 19:40 · 22:00», «Mañana 11:00», «Desde jue 17 dic 12:20»).
- **Ficha:** venta de entradas (preventa abierta / a la venta, con las fechas), días como «Hoy · 20», «Mañana · 17»,
  y para el día elegido una fila por sala y formato con sus horarios (en «Hoy» sin las que ya pasaron). QR al elegir.
- Si la ficha de muvix.cl no trae las funciones en el HTML, se lee ya armada (WebView invisible), como la portada.

## Versión 2.2.1 (versionCode 12) — 29/11/2026
- En grillas y listas (canales, resultados), Airi sigue la tarjeta elegida, no la grilla entera.

## Versión 2.2 (versionCode 11) — 29/11/2026
- **Airi nueva, con el motor de Mochi Home:** camina sobre la pantalla con pasos reales, **mira lo seleccionado**
  (16 direcciones), comenta cuando el foco se queda quieto (0,65 s, no en cada tecla), y si está libre patrulla,
  se asoma, gira, se estira o cuenta algo útil de la pantalla (preventas, estrenos, consejos). **Nunca tapa lo
  seleccionado**: si queda encima se corre a un costado, y el globo cambia de lado o espera. Sin franja reservada.
- **Flechas mantenidas:** en una fila (carátulas, botones, pestañas) ←/→ recorren solo esa fila y se detienen en las
  puntas; el foco ya no salta a otra fila ni a las pestañas.

## Versión 2.1 (versionCode 10) — 29/11/2026
- **Airi abajo:** vive en una franja propia al pie de la pantalla (Inicio, IPTV, Películas y series, ficha de cine), más chica,
  camina hasta debajo de lo que tiene el foco y habla ahí; el contenido termina arriba de la franja y ya no la tapa.
  Con un video puesto sigue como antes. Las pestañas y el reloj subieron.
- **Inicio = cartelera y películas:** destacado, Muvix (cartelera y próximamente), estrenos y tendencias de TMDB y Buscar.
  Seguir viendo está en **Videos**; los canales, en **IPTV**. Desde la 6.0, un enlace se pega en el buscador de **Explorar**.
- **Muvix con datos de TMDB** (`MuvixTmdb`): carátula y fondo de TMDB (cargan más rápido), nota y sinopsis; se busca cada
  título una vez y queda guardado.

## Versión 2.0.1 (versionCode 9) — 29/11/2026
- Arreglo: la portada de muvix.cl arma la lista de películas con JavaScript (el servidor la manda vacía). Ahora se lee
  ya armada con un WebView invisible (`MuvixRender`); las fichas con horarios se siguen leyendo directo. El aviso de
  error ahora dice el motivo.

## Versión 2.0 (versionCode 8) — 29/11/2026
- **Inicio nuevo** (Material 3 Expressive, para la tele): destacado con fondo de TMDB, accesos rápidos (abrir enlace,
  pegar y ver), cartelera de **Muvix** con preventas y próximos estrenos, estrenos y tendencias de TMDB.
- **Ficha de cine** con todas las funciones por día, sala y formato, y **QR para comprar** en el teléfono.
- Encabezados de sección más grandes en todas las pestañas. Pendiente: rediseño de la pestaña IPTV y versión para teléfono.

## Versión 1.6 (versionCode 7) — 28/11/2026
- Más fluido: «HD primero» por defecto (4K queda como opción), prioridad alta para el WebView y sin animaciones con el
  video andando. ↓ en modo control abre Opciones para cambiar servidor o subtítulos sin salir (retoma donde ibas); ↑ muestra el servidor.

## Versión 1.5 (versionCode 6) — 28/11/2026
- Mantener OK cambia entre modo control y puntero (sirve con el control del teléfono, que no tiene MENÚ).
- Subtítulos en español con respaldo de OpenSubtitles (`sub_os=1`); servidores «4K primero» por defecto
  (quien tenía guardado 94 pasa a esa lista); arriba se ve qué servidor suena y su calidad documentada.

## Versión 1.4 (versionCode 5) — 28/11/2026
- Ajustado a la documentación de BingeAPI: embed en iframe con sus atributos, control con su API de mensajes (OK pausa,
  ←/→ 10 s, ↑/↓ volumen; MENÚ: puntero), avisos de servidor y de error del reproductor, lista de servidores documentados
  (uno o varios en orden) y sin temporada 0.

## Versión 1.3 (versionCode 4) — 28/11/2026
- **Películas y series** (nuevo): buscar con Enter, resultados con imagen, nombre, año y tipo; en las series, temporada y
  episodio; subtítulos en español y servidor preferido (opcional). Se ve el **embed público de BingeAPI** en un WebView a
  pantalla completa (`EmbedActivity`, proceso `:web`), con puntero manejable con la cruceta y PiP. Metadatos de TMDB si hay
  clave cargada en la tele; si no, búsqueda por ID de IMDb/TMDB.
  El reproductor de siempre no cambió.

## Versión 1.2 (versionCode 3) — 10/11/2026
- **Portada con pestañas: Inicio · IPTV · Videos.** Atrás: de las tarjetas a las pestañas, de ahí a Inicio, y recién ahí sale.
- **Recientes separados:** canales (`chrecents`, con logotipo) y videos (`recents`, con miniatura, duración y dónde quedaste).
- **IPTV:** varias listas a la vez (Añadir lista); cada lista muestra Buscar, Todos, sus Favoritos y sus **grupos**.
  Si la lista no trae grupos, se ordena sola por el nombre del canal (`Iptv.autoGroup`: Deportes, Noticias, Radios, Música…).
  - **Favoritos** (★): por lista y todos juntos. **Grupos propios** («Mis grupos») con canales de cualquier lista.
    Todo con *mantener OK* sobre un canal (añadir/quitar, «poner primero»). Guardado en prefs `cols`.
  - Opciones de la lista (⚙ o mantener OK en «Todos»): revisar señal, actualizar, renombrar, borrar (con confirmación).
- **Videos:** «Seguir viendo» (6) + Historial (hasta 30). Mantener OK: desde el principio, averiguar qué anime es,
  ponerle nombre, quitar del historial.
  - **Nombre de serie y capítulo:** del nombre del archivo («Serie - 05.mp4»), del título que traiga el video, o
    reconociendo la miniatura en **trace.moe** (solo anime; se envía solo la foto, hasta 3 intentos). Guardado en prefs `meta`.
- **Airi:** se para sobre la pestaña elegida; al cambiar de pestaña corre hasta ella, «busca» el contenido y cuenta
  lo que encontró; comenta la búsqueda, los grupos, los favoritos y cuando reconoce una serie.
- Probado en la tele: portada, pestañas, grilla con grupos. **Sin probar todavía** (la tele estaba en uso): ventanas de
  favoritos/grupos, pestaña Videos y el reconocimiento de anime.
- Pendiente conocido: el orden automático a veces se equivoca (p. ej. «VClassicTV Tropical» cae en Cine y series,
  «EnerGeek Radio» en Infantil) y «Variados» queda muy grande.

### Historial corto
- 1.1: primera portada (Seguir viendo / Canales / Listas), grilla con logotipos, buscador, revisión de señal.

## Airi
- **En la tele** se para solo en espacios vacíos (nunca sobre textos, portadas o lo elegido) y comenta lo que tienes elegido.
  Su botón está en la barra, junto a Ajustes; la tecla MENÚ también la llama. Cuenta lo tuyo, curiosidades y adivinanzas
  (llámala otra vez para saber la respuesta). **En el celular** vive sobre la barra de abajo: tócala.
- **Dónde se para:** `AiriLugar` (cálculo puro) y `AiriLee` (lee la pantalla). Si una imagen nueva no usa `Cover`, lleva `Modifier.esImagen()`.
- **Sabe** por dónde vas en cada anime, cuántos capítulos te faltan, si salió uno nuevo, si está doblado y si la serie sigue en
  emisión; también cartelera, estrenos y canales. Solo usa lo que la app ya tiene: no pregunta nada a internet ni manda nada afuera.
  Sus notas quedan en el aparato (prefs `airi`: `series`, `dicho`, `modo`, `look`). Lo visto en privado no se anota ni se comenta.
- **No se repite:** cada frase tiene una espera y un tope (`AiriSabe.Memoria`). Explicar una función: máximo 2 veces, y nunca dos
  explicaciones en 6 h. Entre dos ideas pasan 75 s como mínimo. Si no hay nada nuevo que decir, no habla.
- **Momentos:** saludo según la hora y las fiestas, cuánto queda al pausar, el temporizador si es tarde (una vez por noche, al
  partir), felicitación al terminar el último capítulo, aviso si se cae el internet. A los 4 min sin tocar nada se duerme y no redibuja.
- **Dónde está:** en toda la app (celular: sobre la barra de abajo; tele: en espacios vacíos) y sobre el video. Nunca tapa lo elegido.
- **Cuánto habla:** Ajustes › Airi, para toda la app. Normal, callada (solo responde si la tocas) o sin Airi.
- **Look:** original (lo de siempre), según la fecha (Navidad, Fiestas Patrias, Halloween) o uno fijo.
- **MCP:** Airi no tiene herramientas propias para la IA; su modo y su look se eligen en la app.

## Diseño
Las reglas están en `docs/ARQUITECTURA.md` («Diseño») y las vigila `DisenoTest`. La base es `Theme.kt`; `Ui.java` usa los mismos
colores y letra para el reproductor.

## Compilar y firmar
Desde la 6.0 (Mochi Play) es un proyecto Gradle de tres módulos (`nucleo`, `motor`, `app`; ver `docs/ARQUITECTURA.md`).
Compila y firma GitHub Actions (`.github/workflows/mochi-player.yml`): en `main` queda en Releases como `mochi-player-<versión>-b<n>`;
en una rama, como `prueba-mochi-player-…`. A mano desde Actions: `que=revisar` corre las pruebas y revisa los tipos sin armar el APK;
`que=apk` arma y firma. **Cada versión sube `versionName` y `versionCode`** en `app/build.gradle.kts`.
Se prueba en los aparatos de Nacho (celular y tele), no en emuladores. Ya no hay `build.sh` ni `libs/`: Media3 1.11.1 viene de Maven.

**Firma:** desde la 4.0, la llave `mochi` de todas las Mochi Apps (solo secretos `MOCHI_*`).
Hasta la 3.2.2 usaba una llave propia (`firma/player.keystore`, alias `app`, SHA-256 `B6:B1:11:BD:…:3B:14:7D`); queda guardada solo como historia.

---

## Notas de la versión 1.0
Última actualización: 9 de noviembre de 2026 · versión 1.0

- **Dónde vive:** Android TV de 32 bits, por `adb connect <IP>:<puerto>`.
- **Código:** `/root/player` · compilar con `sh build.sh` → `out/Player.apk` (sin Gradle; Media3 1.11.1 en `libs/`, bajado con Maven desde `deps/pom.xml`).
- **Probar por ADB:** `adb shell am start -a android.intent.action.VIEW -n com.mochi.player/.PlayerActivity -d "<url>"`
  Extras: `title`, `headers` (JSON), `mode` (`auto`/`live`/`vod`), `position_ms`, `enqueue` (true = añadir a la lista).

| Archivo | Qué hace |
|---|---|
| `PlayerActivity` | Todo lo que se ve: portada, menú, paneles, teclas, lista de capítulos, navegador IPTV, vigilante de atascos |
| `Media` | Caché en disco (tope elegible, siempre deja 700 MB libres) y fuentes de datos |
| `Prefetcher` | Descarga en segundo plano: video entero si cabe, o una ventana por delante; precarga del capítulo siguiente |
| `FtpDataSource` | `ftp://usuario:clave@servidor/ruta` |
| `Iptv` | Listas M3U de canales: leer y guardar varias |
| `Airi` | La compañera del Panel Casita (misma hoja de animaciones, `assets/airi.webp`): se dibuja, camina, habla y descansa |
| `AiriSabe` | Lo que Airi sabe decir y cómo elige sin repetirse. Lógica pura, se prueba con Java local |
| `AiriCuenta` | Curiosidades, adivinanzas y comentarios de lo elegido. Si falta un dato, esa frase no se dice |
| `AiriGuia` | Une a Airi con la app: junta los datos (en segundo plano), decide cuándo habla, modo y look |
| `AiriMini`, `AiriLooks` | Airi chica del celular; los colores de Mochi Home sobre la misma hoja (`assets/airi_mask.bin`) |

Diseño: el mismo del Panel Casita (`com.mochi.home`): superficies oscuras con degradado, Google Sans, foco expresivo.

**Panel Casita:** su «Buscar» abre los enlaces de video directo aquí. Código v6.2 y llave de firma en `/root/atajo-src`; en la tele corre la v6.3 parchada (`/root/atajo-src/v63`: reconstruir con `apktool b` y firmar con `codigo/debug.keystore`).

Pendiente: SMB, mostrar los canales IPTV dentro del Panel Casita, audio AC3/DTS si aparece.

## Canales en el Panel Casita
- `ListsProvider` (`content://com.mochi.player.lists/lists|groups|channels`) entrega las listas IPTV guardadas; el panel (v6.4, página «Canales» dentro de Aplicaciones) las muestra y abre el canal aquí con los extras `iptv_list` e `iptv_group`.
- Desde la 4.1 el proveedor pide el permiso de firma `com.mochi.player.permission.LISTS`. Mochi Home (firmada con
  la misma llave `mochi`) debe tener en su manifiesto
  `<uses-permission android:name="com.mochi.player.permission.LISTS"/>`. Si Home se instaló antes que el
  reproductor 4.1, hay que reinstalar (o actualizar) Home después para que Android le dé el permiso.
- **TCL bloquea el arranque en segundo plano:** sin `adb shell appops set com.mochi.player APP_AUTO_START allow` el panel no puede leer los canales si el reproductor está cerrado.
- El panel ahora se compila desde `/root/atajo` (`sh build.sh` → `out/Panel.apk`, misma llave `debug.keystore`).

## Panel Casita v6.5 (`/root/atajo`)
- Páginas: Inicio, Cámara, Aplicaciones, Tiempo, Clima, Sistema. Entradas y Avisos son secciones de Sistema.
- Mantener OK: en una app abre la hoja de opciones (`appSheet`); en Internet y Memoria despliega detalles (`toggleDetails`); en un aviso lo descarta; en Apagar cancela el temporizador; en Noche lo apaga; en Protector abre sus ajustes.
- No se puede abrir por ADB: hay que mantener Home en el control.
- v6.7: la cámara del panel usa Media3 y se conecta apenas se abre el panel (`preloadCamera`); el `build.sh` del panel toma `libs/` y `build/libdex/` de este proyecto, así que hay que compilar primero el reproductor. Tiempos en `adb logcat -s atajo.cam`.
