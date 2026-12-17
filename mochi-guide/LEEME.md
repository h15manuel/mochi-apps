# Mochi Guide (antes Anime Tracker)

App Android (teléfono) para organizar y seguir anime agrupado por **franquicia**: cada ficha junta sus
temporadas, películas, OVAs y especiales, y cada producción lleva **su propio progreso**.

- Paquete: `com.mochi.guide` · firma `casita` · `versionCode = 100 + número de compilación`.
- Kotlin + Jetpack Compose (mismas versiones de Gradle/AGP/Kotlin que `mochi-tv`).
- Especificación completa: `docs/ESPECIFICACION.md`. Decisiones técnicas: `docs/DECISIONES.md`.


## 0.54 — 17/12/2026: no perder datos por un error
- **Episodios**: si una fuente falla (sin conexión, no responde), ya no se reemplaza la lista guardada por una más corta
  o con menos títulos y sinopsis: se mantiene lo que tenías y se completa con lo nuevo. La ficha avisa que la búsqueda
  quedó a medias y puedes reintentar con «Recargar episodios».
- **Copia en Drive**: la copia se arma y se revisa antes de tocar el archivo; la copia diaria con la app cerrada ya no
  sale vacía (antes podía pisar la buena) y con la biblioteca vacía no reemplaza sola la copia que había.
- **Importar**: «No pude leer ese archivo» solo cuando el archivo de verdad no sirve. Si algo falla a mitad de camino,
  se reintenta solo y, si no resulta, te dice que se cortó (lo que alcanzó a entrar queda guardado).
- Al cerrar una pantalla o cortar un trabajo en segundo plano, las tareas se detienen de verdad (antes se tomaba como
  un error de la fuente).
- La importación automática de las capturas (`qa-import.json`) solo funciona en depuración y en la APK de los
  emuladores de GitHub; la APK de los aparatos ya no la trae.

## 0.53 — 17/12/2026: paquete nuevo `com.mochi.guide`
- Antes `com.casita.anime` (Anime Tracker). Android la toma como **otra app**: antes de desinstalar la vieja (o de
  formatear el teléfono), haz **Ajustes → Copia en Drive** o **Exportar respaldo**, y en la nueva **Importar**.
- Firma nueva `mochi` (la de todas las Mochi Apps), carpeta `mochi-guide/` en el repo y releases `mochi-guide-<versión>-b<n>`.
- Se sacaron del repo los informes, capturas y la biblioteca real usada en las pruebas (ahora es una muestra).
## Versión actual: 0.52 — Carrusel con el control
- **Arreglo** (tele): en el carrusel de Inicio, con «Marcar ep. N visto» a la izquierda de «Ficha», → cambiaba de serie y
  «Ficha» quedaba inalcanzable. Ahora ← → se mueven entre los botones y solo desde el último (→) o el primero (←)
  pasan a la serie siguiente o anterior.

## 0.51 — Ícono sakura
- **Ícono y banner de la tele en sakura** (antes la carátula era lila y el fondo morado): mismo dibujo, colores de la app.
- Calidad: el traductor de errores es una función pura (`domain/Mensajes.kt`) con pruebas: ningún mensaje muestra
  nombres de fuentes ni códigos.

## 0.50 — Elegir solo con ← →
- **Arreglo** (tele): «elegir al pasar» solo actúa cuando te movés con ← → dentro de una fila. Antes, bajar con ↓ desde la
  barra elegía «Temporadas» en el Calendario y cambiaba el filtro de tipo sin querer (vista en las capturas).
- **El foco cae en lo elegido** al entrar a una fila con ↑ ↓ (hecho a mano; la ayuda de Compose no lo hacía): pestañas
  y días del Calendario, estaciones, pestañas de la ficha, filtros y orden de Biblioteca, episodios.
- **Servicios de la ficha** (tele): círculos con el logo grande.
- Logos más grandes en las tarjetas de Inicio y Biblioteca (tele).
- **Tono dinámico** con fundido lento (3 s) entre colores.

## 0.49 — Tope de espacio
- **Tope de 150 MB para imágenes** (la vara es la TV-Box): si las portadas guardadas pasan de eso, una vez al día (y con
  «Liberar espacio») se borran portadas bajadas de temporadas que **no** están en tu biblioteca, empezando por las
  series que tocaste hace más tiempo, hasta el 80 %. Se vuelven a bajar solas al abrir la ficha. Nunca toca lo que
  seguís ni las portadas elegidas a mano (que ahora se guardan con otro nombre para distinguirlas).
- **Tu Recap** (tele): los períodos («Este mes», «Esta temporada»…) se eligen con solo pasar.
- Capturas: «[solo tele]» / «[solo telefono]» en el commit corre un solo emulador (menos minutos de GitHub).

## 0.48 — Directo a lo que estás viendo
- **Arreglo**: en una temporada sin estrenar («Pronto 🌸») el «+» ya no marca el episodio 1.
- **Ficha en la temporada que estás viendo** (tele), venga de donde venga: Explorar, Calendario (la temporada de ese
  episodio), Tu Recap y el aviso de «¡Salió el ep. N!» (abre esa temporada).
- **Explorar**: «Tu catálogo» con lo que estás viendo primero y después lo que tocaste hace menos (antes, en el orden
  en que se guardó: con cientos de series lo que buscás quedaba abajo).
- **Tu Recap más liviano**: el fondo ya no rearma la historia en cada cuadro; en la tele queda quieto (la TV-Box se
  pone lenta con animaciones continuas a pantalla completa).

## 0.47 — Mensajes simples
- **Errores en lenguaje simple**: «La fuente de datos no responde ahora 😵 Probá de nuevo en un ratito», «Parece que no
  hay conexión 📡», «Muchas búsquedas seguidas 😅», «La clave guardada no funciona 🔑…» en vez de «AniList respondió
  503», «Kitsu respondió 500» o el error en inglés. Calendario: «No pude cargar el calendario» sin el error técnico.
