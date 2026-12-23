# Inicio nuevo y cartelera de Muvix Talca (Mochi Player 2.2)

## Inicio (pestaña Inicio): solo cartelera y películas
1. **Destacado**: tendencias de la semana de TMDB con su fondo grande; cambia solo cada 9 s (menos si el foco está encima).
   «Ver ahora» abre la película en BingeAPI (serie: su ficha para elegir episodio), «Ficha», ‹ ›.
2. **En cartelera · Muvix Talca**: carátulas (de TMDB si se encontró la película) con insignia PREVENTA, salas especiales y nota.
3. **Próximamente en Muvix**: con fecha de estreno.
4. TMDB: Tendencias de la semana (con ranking), En cines de Chile, Próximos estrenos en Chile, Series en tendencia.
5. **Buscar**: Películas y series; Actualizar (vuelve a leer Muvix y TMDB).

Seguir viendo está en **Videos**; Tus canales, en **IPTV**. Un enlace se pega en el buscador de **Explorar** (6.0).
Airi camina sobre la pantalla, mira lo seleccionado y nunca lo tapa (se corre y el globo cambia de lado).

Datos: se muestra al instante lo último guardado y se refresca en segundo plano (TMDB cada 6 h, Muvix cada 30 min).

## Una película = todas sus versiones
`MuvixParse.group` junta las versiones de una misma película (mismo título sin «(…)», «3D», etc.: «Avengers: Doomsday» y
«Avengers: Doomsday (Infinity Vision)»). `merge` une sus funciones por día; la versión va en el formato
(«2D | DOBLADA | Infinity Vision»). En el inicio, cada carátula muestra el resumen de funciones (`summary`).

## Ficha de cine (CineScreen)
Fondo, carátula, duración, género, clasificación, salas, fecha de estreno, sinopsis, dirección y reparto; botón **Tráiler**
(abre YouTube). **Funciones**: un botón por día y, debajo, todos los horarios ordenados con formato y sala
(«2D doblada · Aera Dolby Atmos»). Al elegir uno aparece un **código QR** con el enlace de compra de muvix.cl para
elegir asientos y pagar en el teléfono. Atrás cierra el QR y después vuelve al inicio.

## Cómo se lee Muvix (MuvixParse / Muvix)
Muvix no tiene API: se leen sus páginas públicas, del mismo sistema de boletería de su web.
- `https://muvix.cl/Browsing` (la lista la arma su JavaScript: se carga en un WebView invisible, sin imágenes y solo
  en muvix.cl, se espera a que aparezcan las películas y se lee el HTML armado — `MuvixRender`): `#home-now-showing` → `div.movie-container[data-cinema]` (Talca = `02`, La Fábrica = `01`),
  `div.pre-buy` = preventa, `.experiences-view` = AERA/MX4D. `#home-coming-soon` → fecha en el `h2`.
- `https://muvix.cl/Browsing/Movies/Details/{código}`: datos de la película y `#show-times` →
  `film-item[data-cinema=02]` → `div.session[data-date]` → `session-group` (sala por su imagen, `span.format`) →
  `a.session-time` (enlace de compra `Ticketing/visSelectTickets.aspx?cinemacode=02&txtSessionId=…`, `time[datetime]`).
- Cuidado con el sitio: portada como mucho cada 30 min, cada ficha cada 15 min; lo último queda en caché para verlo sin internet.
- Cookies solo para muvix.cl (su boletería prueba si se aceptan). No sigue redirecciones a otros sitios.
- Si Muvix cambia su web y deja de leerse, el inicio muestra «No pude leer la cartelera de Muvix» con «Actualizar»;
  lo demás sigue funcionando. Para arreglarlo: guardar de nuevo las páginas y ajustar `MuvixParse`.

## Datos de TMDB para Muvix (MuvixTmdb)
Cada título de Muvix se busca en TMDB (`/search/movie`, quitando «(INFINITY VISION)», «3D»…; un año entre paréntesis se usa
como año). Se acepta si el título coincide (igual, uno contiene al otro, o la mitad de las palabras). Se guarda en caché:
carátula, fondo, nota, sinopsis e ID. Los no encontrados se reintentan a los 3 días.

## Código de terceros
`src/io/nayuki/qrcodegen/` — QR Code generator library (Java), © Project Nayuki, licencia MIT (aviso en cada archivo).
