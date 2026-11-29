# Catálogo de películas y series (Mochi Player 1.3)

Pantalla **Películas y series**: se abre desde la portada (Inicio → Accesos, Videos → Abrir) o, con un video
puesto, desde el botón **Buscar** de los controles (el video queda en pausa y **Volver al reproductor** lo sigue).

## Estado: integración pendiente
No hay ninguna API conectada. `Catalog.current()` devuelve `Catalog.Pending`, que no inventa datos ni endpoints:
la pantalla muestra «Catálogo sin configurar» y toda búsqueda responde con ese aviso.

## Cómo está separado
| Archivo | Qué hace |
|---|---|
| `Catalog.java` | Modelo (`Title`, `Season`, `Episode`, `Source`), la interfaz `CatalogProvider`, el proveedor `Pending` y la validación antes de reproducir |
| `CatalogScreen.java` | Solo interfaz: buscador, resultados, ficha, temporadas y episodios, estados (inicio, cargando, error, sin resultados, sin configurar) y navegación con el control |
| `PlayerActivity.playFromCatalog` | Pasa la URL directa al `open()` de siempre (mismo flujo que un enlace abierto desde otra app) |

`CatalogProvider`:
- `search(query)` → películas y series (nombre, año, tipo, imagen, resumen opcional)
- `seasons(serie)` y `episodes(serie, temporada)`
- `sources(título, episodio | null)` → opciones de reproducción

## Reglas para un proveedor
- Solo una API que Nacho esté autorizado a usar, con documentación oficial. Nada de raspar páginas ni sacar enlaces de reproductores incrustados.
- `sources` entrega **URL directas** (HLS `.m3u8`, DASH `.mpd` o MP4) que la API declara como reproducibles. Otro esquema o formato se rechaza con un aviso.
- La calidad se muestra **solo si la API la declara** (`Source.height`). Un número o nombre de servidor no dice nada de la calidad.
- Si la API exige cabeceras (por ejemplo un token de corta vida), ese video no se guarda en el historial.
- Las credenciales **no van al repositorio** ni a los registros. Se cargarán en la tele (cifradas con el almacén de claves de Android), igual que las claves de las otras Mochi.

## Lo que hace falta para conectarla
1. **Documentación oficial** de la API: URL base, endpoints de búsqueda, ficha, temporadas, episodios y reproducción.
2. **Autenticación**: tipo (clave de API, OAuth, token de usuario…), cómo se renueva y cuánto dura.
3. **Credenciales de prueba**, si la API las necesita (se cargan en el aparato, no en el chat ni en el repo).
4. **Ejemplos reales de respuestas** (JSON) de: una búsqueda con película y serie, una ficha de serie con temporadas, una lista de episodios y la respuesta de reproducción.
5. **Formato de reproducción**: si entrega HLS, DASH o MP4; si usa DRM (Widevine u otro: hoy el reproductor no tiene DRM configurado); si los enlaces caducan; si exige cabeceras; si declara la calidad.
6. **Condiciones de uso**: límites de consultas, uso permitido en una app personal y si hay restricciones por país.