- Sin nombres de fuentes en los avisos: «Todavía no hay episodios publicados de esta temporada 🍵», «Todavía no sé
  dónde verla en Chile 🤔», «Cuando se confirmen estrenos, aparecen acá».
- Servicios compactos de la ficha (tele) con el logo más grande y redondo.
- Capturas: prueban abrir una tarjeta de Inicio (ficha directo en la temporada), «+» primero, próximo episodio y Atrás
  en Inicio bajado.

## 0.46 — Ficha más rápida con el control
- **«+» primero** (tele): desde la cabecera de una temporada, ↓ va directo al «+» (marcar el próximo episodio); el
  estado y el «−» quedan a la izquierda. Si no se puede sumar (completa o sin estrenar), ↓ va al estado.
- **Episodios**: al bajar a la lista, el foco cae en el próximo que te toca ver (antes en el ep. 1).
- **Servicios compactos** en la fila de la cabecera (tele): solo el logo de cada uno, así entran todos; «Producción»
  pasa al final.
- **Tu opinión**: la nota (deslizador) se maneja con ← → de a un punto y ↑ ↓ ya no quedan atrapadas.
- **Biblioteca** (tele): sin los filtros vacíos («Pendiente 0»…), que eran paradas sin nada.
- **Calendario → Temporadas**: al bajar a las estaciones el foco cae en la elegida.
- **Tu Recap**: en el top 5, si la temporada se llama igual que la serie, dice de cuándo es.
- Ajustes: el buscador encuentra «tono», «fondo», «espacio», «liberar»…; Inicio vacío con texto de tele.
- Calidad: pruebas nuevas (orden de importación, «Sin empezar»); el orden de importación es una función pura.
- Capturas: con «[sin capturas]» en el commit se compila sin emuladores (para arreglos chicos).
- Plan para sacar las llaves de firma del repo: `docs/PLAN-llaves-firma.md` (propuesta, sin tocar nada).

## 0.45 — Tele con menos botones
- **Elegir con solo pasar** (tele): pestañas de la ficha (Temporadas/Películas/Otros), filtros y orden de Biblioteca,
  pestañas del Calendario, días de la semana, «Todo el anime / Solo mi lista» y tipos. Ya no hace falta OK. (Años y
  estaciones siguen con OK porque piden datos; los ajustes también, para no cambiar nada sin querer.)
- **El foco vuelve a lo elegido**: al bajar a las pestañas o a los días del Calendario cae en el elegido (antes, en el
  más cercano en pantalla: «Jue 3» en vez de «Vie 4»).
- **Ficha directo en la temporada** (tele): desde una portada de Inicio, de Biblioteca o «Ficha» del carrusel, la ficha
  se abre en esa temporada, desplegada y con el foco listo (antes había que bajar a buscarla).
- **Atrás en Inicio** (tele): si bajaste, primero sube al carrusel con el foco en «Ficha»; el siguiente sale.
- **Ficha con menos paradas** (tele): los servicios (Crunchyroll, Netflix…) van en la fila de «Copiar título»; la línea
  de la fuente ya no toma el foco. Cabecera debajo de la flecha de volver (con el logo, «FRANQUICIA» quedaba encima),
  logo y sinopsis un poco más chicos; logo más grande en la barra compacta.
- **Logos en las tarjetas** (tele): Inicio («También estás viendo») y Biblioteca muestran el logo de la serie.
- «Dónde ver»: sin «Amazon Channel» repetidos y la fuente en simple («Según JustWatch»).
- **Fuentes y claves**: «Incluida ✨» y «Ya viene con la app: no tenés que cargar nada» (antes «Activa · viene con la
  app» partía «MyAnimeList» en el teléfono y decía «Necesita tu clave»).
- **Respaldo → Espacio**: cuánto ocupa Mochi Guide en el aparato y «Liberar espacio» (borra cachés y achica imágenes).
  «Última importación» ya no aparece dos veces.
- «Sin empezar» también en las tarjetas de Inicio.

## 0.44 — Menos espacio (la vara es la TV-Box)
La TV-Box tiene 1,6 GB libres y 2 GB de RAM: con 2000 animes Mochi Guide no debería pasar de ~150 MB.
- **App de 65 a ~30 MB**: la APK lleva el traductor solo para los procesadores reales (A55 y TV-Box). Las capturas usan
  otra APK para emuladores, que no se publica.
- **Portadas y logos en WebP** (≈ 3 veces menos que JPEG/PNG) y nunca más altas que lo que se ve en una tele 1080p.
  Las que ya estaban se achican solas una vez (mismo archivo, sin perder nada).
- **Portadas a pedido**: al importar o agregar una serie se baja su portada y las de lo que está en tu biblioteca; las
  demás temporadas, películas y OVAs se bajan al abrir la ficha (Dragon Ball son ~50 portadas que antes bajaba todas).
  Una vez al día se completan las que falten de tu biblioteca.
- **Fotos de episodios** en una caché chica en disco (tope 40 MB, Android la puede vaciar): no se vuelven a bajar cada
  vez. Panorámicas de la tele también en WebP.
- Caché de imágenes en memoria según el aparato (más chica en la TV-Box).

## 0.43 — Tono del fondo
- **Personalización → Tono del fondo** (pedido de Nacho): «Del anime» (como siempre: el color de la portada que estás
  mirando), **«Dinámico»** (el fondo va pasando por los colores de las portadas de lo que estás viendo, hasta 5, cada
  1, 5, 10 o 20 minutos, con transición suave) o **«Fijo»** (sakura, durazno, limón, matcha, menta, cielo, coral o
  noche). En la ficha de una serie manda siempre su color. Se maneja con el control (OK en cada opción).

## 0.42.1 — Importar sin que se corte
- 0.42.1: el pedido de prueba `importar` (capturas y pruebas por adb) usa el mismo camino que Respaldo (segundo plano,
  con aviso) y no necesita la pantalla.
- **Importar un respaldo ya no se cancela**: corre en segundo plano con un aviso («Incorporando tus animes 🌸 · 3 de 35 ·
  Frieren») y sigue aunque salgas de Respaldo, de Ajustes o de la app; la app se puede usar mientras tanto. Al terminar
  llega otro aviso con el resumen. En Respaldo se ve el avance en vivo. Vale para importar un archivo y para restaurar
  la copia de Drive.
