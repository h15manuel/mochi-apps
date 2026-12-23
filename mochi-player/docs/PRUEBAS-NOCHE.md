# Pruebas en los aparatos — noche del 23/12

## APK 6.0 b99 (rama claude/mochi-play), 33 MB (la 5.7 pesaba 5 MB: ahora trae Compose y las dos apps)

**Teléfono (A55, Android 17), sin video y sin permiso de sonido**
- Se instala encima de la 5.7 (`install -r`): sí. Mismo paquete y llave.
- Abre con el diseño de Guide y el nombre «Mochi Play». Sin cierres ni errores en el registro.
- Pide permiso de avisos: se cerró con Atrás sin elegir (lo decide Nacho). Sigue como estaba (sin permiso, igual que la 5.7).
- Biblioteca → «Reproductor» abre la portada de la 5.7 con todo: «Seguir viendo» con su minuto, Airi, capítulos nuevos.
- Atrás desde el reproductor vuelve a Biblioteca.
- Fuentes y claves: TMDB «Incluida» (la 5.7 no tenía clave propia).
- La biblioteca de Guide está vacía: falta importar el respaldo de `com.casita.anime` (plan, «Pasar los datos»).

**Tele (TCL, Android 11, 32 bits), sin sonido durante la prueba (se devolvió al terminar)**
- Base 5.7: Frieren 1x03 de AnimeAV1 en privado. Audio a los 3 s (app ya abierta), 4 min sin pausas.
- 6.0 encima de la 5.7: el mismo capítulo, en privado. Audio a los 6 s desde arranque en frío, 4 min sin pausas, sin errores. Memoria: 152 MB.
- En privado no deja rastro: el historial sigue empezando por Inuyasha.
- El puente de Mochi Hija (`recientes`) responde igual. `canales` respondió vacío: falta comparar con la 5.7.
- El lanzador de la tele abre Mochi Play y se maneja con el control.
- La tele quedó en el menú de Mochi Player, como estaba, y con el sonido de vuelta.

**Hallazgos para el lote siguiente**
1. La cabecera decía «Mochi Guide ✦» → «Mochi Play ✦» (corregido, CAMBIOS 60).
2. Textos con «vos» (Buscá, tocá, tenés…) → «tú», como habla Nacho (corregido, CAMBIOS 61).
3. «1 estrenos para estos días» → «Un estreno…» (corregido, CAMBIOS 62).
4. Falta probar con datos: marcar solo, «Deshacer» y «Reproducir» necesitan la biblioteca importada.

### `canales` vacío en la tele (revisado)
- `PuenteProvider.java` e `Iptv.java` son **idénticos** a los de la 5.7 (`diff` contra `main` sin diferencias).
- Sin búsqueda, `canales` solo devuelve los **favoritos**; vacío quiere decir que la tele no tiene canales marcados como favoritos.
  No es un error de la 6.0. Con búsqueda «tvn» responde TVN, TVN3 y TVN 24 Horas de la lista «CL»: las listas IPTV sobrevivieron a la actualización.

## b110 y b112 (23/12, ~05:50–06:10)
**Teléfono (A55), sin video:**
- `install -r` sobre la b99: bien, sin cierres (`logcat -b crash` vacío).
- Inicio: «Seguir viendo ▶» con imagen, nombre y minutos que quedan; «Hoy en cines 🎬» y «Próximos estrenos» de Muvix con carátulas.
- Tocar una película abre su ficha de siempre (Jumanji: horarios, preventa, días). **Atrás vuelve a Inicio** (MainActivity), no a la portada vieja.
- Explorar: buscar «tvn» muestra «Canales 📺» con TVN, TVN3 y TVN 24 Horas de la lista CL. No se abrió ninguno (sin video en el teléfono).
- Al terminar: Termux al frente, brillo 1.

