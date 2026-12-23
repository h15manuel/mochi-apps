# Decisiones técnicas

## Fase 1

- **Un solo módulo `app`, separado por paquetes** (`data`, `domain`, `ui`) en vez de los módulos Gradle de la
  especificación. Con una app chica, los módulos agregan tiempo de compilación sin beneficio; se separan cuando
  crezca (fase 4).
- **SQLite directo (`SQLiteOpenHelper`) en vez de Room.** Room necesita KSP, y en este repo la compilación solo se
  puede verificar en GitHub Actions; una versión de KSP incompatible con Kotlin 2.4/AGP 9 rompería el build sin
  forma de probarlo antes. El esquema ya sigue el modelo (franquicia → producción → seguimiento + historial) y
  la migración a Room se puede hacer sin perder datos.
- **Navegación propia** (estado + `BackHandler`) en vez de Navigation Compose: son 4 pestañas, una ficha y ajustes.
- **Sin permiso de INTERNET** en esta fase: todo es local y nada sale del teléfono.
- **Portadas**: se elige una imagen con el selector de fotos del sistema (sin permisos), se copia reducida a
  `files/portadas/` y con Palette se saca su color. Ese color tiñe el fondo de la app (ficha abierta → su color;
  si no, el del anime que estás viendo). Intensidad ajustable y desactivable en Ajustes.
- **Reglas de progreso** en `domain/Progress.kt`, funciones puras con pruebas (`ProgressTest`):
  - el progreso de cada producción es independiente;
  - se puede corregir hacia atrás (desde «Completado» vuelve a «Viendo»);
  - con total desconocido nunca se completa solo;
  - «Repetición» vuelve al episodio 0 y conserva la fecha en que se terminó.
- **Nada inventado**: no hay catálogo, horarios ni plataformas de ejemplo. Calendario y TMPlayer muestran que
  llegan en sus fases; mientras, la ficha ofrece «Copiar título».

## Fase 2

- **Base de datos versión 2** con migración (`onUpgrade`): agrega `title_color` y `logo_path` a la franquicia, y
  `related_to`, `cover_path` y `tint` a la producción. No se pierde nada de la versión 1.
- **Color del texto**: de la portada se toma el tono claro (Palette) y se aclara hacia el blanco hasta tener
  contraste ≥ 7:1 con el fondo (`Covers.readable`). Así el título es «casi blanco» pero con el color del anime.
  Corrige además que el texto fuera de las tarjetas salía negro (faltaba `LocalContentColor`).
- **Logo del título**: imagen opcional por franquicia, guardada como PNG para conservar la transparencia. Si
  existe, reemplaza el nombre escrito en la ficha, en «Continuar viendo» y en Explorar. En la fase 4 se podrá
  traer solo desde una fuente externa; por ahora se elige a mano.
- **Relaciones tipadas**: cada producción puede apuntar a otra de la misma franquicia. Al borrar una producción,
  las que apuntaban a ella quedan sin relación (no se borran).
- **Orden manual** dentro de cada tipo (mover antes/después) con `sort_order`.

## Fuentes reales (adelanto de la fase 4)

- **AniList** (GraphQL, sin clave) como fuente principal: búsqueda, relaciones entre obras, portadas con su color,
  episodios, temporada y próxima emisión. Mientras su API esté limitada a 30 consultas por minuto, la app se
  limita a 25 (ventana deslizante) y reintenta una vez si recibe 429.
- **Agrupación por franquicia**: los resultados se unen si están relacionados entre sí (secuela, precuela, historia
  paralela, recopilación, etc.). Al importar se recorren las relaciones por capas (una consulta por capa, hasta 60
  obras). Spin-offs y versiones alternativas se incluyen pero no se sigue desde ellos, para no arrastrar obras ajenas.
  Adaptaciones de manga y personajes compartidos no se siguen.
- **Raíz de la franquicia**: la serie más antigua; las producciones se ordenan por estreno y cada una guarda de
  cuál se encontró («Secuela de …»).
