# Inicio nuevo y cartelera de Muvix Talca (Mochi Player 2.0)

## Inicio (pestaña Inicio)
1. **Destacado**: tendencias de la semana de TMDB con su fondo grande; cambia solo cada 9 s (menos si el foco está encima).
   «Ver ahora» abre la película en BingeAPI (serie: su ficha para elegir episodio), «Ficha», ‹ ›.
2. **Accesos rápidos**: Abrir enlace (m3u8, mp4, lista IPTV), Pegar y ver, Películas y series, Canales, Borrar caché.
3. **Seguir viendo** (tus videos).
4. **En cartelera · Muvix Talca**: carátulas con insignia PREVENTA y salas especiales (AERA, MX4D). OK → ficha con horarios.
5. **Próximamente en Muvix**: con fecha de estreno.
6. TMDB (con clave): Tendencias de la semana (con ranking), En cines de Chile, Próximos estrenos en Chile, Series en tendencia.
   OK → ficha de Películas y series (ahí se ve con BingeAPI). Atrás vuelve al inicio.
7. **Tus canales** (favoritos y recientes de IPTV), como antes.

Datos: se muestra al instante lo último guardado y se refresca en segundo plano (TMDB cada 6 h, Muvix cada 30 min).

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

## Código de terceros
`src/io/nayuki/qrcodegen/` — QR Code generator library (Java), © Project Nayuki, licencia MIT (aviso en cada archivo).
