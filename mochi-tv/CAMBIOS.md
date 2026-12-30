# Cambios de Mochi TV

## 5.17
- Firebase (FCM): Cloudflare le pide a Google que despierte a Mochi TV cuando hay un aviso; ella lo recoge por Casa y se va. Sin
  servicio fijo no sale en «aplicaciones activas» ni deja una notificación permanente.
- La conexión fija (`EscuchaService`) queda de respaldo: se apaga recién cuando una prueba da la vuelta completa, se vuelve a probar
  cada 3 h y regresa si fallan dos (o pide abrir la app). El acuse de cada aviso sale después de mostrarlo. `RecogerJob` recoge cada 3 h por si un aviso no llegó.
- Necesita el conector 1.16.0. La Hija no cambia.
- **Dirección tomada por otra tele** (tras reiniciar el router): si contesta 401, la orden va por Casa, cuya respuesta trae la dirección
  nueva (`Transport.Ajena`). Antes de subir un APK por Wi‑Fi se comprueba que sea la tele elegida.
- Ajustes: «Acerca de» pasa a llamarse «Actualizar», con el botón de buscar a la vista y las novedades antes de instalar.
- **Control por IA (MCP):** sin cambios. Instalar sigue fuera del alcance de la IA.

## 5.16

- **Sin Telegram:** fuera de casa todo va por Cloudflare (`Casa.java`). Se fueron «Bot de Telegram» de Ajustes y el camino por los bots. Al
  abrirse por primera vez borra del celular el token y el canal, también de la copia de claves de cada tele. Las copias cifradas viejas se
  pueden seguir importando (se ignora lo de los bots). Los enlaces de Telegram siguen abriendo TMPlayer.
- Una orden que llegó a la tele por Wi‑Fi y perdió la respuesta ya no se repite por fuera (mismo id por los dos caminos).
- Al quitar la única tele, el conector se entera igual, aunque en ese momento no hubiera conexión.
- **Control por IA (MCP):** sin cambios.

## 5.15

- **Fuera de casa por Cloudflare** (`Casa.java`): Wi‑Fi → Casa → Telegram (de respaldo, por ahora). Las teles ya vinculadas se registran solas
  la primera vez que se abre Mochi TV en casa con la Hija 3.14. Capturas, ajustes, avisos y APK de hasta 60 MB.
- **Añadir una tele:** mismo número en los dos y «Sí». Sin código, bot ni token. Sale BouncyCastle y la vinculación por ADB.
- **Aviso de directo** con la foto de lo que muestra la tele.
- Control: desde fuera de casa funcionan los botones; el touchpad, solo en casa.
- **Control por IA (MCP):** sin cambios. Vincular e instalar siguen fuera del alcance de la IA.

## 5.14

- **Un solo estilo**, el Mochi Diseño: se fue Cajita (quien lo tenía pasa solo). Fondo con barra «Negro» (0 a 100).
- **Inicio:** atajos Apps, Enlace e Instalar, y tus rachas con «en peligro». Pausa y volumen van siempre a la tele elegida arriba
  (antes, con un aparato ADB elegido en Control, se iban a ese aparato).
- **Control:** botones redondos y anterior · pausa · siguiente (también por ADB).
- **Ajustes:** Apariencia · Esta tele · Control por IA · Dispositivos · Acerca de · Registro. Fuera núcleo propio, órdenes del bot y
  textos de Shizuku. «Claves» pasa a «Cambiar de celular» dentro de Dispositivos.
- **Sesión de Twitch única:** iniciada sí o no. Para poner otra hay que cerrar la que está; cerrarla la borra de la tele (con sus
  rachas) y del celular, y si la tele no contesta no se da por cerrada.
- **Control por IA por app**, en la ficha de cada app. Si la tele estaba apagada al cambiarlo, se le avisa cuando vuelve.
- **Novedades:** antes de actualizar se ve qué trae (junta las versiones saltadas) y después de actualizar también.
- **Notificaciones nuevas:** directo con imagen grande y racha, avance de la descarga y una sola por tele y tema.
- **Registro:** guarda una semana (tope 16 MB) y se arma directo en archivo.

## 5.13

- **«Abrir en la tele» con el estilo de la app.** Al compartir un enlace sube una hoja que dice qué es (video de Facebook,
  canal de Pluto TV, video directo…), dónde se abre y en qué tele. El enlace completo ya no ocupa la pantalla: se ve solo
  el sitio y se despliega al tocarlo. En YouTube muestra título y foto.
- **Elige la tele ahí mismo**, sin cambiar la que manejas en la app. Dice cuál contesta y cuál no.
- La misma hoja muestra enviando, listo (se cierra sola) o el error en palabras simples, con «Reintentar».
- **Facebook, TikTok, Instagram, X, Vimeo, Dailymotion, .m3u8 y otras webs** se abren en Mochi Player (pide Mochi Hija 3.11
  en esa tele; si no la tiene, avisa antes de mandar). YouTube, Twitch, Kick, Pluto TV y Telegram siguen en sus apps.