- **Actualizar nunca pisa lo tuyo**: no cambia el título que editaste, la portada que elegiste, la sinopsis que
  escribiste ni el seguimiento; agrega temporadas nuevas y actualiza episodios y emisiones. Se actualiza sola al
  abrir la ficha si pasaron más de 12 h.
- **Calendario**: solo el próximo episodio que informa AniList (hora de Japón convertida a America/Santiago);
  no se proyectan episodios futuros ni se inventa disponibilidad local.
- **TMDB opcional** con la clave del usuario (v3 o v4), cifrada con el almacén de claves de Android, nunca en el
  repositorio: logo del título (PNG, preferencia español → inglés → sin idioma) y sinopsis en español si la de AniList
  está en inglés.
- **Privacidad**: a las fuentes solo se les mandan textos de búsqueda e IDs; nunca el seguimiento personal.

## Fase 4: ficha ordenada, episodios y movimiento

- **«Temporada» = línea principal**: solo series (TV/ONA) unidas a la raíz por secuelas y precuelas y con episodios
  de más de 12 minutos. Cortos, chibis, spin-offs e historias paralelas en formato serie van a **Otros**. La raíz es
  la serie más antigua de duración normal. En la línea principal cada obra es «Secuela de» la anterior por fecha.
- **Pestañas**: solo aparecen las que tienen algo.
- **Episodios** (al expandir una producción): con TMDB, la temporada se elige por fecha de estreno y, si la temporada
  de TMDB está dividida en partes en AniList, se toman los episodios desde el estreno de esa parte. Títulos y
  sinopsis en español (México, luego España; si falta, inglés). Sin TMDB: lo que AniList informa de las plataformas.
  Se guardan en la base (tabla `episode`). Tocar el ✓ de un episodio deja el progreso en ese episodio.
- **Base v4**: `episode`, sinopsis por producción, `tmdb_id`. Lo importado antes se vuelve a pedir al abrirlo.
- **Movimiento** (`ui/Motion.kt`, estilo Mochy Music): resortes, hojas que suben (ficha y ajustes), pestañas que se
  deslizan hacia su lado, elementos que suben escalonados, tarjetas que se hunden al tocarlas y se expanden con
  rebote, portada con parallax y barra compacta al bajar. Velocidad ajustable y «Reducir animaciones».

## 0.4.1: temporadas divididas, series sin relacionar y fondo de la ficha

- **Temporadas divididas** («Cour 2», «Part 2», «2nd Cour», 第2クール): se unen a la temporada anterior de la línea
  principal en una sola producción con sus partes (temporada de emisión y episodios de cada una). «Season 2»,
  «2nd Season», etc. siguen siendo temporadas distintas. Si antes estaban guardadas por separado, se juntan sumando
  el progreso parte por parte (12/12 + 13/13 → 25/25). Base v5 (`parts`).
- **Series que la fuente no relaciona** (p. ej. Edgerunners y Edgerunners 2): al importar o actualizar se hace una
  búsqueda por el nombre base (sin números, «season», «part»…) y se suman las series con el mismo nombre base.
- **El progreso nunca supera el total** (si la fuente corrige el total, se ajusta).
- **Fondo de la ficha**: la portada queda fija detrás, enmascarada para fundirse con el fondo teñido (sin borde
  negro); al deslizar sube, se agranda, se desenfoca (Android 12+) y queda en ~30 % con sus colores.

## 0.5: Inicio en carrusel, sugerencias y dónde ver en Chile

- **Inicio**: carrusel a pantalla completa (HorizontalPager) con hasta 6 producciones en «Viendo», la última tocada
  primero. Portada con efecto Ken Burns (acercamiento lento de ida y vuelta, respeta velocidad y «Reducir
  animaciones»), parallax al deslizar y fundido hacia abajo. El fondo de la app toma el color de la serie visible.
- **Sin franjas oscuras**: los textos sobre portadas (saludo, géneros, nombres alternativos, episodio) eligen color
  claro u oscuro según el brillo de esa zona de la imagen, con sombra o halo. El título/logo no cambia. La barra
  compacta de la ficha es un velo del color del anime que se desvanece, con el logo.