**Tele (TCL), con la app sin permiso de sonar:**
- Inicio en la tele: «Mochi Play ✦» arriba, «Seguir viendo» con las imágenes del historial. Memoria: 136 MB, sin WebView abierto (la cartelera salió de lo guardado). Hallazgo 10 del representante: sin problema en este caso; falta medir el día que Muvix se lea de nuevo.
- **Error grave encontrado (b110):** con la biblioteca vacía, ↓ desde la barra de arriba no bajaba: el foco quedaba en las pestañas. Arreglado en la b112 (cambio 111) y comprobado: ↓ va a «Ir a Explorar» y otra ↓ a la primera tarjeta de «Seguir viendo».
- Abrir el primero de «Seguir viendo» como lo hace Inicio (`puente_id` + `desde_inicio`): reprodujo Inuyasha T1 E2 desde el minuto 22:31, en doblado. **Atrás volvió a Inicio.** El historial quedó en el mismo orden.
- Al terminar: la tele en la portada del reproductor, como estaba, y los permisos de audio repuestos (`PLAY_AUDIO default`, `TAKE_AUDIO_FOCUS allow`).

## b124 (23/12, ~06:44–07:00)
**Teléfono (A55), sin video y con la música de Nacho sonando todo el rato:**
- `install -r` encima: bien. Mochi Play sigue sin permiso para sonar ni tomar el audio.
- Explorar: escribir «www.example.com» ofrece «Abrir este enlace · example.com». Al tocarlo abre el navegador de Mochi (no es un video, igual que en la 5.7). **Atrás vuelve a Explorar.**
- Al volver del navegador el teléfono quedó en horizontal (tiene la rotación automática y estaba quieto). No se cambió ningún ajuste; se probó así.
- Calendario › Cine: esta semana sale «Ningún estreno de cine este día» (Muvix no anunció ninguno). En la semana siguiente el jueves 31 marca **1** y muestra **Sanguine**, igual que «Próximos estrenos» de Inicio.
- Biblioteca: «Canales» muestra la lista «CL · 371 canales». Al abrirla sale la lista y **Atrás vuelve a Biblioteca**. «Videos» muestra el historial con «Vas en 0:35 de 2:41:47». Anime está vacío porque falta importar la biblioteca de Guide.
- Al terminar: Termux al frente, brillo 1, la música siguió sonando.

**Tele (TCL), con la app sin permiso de sonar** (nadie la usaba desde hacía 50 min):
- `install -r` encima: bien. En Ajustes **no aparece «IA»**, como corresponde a la tele.
- Biblioteca › Canales › CL › Rewind: reproduce. La barra dice «Canales · Idioma · Más · Ir al directo».
- **Más › Información** muestra «Datos del video» y «Monitor de FPS y cortes» en un solo lugar. **Atrás vuelve a «Más».**
- **Canales › Atrás vuelve al video** (antes cerraba el reproductor). Atrás desde el video vuelve a la lista y otro Atrás a **Biblioteca**; el sonido del reproductor se detiene.
- Con Información abierta se dejaron ocultar los controles; después Idioma › Atrás **cierra el panel sin mostrar «Más»**.
- El APK mantiene `PlayerActivity`, `SetupReceiver` y `PuenteProvider` (lo que usan Mochi Hija y Mochi TV).
- Al terminar: la tele en la Biblioteca de Mochi Play y los permisos de audio repuestos (`PLAY_AUDIO default`, `TAKE_AUDIO_FOCUS allow`).

**Hallazgos para el lote siguiente**
1. Con un enlace escrito, Explorar seguía ofreciendo «¿No está en AniList? Agrégalo a mano». Ahora se oculta (CAMBIOS 170).
2. El subtítulo del Calendario decía «todo el anime» también con el filtro Cine (CAMBIOS 171).
3. En la tele, ↓ desde el último ítem de «Más» salta a la barra («Ir al directo»). Viene de la 5.7; se revisa en la etapa 4 (rediseño del reproductor).
4. El filtro del Calendario vuelve a «Todo el anime» al cambiar de sección. Viene de Guide; se deja anotado.
5. Falta probar «Liberar espacio» y que «Avisarme» siga como en la 5.7: no se hizo para no borrar caché ni crear avisos de noche.
