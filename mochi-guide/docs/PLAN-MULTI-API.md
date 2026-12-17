# Plan multi-API (catálogo unificado)

Adaptación al código real del pedido «Sistema multi-API y agregación de datos». Se implementa por etapas; cada
etapa compila, pasa las pruebas y no toca el seguimiento personal.

## 1. Auditoría (estado al 0.5.1)

| Tema | Hoy |
|---|---|
| Lenguaje / UI | Kotlin + Jetpack Compose, un módulo `app` (paquetes `data`, `domain`, `net`, `ui`) |
| Base local | SQLite (`Db.kt`), migraciones por versión. Tablas: franchise, production, tracking, history, episode, external_id |
| Modelo | Franquicia → producciones (temporada/película/OVA/especial/otros) con partes, relaciones, seguimiento por producción |
| AniList | `net/Net.kt` (GraphQL, límite propio 25/min, reintento ante 429). Identidad, relaciones, portadas, emisión, sugerencias |
| TMDB | `net/Net.kt` (clave del usuario cifrada). Logo, sinopsis y episodios en español, dónde ver en Chile |
| Caché | Base local (fuente principal) + memoria por sesión (portadas, episodios de series TMDB, sugerencias, disponibilidad) |
| Sincronización | `data/Sync.kt`: importar/actualizar franquicia (cada 12 h al abrir), emisiones (cada 1 h) |
| IDs externos | `anilist_id` en producción; desde 0.6 tabla `external_id` (fuente, valor, método, confianza, fecha) |
| Errores | `SourceException` con mensaje para mostrar; último error en Ajustes |
| Claves | Solo en el teléfono, cifradas con el almacén de claves de Android; nunca en el repo ni en registros |

## 2. Modelo canónico e identidades

- ID interno = la fila local (nunca un ID externo).
- `external_id(production_id, source, part_anilist_id, value, method, confidence, linked_at)`:
  - `oficial` (1.0): lo informa la propia fuente (AniList → `idMal`).
  - `mapping` (1.0): ID cruzado publicado por otra fuente y verificado (Kitsu `mappings` → AniList/MAL).
  - `búsqueda` (≤ 0.7): coincidencia por nombre/año; solo se usa para enriquecer, nunca para unir fichas.
- Orden de resolución (Identity Resolver): ID ya vinculado → ID cruzado oficial → título + año + formato + episodios.
  Por nombre solo se unen series del mismo nombre base y formato serie; lo dudoso no se une.

## 3. Proveedores (adaptadores)

`net/Providers.kt` declara cada proveedor con sus capacidades y requisitos (se ven en Ajustes → Fuentes).

| Proveedor | Estado | Requisito (documentación oficial) | Uso |
|---|---|---|---|
| AniList | activo | sin clave | identidad, franquicia, emisión, sugerencias |
| TMDB | activo | clave del usuario | español, imágenes, dónde ver |
| Kitsu | **activo desde 0.6** | sin clave para leer | lista exacta de episodios por ID cruzado |
| MyAnimeList | **activo desde 0.6.1** | client ID del usuario (cifrado en el teléfono) | puntuación, ranking, estudio, clasificación |
| AniDB | planificado | cliente registrado; ~1 consulta cada 2 s, caché obligatoria, bloqueos si se abusa | numeración técnica |
| Shikimori | planificado | nombre de la app en User-Agent; 5/s y 90/min | relaciones complementarias |

No se usa scraping ni APIs no oficiales.

## 4. Composición

Cada dato tiene procedencia. Episodios (desde 0.6): base = Kitsu (cuántos, número, fecha de la entrada exacta);
TMDB completa título/sinopsis/imagen solo si la fecha coincide (±1 día); si no hay Kitsu, TMDB por fecha de
emisión; si no, AniList. El episodio guarda `source` («Kitsu + TMDB»). Puntuaciones: tabla `score`, una por
fuente y en su escala (AniList 0–100, MyAnimeList 0–10), nunca promediadas. Estudio y clasificación vienen de
MyAnimeList y solo se completan si faltaban.

## 5. Etapas

1. ✓ Auditoría y plan (este documento).
2. ✓ Tabla `external_id` y IDs oficiales de MAL desde AniList.
3. ✓ Registro de proveedores con capacidades; AniList y TMDB sin cambios de comportamiento.
4. ✓ Kitsu (episodios por mapping). ✓ MyAnimeList (por el ID oficial de AniList, 1 consulta/s, cada 7 días).
5. ☐ AniDB (cuando haya cliente registrado) y Shikimori.
6. ◐ Composición: episodios listo; títulos, estudios y puntuaciones pendientes.
7. ◐ Caché y respaldo: base local + caché en memoria; falta caducidad configurable y backoff exponencial general.
8. ☐ Pruebas integrales con todas las fuentes.