- **Sugerencias**: recomendaciones de la comunidad de AniList (una consulta para varias obras, guardadas mientras la
  app está abierta), sin lo que ya está en el catálogo. En Inicio «Porque viste …» y al final de cada ficha
  «Te puede gustar». Tocar una la importa y la abre.
- **Dónde ver en Chile** (con clave de TMDB): proveedores de JustWatch vía TMDB para la región CL (suscripción,
  gratis, con anuncios, arriendo, compra), con la fuente y cuándo se consultó. Si no figura, se dice; no se inventa.

## 0.5.1: episodios alineados por fecha de emisión

- TMDB no numera igual que AniList (La Boticaria: una sola temporada con numeración absoluta; JoJo: varias sagas
  por temporada). Elegir «la temporada de TMDB» cruzaba episodios. Ahora se toman **todos** los episodios de la
  serie en TMDB, ordenados por fecha de emisión, y para cada temporada o parte se toman los que salen desde su
  estreno (−3 días), hasta completar su cantidad. Si el primero cae más de 21 días después del estreno, esa serie de
  TMDB no es la correcta y no se muestra nada (se prueba la producción buscada por su nombre). Sin total conocido,
  se corta en un salto de más de 45 días.
- Una parte sin datos ya no borra las demás.
- Títulos de relleno («Episode 59», «Episodio 3», «第3話») se tratan como «Título por confirmar»; los episodios
  futuros muestran «Se estrena el …».
- Base v6: se borran los episodios guardados antes para volver a pedirlos con este criterio.

## 0.7: Mochi Guide, voz kawaii y sinopsis en español

- **Nombre**: la app se muestra como «Mochi Guide». Se mantiene `com.mochi.guide` (cambiar el paquete obligaría a
  desinstalar y perder el seguimiento).
- **Voz**: cercana, juguetona y otaku, inspirada en Airi de Mochi Home, en rioplatense. Saludo por hora con apodo
  configurable; la variante cambia por día (no a cada rato).
- **Títulos**: se usa el nombre con que se conoce cada obra (español, inglés o japonés); no se traducen.
- **Sinopsis**: siempre en español. Orden: la fuente en español (TMDB es-MX) y, si queda en inglés, traducción en el
  teléfono con ML Kit Translate (en→es). Se guarda traducida para no repetir. Si la traducción falla, queda el original.

## 0.8: calendario de todo el anime

- Fuente: AniList (`Page.airingSchedules` para la semana y `Page.media(season, seasonYear)` para temporadas), con
  campos livianos (sin relaciones ni sinopsis) para no pasar el límite de complejidad; la obra completa se pide recién
  al tocarla. Caché en memoria: temporadas mientras la app está abierta, semana por 1 h.
- «Anime» para el calendario: japonés completo (menos videos musicales). Donghua y animación coreana: solo si está en
  Crunchyroll/Netflix (enlaces de streaming que informa AniList) o es popular (≥ 15.000 en listas de AniList). Así
  entran las que se ven acá y no las cientos de series chinas que solo están en plataformas de allá.
- «Terminan pronto»: en emisión, con total conocido y a 1–2 episodios del final; la fecha del último se estima semanal.
- Temporadas de anime: invierno ene–mar, primavera abr–jun, verano jul–sep, otoño oct–dic (como AniList).

## 0.9: fase 4 — biblioteca completa y Tu Recap

- **Sin pantalla de historial** (decisión con Nacho): en una guía de seguimiento no aporta; la tabla `history` sigue y
  alimenta el Recap y las fechas.
- **Recap en historias**, no tablas: páginas a pantalla completa con fondo animado del color de la portada, números que
  suben, barras de avance arriba. Períodos: mes, temporada de anime, año, siempre.
- **Conteo**: episodios = lo nuevo alcanzado por producción (máximo), así corregir no suma; una repetición desde 0
  vuelve a contar. Duración estimada 24 min por episodio y 110 por película (la fuente no se guarda por producción).
