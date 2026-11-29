# Películas y series (Mochi Player 1.6)

Se abre desde la portada (Inicio → Accesos, Videos → Abrir) o, con un video puesto, desde el botón **Buscar** de los
controles. Se busca, se elige y se ve el **embed público de BingeAPI** en un WebView a pantalla completa.

## Cómo está separado
| Archivo | Qué hace |
|---|---|
| `Catalog.java` | Modelo (`Title`, `Season`, `Episode`) y la capa `CatalogProvider` (solo metadatos): `Tmdb` y `Manual` |
| `BingeApi.java` | Arma los enlaces de embed con las rutas documentadas. Dominio fijo `bingeapi.st` |
| `CatalogScreen.java` | La pantalla: buscador (Enter), resultados, ficha, temporada y episodio, subtítulos, servidor, carga, error, Volver |
| `EmbedActivity.java` | WebView a pantalla completa, en su propio proceso (`:web`) |
| `Secrets.java` / `SetupReceiver.java` | Clave de TMDB cifrada en la tele / carga por ADB |

El reproductor de siempre (`PlayerActivity.open`, IPTV, historial, caché) **no cambió**. La firma tampoco.

## Enlaces de BingeAPI
```
Película: https://bingeapi.st/embed/movie/{id}?sub_lang=spa&servers=94
Serie:    https://bingeapi.st/embed/tv/{id}/{temporada}/{episodio}?sub_lang=spa&servers=94
```
- `{id}`: el ID externo tal cual, IMDb (`tt…`) o TMDB (número). Si buscaste por IMDb, se usa ese ID.
- `sub_lang=spa&sub_os=1` si **Subtítulos en español** está activado (viene activado): usa los subtítulos propios del video
  y, si no trae en español, los más descargados de OpenSubtitles.
- `servers=` es una **preferencia opcional**: uno o varios números separados por coma, que el sitio prueba en ese orden.
  Por defecto **HD primero** (`81,82,85,86,91,92,93`), más fluido en la TCL; **4K primero** (`94,80,84,87,88`) queda
  para probar. Si uno falla, el sitio prueba el siguiente de la lista. La documentación (bingeapi.com/docs) declara: 4K → 94 Tarazed, 80 Sirius, 84 Wezen, 87 Yildun,
  88 Nashira; HD → 81 Aldebaran, 82 Fomalhaut, 85 Markab, 86 Vega, 91 Ogma, 92 Botein, 93 Mira. «Orden del sitio» no manda nada.
- Temporadas y episodios empiezan en 1: la temporada 0 (especiales) no existe en BingeAPI y no se ofrece.

## iframe y API de mensajes (según la documentación)
El embed va en un iframe con `allow="autoplay; fullscreen; picture-in-picture; encrypted-media"`, `allowfullscreen`,
100 % de ancho y alto, sin borde y **sin `sandbox`**, dentro de una página mínima propia que carga el WebView.
Esa página usa la API de postMessage del reproductor:
- **Órdenes** (`source: "bingeapi_player_command"`): `toggle`, `play`, `pause`, `seek`, `volume`.
- **Eventos** (`source: "bingeapi_player"`): `play`, `pause`, `time`, `duration`, `buffering`, `serverchange`, `error`…
Los eventos llegan a la app por un canal privado (WebMessagePort) que solo tiene la página propia. Solo viajan
órdenes y eventos del reproductor: ningún enlace de video.

## Fluidez
- La decodificación por hardware ya la hace el WebView (igual que en Chrome); el reproductor propio (ExoPlayer) no se
  puede usar sin sacar el enlace del video, cosa que no se hace.
- El motor de la página tiene prioridad alta (`RENDERER_PRIORITY_IMPORTANT`) y, con el video andando, Mochi no anima nada.
- Si se queda cargando más de 8 s, sugiere ↓ Opciones → «HD primero» u otro servidor.
- De tu lado: actualizar **Android System WebView** en Play Store y, si se puede, la tele por cable de red.
- Ojo en series: al cambiar de servidor se recarga el episodio con el que entraste (si el reproductor ya pasó solo al siguiente, vuelve a ese).

## Segunda fuente: PlayLatin (playlatinsrc.co/docs)
```
Película: https://playlatinsrc.co/custom/movie/{id}?lang=latino&autoplay=1&muted=0
Capítulo: https://playlatinsrc.co/custom/serial/{id}/{temporada}/{episodio}?lang=latino&autoplay=1&muted=0
```
- `{id}`: IMDb (la app lo pide a TMDB: `/movie|tv/{id}/external_ids`); si no hay, el número de TMDB (la documentación
  dice que los numéricos los convierte a IMDb, pero no habla de TMDB).