- Si vienen varios enlaces pegados toma el primero, y un sitio que se hace pasar por otro se muestra como lo que es.
- Los canales de Pluto TV compartidos con nombre ahora sí abren (se cambian por su id).
- Los clips y videos guardados de Twitch avisan que la tele aún no los abre (antes abría un canal equivocado).
- Nuevo en Inicio: **Enlace**, para pegar uno copiado. El portapapeles se lee solo al tocar el botón.

## 5.11 (revisión de seguridad, 22/12/2026)

- La puerta de Mochi Puente (`PuenteProvider.call`) exige el permiso de firma mochi (Android no lo aplicaba a `call()`).
- «Apps que Claude puede abrir» vale también por el camino del celular, con las reglas del directo: `open_app` solo apps
  de la lista, Twitch/Kick solo si están permitidas, enlaces solo https y solo si la app que los abre está permitida
  (YouTube→SmartTube, YouTube Music→Mochy, Pluto, Telegram→TMPlayer), `toggle` solo el automático.
- Al quitar una tele se borran sus permisos de Claude (una tele nueva no los hereda).
- Si una tele vetada dice en su pulso que sigue con permiso (el aviso no le llegó), se le repite el veto.
- Instalar APK en la tele: la ficha solo vale si viene de Mochi TV (código secreto por proceso) y antes de instalar se
  verifica la huella SHA-256 del archivo contra la de la ficha.

## 5.10

- **Permiso de la IA por tele, arreglado:** «Claude puede manejar esta tele» apagado ahora bloquea por los dos caminos
  (directo y por el celular) aunque nunca se haya tocado. Antes, si no se había tocado, la pantalla lo mostraba apagado
  pero el camino del celular dejaba pasar todo (así ChatGPT veía la TV Box). Una tele nueva parte bloqueada.
- La lista de teles que recibe Mochi Puente solo trae las teles permitidas.

## 5.9 (proto 19)

- Para Mochi Puente: cada orden de Claude responde `_ms_mama` (lo que tardó Mamá → tele → Mamá, por Wi‑Fi o Telegram),
  para ver dónde se demoran las órdenes. Funciona igual con Hijas viejas.

## 5.8 (proto 18)

- Claude puede subir o bajar el volumen de la tele varios puntos de una vez (`vol_pasos`).

## 5.7 (proto 17)

- Claude puede usar TMPlayer por el camino del celular (`tmplayer`: «Seguir viendo» de la tele). Sigue apagado hasta
  que marques TMPlayer en «Apps que Claude puede abrir».

## 5.6.1 (proto 16)

- **«Sin conexión con la tele»:** si la tele no contesta, Inicio lo dice en rojo en vez de mostrar «En casa», la
  temperatura y el núcleo en verde con datos guardados (pasó con la TV-Box desenchufada).
- **Aviso «📴 <tele> no da señales»** cuando una tele pasa 25 min sin mandar nada mientras otra sí habla, y
  «✅ <tele> volvió» cuando vuelve.
- Textos en «tú» (se fueron «tocá», «esperá», «probá», «elegí», «manejás»…).

- Revisión de seguridad: TMPlayer se ofrece en «Apps que Claude puede abrir» pero parte **apagado** (lo eliges tú).
  Mochi Player vale con los dos paquetes (`com.casita.player` y `com.mochi.player`); ya no se cambia uno por otro solo.

Para Mochi Hija 3.6 (apps de la TCL por enlace). Funciona igual con una Hija 3.5.

- **Mochi Player en «Apps que Claude puede abrir»** ahora es `com.mochi.player` (antes `com.casita.player`, el paquete
  viejo). Las listas ya guardadas se corrigen solas; el boleto siguiente ya lleva el paquete nuevo.
- Se suma **TMPlayer** (`com.tmplayer`) a la lista base de apps que Claude puede abrir.
- **Pluto TV por nombre (Mochi Puente):** Mochi TV contesta `pluto_find` con su lista de Pluto (la misma del
  despertador), así Claude abre el canal por id y no por nombre (por nombre Pluto muestra «crear cuenta»).

## 5.5 (proto 15)

- **Claude directo (Mochi Puente), en prueba.** Ajustes → «Claude directo»: la tele se conecta sola a Mochi Puente y
  Claude le manda comandos aunque estés fuera de casa (necesita Mochi Hija 3.5). Mochi TV firma un permiso de 48 h por
  tele con su propia llave (Keystore del celular) y lo renueva sola con el pulso de la tele.
- **Veto por tele:** «Claude puede manejar esta tele» apagado corta el camino directo y el del celular.
- «Tele por defecto», «Apps que Claude puede abrir» (Twitch, Pluto TV, SmartTube, Mochi Player, Mochy Music, Mochi Home)
  y «Llave de Mochi TV para el conector» (para cargarla una vez en Mochi Puente).

## 5.4

- **Bot de Mochi TV desde la pantalla.** Ajustes → Vincular → «Poner el bot de Mochi TV» (o «Cambiar…»). Antes solo
  entraba importando la copia cifrada, así que sin copia quedaba «Fuera de casa: Falta el bot» sin forma de arreglarlo.
  Se escribe el token (oculto) y el canal privado (viene puesto si ya está guardado). Antes de guardar se revisa con
  Telegram que el token valga y que el bot sea **administrador** del canal; si no, dice qué falta. No acepta el bot de
  la tele. El token queda cifrado en el celular y nunca va al registro.