- **Opinión**: nota 1–10 (0 = sin nota), favorito y notas en la misma fila de seguimiento; guardarla no toca
  `updated_at` para no cambiar el orden de «Continuar viendo».

## 0.10: música en Tu Recap

- Nacho quería música «con IA» de un repositorio en línea, sin guardarla. No hay una API oficial gratis de música IA
  (Suno no tiene API oficial; ElevenLabs, Stable Audio, Lyria o Mubert piden clave de pago). Eligió **Jamendo**: gratis
  con client ID, música Creative Commons, búsqueda por etiquetas.
- Selección: `fuzzytags` de ánimo según el género top (`Jamendo.moodTags`), solo instrumentales, 1,5–7 min, al azar
  entre las 8 más relevantes. Streaming con `MediaPlayer` (sin caché propia); se pausa al salir de la app y se libera
  al cerrar el Recap. El crédito se muestra porque la licencia CC lo pide.
- El client ID va cifrado como las demás claves; nunca en el repo ni en registros.

## 0.11: openings reales en el Recap (reemplaza a Jamendo)

- Nacho cambió la regla: J-pop normal mientras dura el Recap. Para que sea legal y no se guarde: **avances oficiales
  de 30 s de la API pública de Deezer** (sin clave), en streaming.
- Canción: el primer opening de MyAnimeList (`opening_themes`, por el ID oficial de MAL de la producción), separado en
  canción y artista (`domain/Musica.kt`), buscado en Deezer como «canción artista»; se descartan covers, orgel,
  karaoke e instrumentales, y se prefiere el mismo artista. Sin MAL: «<anime> opening». Sin nada: J-pop de openings.
- Se encadenan los de tu top 3 (el Recap dura ~1 min; cada avance 30 s).

## 0.12: avisos (fase 5)

- **WorkManager** (no AlarmManager exacto, que pide un permiso especial): revisión periódica cada 1 h con red, más un
  trabajo único programado a la hora del próximo episodio de lo que estás viendo (+90 s). Un episodio se avisa cuando
  su `next_airing_at` ya pasó; la clave «producción-episodio» se guarda para no repetir (últimas 300).
- **Estrenos**: como mucho una vez cada 6 días; episodios 1 de los próximos 7 días (filtro del calendario), sin lo
  que ya está en tu catálogo, los 12 más populares ordenados por fecha. InboxStyle con 6 líneas + «y N más».
- Al tocar: `MainActivity` (singleTask) recibe `abrir=ficha:<id>|proximamente` y lo pasa por `UiState.pendingOpen`.
- **＋ Viendo** arma la franquicia si hace falta y deja esa producción en «Viendo» (`Sync.addWatching`).

## 0.14: fase 6 (parte 1) — TMPlayer y respaldo

- **TMPlayer** (`com.tmplayer`): su manifiesto declara LAUNCHER, VIEW de t.me/telegram.me/telegram.dog y tg://resolve|
  join|privatepost, y SEND text/plain solo para enlaces (un texto sin enlace responde «no es un enlace»). No hay intent
  de búsqueda, así que no se inventa: con enlace guardado por franquicia se abre con `setPackage("com.tmplayer")`; sin
  enlace se copia el título y se abre la app. `<queries>` para saber si está instalada (Android 11+).
- **Respaldo** con el selector de archivos (SAF, sin permisos). Formato JSON propio (`formato: 1`) con entradas por
  producción (clave = AniList ID o nombres si es manual) e historial por clave. CSV con encabezado en español, acepta
  `,` o `;`, estados en español o internos. Importar = `Respaldo.plan` (puro, con pruebas): APPLY / SAME / CONFLICT /
  IMPORT_REMOTE / CREATE_MANUAL / SKIP; en conflicto se deja lo local y se informa.
- Enlaces de Telegram en preferencias (`tg_<franquicia>`), no en la base: no hace falta migrar la base.