- `lang`: `latino` (por defecto), `castellano` o `subtitulado`. `muted=0`: el sitio parte silenciado si no se pide.
- iframe con `allow="autoplay; fullscreen; picture-in-picture"` y `allowfullscreen`. Órdenes
  `{type:'playlatinsrc:command', command, args}` (play, pause, seek); eventos `playlatinsrc:play|pause|timeupdate|…`.
- Mismas reglas que BingeAPI: solo el URL público de embed, dominio fijo, nada de proxy ni de leer enlaces de video.

## Lo que hace y lo que no hace el WebView
- JavaScript, almacenamiento DOM, cookies (también las de terceros, para los iframes del embed), autoplay sin toque,
  pantalla completa del video, PiP al apretar INICIO, horizontal, User-Agent de Android (el del WebView sin la marca `wv`).
- Contenido mixto HTTP/HTTPS: **desactivado** (`EmbedActivity.ALLOW_MIXED_CONTENT = false`). Activarlo solo si el sitio lo necesita.
- Solo carga el URL de embed. **No** lee, intercepta, copia ni guarda direcciones de video (m3u8, MP4, DASH, segmentos)
  ni claves: no hay `shouldInterceptRequest`, ni puente JavaScript, ni proxy.
- La página completa no puede irse a otro dominio (redirecciones de publicidad, `intent://`): se bloquea y se avisa.
  Las ventanas emergentes no se abren. Si BingeAPI cambia de dominio, la app **no** prueba otro sola: hay que cambiar `BingeApi.HOST`.
- Permisos de la página: solo contenido protegido (DRM) si el reproductor del sitio lo pide; cámara y micrófono, no.

### Control
Al empezar el video queda el **modo control**; **mantener OK** (o MENÚ) cambia al **puntero**, para los menús del
reproductor (subtítulos, calidad, servidor). Funciona también con el control del teléfono (Google Home).
Al pausar, y cuando cambia de servidor, arriba se ve qué servidor suena y su calidad según la documentación.

| Tecla | Modo control | Puntero |
|---|---|---|
| OK | Pausa / sigue | Clic donde está el puntero |
| Mantener OK | Pasa al puntero | Vuelve al modo control |
| ← / → | Atrasa / adelanta 10 s (30 s si la mantienes) | Mueve el puntero |
| ↑ | Muestra el título y el servidor que suena | Mueve el puntero |
| ↓ | **Opciones**: servidor (HD/4K/uno) y subtítulos; recarga y retoma donde ibas | Mueve el puntero |
| ▶❚❚ · ⏩ ⏪ | Pausa / sigue · ±30 s | igual |
| Atrás | Sale de pantalla completa; después vuelve a la búsqueda | igual |
| INICIO | Imagen en imagen (PiP), si la tele lo permite | igual |

## Búsqueda: TMDB o por ID
**Sin clave de TMDB** (búsqueda manual): escribe un ID de IMDb (`tt0903747`) o de TMDB (`1396`) y pulsa Enter. Aparece
como película y como serie (sin TMDB no se sabe cuál es). Para series puedes sumar temporada y episodio:
`tt0903747 2 5`, `tt0903747 S02E05` o `tt0903747 2x5`. Sin TMDB se ofrecen las temporadas 1–30 y los episodios 1–50;
si un episodio no existe, lo dirá el embed.

**Con clave de TMDB**: búsqueda por título (`/search/multi`, en español), por IMDb (`/find`) o por número de TMDB, con
imagen, año, tipo y resumen; temporadas y episodios reales (`/tv/{id}` y `/tv/{id}/season/{n}`).

### Dónde poner la clave de TMDB
La clave **no va** en el código, en el repositorio ni en el APK. Se guarda **solo en la tele**, cifrada con AES‑GCM con
una llave del almacén de claves de Android (no se puede sacar del equipo). Sirve la «API Key» (v3) o el
«API Read Access Token» (v4) de themoviedb.org → Ajustes → API.

1. **Con el control:** Películas y series → **Ajustes** → «Cargar la clave de TMDB» (se puede pegar del portapapeles).
2. **Por ADB** (más cómodo para una clave larga):
   ```
   adb shell am broadcast -n com.casita.player/.SetupReceiver --es tmdb_key "TU_CLAVE"
   adb shell am broadcast -n com.casita.player/.SetupReceiver --es tmdb_key ""     # borrarla
   ```
   Solo el shell de ADB puede mandarla (el receptor exige el permiso `DUMP`). La clave no aparece en los registros.