## 5.3

Para Mochi Hija 3.3 (núcleo propio, sin Shizuku). El protocolo sigue en el 14: todo es agregado y funciona con Hijas viejas.

- En Inicio la llave dice **«Núcleo»** cuando la tele usa el motor propio de Mochi Hija.
- En Ajustes de la tele (solo con Hija 3.3 o más nueva): **«Núcleo propio»** (encendido por defecto; al apagarlo vuelve
  Shizuku) y **«Órdenes escritas en el bot»** (apagado: el bot de Telegram de la tele solo manda avisos).
- Aviso nuevo: «Se cayó el núcleo de la tele» / «Volvió el núcleo de la tele».
- **Claude maneja las teles (módulo de Mochi Puente).** Mochi Puente le pide acciones a Mochi TV y Mochi TV se las pasa a
  la tele (por Wi‑Fi o Telegram, como siempre). Solo una lista cerrada de uso diario: estado, abrir apps, canales y
  enlaces, buscar, teclas, volumen, prender, apagar, automático y capturas. Nunca claves, vincular, instalar ni ajustes.
  Solo puede pedirlo una app firmada con la llave `mochi`, y la tele vuelve a revisar la lista. Interruptor
  **«Claude (Mochi Puente)»** en Ajustes.
- **Vincular por ADB, sin tocar la pantalla del celular.** Solo el shell puede mandarlo (permiso DUMP). Entra solo el
  código de 6 números de la tele; las claves nunca pasan por ADB ni salen en la respuesta. Mismo camino que la pantalla
  (J-PAKE + AES-GCM, solo Wi‑Fi de casa e IPs privadas). Sin IP busca la tele en el Wi‑Fi. Contesta «ok: vinculada …»
  o «error: …». `vincular_modo`: `dar` (tele nueva) o `traer` (claves desde tu tele). Con `dar`, si ya tienes una tele,
  la nueva se agrega sin bot (solo Wi‑Fi). No uses `--foreground` en el broadcast (el límite baja a 10 s):
  `adb shell am broadcast -n com.mochi.twitch/.SetupReceiver -a com.mochi.twitch.VINCULAR --es vincular_codigo 123456 --es vincular_modo dar [--es vincular_ip 192.168.0.120]`

## 5.2

Protocolo 14 (Mochi Hija 3.2). En Inicio, la llave de la tele se muestra como «Shizuku» o «ADB fijo» (teles como la TCL, que la Hija maneja por ADB de puerto fijo sin Shizuku). El aviso de llave caída dice qué hacer en cada caso. Con una Hija vieja todo se ve como antes.

## 5.1

Arreglos de seguridad y de estabilidad. El protocolo con Mochi Hija no cambia (sigue siendo el 13 y funciona con la Hija 3.0).

- **Respuestas de la tele siempre cifradas.** Si la tele ya usa el sobre cifrado (protocolo 13), Mochi TV solo acepta
  respuestas cifradas, por Wi‑Fi y por Telegram. Una respuesta sin cifrar se descarta y queda anotada en el registro.
  Instalar una APK por Telegram y cambiar la clave del buzón ahora también van cifrados.
- **Primer contacto.** Con una tele que todavía no conoce, Mochi TV pregunta sin cifrar como antes, pero esa respuesta ya
  no puede bajar el protocolo de una tele que antes dijo 13. Al vincular con código, si la tele tiene la Hija 2.26 o más
  nueva, las órdenes van cifradas desde la primera.
- **Avisos.** La firma se compara en tiempo constante y los avisos repetidos se recuerdan en una lista con tope.
- **Respuestas grandes.** Una respuesta comprimida que ocupe más de 8 MB da error en vez de llenar la memoria.
- **Compartir un enlace.** Antes de abrir algo en la tele, Mochi TV pregunta «¿Abrir esto en la tele?» y muestra el
  enlace y la tele. Solo acepta enlaces http o https.
- **Actualizaciones sin token.** El repo de las APK es público: Mochi TV busca versiones nuevas aunque no tenga token de
  GitHub. Si tienes uno cargado, lo sigue usando.
- **Copia cifrada.** Las copias nuevas usan 600 000 vueltas de PBKDF2 y una contraseña de al menos 12 caracteres. Las
  copias viejas se siguen abriendo. Una copia con un número de vueltas fuera de lo normal se rechaza.
- **Claves ilegibles.** Si una clave guardada no se puede leer, Mochi TV lo avisa una vez: «No pude leer tus claves
  guardadas: importa tu copia cifrada». Cargar claves por ADB (`SetupReceiver`) responde con error si una no se pudo
  guardar, en vez de decir «ok».
- **Al cancelar** (por ejemplo, al cambiar de tele) los pedidos en curso se detienen de verdad, también el reparto de la
  lista entre teles.
- El arranque automático solo responde al encendido del teléfono y a la actualización de la app.
