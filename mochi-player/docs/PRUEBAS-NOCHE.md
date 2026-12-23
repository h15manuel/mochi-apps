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