- **Primero lo que estás viendo**: se importa en orden: «Viendo» y «Repetición», después «En pausa» y «Pendiente», y
  el resto; dentro de cada grupo, lo último que tocaste primero.
- **Más rápido**: si el respaldo trae varias temporadas de una serie, la franquicia se arma una sola vez (antes se pedía
  a AniList una vez por temporada). Al armar una franquicia (importando o desde Explorar) se baja primero su portada y
  la ficha ya se puede abrir; las portadas de cada temporada y el logo llegan después, solos, en segundo plano.
- Mientras se importa, la copia automática de Drive no sube nada (no queda a medias); al terminar se pone al día.

## 0.41.4 — Carrusel de la tele con los datos al centro
- **Carrusel de Inicio en la tele** (idea de Nacho): a la izquierda, abajo, «CONTINUAR VIENDO», el **logo grande** de la
  serie y los botones; la temporada, el episodio, la barra y «¡Estás al día!» van **al centro**, entre el logo y la
  portada. Todo en proporción al ancho de la pantalla (igual en 32", 55" o 70"). En el teléfono, igual que antes.
- 0.41.4: **deslizadores de Ajustes con el control** (Intensidad del color, del desenfoque, velocidad): ↑ ↓ pasan a lo
  de arriba/abajo (antes el deslizador se quedaba con todas las flechas y solo se salía con Atrás) y ← → cambian el
  valor de a un paso; la tarjeta con foco lleva aro. La bolita de «Animaciones» ya no rearma la pantalla en cada cuadro
  (Ajustes iba a ~13 cuadros por segundo en la TV-Box).
- 0.41.3: sin tarjeta gris: la temporada, el episodio y «¡Estás al día!» van **debajo del logo** (donde estaba «Ficha»)
  y los botones («Ficha», «Marcar visto») **a su derecha**. Idea de Nacho: abajo el fondo ya es oscuro y parejo.
- 0.41.2: la tarjeta con la temporada va **pegada a la derecha del logo** (al centro de la pantalla quedaba suelta y fea);
  el nombre de la temporada en dos renglones (ya no se corta).
- 0.41.1: los datos del centro van en una tarjeta de vidrio oscuro suave y la barra en sakura (la dorada no se veía sobre
  fondos claros). Probado en la TV-Box: ↑ ← → ↓ en la barra y ↓ a «Ficha».

## 0.40.2 — El control en la barra de la tele
- 0.40.2: en Inicio, ↓ u OK desde la barra bajan a «Ficha» del carrusel (antes no bajaba). Con las claves incluidas ya
  aparecen los logos en la tele; en el carrusel el logo es más bajo para no tapar el saludo ni «CONTINUAR VIENDO».
- 0.40.1: la causa real: al pasar de una pestaña a otra la barra perdía el foco un instante y la app lo tomaba como
  «entrar de nuevo», devolviendo el foco a la pestaña abierta. Ahora un instante sin foco no cuenta como salir.
- **Barra de arriba con el control** (TV-Box real): ← → ahora pasan de Inicio a Explorar, Calendario, Biblioteca y
  Ajustes (antes el foco quedaba pegado en la pestaña abierta y solo andaba ↓). OK sobre la pestaña abierta baja al
  contenido en vez de no hacer nada.
- Ficha en la tele: la portada y la panorámica se esfuman antes al bajar (ya no se ven a la altura de las pestañas).
- Capturas: prueba de ← → y OK en la barra.

## 0.39 — Logos en la tele y adiós al lila
- **Logos de los títulos en la tele**: la clave de TMDB (y el client ID de MyAnimeList) pueden venir **incluidos en la
  app**, desde los secretos `TMDB_API_KEY` y `MAL_CLIENT_ID` del repo en GitHub (nunca en el código ni en el repo). Así la
  tele tiene la tipografía de cada serie igual que el teléfono. Si cargaste tu propia clave, manda la tuya. En Ajustes →
  Fuentes dice «Activa · viene con la app». Al abrir la app, una vez por día, busca los logos que falten.
- **Inicio fluido en la TV-Box**: la portada del carrusel ya no «respira» en la tele (cada cuadro volvía a desenfocar la
  imagen a pantalla completa: la box dibujaba a ~8 cuadros por segundo y el control no respondía). En el teléfono, igual.
- **Ficha en la tele**: al bajar, la portada, la panorámica y la cabecera se desvanecen rápido (ya no quedan como
  fantasma detrás de las temporadas).
- **Menú de estado y de imágenes en vidrio** (antes gris oscuro); el estado actual con ✓ en sakura.
- **«Viendo» en vidrio con letra sakura** (antes lila), en cada temporada.
- **Sinopsis de temporada siempre en español**: se traducen todas al abrir la ficha y, al abrir una temporada, primero
  la sinopsis y después los episodios; mientras tanto dice «Pasando la sinopsis al español… 🌸» en vez de mostrar el inglés.
- **Teléfono también en vidrio** (pedido de Nacho): barra de abajo, chips, pestañas, días y botón de Ajustes en vidrio
  claro; fechas, enlaces y barras de progreso en sakura. Fondos sin color del anime, vistas previas y Tu Recap sin lila.
- **Inicio en la tele**: con la lista vacía el saludo ya no queda encima de «Mochi Guide»; al bajar, las filas se
  desvanecen antes de llegar a la barra (no se leen detrás del nombre).
- «Sin empezar» en vez de «Ep. 0»; vistas previas de Avisos sin cortes («¡Ep. …» / «La»).
- Capturas: el Recap de la tele ya no saltea historias (esperaba tanto que pasaban solas) y tarda menos.

## 0.38 — Tele: panorámica liviana
- **Panorámica más liviana** (tele): el fundido de la imagen de fondo ahora se pinta una sola vez al cargarla, en vez de
  calcularse en la GPU en cada cuadro. En las capturas de la 0.36 y la 0.37 el emulador de tele se cayó justo con el
  carrusel de Inicio moviéndose; en la TV-Box (2 GB) también pesaba.
- **Ajustes en dos columnas** en la portada (tele): con tres, «Personalización» se partía en dos renglones.

## 0.37 — Tele: «Viendo» lleva a la temporada
- **Ficha en la tele**: OK sobre el cuadro «Viendo» abre esa temporada, baja hasta ella y le deja el foco (antes había
  que bajar a buscarla con las flechas).
- Capturas: si el emulador se cae (en la 0.36 se cayó el de la tele al arrancar, por un error de gráficos de GitHub), el
  guion corta enseguida en vez de esperar una hora sin aparato.
- Nota: un envío que termina en un commit marcado para no compilar no compila ninguno de sus commits; la 0.37 se compiló
  con un envío aparte.

## 0.36 — Tele: más aire, vidrio y panorámicas
- **Imagen panorámica de fondo** (tele): en el carrusel de Inicio y en la cabecera de la ficha va de fondo la imagen
  panorámica de la temporada (banner de AniList), fundida abajo y a la izquierda; la carátula sigue a la derecha. Se baja
  una vez y queda en la caché del aparato (no va al respaldo); si la obra no tiene, queda el fondo de siempre.
- **Barra de arriba sin franja negra** (tele): solo una sombra suave; las pestañas van en una cápsula de vidrio (como la
  barra de abajo del teléfono) y la pestaña abierta es vidrio claro, no lila. Lo que sube por debajo se desvanece.
- **Menos lila en la tele**: chips, pestañas del Calendario, días, temporadas, segmentos de Ajustes y botones de las
  ventanas en vidrio claro; fechas, enlaces, barras de progreso y detalles en rosa sakura; aros de foco blancos.
- **Episodios en dos columnas** en la tele (cada parte de una temporada dividida arranca su fila).
- **Ajustes en columnas** en la tele: los grupos en tres; dentro de cada grupo, dos (cada sección entera en su columna).
- **Íconos de Ajustes en vidrio** con brillo rosado (teléfono y tele); interruptores y deslizadores en vidrio lechoso.
- **Fuentes y claves más simple**: una línea por fuente (para qué sirve y si necesita clave), sin la lista técnica ni
  «Próximamente»; textos de privacidad y servicios más cortos.
- Sinopsis con foco alineada con el título.

## 0.35 — Tele: ficha prolija al bajar
- **Cabecera de la ficha**: en la tele ya no baja más lenta que la lista; antes «Copiar título» quedaba encima de
  «Datos: AniList» y de las pestañas al bajar.
- **Sinopsis con foco**: el aro tiene aire alrededor del texto (antes lo tocaba), en la cabecera y en cada temporada.
- **Tu Recap en la tele**: «Terminaste» con más lugar para el número (el 🏁 y «temporadas y películas» no se parten).
- Capturas: cada recorrido de la ficha arranca de cero (antes la ficha seguía bajada del recorrido anterior y Atrás
  terminaba saliendo de la app); la sinopsis se alcanza con una ↑ desde los botones.

## 0.34 — Tele: pulido del control
- **Estado de la temporada**: ↓ desde la cabecera va directo al estado (antes salteaba al «−»).
- **Sinopsis**: al cerrar la ventana con Atrás el foco vuelve a la sinopsis (antes saltaba al lápiz de arriba).
- **Portadas con foco**: el aro ya no queda recortado por la tarjeta ni por la fila (sugerencias, «También estás viendo»,
  Biblioteca y Calendario); en la tele las tarjetas no se sombrean enteras. En Biblioteca ya no se corta «9 de 24».
- **Inicio**: al subir a la barra desde las filas, Inicio vuelve al principio (no queda cortado a la mitad).
- **Pestañas**: al cambiar de pestaña desde afuera de la barra (Atrás, un atajo, un aviso) el foco queda en la pestaña
  nueva, así ↓ entra al contenido (en Explorar ↓ llega al buscador).
- **Editar ficha y producción**: los campos ya no abren el teclado solos al abrir la ventana; se pasa por encima con las
  flechas y OK entra a escribir (igual que los buscadores).
- **Botones de las ventanas** (Guardar, Cancelar, Borrar…): con aro de foco en la tele.
- **Tu Recap en la tele**: «Terminaste» con el número a la izquierda y las portadas a la derecha (ya no tocaba la música).
- Capturas: la temporada se abre desde su cabecera y se ve adónde vuelve el foco después de la sinopsis.

## 0.33 — Tele: ficha completa con el control
- **Temporadas con el control**: en la tele el foco va a la cabecera de cada temporada (portada y título) y no a la
  tarjeta entera, así ↓ llega al **estado** (menú), al **− / +** y a los **episodios** con su ✓. Al abrir o cerrar una
  temporada el foco vuelve a ella (antes saltaba a la flecha de volver).
- **Menú de estado**: con el control arranca en la primera opción y marca la actual con ✓ (también en el teléfono);
  opciones de los menús con aro de foco.
- **Sinopsis en la tele**: 4 renglones en la cabecera (ya no tapa la flecha de volver) y OK la abre entera en una ventana.
- **Desplazamiento**: Android TV corría las listas a un tercio de la pantalla apenas algo tenía foco (Inicio arrancaba
  corrido y la ficha también); ahora solo se mueve lo justo y deja lugar para la barra. Al volver al carrusel, Inicio
  sube del todo.
- **Barra de arriba**: al entrar con ↑ el foco cae en la pestaña abierta.
- **Portadas con foco**: en Inicio, Calendario, Biblioteca y sugerencias el aro va alrededor de la portada, que se agranda
  un poco; el texto de abajo ya no queda cortado por el aro.
- **Buscadores** (Explorar y Ajustes): con las flechas se pasa por encima sin abrir el teclado ni quedar atrapado; OK
  entra y abre el teclado; ↑ ↓ salen.
- **Campos de los diálogos** (editar ficha, producción, apodo, notas, claves): el teclado sale con OK.
- Respaldo en la tele: ayuda para activar la copia en Drive desde el teléfono si la tele no tiene selector.
- Capturas: estado, menú, − / +, episodios y sinopsis con el control; en el teléfono Tu Recap se pasa con un toque.

## 0.32 — Tele: todo con el control remoto
- **Foco visible en todo lo que se toca**: tarjetas de Inicio, Calendario, Biblioteca y Explorar, chips, días de la
  semana, estaciones, «＋ Viendo», menú de estado, − / + de episodios, cada episodio y su ✓, sinopsis, interruptores,
  botones de Ajustes y de Tu Recap (`clickFoco` / `FocoSurface` en `ui/Components.kt`). En el teléfono no cambia nada.
- **Inicio en la tele**: el foco arranca en «Ficha» del carrusel y ← → lo llevan a la serie nueva (antes quedaba en el
  botón de la serie anterior, fuera de la pantalla). El fondo de la portada ya no toma el foco.
- **Barra de arriba**: al bajar en Inicio se vuelve un vidrio oscuro parejo (el contenido ya no se lee por detrás);
  si la pestaña abierta cambia, el foco la sigue.
- **Ficha en la tele**: el foco arranca en el botón principal; márgenes de seguridad iguales a la barra (40 dp) en la
  cabecera, temporadas y «Te puede gustar»; sinopsis con 6 renglones que se abre con OK.
- **Buscadores** (Explorar y Ajustes): el teclado sale con OK, no al pasar con las flechas; «Buscar» baja a los resultados.
- **Temporadas sin estrenar**: chau «Vas en el episodio 0» / «Ep. 0»: Inicio dice «Se estrena el … 🌸», la Biblioteca
  «Todavía no sale 🍵» y la ficha «Pronto 🌸».
- **Tu Recap en la tele**: «Tu anime» con la portada al costado (ya no se cortan los episodios ni «Ver ficha»), top 5 y
  terminadas que entran en la pantalla, márgenes de seguridad.
- **Textos de tele**: «Apretá OK…», «Elegí…», «este aparato» en vez de «Tocá…» y «teléfono».
- **Selectores de archivos** (respaldo, Drive, portadas): si el aparato no tiene selector (pasa en teles), avisa en vez de cerrarse.
- Teléfono: el valor grande de Ajustes se achica en vez de partirse («Activad / o», «Apagad / a» con letra al 115 %).
- Capturas: recorrido con el control en Inicio, ficha (temporada abierta, episodios, menú de estado), Explorar con
  teclado, Calendario, Biblioteca, Ajustes y las historias de Tu Recap.

## 0.31 — Tele: barra arriba y ficha a pantalla completa
- **Navegación de tele**: barra arriba (nombre a la izquierda, Inicio · Explorar · Calendario · Biblioteca al centro,
  Ajustes a la derecha), con foco visible para el control remoto. Ya no hay menú al costado: el contenido usa todo el ancho.
  Margen de seguridad a los costados (las teles recortan el borde).
- **Ficha en la tele**: la cabecera ocupa casi toda la pantalla y junta título, nombres, géneros, **sinopsis**, lo que
  estás viendo con su progreso y los botones, al lado de la portada completa (más grande). En el teléfono, igual que antes.
- Inicio en la tele: el saludo va debajo de la barra y Ajustes se abre desde la barra.

## 0.30 — Tele: portadas completas
- **Portadas en la tele**: en Inicio y en la ficha la portada (vertical) ya no se estira ni se recorta a lo ancho; va
  **completa a la derecha** sobre un fondo difuminado de la misma imagen, con el texto a la izquierda. En el teléfono, igual que antes.
- Ficha en la tele: temporadas de a dos por fila (la abierta, con episodios, sola a todo el ancho) y el botón principal
  con su ancho natural.
- **Tu Recap**: el tiempo de cada historia ya no depende de la velocidad de animaciones del sistema (con «Quitar
  animaciones» duraba 0 s y saltaba directo a la última).
- Capturas: la importación de la biblioteca corre aparte de la pantalla (se cortaba a la mitad); la ficha baja más.

## 0.29 — Tele: columnas, control remoto y detalles
- Tele: Calendario en 2 columnas (Semana y Próximamente) y Temporadas con 5 portadas por fila (2 en el teléfono).
- Tele: Ajustes centrado con ancho de lectura (máx. 900 dp) en vez de estirado a 1920 px.
- Tele: en la ficha los botones (TMPlayer / Copiar título, Producción) no se estiran a todo el ancho.
- **Control remoto**: en Inicio ← → pasan de serie en el carrusel (en la primera, ← va al menú); en Tu Recap ← → y OK
  pasan las historias.
- Servicios: también las apps de tele (Netflix `com.netflix.ninja`, Prime `…amazonvideo.livingroom`, Paramount
  `com.cbs.ott`). Sin la app y sin navegador (pasa en teles), avisa «No tenés X en este aparato».
- Ficha: «VIENDO» como etiqueta chica y el título debajo (ya no queda «Season / 3» partido).
- Calendario: sin el emoji 📅 (se dibujaba como «July 17»); «1 episodio» en singular.
- Capturas nuevas: ficha bajada, búsqueda, Recap (y →), carrusel con flecha en la tele. Pedidos `recap` y `buscar:…`.

## 0.28 — Tele: medidas a la altura de la pantalla
- Inicio: el carrusel mide 600 dp en el teléfono, pero nunca más del 80 % de la pantalla (en la tele se ven los botones).
- Ficha: la portada de arriba, 380 dp en el teléfono y como mucho media pantalla en la tele.
- Biblioteca: grilla que se adapta (2 columnas en el teléfono, 5 en la tele). Explorar: 2 tarjetas por fila en la tele.
- En el teléfono todo queda igual (sus 780 dp de alto dan las mismas medidas de antes).

## 0.27 — Capturas con la biblioteca de Nacho
- Las capturas automáticas importan `qa/biblioteca-ejemplo.json` (una biblioteca de muestra, sin datos personales) antes de
  recorrer las pantallas: se ven el carrusel, la Biblioteca y una ficha con datos reales.
- Pedido `importar`: lee solo `qa-import.json` de la carpeta privada de la app, lo importa (combina sin pisar), lo borra
  y deja `qa-import.done` con el resumen.

## 0.26 — Tele: menú lateral y foco
- En pantalla ancha (tele, ≥ 840 dp) las pestañas van en un **menú al costado** en vez de la barra de abajo.
- **Foco visible para el control remoto**: tarjetas, botones y pestañas muestran un borde claro cuando están
  seleccionados con las flechas (con el dedo no se ve).
- Capturas: el emulador de teléfono ya no queda tapado por avisos de «no responde».

## 0.25 — Empieza la versión para tele
- **Una sola APK para teléfono y Android TV**: se ofrece en el menú de la tele (LEANBACK_LAUNCHER), no exige pantalla
  táctil y trae banner de tele. Mismo paquete y firma: en el teléfono se sigue instalando encima.
- **Capturas automáticas** en cada compilación (`qa/capturas.sh`, trabajo «capturas» del workflow): un teléfono virtual
  como el A55 (1080×2340, letra 115 %) y un Android TV 1080p como la TV-Box recorren Inicio, Explorar, Calendario,
  Biblioteca y cada grupo de Ajustes; en la tele, además, flechas y OK. Quedan en la release como
  `capturas-telefono.zip` y `capturas-tele.zip`.
- La app entiende pedidos de apertura `tab:…`, `ajustes[:grupo]` y `calendario:N` (los usan las capturas).

## 0.24.6 — Repaso nocturno (3)
- 0.24.6: los títulos ya no muestran la aclaración «(TV)» de AniList («JoJo's Bizarre Adventure»); al abrir la app se
  quita también de lo ya guardado.
- 0.24.5: Calendario dice «En tu lista 💖» solo si la seguís; si solo está en el catálogo, «En tu catálogo · sin seguir»
  (Steel Ball Run figuraba «en tu lista» sin estar en «Viendo», así que su aviso no iba a llegar). «Solo mi lista» filtra
  lo que seguís.
- 0.24.4: TMDB se busca primero sin «(TV)», «(2012)»… al final del título: JoJo decía «No encontré esta serie en TMDB»
  (afecta dónde ver, logo y episodios en español).
- 0.24.3: Explorar avisa «Todo lo que encontré en AniList ya está en tu catálogo ✓» en vez de no mostrar nada.
- 0.24.2: botones de estación del Calendario y mosaicos de servicios achican la letra con letra grande («Primavera 🌸»
  perdía el emoji); «Terminan pronto» dice siempre «Último episodio (N) … 🎬» (con «faltan 2» si quedan dos).
- 0.24.1: la vista previa del saludo en Personalización muestra la fecha de hoy (estaba fija).
- Todos los botones (principales, secundarios y los de Drive) achican la letra si no entra, en vez de cortarla con «…»
  o partirla en dos renglones (pasaba con la letra del teléfono al 115 %). «Exportar ZIP completo» más corto.

## 0.23.2 — Repaso nocturno (2)
- 0.23.2: el halo de los logos oscuros ya no se recorta en una caja gris; contorno claro que sigue las letras.
- 0.23.1: la unificación de nombres al abrir la app esperaba una biblioteca vacía (todavía sin cargar); ahora la carga antes.
- Logos oscuros (TONIKAWA, Tsurezure Children…) llevan un halo claro detrás para leerse sobre el fondo oscuro.
- «1 OVA», «2 especiales»: número y palabra ya no se separan en dos renglones.
- Calendario: las pestañas se achican solas con letra grande («Próximamente» ya no se corta) y la semana que cruza
  meses dice «Noviembre – Diciembre 2026».
- Al abrir la app, lo ya guardado se unifica sin internet: «SPY x FAMILY» → «SPY×FAMILY» en la ficha y sus temporadas.
- Corregido (venía de la 0.16): al unificar, el signo final del nombre se repetía («Bocchi the Rock!!»); al abrir la app
  se repara lo que haya quedado así.

## 0.22.1 — Repaso nocturno (1)
- 0.22.1: en la ficha, «Viendo · título» y «2 de 4 completadas» van en dos renglones (con letra grande se apretaban).
- No se pueden marcar episodios que todavía no se estrenan: el «+» de la ficha queda apagado al estar al día y tocar un
  episodio futuro avisa «Todavía no sale 🍵 · sale el …». Desmarcar sigue igual.
- Inicio: si un episodio quedó marcado de más («Episodio 10» con el 10 sin estrenar), avisa «Ojo: marcaste el ep. 10…» y
  ofrece «Dejar en ep. 9» (no se corrige solo).

## 0.21 — Íconos expresivos en Ajustes y saludo en dos renglones
- Ajustes: los grupos usan íconos de Material (redondeados) dentro de formas de **Material 3 Expressive** (galleta,
  trébol, sol, nube, gema) en el color de acento, en vez de emojis.
- Inicio: el saludo («¿Todavía despierto, Nacho? 👀») y su subtítulo bajan a un segundo renglón en vez de cortarse.

## 0.20 — Copia en Google Drive (cierra la fase 6)
- **Ajustes → Respaldo → Copia en Google Drive**: la activás, elegís dónde guardarla en el selector de Android
  (☰ → Drive → carpeta) y queda un `MochiGuide-copia.json` que **se actualiza solo**: una vez al día y un minuto después
  de salir de la app, solo si cambió algo (`data/CopiaNube.kt`, WorkManager). Sin claves ni cuenta de Google dentro de
  la app: Android le da permiso solo a ese archivo. Lleva lo mismo que el respaldo JSON; **nunca** claves.
- «Copiar ahora», «Restaurar» (combina sin pisar, igual que importar) y, para un teléfono nuevo, «Usar una copia que ya
  está en Drive» (primero la importa y después la sigue actualizando, para no taparla).

## 0.19.1 — Ajustes con el diseño de Mochi Music y el vidrio de la app
- 0.19.1: la vista previa del desenfoque muestra figuras que se ven borrosas de verdad; «Calidad» en un renglón.
- Todo Ajustes usa el **vidrio** de Mochi Guide sobre el color del anime (antes, tarjetas negras que no combinaban).
- **Personalización** como la de Mochi Music: tarjetas grandes con el valor en grande y **vista previa en vivo** a la
  derecha (saludo con tu apodo, mini pantalla teñida, vidrio que se desenfoca, bolita que rebota a la velocidad
  elegida); «Desenfoque progresivo» y «Bajo / Alto» en sub‑tarjetas; cada deslizador en su tarjeta con etiquetas en los
  extremos; líneas finas entre secciones y ayudas chiquitas debajo.
- **Botones de la ficha**: tarjeta de TMPlayer con vista previa del botón y los servicios en mosaicos con el color de
  cada marca. **Avisos**: tarjetas con un aviso de muestra.

## 0.18.1 — Botones de servicios y Ajustes por grupos
- 0.18.1: Atrás en un grupo de Ajustes vuelve a la portada de Ajustes (antes cerraba Ajustes); flecha «›» en las tarjetas.
- **Botones de servicios** en la ficha (debajo de ▶ TMPlayer): Crunchyroll, Netflix, Disney+, Prime Video, Max,
  Paramount+, Apple TV+ y Pluto TV, **solo si el anime está ahí en Chile** por suscripción o gratis (JustWatch vía
  TMDB; arriendo, compra y «Amazon Channel» no cuentan). Con la app instalada la abre (búsqueda en la app si la acepta;
  si no, con el título copiado, como Crunchyroll); sin la app, la búsqueda en la web del servicio. Logo de TMDB.
- **Ajustes por grupos**, al estilo de Mochi Music: portada con «Buscar ajustes», una tarjeta por grupo
  (Personalización, Botones de la ficha, Avisos, Respaldo, Fuentes y claves) y la tarjeta de versión; cada grupo abre
  su página con título grande. En **Botones de la ficha** se esconden TMPlayer y cada servicio.

## 0.17 — TMPlayer solo con el buscador directo
- Se quitó el **Ayudante de TMPlayer** (servicio de accesibilidad) y el **enlace de Telegram** por ficha (botón ✏️):
  ▶ TMPlayer siempre copia el título y abre TMPlayer en su buscador; mantenés apretado y tocás Pegar. Mochi Guide ya no
  pide ningún permiso de accesibilidad. Los enlaces que estaban guardados se borran solos; el respaldo ya no los lleva
  (un respaldo viejo con enlaces se importa igual, sin ellos).

## 0.16 — TMPlayer abre directo en su buscador
- **▶ TMPlayer** copia el título y abre TMPlayer **directo en su buscador** (enfocado y con el teclado arriba), con el
  mismo pedido que usa su acceso directo «Buscar» del lanzador (`com.tmplayer.extra.OPEN = search`). Sin accesibilidad:
  mantenés apretado y tocás Pegar. El Ayudante queda como extra opcional (lo escribe solo) y se ofrece **una sola vez**.
- **Sinopsis traducidas sin romper nombres**: el título de la serie, sus nombres alternativos y «Stand(s)» se protegen
  antes de traducir; si el traductor rompe la protección, se traduce como antes.
- **Un solo nombre por serie**: «SPY x FAMILY» y «SPY×FAMILY» quedan como «SPY×FAMILY» en la ficha, temporadas y partes
  (se prefiere la forma con «×»). Un nombre editado a mano se respeta.

## 0.15 — Ayudante de TMPlayer
- **«Mochi Guide · Ayudante de TMPlayer»** (servicio de accesibilidad, como el KickPuente de Mochi Hija): al tocar
  ▶ TMPlayer en una ficha, abre TMPlayer y **escribe el título en su buscador** (TMPlayer busca mientras escribís). Se
  activa una vez en Accesibilidad; está limitado a la app TMPlayer y solo actúa si Mochi Guide le dejó una búsqueda
  hace menos de 20 s. Sin el ayudante: copia el título y abre TMPlayer. Con enlace de Telegram guardado: abre ese chat.
- 0.14.1: tarjeta «Todavía no sale» sin título repetido y sin «Episodios: …».

## 0.14 — Fase 6 (parte 1): TMPlayer y respaldo
- **▶ TMPlayer** en cada ficha (si está instalada): con el **enlace de Telegram** guardado (botón ✏️ al lado, t.me/…)
  abre ese canal o chat directo en TMPlayer; sin enlace copia el título y abre TMPlayer para buscarlo. Solo usa lo que
  el manifiesto de TMPlayer declara (abrir la app y enlaces t.me/tg://); no tiene búsqueda por texto.
- **💾 Respaldo** (Ajustes): exportar **ZIP completo** (datos.json + biblioteca.csv + manifiesto + portadas opcional),
  **JSON** o **CSV** (planilla, se puede editar); **importar** ZIP/JSON/CSV combinando: agrega lo que falta (desde
  AniList o a mano), aplica seguimiento donde no había y lo que choca se informa sin pisarlo (nunca gana «el episodio
  más alto»). Restaura también el historial del Recap y los enlaces de Telegram. Nunca incluye claves.

## 0.13 — Temporadas sin estrenar y cápsula de progreso
- **Temporadas que todavía no salen**: ya no muestran episodios «por confirmar»; muestran cuándo se estrena y el botón
  **«🔔 Avisame cuando salga»** (aviso «🎬 ¡Ya salió …!» al estrenarse; abre la ficha).
- **«Armando la franquicia»** ahora es una cápsula chica abajo que no bloquea: podés seguir usando la app.

## 0.12.1 — Avisos (cierra la fase 5)
- **🎉 Episodio nuevo**: cuando sale un capítulo de algo en «Viendo» (o «Repetición»), llega un aviso a la hora en que
  se emite según AniList («¡Salió el ep. 11 de …!»); tocarlo abre la ficha. No se repite.
- **🌸 Estrenos de la semana**: una vez por semana, un solo aviso con los animes que empiezan en los próximos 7 días
  (los que no tenés). Tocarlo abre Calendario → Próximamente.
- **＋ Viendo** en el Calendario (Semana, en estrenos y ep. 2; Próximamente): suma la obra a tu lista con un toque.
- Ajustes → **Avisos 🔔**: activar/desactivar cada uno y «Probar aviso». Se pide el permiso una vez (Android 13+).
- 0.12.1: la 0.12 se cerraba al abrir (R8 quitaba el constructor de la base de WorkManager); arreglado con reglas `-keep`.
- Por dentro: WorkManager revisa cada hora y además justo a la hora del próximo episodio; sigue después de reiniciar.

## 0.11 — Openings en Tu Recap
- **🎶 Música del Recap = los openings de tus animes**: para tu top 3 se busca el opening en MyAnimeList (con tu
  client ID) y su **avance oficial de 30 s en Deezer** (sin clave), sin covers ni cajas musicales; se encadenan y
  vuelven a empezar. Si no hay, J-pop de openings de anime. Suena en línea y no se guarda. 🔊/🔇 arriba y crédito
  «♪ canción — artista · opening de …» abajo.
- 0.10 (Jamendo, música libre) se reemplazó por esto a pedido de Nacho.
- 0.9.3: en el top 5 los episodios van antes del nombre de la temporada.

## 0.9.2 — Fase 4: biblioteca completa y Tu Recap
- **💭 Tu opinión** (menú del estado de cada producción): nota del 1 al 10, favorito ⭐ y notas. No cambia el progreso.
- **Biblioteca**: ⭐ Favoritos, orden por recientes / mi nota / A–Z / progreso, y nota y ⭐ en cada tarjeta.
- **Tu Recap ✨**: historias a pantalla completa (estilo Recap de YouTube Music) de este mes, esta temporada, este año
  o desde siempre: episodios y horas, tu anime y tu top 5, personalidad otaku según el género, racha y horario,
  lo que terminaste, nota promedio y favoritos. Pasa solo cada 6,5 s; tocá a la derecha/izquierda; mantené para pausar.
- El historial no tiene pantalla: alimenta el Recap. Cuenta solo episodios nuevos (corregir −1/+1 no suma dos veces).

## 0.8 — Calendario de todo el anime
- **Semana**: todo lo que se emite cada día (no solo tu lista), en hora de Chile, con semanas anteriores y
  siguientes, cantidad por día, «¡estreno! 🎉» / «¡último! 🎬» y el filtro «Solo mi lista 💖».
- **Temporadas**: cualquier temporada desde 1970 (p. ej. Primavera 2008), filtros Series / Películas / OVAs.
- **Próximamente**: «Terminan pronto ⏳» (les quedan 1–2 episodios, con fecha estimada del final) y lo que llega la
  próxima temporada agrupado por día de estreno (los que solo tienen mes o no tienen fecha, aparte).
- **Qué entra**: todo el anime japonés; animación china/coreana solo si es popular en AniList (≥ 15.000) o está en
  Crunchyroll o Netflix. Reglas en `domain/Calendario.kt` (con `CalendarioTest`).
- Tocar una obra abre su ficha si ya está en tu catálogo; si no, arma su franquicia.

## 0.7 — Mochi Guide
- **Nuevo nombre visible: Mochi Guide** (el paquete sigue siendo `com.mochi.guide` y la carpeta `anime-tracker/`, para
  instalar encima sin perder datos).
- **Tu apodo** (Ajustes → «¿Cómo te llamo? 🌸») y **saludos según la hora** con tono otaku/kawaii, al estilo de Airi
  (Mochi Home): Ohayō, Konnichiwa, Konbanwa y «Buenas noches, trasnochador~» de madrugada (`domain/Kawaii.kt`).
- **Sinopsis siempre en español**: las de franquicia, temporada y episodios que estén en inglés se traducen en el
  teléfono con ML Kit (sin claves; el modelo se baja una vez) y se guardan. Los títulos quedan como se conocen.
- Textos con más onda («¡Estás al día! ✨», «Todavía no sale… ¡paciencia! 🍵», «Hoy no hay estrenos… ¿maratón de algo viejo? 🍿»).
- 0.6.x: sesión de QA del 02/12.

## Compilar
GitHub Actions (`.github/workflows/anime-tracker.yml`) corre las pruebas y compila en cada push que toque
`anime-tracker/`. `main` publica la release `anime-tracker-<versión>-b<n>`; las ramas `claude/**` publican una
prerelease `prueba-anime-tracker-…`. Si falla, el registro queda en la release `fallo-anime-tracker`.

En Termux: `cd anime-tracker && gradle test assembleRelease` (con `MOCHI_KS` apuntando a la llave).

## Fases
1. **Fundamentos** ✓: proyecto, base local, navegación, sistema de diseño (fondo teñido con el color de la
   portada), fichas y producciones a mano, progreso por episodio, biblioteca por estado, ajustes de apariencia.
2. **Catálogo** ✓: logo del título (tipografía propia del anime) y color del título sacado de la portada,
   portada propia por producción, relaciones entre producciones («Secuela de Temporada 1»), orden manual,
   búsqueda también por nombre de producción.
3. **Fuentes reales** ← actual (se adelantó la fase 4): búsqueda en AniList agrupada por franquicia, importación
   automática de temporadas, películas, OVAs y especiales con portadas, color, relaciones y episodios; actualización
   automática; calendario con el próximo episodio en hora de Chile; TMDB opcional para logos y sinopsis en español.
4. **Biblioteca completa** ✓ (0.9): puntuación, notas, favoritos, orden/filtros y Tu Recap (el historial alimenta el Recap, sin pantalla propia).
5. **Inicio en carrusel, sugerencias, dónde ver en Chile, calendario y avisos** ✓ (0.12).
6. **TMPlayer, importar/exportar** ◐ (0.14: TMPlayer y respaldo ZIP/JSON/CSV listos; falta la sincronización opcional en la nube).
7. Calidad: pruebas, rendimiento, seguridad.
