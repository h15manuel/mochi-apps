# Películas y series (Mochi Player 1.3)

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
- `sub_lang=spa` solo si **Subtítulos en español** está activado (viene activado).
- `servers=` es una **preferencia opcional**: 94 por defecto (el de la documentación), «Automático» (no se manda) u otro número.
  El número no dice nada de la calidad.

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
| Tecla | Qué hace |
|---|---|
| Cruceta | Mueve el puntero (más rápido si la mantienes); en el borde de arriba o abajo desplaza la página |
| OK | Clic donde está el puntero |
| ▶❚❚ | Espacio al reproductor de la página (pausa/sigue) |
| ⏩ / ⏪ | → / ← al reproductor (adelanta / atrasa) |
| MENÚ | Alterna puntero ↔ flechas directas a la página |
| Atrás | Sale de pantalla completa; después vuelve a la búsqueda |
| INICIO | Sigue en imagen en imagen (PiP), si la tele lo permite |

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
