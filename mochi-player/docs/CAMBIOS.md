# Cambios de Mochi Play 6.0, con su motivo

Cada cambio dice qué cambió, por qué le sirve a Nacho y cómo se comprobó. «Revisión» = pruebas y tipos en GitHub (`que=revisar`).
«Aparato» = falta comprobarlo en el celular o la TCL.

## Lote 1: base y núcleo

### Base (etapa 1)
1. **Un solo proyecto en tres partes** (`nucleo`, `motor`, `app`). Así se puede usar la lógica de Guide desde el reproductor sin copiarla, y cada parte solo conoce a la de abajo. Comprobado: revisión.
2. **Mismo paquete `com.mochi.player` y misma llave.** Se instala encima de la 5.7 sin perder nada, y Hija, TV, Home y Puente siguen encontrando la app. Comprobado: lectura del representante. Falta: aparato.
3. **`PlayerActivity` y los providers con su nombre de siempre.** Compartir de teléfono a tele no se toca, como pidió Nacho. Comprobado: lectura del representante.
4. **El ícono abre las pantallas de Guide**, porque la base, el diseño y la lógica son los de Guide. Falta: aparato.
5. **Entrada provisional «Reproductor» en Biblioteca.** Mientras Canales y Videos no estén en su lugar, no se pierde ninguna función de la 5.7. El representante la exigió. Se quita en la etapa 5.
6. **`singleTop` en la pantalla principal.** Antes, al tocar el ícono con un video abierto, Android podía cerrar el video. Falta: aparato.
7. **WorkManager con su propio rango de trabajos.** En Android 11 (la TCL) podía pisar el aviso de capítulos del reproductor. Comprobado: revisión.
8. **Una sola clave de TMDB y MAL incluida al compilar**, en el núcleo. Antes cada app tenía la suya. Comprobado: revisión.
9. **Media3 1.11.1 desde Maven y no desde `libs/`.** Es la misma versión, sin 9 MB de archivos en el repositorio. Comprobado: revisión.
10. **GitHub con modo «revisar»** (pruebas y tipos en ~2 min, sin firmar ni publicar). Permite compilar poco y bien, como pidió Nacho. Comprobado: corre.
11. **Sin emuladores de GitHub.** Nacho lo pidió: se prueba en su celular y en la TCL. Se quitaron el flujo, sus scripts y la importación de prueba.
12. **La prueba de enlaces de redes (Facebook, TikTok, Instagram, X) corre en cada revisión.** Antes solo corría con el emulador. Comprobado: revisión.
13. **Seis lecturas de datos arregladas para compilar entre módulos.** Mismo comportamiento.
14. **5.7.1 de rescate** en su rama, que nunca va a `main`. Si la 6.0 sale mal, se vuelve sin desinstalar. Comprobado: compiló.

### Un solo dueño del seguimiento (etapa 2)
15. **`Biblioteca`, único dueño de tu progreso, estado, nota y notas.** Antes 7 lugares de las pantallas, Sync y Respaldo calculaban y guardaban cada uno por su cuenta. Ahora todos piden lo mismo y obtienen el mismo resultado.
16. **Cada acción lee el dato guardado dentro de la misma transacción.** Antes «+» calculaba sobre lo que mostraba la pantalla: dos toques rápidos podían marcar uno solo, y la opinión podía devolver un progreso viejo.
17. **Las reglas, en funciones puras (`Marcar`)** con 13 pruebas: sube, no baja, terminada no vuelve sola a Viendo, lo no estrenado no se marca, conserva la opinión. Comprobado: revisión.
18. **Si la hora de emisión ya pasó, se puede marcar** aunque AniList no se haya actualizado. Antes «+» quedaba bloqueado hasta que la fuente se pusiera al día.
19. **«Ver ahora» del Calendario ya no baja una serie terminada.** Antes la dejaba en «Viendo», un capítulo antes del final.
20. **Deshacer exacto.** Vuelve todo como estaba (estado, fechas) y borra su línea del Recap, solo si nada cambió después.
21. **Al unir las partes de una temporada (Cour 1 + 2) se conservan tu nota, favorito y notas.** Antes se borraban sin aviso.
22. **…y el historial del Recap de cada parte pasa a la temporada unida**, con los episodios bien contados. Antes se borraba en cascada.
23. **Importar un respaldo ya no duplica el historial del Recap.**
24. **Editar el total de una temporada y ajustar el progreso, en una sola transacción.**
25. **`DuenosTest`: la revisión falla** si algo escribe el seguimiento o la base fuera de su dueño, o si aparece una escritura nueva de preferencias. Es la regla «un solo dueño» de Nacho, comprobada en cada revisión.

### Ver y marcar (reglas, todavía sin conectar al reproductor)
26. **Se marca al llegar al ending (AniSkip) o al 90 %**, y solo si viste de verdad al menos la mitad. Adelantar no marca. 22 pruebas.
27. **Se cuentan tramos distintos del video**, así repetir una parte no suma dos veces.
28. **Un ending que empieza antes del 75 % se ignora**, porque es un dato malo.
29. **El siguiente capítulo se marca solo; si te saltaste capítulos, se pregunta.** Lo decidió el representante: marcar el 8 yendo en el 3 diría que viste del 4 al 7.
30. **La unión con tu biblioteca es por número de MyAnimeList, nunca por nombre.** En temporadas partidas suma las partes anteriores; si falta un dato, no marca.
31. **Biblioteca es la única que escribe tu seguimiento.** Antes lo guardaban 7 pantallas, la sincronización y el respaldo, cada una con su propio cálculo. Ahora todas llaman a la misma acción, y una prueba hace fallar la compilación si otra lo intenta.
32. **Marcar lee el dato actual en la misma transacción**, así dos toques seguidos no se pisan.
33. **Unir las partes de una temporada ya no pierde la nota, el favorito ni las notas**, y el historial pasa a la serie que queda, con los números corridos. (El progreso todavía podía perderse: se corrigió en el 47.)
34. **Restaurar un respaldo dos veces no duplica el historial del Recap.**
35. **«Ya avisé» guarda el orden y borra los más viejos**, no al azar. Antes podía volver a avisar un capítulo reciente.
36. **Una sola clave de TMDB para toda la app.** Player y Guide tenían cada uno su copia cifrada. La tuya se pasa una vez al almacén único; el original se conserva por si hay que volver a la 5.7.
37. **Doblado o subtitulado tiene un solo dueño.** Lo cambiaban el reproductor, la IA y el navegador de Mochi (otro proceso), y uno podía pisar al otro. Ahora todos piden a `Preferencias`.
38. **El navegador de Mochi pide por una puerta interna no exportada**: ninguna otra app puede usarla, y solo acepta claves y valores conocidos (SUB o DUB). Tiene sus pruebas.
39. **El monitor de FPS ahora se guarda también desde el navegador de Mochi.** Antes se activaba solo mientras la pantalla estaba abierta, y en otra pantalla se veía apagado.
40. **El aviso de maratón del navegador va en su propio archivo**: al guardarlo ya no puede borrar el audio que elegiste.
41. **La prueba de dueños exige código de los tres módulos y busca la carpeta del proyecto esté donde esté Gradle.** Así, si un día no encuentra una carpeta, falla en vez de pasar sin revisar nada.
42. **Los capítulos vistos de AnimeAV1 y los demás sitios pasan a la Biblioteca**, junto a tu seguimiento. Antes vivían sueltos en las preferencias del reproductor y no se conocían. La ficha del sitio muestra el ✓ igual que antes.
43. **Tus vistos de la 5.7 se copian una sola vez**, en segundo plano, y el original queda intacto por si hubiera que volver. La base anota que ya se hizo, así no se repite ni duplica. Tiene pruebas con datos raros.
44. **Cada serie de un sitio recuerda su número de MyAnimeList** al abrir un capítulo. Es la base para marcar tu biblioteca sola sin adivinar por el nombre (etapa 3).
45. **La base sube a la versión 9 sin borrar nada:** solo agrega tablas nuevas.
46. **La puerta interna tiene sus reglas en una clase aparte, sin Android**, para probarlas de verdad.
47. **Unir partes ya no pierde tu progreso** (hallazgo del representante). Antes, si seguías solo la parte 2, o si la temporada ya estaba unida y llegaba una parte nueva, el progreso se borraba o bajaba a 12. Ahora cada parte aporta lo que sabe y gana lo más avanzado. La regla está en `domain/Unir.kt` con 9 pruebas.
48. **Si falla leer tus vistos, no se guarda «nada visto» en memoria**: se vuelve a leer la próxima vez. Tampoco se guarda una lectura de antes de la importación.
49. **Al terminar un capítulo de AnimeAV1, se marca solo en tu biblioteca.** Cuenta: llegar al ending (AniSkip) o al 90 %, habiendo visto de verdad al menos la mitad. Adelantar no cuenta, y al retomar un capítulo se suma lo que ya habías visto.
50. **Solo se marca el capítulo siguiente al que ibas.** Si te saltaste capítulos, avisa y no marca. Si la serie no está en tu biblioteca, lo dice y no la agrega sola.
51. **«Deshacer» en «Más» por 10 minutos** después de marcar solo. Si cambiaste algo después, no pisa tu cambio y te lo dice.
52. **Esto nunca molesta al video:** corre en el tic que ya existía, en segundo plano, y si algo falla solo queda en el registro.
53. **«Reproducir ep. N» en la ficha**, como botón principal: abre el capítulo que te toca directo en AnimeAV1, con el reproductor de siempre. Solo aparece si se sabe con certeza dónde está; si no, la ficha queda como antes.
54. **TMPlayer queda al lado de Reproducir**, como un servicio más, sin dos botones principales.
55. **De tu biblioteca a AnimeAV1 sin adivinar:** el episodio 15 de una temporada partida se busca como el 3 de la parte 2, por su número de MyAnimeList. Hay una prueba que comprueba que ida y vuelta dan lo mismo en los 25 capítulos.
56. **`AnimeAv1.enlacePorMal`** reutiliza la búsqueda y la comprobación que ya existían: AnimeAV1 tiene que publicar el mismo número de MAL, y si todavía no tiene el capítulo, lo dice.
57. **Lo que ves en privado no se marca en tu biblioteca** ni guarda su número de MyAnimeList (hallazgo del representante).
58. **Una parte sin empezar no inventa capítulos vistos al unir**: parte 1 en el 5 y parte 2 «pendiente» queda en 5, no en 12.
59. **Después de marcar solo, lo visto del capítulo se reinicia**: al reabrirlo cerca del final, o tras «Deshacer», no se vuelve a marcar solo.
60. **La app se llama Mochi Play en las pantallas de Guide**: cabecera, Ajustes, avisos y respaldos. La portada vieja del reproductor y algunos mensajes de la IA todavía dicen «Mochi Player»: se retiran en la etapa 5. Importar sigue aceptando los respaldos de Mochi Guide. (Visto en la tele.)
61. **Todos los textos hablan de «tú»**, como Nacho: 79 cambios de «vos» (Buscá → Busca, tenés → tienes, Acá → Aquí…), solo dentro de los textos; el representante encontró 4 más en el Recap («Sos de mañana…»), corregidos en el 94.
62. **«1 estrenos» pasa a «Un estreno»**: el aviso de estrenos ya no dice plural con uno.
63. **La IA puede decirte qué estás viendo** (`player_viendo`): en qué capítulo vas, cuántos tiene y cuándo sale el siguiente.
64. **La IA puede decirte qué sale esta semana** de lo que sigues (`player_proximos`, de 1 a 14 días).
65. **La IA puede marcar «el 8 de X»** (`player_marcar`). Solo sube, pasa por Biblioteca como todo, y respeta tu interruptor de la IA.
66. **La IA no adivina la serie:** el nombre tiene que ser uno de sus títulos (sin importar tildes ni mayúsculas). Si dos series calzan, pregunta cuál. Sin temporada, usa la que estás viendo (si ves dos, pregunta, ver 97); si no ves ninguna y hay varias, pregunta. Con pruebas.
67. **Estas tres solo van en el celular.** La tele no cambia: Mochi Hija y Mochi TV no se tocan.
68. **«Seguir viendo ▶» en Inicio**, con el diseño de Guide: lo que dejaste a medias en el reproductor (anime, series, videos), uno por serie, con su imagen y cuánto falta. Tocar sigue donde quedaste, por el mismo camino que ya usaba la IA.
69. **Se pone al día solo** al volver a la app, por ejemplo al salir de un video. Solo lee el historial: no lo cambia.
70. **LEEME al día con la 6.0** y sus tres herramientas nuevas de IA (`player_viendo`, `player_proximos`, `player_marcar`), como pide la regla MCP: qué hace cada una y qué no puede hacer.
71. **Una sola regla para «el capítulo que toca»** (`Progress.siguiente`): la usan «Reproducir» de la ficha y la IA. Antes la ficha la calculaba por su cuenta.
72. **«Reproducir» no ofrece un capítulo que todavía no sale** (según la fecha del próximo capítulo; si esa hora ya pasó, sí lo ofrece). Antes llevaba a AnimeAV1 y fallaba. 4 pruebas nuevas.
73. **IA: «el que me toca de X»** (`player_ver_anime` con `en_que_voy`): busca la serie en tu biblioteca, toma el capítulo siguiente al último visto y lo abre en AnimeAV1 por su número de MyAnimeList, igual que «Reproducir». Si ya viste todo o no ha salido, lo dice.
74. **IA: «el 10 de la temporada 2 de X»** (`temporada`): la temporada sale de tu biblioteca, y las partes se resuelven con el mismo `dondeVer` de la ficha. Nunca por parecido de nombre.
75. **La tele no cambia:** `player_ver_anime_tele` sigue con sus argumentos de antes (Mochi Hija y Mochi TV no se tocan); una prueba lo asegura. En el conector, `temporada` fuera de 1..50, con decimales o junto con `serie` se rechaza sin llegar al celular (2 pruebas nuevas, 82 en total).
76. **«Hoy en cines 🎬» en Inicio** (Muvix), con las tarjetas de Guide: la misma cartelera que ya leía el reproductor (`Motor.cartelera`), no una segunda copia. Muestra «Preventa» o «En cines».
77. **«Próximos estrenos» en Inicio**, con la fecha de estreno de cada película.
78. **Sin botón «Actualizar»:** Inicio muestra al instante lo guardado y lo pone al día solo si pasaron 30 minutos (la regla que ya tenía Muvix). Sin internet queda lo guardado; si nunca se leyó, la fila no aparece en vez de quedar vacía.
79. **Tocar una película abre su ficha de siempre** (horarios, salas, QR) en el reproductor, con `cine_clave`: solo una clave de la cartelera ya guardada, nada se descarga ni se abre con ella. Si ya no está, lo dice.
80. **Atrás desde esa ficha vuelve a Inicio**, no a la portada vieja (regla 4: Atrás deshace solo el último paso). Si había un video sonando en el reproductor, se comporta como antes.
81. `Muvix.guardada()` lee la cartelera guardada sin red, para que Inicio no espere a muvix.cl.
82. **El aviso de capítulo nuevo sale cuando ya se puede ver en AnimeAV1** (regla de Nacho), no a la hora de Japón. Se ubica por número de MyAnimeList, igual que «Reproducir».
83. **Si todavía no llega, espera y vuelve a mirar**: cada 30 min las primeras 6 horas y cada 3 horas hasta 48 horas (`domain/Espera`, 7 pruebas). La revisión se programa a esa hora, no solo cada hora.
84. **«Ver ahora» en el aviso**: abre ese capítulo directo en el reproductor. Tocar el aviso sigue abriendo la ficha.
85. **Si a las 48 horas no llegó, lo dice una vez** y lleva a la ficha, donde están los demás servicios.
86. **No avisa lo que ya viste** (si lo marcaste mientras esperaba) **ni lo que dejaste de seguir.**
87. **Si la serie no se puede ubicar en AnimeAV1** (falta su número de MyAnimeList), queda el aviso de siempre a la hora de Japón.
88. La lista de espera se guarda en un solo lugar (`Prefs.esperaAv1`, máximo 60, los más viejos salen primero) y solo la escribe Avisos. DuenosTest sube Store.kt de 24 a 25 escrituras, a propósito.
89. `AnimeAv1` distingue «la serie está pero el capítulo todavía no» (`Todavia`) de «no se pudo saber». En el reproductor el mensaje es el mismo de antes.
90. **Arreglo grave (representante): «Seguir viendo» de Inicio usaba otra regla que la portada** y, al terminar un capítulo, mostraba uno viejo a medias o hacía desaparecer la serie. Ahora usa la misma (`FuenteWeb.porSerie`: lo último de cada serie) y recién después filtra: al terminar el 8 aparece el 9 con «Capítulo siguiente» (`Motor.paraSeguir`, 3 pruebas en `SeguirTest`).
91. **Títulos de «Seguir viendo»** con el nombre normal (`FuenteWeb.titulo`), no con el filtro de la IA, que cambiaba a «Sin título» los que tenían `&`, `?` o palabras largas.
92. **Atrás vuelve a Mochi Play desde lo que abre**: «Seguir viendo», películas, «Reproducir» de la ficha y «Ver ahora» de un aviso llevan `desde_inicio`. Al salir del video (Atrás, fin del video o en la tele) o de la ficha de cine, se abre Inicio a propósito, aunque el reproductor la hubiera cerrado (es `singleTask`). Lo que llega de afuera (Mochi Hija, enlaces) sigue igual que en la 5.7.
93. **La ficha de cine ya no queda «pegada» a Inicio**: cerrarla por otro camino borra a dónde volver (`CineScreen.hide`). Y busca la película en la cartelera compartida más nueva, no en la que tenía la pantalla al abrirse.
94. **Recap en «tú» y sin género**: «Eres de mañana / tarde / noche / madrugada».
95. **La IA avisa si pide doblado y el capítulo no lo trae** también al ubicar por la biblioteca, sin cambiar la preferencia (igual que antes ya hacía con un nombre).
96. **Una sola regla de «todavía no sale»**: «el capítulo que toca» usa `Marcar.noSale`, la misma de marcar; ya no ofrece el 1 de algo sin estrenar (prueba nueva).
97. **Si ves dos temporadas a la vez, la IA pregunta cuál** en vez de tomar la más reciente, y las películas en «Viendo» no cuentan como temporada (2 pruebas). Corrige lo que decía el 66.
98. **La cartelera de Inicio se pone al día también al volver a la app**, no solo al abrirla (Muvix sigue respetando sus 30 minutos).
99. **Explorar encuentra también tus canales** («Canales 📺»): buscar «tvn» muestra TVN, TVN 3 y TVN 24 Horas de tus listas, favoritos primero. Es la misma búsqueda de la IA (`PuenteProvider.canales`), no una segunda, y no usa internet.
100. **Tocar un canal lo pone en el reproductor** por su id (el camino de la IA y de «Seguir viendo»); Atrás vuelve a Explorar.
101. El buscador dice «Buscar anime o canales», y «Sin resultados» solo sale si no hay nada en ninguna parte. Los estrenos de la temporada se muestran solo sin escribir, como antes.
102. **Avisos que no se pierden**: lo que va a salir se anota con su hora (`Espera.anotar`); si abrir la ficha cambia antes el «próximo capítulo» al siguiente, el que salió igual se revisa y se avisa. La lista se guarda antes de usar la red (2 pruebas).
103. **Una revisión de avisos a la vez** (`Mutex`): la de cada hora y la programada ya no se pisan la lista ni avisan dos veces.
104. **«No llegó» solo si de verdad no llegó**: si no se pudo comprobar (sin red, sitio caído), a las 48 h dice «No pude comprobar si está en AnimeAV1» (prueba nueva).
105. **«Ver ahora» quita el aviso** al abrir el capítulo (los botones no lo quitaban solos).
106. **En ventana flotante, terminar un video no abre Mochi Play encima** de lo que estás usando: solo se cierra la ventana.
107. **Desde el navegador de Mochi o un video de redes**, abiertos desde algo de Inicio, al volver se llega a Inicio y no a la portada vieja.
108. **«El capítulo que toca» no se adelanta** más allá del próximo anunciado aunque su hora ya haya pasado (vuelve la prueba).
109. **La IA entiende series que son solo una película u OVA**: si no hay temporadas y hay una sola, es esa (prueba).
110. **«Seguir viendo» nunca queda sin nombre**: si el video no es de un sitio conocido y no trae título, usa el sitio del enlace.
111. **Arreglo grave visto en la TCL: en Inicio, ↓ desde la barra de arriba no bajaba** cuando la biblioteca está vacía (no hay carrusel que reciba el foco). El foco quedaba pegado en las pestañas y no se podía llegar a «Ir a Explorar», «Seguir viendo» ni la cartelera con el control. Ahora baja a lo primero que haya en pantalla.
112. **En la tele, el aviso de capítulo nuevo aparece arriba en Inicio** («🎉 ¡Ya puedes ver el ep. 9 de Frieren!»), porque Android TV casi no muestra notificaciones. Antes la tele lo daba por avisado sin que se viera.
113. **«Ver ahora» en ese aviso** abre el capítulo en el reproductor (Atrás vuelve a Inicio); si no se pudo ubicar en AnimeAV1, dice «Ver ficha». «Listo» lo quita. Con el control, ↓ desde la barra cae en «Ver ahora».
114. **El aviso se va solo** si ya viste ese capítulo, si dejaste de seguir la serie o a los 7 días. Máximo 8, sin repetir el mismo capítulo (`domain/AvisoEnApp`, 5 pruebas). Solo enlaces de AnimeAV1.
115. Quitarlo en Inicio también quita su notificación, si la hubo. La lista tiene un solo dueño (Avisos, `Prefs.avisosEnApp`); DuenosTest sube Store.kt a 26 escrituras, a propósito.
116. **Pegar un enlace en Explorar ofrece abrirlo**: si lo escrito tiene un enlace (http, https, rtsp o ftp, lo mismo que aceptaba «Abrir enlace»; también listas .m3u), arriba sale «Abrir este enlace» con el nombre del sitio, y no se busca en AniList ni en los canales. Abre por el mismo camino que «compartir» (`Motor.abrirEnlace`, intent VIEW), así que pasa por las mismas revisiones (`Enlace.limpiar`, `allowedLink`). Atrás vuelve a la app.
117. **Lo pegado nunca trae cabeceras ocultas** («enlace|Cabecera=…»): `Motor.enlaceEn` las corta aunque la llamada venga de la propia app, que es de confianza.
118. **Se van «Abrir enlace» y «Pegar y ver»** de la portada vieja, y «Abrir un enlace» de sus Ajustes (decisión de Nacho: repiten el buscador). Compartir desde otra app sigue igual.
119. **Se van los tres «Pegar del portapapeles»** (ventana de enlace, «+ pegar» de la lista de capítulos). En el celular se pega manteniendo apretado el campo; la tele no tiene portapapeles. La app ya no lee el portapapeles en ninguna parte.
120. **Se va «Actualizar» del calendario**: la semana se vuelve a pedir sola si tiene más de una hora. «Reintentar» sigue cuando falla.
121. **Se va «Actualizar» de la portada vieja** (sección «Más» y fila de cartelera): la cartelera se pide sola al abrir y cada 10 minutos. Si Muvix falló, sale «Reintentar»; si está cargando, ya no hay botón.
122. **Se va el segundo botón «Canales» del reproductor**, que estaba siempre oculto (código muerto): con un canal puesto, el primer botón ya dice «Canales».
123. **Se va «Buscar» dentro de cada lista IPTV**: el buscador de Explorar encuentra canales en todas tus listas a la vez.
124. **Un solo lugar para borrar la caché de videos: Ajustes › Respaldo › «Liberar espacio»**. La tarjeta Espacio ahora cuenta también los videos guardados («Imágenes · caché · videos») y el botón los borra junto con lo demás (`Motor.cacheVideos` / `Motor.borrarCacheVideos`). Lo liberado se mide después de borrar, no se adivina.
125. **Se van los otros tres «Borrar caché»**: el de la portada vieja (y con él la fila «Abrir», que quedó vacía), el de sus Ajustes y «Borrar caché ahora» del menú «Caché y descarga» del video. Ese menú sigue mostrando cuánto ocupa, el tope y «Conservar lo descargado».
126. **Nuevo grupo Ajustes › IA (solo en el celular)** con el interruptor «Permitir que la IA controle esta app». Era el único control y vivía solo en los ajustes viejos del reproductor; ahí se quita, así hay un solo interruptor. En la tele no aparece, porque Mochi Puente llega a la tele por Mochi Hija y Mochi TV.
127. **El interruptor muestra lo guardado de verdad**: se guarda con `commit()` y se vuelve a leer del dueño (`ProveedorIA`, por `Motor.ponerIa`) antes de mostrarlo. Si la IA pide algo con el permiso apagado, la respuesta ahora dice «Mochi Play › Ajustes › IA» (y el LEEME, Mochi Puente y el conector también).
128. **El monitor de FPS y cortes tiene un solo lugar en el reproductor: Más › Información**. «Información» ahora es un panel chico con «Datos del video» y «Monitor de FPS y cortes»; en «Más» queda una sola fila en vez de dos. Lo que muestra se lee del dueño (`Preferencias.monitor`), y si no se pudo guardar lo dice.
129. **Se va el monitor de los ajustes viejos del reproductor y de los ajustes de Películas y series** (eran 2 de los 5 controles). En los reproductores web (otro proceso) sigue en su menú, ya guardado por la misma puerta; su diseño se ordena en la etapa 4.
130. El navegador de Mochi lo llamaba «Monitor de cortes»: ahora se llama igual en todas partes, «Monitor de FPS y cortes» (regla 5).
131. **Explorar sin escribir, como pide el plan**: «Te puede gustar 💫» (a partir de las 3 últimas series que tocaste, «Porque viste X»), estrenos de la temporada y **«Tus canales ⭐»** (tus favoritos de todas las listas, un toque los pone). Antes, sin escribir, salía tu catálogo entero.
132. **«Te puede gustar» ya no muestra lo que ya tienes**: se quitan las series que están en tu catálogo (antes solo se evitaban repetidas). Así es «¿qué más hay?» de verdad.
133. **«Tu catálogo» sale de Explorar**: eso es Biblioteca («¿qué es mío?»). Buscando, sigue apareciendo «En tu catálogo» con lo que coincide.
134. **Inicio queda con «¿qué veo ahora?»**: las filas «Porque viste» pasaron a Explorar (mismo componente `RecCard`, mismo camino para abrir), así no hay dos lugares con sugerencias.
135. `Motor.canalesFavoritos`: la misma lectura que la búsqueda de canales y que la IA (`PuenteProvider.canales` con búsqueda vacía = favoritos), sin red y hasta 20.
136. **Calendario › Semana: «Cine 🎬» es un tipo más del filtro** («Todo el anime · Solo mi lista · Cine»), como pide el plan. Muestra los próximos estrenos de Muvix en el día de su estreno, con la misma tarjeta de Inicio, y los números de cada día cuentan estrenos. Tocar abre la ficha con horarios.
137. **La fecha de estreno se entiende**: `Muvix.dia` lee «jueves, 03 de diciembre de 2026» (y sin año, el más cercano). Lo que no entiende no va al calendario, en vez de caer en un día equivocado (`MuvixDiaTest`, 4 pruebas, también para los enlaces pegados del 116–117).
138. En el filtro Cine, un día sin estrenos lo dice y recuerda que la cartelera de hoy está en Inicio (no se repite en dos lugares).
139. **El permiso de la IA lo escribe solo su dueño** (`ProveedorIA.poner`); Ajustes › IA llega por `Motor.ponerIa`. DuenosTest lo vigila: PlayerActivity baja de 17 a 16 escrituras y ProveedorIA queda con 1. (La revisión lo atajó: Motor había quedado escribiendo por su cuenta.)
140. **Biblioteca con filtro «🌸 Anime · 📺 Canales · 🎞 Videos»**, como pide el plan («¿qué es mío?»). Anime queda igual que antes, con el Recap.
141. **Biblioteca › Canales**: tus listas IPTV (nombre y cuántos canales), «★ Favoritos» de todas las listas y tus canales favoritos para tocarlos directo. Una lista se abre en el navegador de canales de siempre (`Motor.abrirLista`, id opaco: la dirección de la lista nunca sale del reproductor, porque puede traer usuario y clave).
142. **Biblioteca › Videos**: tu historial de videos, lo último primero y sin repetir, con «Vas en 12:40 de 24:00», «Visto ✓» o «Sin empezar». Tocar sigue donde quedaste por el mismo camino que «Seguir viendo» (`Motor.historial` + `abrirReciente`). Solo lee: no cambia el historial.
143. Canales y Videos se vuelven a leer al volver a la app (por ejemplo, al salir de un canal), igual que «Seguir viendo» en Inicio.
144. **Atrás desde una lista abierta en Biblioteca vuelve a Mochi Play**, no a la portada vieja (`closeBrowser` usa `irAInicio`, como el video). Si pones un canal desde la lista, Atrás vuelve primero a la lista y después a Biblioteca: deshace un paso, nunca más (regla 4).
145. El reproductor solo abre listas por id si se lo pide la propia app (`trustedCaller`), y si la lista ya no existe lo dice («Ya no encuentro esa lista») en vez de quedar en blanco.
146. La tarjeta provisional «Reproductor» queda arriba en las tres secciones y dice para qué sirve hoy: agregar listas IPTV, películas y series (lo que todavía no se mudó).
147. **Corrección del representante: Calendario › Cine ya no dice «ningún estreno» mientras carga.** Muestra «Buscando los estrenos…», después lo guardado al instante y luego lo puesto al día. Si no hay nada (sin internet y nunca leído), lo dice y ofrece «Reintentar».
148. **Biblioteca › Anime gana «🗂 Sin estado»**: lo que está en tu catálogo sin seguimiento, por nombre. Antes se recorría en Explorar sin escribir; al sacar «Tu catálogo» de Explorar (133) se había quedado sin lugar (hallazgo del representante).
149. **Atrás desde una lista abierta en Biblioteca vuelve a Biblioteca aunque haya un video pausado debajo** (antes volvía al video). Cumple de verdad lo prometido en el 144.
150. **Contar los canales de cada lista no la lee entera**: se usa el número que la lista guardó al bajarse. En la TCL eso evita cargar miles de canales solo para mostrar un número.
151. **Explorar no lee tus listas si no tienes favoritos** (`PuenteProvider.canales` sin búsqueda y sin favoritos responde vacío al tiro; el resultado es el mismo de antes, solo sin trabajo de más).
152. **Pegar «www.algo.cl/video» también ofrece abrirlo**, como lo aceptaba «Abrir enlace» (se abre con https). Prueba nueva en `MuvixDiaTest`.
153. **Si un enlace pegado era una lista .m3u que no se pudo bajar**, el aviso sale y Atrás te deja en Mochi Play, no en la portada vieja.
154. LEEME: ya no dice que «Abrir enlace» y «Pegar y ver» están en Videos.
155–161. *(Deshechos antes de compilar.)* La unión de avisos («Avisarme» = «Viendo», migración de los avisos viejos y `player_avisarme` por el mismo camino) se probó y el representante la rechazó: podía dejar en conflicto el respaldo de Guide al importarlo, apagar los avisos si no se abre el ícono tras actualizar, y quitaba silenciar los avisos de una serie sin sacarla de «Viendo» (función que no está en ninguna tabla). Queda como decisión para Nacho; el «Avisarme» de la 5.7 sigue igual. Ver DECISIONES-NOCHE, ronda 4.
162. **En el video, Atrás en un submenú de «Más» vuelve a «Más»** (Información, Calidad, Caché y descarga, Temporizador, Imagen, Lista, Airi…) en vez de cerrar todo. Atrás en «Más» lo cierra. Deshace un paso, nunca más (regla 4; hallazgo del representante). Los paneles que se abren directo desde la barra (Idioma, Velocidad, Opening) se cierran como antes.
163. **Corrección del representante: Biblioteca › lista › canal › «Canales» › Atrás vuelve al canal**, no cierra el reproductor (al poner un canal se olvida que la lista vino de Biblioteca).
164. Corrección del 162: si los controles se esconden con un submenú abierto, el próximo panel (Idioma, Velocidad) ya no cree que vino de «Más».
165. **Dentro de la app se llama Mochi Play en todas partes (regla 5)**:
   - la marca de la portada vieja;
   - el ajuste «Páginas web · video en Mochi Play»;
   - las respuestas de la IA del celular («No hay nada puesto en Mochi Play», «Mochi Play está atrás…»).
   El contrato con Mochi Hija y Mochi TV (`PuenteProvider`) no se toca; ellas siguen diciendo «Mochi Player», como dice el plan.
166. **Pegar «www.algo» abre con `http`**, igual que «Abrir enlace» (los servidores de la casa no siempre tienen https; hallazgo del representante). La prueba se ajustó.
167. **Calendario › Cine: «Reintentar» muestra «Buscando…» mientras trabaja**, en vez de quedar quieto.
168. **Biblioteca › «Sin estado» no muestra los botones de orden**: ahí siempre va por nombre y no harían nada (regla 3: un control solo aparece si sirve).
169. «Sin estado» vacío explica qué aparece ahí («Lo que abras en Explorar sin ponerle estado»), en vez del texto de los estados.
170. **Explorar con un enlace escrito ya no ofrece «Agrégalo a mano»**: con un enlace no se busca anime, así que ese botón no hacía nada útil (regla 3). Visto en la b124 en el teléfono.
171. **El subtítulo del Calendario dice «Hora de Chile · anime y estrenos de cine»**, porque el filtro ahora también tiene «Cine 🎬». Visto en la b124.

## Etapa 1 del plan nuevo: anime completo

Nacho rechazó la b124: «no dos aplicaciones diferentes, no una aplicación dentro de otra». Desde aquí cada pantalla vieja se
rehace y se borra en la misma etapa.

172. **▶ en cada capítulo de la ficha**, con imagen, número, nombre, duración y por dónde vas. En la tele, OK reproduce y → llega al ✓.
173. Un capítulo que no se puede ver no lleva ▶ y dice por qué (fecha de estreno, todavía no llega a AnimeAV1, no se sabe dónde está).
174. Las películas de anime tienen su botón «Reproducir».
175. La duración viene de TMDB y se guarda (base versión 10). Si ninguna fuente la da, no se muestra.
176. **El reproductor usa los colores, el vidrio y el foco de Mochi Guide** (`Ui.java` toma los valores de `Theme.kt`): barra, paneles, ventanas, controles del celular y reproductores web. Una sombra suave detrás del panel mantiene legible el texto en escenas claras.
177. **Panel «Capítulos» nuevo (`PanelCapitulos`)**: imagen, número, nombre, duración, «visto», «vas en…» y «viendo ahora», con selector de temporada. Se abre en el capítulo actual y el video sigue.
178. El panel y la ficha leen lo mismo (`Capitulos`) y dicen los motivos con las mismas palabras (`SePuedeVer.motivo`).
179. Series largas: 60 capítulos a la vez, con «Ver los anteriores», «Ver los que siguen» e «Ir al capítulo…». Las imágenes se piden al acercarse.
180. Los especiales que AnimeAV1 publica y el catálogo no numera (6.5) también aparecen en el panel.
181. Series que no están en el catálogo: el panel muestra lo de AnimeAV1, con sus otras temporadas y los nombres de MyAnimeList si los hay.
182. **Encabezado del video**: serie arriba; temporada, número y nombre abajo. Igual en tele y celular.
183. **Barra igual en los dos: Capítulos · Idioma · Velocidad · Imagen · Más.** «Opening» pasa a Más y «Imagen» sale de Más.
184. El reproductor web de respaldo no cargaba la letra ni la escala del diseño: corregido.
185. **Se borra `AnimeScreen`.** Una serie de AnimeAV1 abre su ficha de siempre si está en el catálogo (por número de MyAnimeList) y, si no, `FichaAv1`, con las mismas filas de capítulo.
186. **Una sola pila de pantallas (`Destinos`)**: Atrás es igual en todas partes, de ficha en ficha vuelve a la anterior, y cada sección conserva su posición. En la tele el foco vuelve a la tarjeta que se tocó.
187. Pruebas nuevas: `UnaSolaAppTest`, `FichaAv1Test`, `PanelCapitulosTest`, y casos en `SePuedeVerTest`.
188. **Capítulos en la tele usa todo el alto**: con la barra a la vista cabían menos de dos filas. La barra queda debajo, sin verse ni recibir el foco.
189. Series de cientos de capítulos: lo visto y lo reciente se leen una vez por lista, no una vez por capítulo.
190. Si al partir no hubo red, el panel Capítulos vuelve a intentar al abrirlo; si falla otra temporada, queda la que estaba.
191. En privado, el capítulo siguiente y los elegidos en el panel también quedan fuera del historial.
192. Al volver de otra temporada en la ficha de AnimeAV1, la lista aparece completa y en su lugar.
193. Airi sigue aprendiendo si una serie está en emisión también cuando está en tu catálogo.
194. El panel Capítulos se abre en el capítulo que se ve: si los nombres llegaban antes del primer dibujo, quedaba en el 1.
195. Celular: «Reproducir ep. N» ocupa su propio renglón en la ficha (compartido con TMPlayer y Producción se cortaba en «Repr»).
196. Filas de capítulo más compactas: «visto» no se repite (lo dice el ✓) y sin nombre se muestra el número, no «Título por confirmar».
197. Ficha simple de AnimeAV1: fondo nítido, fundido con la app y que se va al deslizar; antes quedaba pixelado detrás de los capítulos.
198. Sombra bajo el título del video y hasta dos renglones de detalle: se lee sobre subtítulos, escenas claras y en vertical.
199. En el panel, el capítulo actual muestra «viendo ahora» completo.
200. **Explorar busca también películas y series**: un solo cuadro («Buscar anime, películas, series o canales») y grupos separados: En tu catálogo · Anime · Películas y series · Canales.
201. El anime japonés no se repite en «Películas y series»; solo aparece ahí si AniList no lo encontró o si se buscó por ID.
202. **`FichaTitulo`**: una película o serie abre una ficha de Mochi Play (fondo, carátula, datos, sinopsis), con temporadas y las mismas filas de capítulo que el anime. No salta a la pantalla vieja.
203. **«Fuente: automática» vive en la ficha**: servidor de BingeAPI y subtítulos en español, guardados para la próxima vez. En el anime no aparece.
204. Un grupo largo muestra los primeros y «Ver los N»: muchos resultados de anime no esconden las películas.
205. El botón grande de una serie ofrece el capítulo que abriste por última vez o, si lo marcaste visto, el que sigue; al terminar una temporada la ficha abre en la siguiente.
206. Lo que todavía no se estrena dice la fecha en vez de ofrecer ▶.
207. Al volver de una ficha a Explorar, los resultados siguen ahí: antes se buscaban de nuevo.
208. Si falla AniList, ya no quedan a la vista los resultados de la búsqueda anterior.
209. **`Reproducir`**: único dueño de fuente, servidor, subtítulos y último capítulo, y único camino para abrir un título. La búsqueda vieja lo usa mientras exista.
210. El último capítulo de cada serie ya no se borra entero al pasar de 200 series: sale una.
211. «1917» u «86» se buscan como nombre; por ID, con «tt0903747» o «tmdb 1396».
212. Pruebas nuevas: `ReproducirTest`, `FichaTituloTest` y `laFuenteSoloPorReproducir`.

## Explorar completo y fuentes verificadas

213. **Se borra la búsqueda vieja de películas y series** (`CatalogScreen`, unas 1.000 líneas), con el visto bueno de Nacho. `UnaSolaAppTest` impide que vuelva. Lo que tenía y dónde quedó: `BOTONES.md`.
214. «Buscar» de la portada vieja y del menú Más (tele) abren Explorar. Sus tendencias abren la ficha de Mochi Play.
215. **Sin «Ver los N»**: la búsqueda carga completa. Las películas y series siguen llegando a medida que bajas, sin repetirse.
216. Si falla una tanda, lo ya encontrado queda y se puede reintentar.
217. AniList entrega hasta 50 resultados por búsqueda (antes 25).
218. Orden de los grupos: En tu catálogo · Anime · Canales · Películas y series. Las películas van al final porque son las que siguen creciendo.
219. **Explorar en cuadrícula de 3 × 3, de 2 × 2 o en lista** (Ajustes › Personalización). Parte en 3 × 3. En la tele: grandes, pequeñas o lista.
220. Se quita «¿No está en AniList? Agrégalo a mano», pedido de Nacho. Queda el texto de AniList y TMDB.
221. **Fuentes y claves dice la verdad**: el verde sale de una prueba recién hecha. Antes era un texto fijo: Jikan estaba caído y decía «Activa».
222. Más compacto: una línea por fuente y, al tocarla, su nota y sus controles. Sin «Incluida ✨».
223. Se agregan AnimeAV1 (abre un capítulo reciente y revisa que traiga video), BingeAPI, Deezer y Muvix. Con BingeAPI y Muvix solo se revisa que el sitio responda.
224. Si Jikan vuelve, la revisión levanta su pausa y las fichas lo usan al tiro.
225. «Videos de páginas web» (reproductor o navegador) pasa a Fuentes y claves; lo guarda `Preferencias`.
226. El anime siempre se busca primero en AnimeAV1: la elección guardada de antes ya no se puede cambiar en ninguna parte, así que no manda.
227. Se borra la lista de proveedores con sus capacidades, que ya nadie usaba.
228. Pruebas nuevas: tandas sin repetir, columnas de Explorar, motivos cortos sin claves y valores de «Videos de páginas web».
229. Una búsqueda pedida desde otra pantalla parte arriba, no donde había quedado la lista anterior.
230. Dos toques casi juntos en Explorar ya no abren dos fichas, una encima de la otra.
231. Filas de Fuentes y claves más bajas: caben más en la pantalla.

## En vivo y videos

232. **«En vivo y videos»**: canales y videos en una sola pantalla de Mochi Play, con un solo botón en Biblioteca. Dos pestañas: Canales y Videos.
233. Biblioteca vuelve a ser solo tu anime: se van los filtros «Canales» y «Videos». La tarjeta «Reproductor» queda solo para la cartelera y sus ajustes.
234. **Canales**: favoritos y recientes con su logo, tus listas con cuántos canales tienen señal, y tus grupos.
235. **Una lista** se abre en Mochi Play y no en el navegador viejo: canales en cuadrícula, buscador, grupos, favoritos y «Ver sin señal».
236. Mantener apretado un canal (OK en la tele): favorito, ponerlo en un grupo, crear uno con él o ponerlo primero.
237. ⋮ de cada lista: revisar la señal, actualizarla, cambiarle el nombre o borrarla (pregunta antes).
238. **Añadir lista** desde la misma pantalla, con nombre opcional. Si el enlace falla, dice el motivo ahí mismo.
239. Si una actualización falla, la lista de antes queda entera: se baja a un archivo aparte.
240. Canal siguiente y anterior recorren lo que tenías a la vista: el grupo, la búsqueda, tus favoritos. Atrás vuelve al mismo lugar.
241. La señal se sigue revisando sola una vez al día. Mientras revisa, vale el resultado anterior; antes se veían todos.
242. **Videos**: «Seguir viendo» solo trae lo que quedó a medias; lo demás va en Historial. Antes eran los primeros seis, terminados o no.
243. ⋮ de cada video: ver desde el principio, averiguar qué anime es, ponerle nombre y quitarlo.
244. El nombre que le pones a un video se ve también en «Seguir viendo» de Inicio; antes solo en la portada vieja.
245. «Tu lista de capítulos» también está en Videos.
246. Una lista abierta por enlace o compartida queda guardada y se abre en Mochi Play.
247. En el video, «Canales» de la tele abre el panel al costado, con el video andando; «Ver la lista completa» lleva a Mochi Play.
248. El panel «Canales» muestra tus favoritos aunque el canal se haya abierto desde fuera de la portada.
249. **`Canales`** e **`Historial`**: únicos dueños de listas, favoritos, grupos, vistos, señal, historial y nombres. El reproductor, las pantallas y la IA usan los mismos.
250. Las listas se leen una vez para toda la app, no una por pantalla. Si falta memoria, se sueltan solas.
251. Las pantallas nunca reciben la dirección de una lista o de un canal, y los errores no la muestran.
252. Pruebas nuevas: `CanalesTest`, `EnVivoTest`, `canalesEHistorialSoloPorSusDuenos` y `lasListasNoSeAbrenEnElReproductor`.

## Diseño nuevo, inspirado en Mochy Music

253. **Letra Quicksand**, la redondeada de su Mochy Music, en la app y en el reproductor. Material separaba las letras: eso era lo que más la hacía ver antigua.
254. **Fondo negro con un poco del color de la portada arriba**, que baja de a poco. Antes eran tres capas en toda la pantalla y quedaba café.
255. **El color de la portada se limpia al dibujarlo**: oscuro, sin saturar de más, y los cafés, oliva y anaranjados corridos al rosado. El guardado no cambia, y un tono elegido a mano conserva el suyo.
256. Al bajar por la pantalla el color se apaga; al llegar arriba vuelve.
257. **Seis tamaños de letra** en vez de 19, **cuatro formas** en vez de más de 15 y una sola lista de colores.
258. Tarjetas y botones grises lisos, sin bordes finos.
259. **Un botón blanco** (el principal) por pantalla. Lo elegido va en gris claro, igual en filtros, días, pestañas y opciones.
260. **Íconos dibujados** en botones, menús, filtros y títulos. Los emojis quedan en el saludo, Tu Recap y los avisos de Android.
261. **Hojas que suben desde abajo** en vez de 14 ventanas del sistema. En la tele van centradas y el foco no se escapa.
262. Una hoja donde se escribe no se cierra al tocar afuera ni al arrastrarla: no se pierde lo escrito.
263. El mismo menú para ⋮ y para mantener apretado, con lo que borra al final y en rojo suave.
264. **«Quitar de la biblioteca» y «Quitar del historial» ahora preguntan**, como todo lo que borra.
265. **Barra de abajo** con ícono y nombre, y una píldora que se desliza. Nada se lee detrás de ella.
266. **Biblioteca más corta**: dos tarjetas con número y portadas inclinadas, una fila de estados y el orden en un solo botón.
267. Avisos cortos propios, arriba, también con una hoja abierta. Si encima hay un video u otra app, avisa Android.
268. Siluetas mientras cargan canales, videos y calendario.
269. El saludo de Inicio se lee sobre cualquier portada.
270. «Quitar animaciones» de Android se respeta igual que el ajuste de la app.
271. Una vibración corta al elegir, si la vibración al tocar está activa en Android.
272. Las filas que se deslizan llegan hasta el borde de la pantalla.
273. Un nombre largo en la ficha de película se achica en vez de cortarse.
274. Prueba nueva `DisenoTest`: si una pantalla inventa un color, un tamaño, una ventana o un emoji en un control, no compila.
275. Campos de texto grises y redondeados, los mismos en toda la app.
276. «Seguir viendo» de Inicio muestra la foto de dónde quedaste cuando el video no tiene portada, igual que en Videos.
277. Corregido un cierre al abrir «Tu opinión» y al editar una ficha (de este mismo cambio, no llegó a entregarse), con su prueba.
278. El aviso «Copié el título: toca Pegar» se ve encima de TMPlayer o del servicio que se abre.
279. Un solo deslizador en toda la app: línea fina y bolita redonda.
280. Tu Recap elige el período igual que el resto de la app.
281. Los subtítulos del video suben mientras se ven los controles (los que vienen grabados en la imagen no se pueden mover).
282. Los paneles del reproductor son un poco más opacos: el texto se lee sobre cualquier escena.

## Cine, «Deshacer» y lo viejo de IPTV y Videos afuera

283. **Se borró el navegador de canales viejo y las pestañas IPTV y Videos de «Reproductor»**, con el sí de Nacho: unas 800 líneas menos. Todo eso vive en «En vivo y videos».
284. También se fue el «Seguir viendo» de esa portada: es el de Inicio y el de Videos.
285. La señal de los canales la revisa solo «En vivo y videos»; la portada ya no la revisaba por su lado.
286. **Ficha de cine propia**, igual a las demás: fondo, carátula, datos, venta, tráiler, sinopsis, dirección y reparto. Se abre desde Inicio y Calendario, y Atrás vuelve al mismo lugar.
287. Días como filtros, con cuántas funciones tiene cada uno, y una tarjeta por sala con sus horarios.
288. Al tocar un horario, en el celular se abre la boletería de Muvix con un toque; el código QR sirve para otro teléfono. En la tele, el QR.
289. Las funciones que ya pasaron dejan de ofrecerse al volver a la app. Si se corta la red, los horarios ya leídos no se borran.
290. **`Cine`**: único dueño de los horarios, las salas y la venta. La pantalla vieja usa el mismo mientras exista.
291. Solo se compra en la boletería de Muvix y solo se abre un tráiler de YouTube: cualquier otra dirección se ignora.
292. **«Deshacer»** en el aviso al marcar o desmarcar un capítulo, cambiar el estado y quitar de la biblioteca. Dura 6 segundos y no pisa un cambio posterior.
293. Pruebas nuevas: `CineTest`, y `UnaSolaAppTest` impide que vuelvan el navegador viejo y el salto a la ficha de cine vieja.

## Ajustes, comparados con los de su Mochy Music

294. **Portada de Ajustes en tarjetas de a dos**, agrupadas en «Apariencia», «Uso» y «Datos y conexiones». Cada una lleva su ícono, su nombre y una forma de la app en la esquina, con un tono apagado. Antes eran seis filas largas con íconos rosados.
295. Al buscar, los resultados salen en una lista con el detalle de cada uno.
296. Las páginas usan bloques grises con filas parejas: nombre, detalle y su interruptor, valor o flecha. Se fueron las tarjetas de 200 de alto con letra gigante.
297. «Botones de la ficha»: los servicios son una lista, no ocho tarjetas.
298. Las vistas previas quedaron solo donde ayudan a elegir: color, desenfoque y animaciones. La del color usa el mismo color limpio que el fondo de verdad.
299. **En la tele, cada interruptor es un solo lugar.** Antes la fila y el interruptor se enfocaban por separado. TalkBack lee la fila entera como un interruptor.
300. Los tonos fijos se tocan sin apuntar (48 de ancho) y se dice cuál está elegido.
301. El respaldo muestra el estado de la copia en la misma fila del interruptor, y «Espacio» separa portadas, caché y videos.
302. La versión quedó en una línea al final. Ninguna opción se quitó.
303. Al volver de una ficha, Inicio queda exactamente donde estaba: las filas de «Seguir viendo» y de cine ya no llegan tarde.
304. En la ficha de cine, el género lleva su tilde y la edad se lee «+14».
305. Los textos que se tocan ya no pierden la punta de la primera letra: la esquina redonda del toque queda por fuera. Pasaba en Ajustes, en la sinopsis y en tu opinión.
306. Un teléfono acostado también compra con un toque en Muvix (antes la hoja lo tomaba por una tele).
307. Ficha de cine en la tele: el foco parte siempre en algo visible.
308. «Capítulos» en el menú de un video que viene de un sitio de anime.
309. En la lista de canales, Atrás borra primero la búsqueda; CH+ y CH− saltan de a tres filas; y al llegar desde el reproductor se ve el canal que sonaba.
310. En la tele, las secciones de Ajustes no cambian de columna al abrir o cerrar un bloque.
311. Al bajar por una ficha de cine, de película o de serie, la hora ya no queda encima del texto: hay un velo con Volver y el nombre, como en la de anime.
312. Avisos bloqueados por Android: un botón abre el lugar exacto para activarlos, y al volver la pantalla se entera sola.
313. En cine, una fecha de estreno que ya pasó no se muestra.
314. Los puntos de «Tono del fondo» muestran el color que de verdad se usa. En Fuentes, el uso de cada una se lee completo.
315. La ficha de cine vieja usa el mismo filtro de YouTube que la nueva.

## Tono dinámico, capítulos nuevos y tendencias

316. **El tono «Dinámico» se nota.** Al limpiar los colores, casi todas las portadas cálidas quedaban del mismo rosado: el fondo cambiaba, pero al mismo color. Ahora cada portada da un tono claramente distinto de los demás, sin cafés.
317. «Dinámico» sigue donde iba al volver a abrir la app; antes partía siempre del primer color. Con una sola serie en «Viendo», Ajustes explica que hay un solo color.
318. **«Capítulos nuevos · AnimeAV1»** en Inicio: los tres últimos, hacia abajo y con su hora.
319. Al tocarlo se abre una **cronología por día**: a la izquierda, la hora en que cada capítulo apareció en AnimeAV1 (la publica el sitio); dentro, el estreno en Japón según el Calendario. Se puede ver, abrir la ficha o sumar a «Viendo».
320. La unión con tu biblioteca y con el Calendario es siempre por el número de MyAnimeList. Si el sitio no lo dice, no se ofrece agregar.
321. AnimeAV1 solo publica los últimos 20: la app guarda los que ya leyó, hasta dos semanas. **`Novedades`** es su único dueño, y la revisión de avisos también la alimenta.
322. **«Películas en tendencia» y «Series en tendencia»** en Inicio, bajo «Próximos estrenos». Son las listas de la semana de TMDB que tenía la portada anterior; el anime queda fuera porque tiene su propia ficha.
323. Se fue «También estás viendo»: repetía lo de arriba. Todo lo que sigues está en Biblioteca.
324. Pruebas nuevas: `NovedadesTest` y los tonos dinámicos en `DisenoTest`.
325. Las series de AnimeAV1 con nombres larguísimos (más de 120 letras) ya se abren y se pueden sumar a «Viendo». Antes la app las rechazaba.
326. Al volver a una pantalla que dejaste bajada, el color de arriba ya no reaparece sobre el contenido.

## Adiós a la ficha de cine vieja, y Airi en Mochi Play

327. **Se borró la ficha de cine vieja** (`CineScreen`, 405 líneas), con el sí de Nacho (23/12). La portada anterior abre la nueva. `UnaSolaAppTest` impide que vuelva.
328. **Airi vive en Inicio**: cuenta qué capítulo sale hoy, qué te toca, qué hay en el cine y trucos de la app. Tocarla hace que cuente otra cosa. Es una fila más: no flota ni tapa nada.
329. Si terminas una serie, lo celebra al volver a Inicio. Antes solo lo hacía en la portada vieja.
330. **Ajustes › Airi**: normal, callada o sin Airi, y sus once looks más «Según la fecha», probándolos ahí mismo. Es la única entrada: se fueron las dos del reproductor.
331. Callada, acompaña en Inicio y solo habla si la tocas.
332. Un cambio en Ajustes se nota al volver al video, sin reiniciarlo.
333. **`AiriCasa`** es el único dueño de cuánto habla, su look y lo que ya dijo: lo que contó en Inicio no lo repite en el video.
334. Sus consejos ya no nombran lugares que no existen («Inicio › Más»), y da los suyos en la ficha de cine.
335. Con «Reducir animaciones», Airi se queda quieta.
336. Pruebas nuevas: `AiriSabeTest` y `airiTieneUnSoloDueno`.
337. Al volver de una ficha, la cronología de capítulos queda exactamente donde estaba.

## Lo último de Mochi Player

338. **Se borró la portada vieja del reproductor** con el sí de Nacho (23/12): destacado, capítulos, cartelera, tendencias, barra lateral y ajustes. Más de mil líneas menos. También la tarjeta «Reproductor» de Biblioteca.
339. **El reproductor solo reproduce.** Sin video vuelve a Mochi Play, o a la app que mandó el enlace. Hay una sola salida (`irse`); antes eran cuatro, y una mostraba la portada.
340. Si algo no se puede abrir, el motivo se ve aunque la pantalla se cierre.
341. **Ajustes › Avisos** muestra las «Series de AnimeAV1» con «Avisarme». Se apagan ahí mismo, y se pueden volver a prender sin buscarlas.
342. Las carátulas y sinopsis de TMDB para la cartelera se buscan desde Inicio. Solo lo hacía la portada vieja: sin este cambio, las películas nuevas se habrían quedado sin ellas.
343. Airi conoce la serie aunque el video se abra desde una ficha. Antes tenía que pasar por la portada.
344. `HomeFeed` quedó solo con las listas de TMDB.
345. **Limpieza con inventario de dos agentes ECC**: unas 800 líneas que nadie usaba, comprobadas una por una. Se fueron el fondo y las tarjetas de la portada, 17 íconos, el desenfoque viejo, una conversión de portadas que ya no aplica y más de 80 `import`.
346. La revisión de capítulos nuevos se reprograma al abrir la app. Antes, si Android la perdía, no volvía hasta abrir el reproductor.
347. Los horarios del cine se bajan por adelantado desde Inicio: la ficha abre al instante y Airi puede decir qué dan hoy. Solo lo hacía la portada vieja.
348. Al volver de un video, «Seguir viendo» muestra primero lo recién visto. Antes quedaba escondido a la izquierda.
349. **El respaldo devuelve las portadas y los logos.** El ZIP los guardaba, pero no anotaba de qué serie era cada uno y al importar no se leían. Vuelven también los que elegiste a mano, y nunca pisan uno que ya elegiste en ese aparato.
350. Los respaldos nuevos se llaman `mochi-play-…` y la copia de Drive `MochiPlay-copia.json`. Los de antes se siguen pudiendo importar; en un ZIP viejo las portadas automáticas se bajan de nuevo, pero las elegidas a mano no se pueden recuperar.
351. Se borraron siete documentos viejos, con el sí de Nacho: tres de Mochi Guide, las dos bitácoras de la noche, `CATALOGO.md` y `CINE.md`. Siguen en el historial de git.
352. Al compartir un enlace que se abre en el navegador de Mochi, la salida nueva del reproductor no puede cerrarlo recién abierto.
353. El respaldo recuerda qué portada y logo de cada serie elegiste tú, sigue bien si se corta a la mitad y no se cae con un archivo dañado.
354. Con la letra o la pantalla agrandadas, los filtros del Calendario se deslizan y los botones de opciones achican su texto en vez de cortarlo («Esta temporada» en Tu Recap).

## Probado en la TCL (24/12)

355. **En la tele, ← y → se quedan en su fila.** En la última tarjeta de una fila corta, → hacía saltar el foco al menú de arriba y la pantalla se iba con él. Arreglado en Inicio, Explorar, Calendario y «En vivo y videos».
356. **Importar un respaldo en la tele.** La TCL no trae selector de archivos, así que «Importar» no podía abrir nada. Si hay un respaldo copiado en la carpeta de la app, Ajustes › Respaldo lo ofrece con su nombre. Nunca se importa solo.
357. Airi ya no cambia de frase sola al volver a Inicio (dos preguntas casi a la vez se pisaban).
358. El Calendario pasa al día nuevo si lo dejas abierto a medianoche, y con «Cine» ya no muestra la nota sobre los horarios del anime.
359. **En la tele, el control llega a «Ver», «Ficha» y «+ Viendo»** en Capítulos nuevos y en el Calendario. Antes la tarjeta se quedaba con el foco y no se podía entrar a sus botones.

## Airi viva en toda la app

360. **Una sola Airi, en todas las pantallas** (`AiriViva`), diseñada con tres agentes ECC: uno miró cómo debía vivir, otro qué hacía la anterior y otro que no molestara. Se fueron su fila en Inicio y la de la ficha de cine.
361. **En el celular vive parada sobre la barra de abajo.** Camina hasta la sección que eliges, mira dónde tocas y reacciona. Si no la necesitas, se agacha y asoma la cabeza; al deslizar se esconde detrás de la barra. Tocarla hace que te cuente algo.
362. **En la tele pasea por el borde de abajo**, mira lo elegido en 16 direcciones y se aparta si lo tapa. El control nunca pasa por ella, y lo elegido queda siempre más arriba. Se queda en la mitad derecha: a la izquierda están los títulos.
363. **Reacciona:** salta al marcar un capítulo o sumar una serie, celebra al terminarla, busca mientras algo carga, se pone triste si falla o se va el internet y piensa si no hay resultados. A los cuatro minutos sin uso se duerme.
364. **Habla poco:** un globo por minuto y tres cada diez, nunca junto a un aviso, con una hoja abierta, escribiendo o deslizando. Si la tocas, responde siempre.
365. Vuelven los saludos de los días de fiesta y el recuento de videos a medias.
366. Dibuja como mucho seis filas a la vez (unos 7 MB) y suelta todo al salir de la app. Con «Reducir animaciones» no se mueve.
367. **Con lo aprendido en Mochi Home:** sus pasos avanzan lo que caminan (los pies no patinan), gira para celebrar, comenta según el día, te recibe si pasaron varios días y, si la tocas mucho, se pone vergonzosa.
368. Pruebas nuevas: `AiriVivaTest` (nunca se para encima de lo elegido) y cuánto habla, en `AiriSabeTest`.

## Airi en los espacios vacíos, y con más que contar

Pedido de Nacho, con dos capturas marcadas: que no moleste, que use el espacio vacío, que cuente curiosidades e información y que en la tele se pueda conversar con ella. Un agente ECC hizo su personalidad y otro sus ubicaciones.

369. **En la tele se para solo donde no hay nada** (`AiriLugar`, `AiriLee`). Lee textos, imágenes, botones y lo elegido, y busca el mejor hueco, de preferencia a la derecha y sobre el borde de algo. Si no cabe entera asoma medio cuerpo; si tampoco, se esconde. Su globo sigue la misma regla.
370. **Cambia de altura:** camina por el mismo piso, salta si el otro lugar queda cerca y, si queda lejos, se esconde y aparece allá. Si algo se mueve y la pisa, se esconde al tiro. Si su lugar sigue libre, no se mueve.
371. **Botón «Airi» en la barra de la tele**, junto a Ajustes, y tecla MENÚ en cualquier pantalla. Por turnos: lo tuyo, una curiosidad, una adivinanza y otra curiosidad.
372. **60 curiosidades y 20 adivinanzas** (`AiriCuenta`). La respuesta llega sola a los nueve segundos, o antes si la llamas o la tocas. Una curiosidad no vuelve en un mes.
373. **Comenta lo que tienes elegido** en la tele: por qué capítulo vas, si está en Muvix, cuándo se estrena o si es tendencia. En las fichas también en el celular. Si falta un dato, esa frase no se dice.
374. **Conversa más:** en la tele, una pausa de 30 segundos (12 si es sobre lo que elegiste) y hasta ocho globos cada diez minutos; en el celular, 45 segundos y cinco. Sigue callada junto a un aviso, con una hoja abierta, escribiendo o deslizando.
375. **En el celular, más viva sobre su barra:** va a saltitos, estira el cuello para curiosear y al deslizar deja ver el pelo en vez de desaparecer. Está menos rato de pie. En las secciones del centro habla agachada, con el globo ancho sobre la cabeza: al lado quedaba angosto y de cuatro líneas.
376. En la tele lo elegido vuelve a bajar hasta el borde (48 en vez de 100): se ve más contenido, porque ella ya no necesita ese lugar.
377. Revisión del representante: con un video encima ya no lee la pantalla ni conversa, una respuesta que no pediste nunca se pone sobre una portada, una preventa no se anuncia como «en cartelera» y una «Temporada 2» no se confunde con la de otra serie.
378. Pruebas nuevas: `AiriLugarTest` (pantallas reales y 300 al azar) y `AiriCuentaTest`. Reemplazan a `AiriVivaTest`.

## Portada de la tele: el control y las dos imágenes oficiales

Pedido de Nacho: «cuando estás en Inicio y bajas y bajas pasa a otra carátula, y el error de la portada horizontal».

379. **↓ desde la portada baja a la fila de abajo.** Antes se iba al botón «Ficha» de la serie siguiente, que está escondida al lado, y la portada cambiaba sola.
380. **Cada fila recuerda su tarjeta:** la primera vez entras por la primera, y después por donde quedaste. Antes caía en la que estuviera más cerca, casi siempre la tercera.
381. En la última serie de la portada, → ya no se escapa a la barra de arriba (y ← tampoco en la primera).
382. Al volver a la portada, Inicio sube completo: a veces quedaba cortada bajo la barra.
383. **Dos imágenes oficiales, sin mezclarse:** la horizontal de fondo y la vertical a la derecha. La horizontal se dibujaba semitransparente y detrás se veía la vertical difuminada. También en las fichas.
384. **La horizontal ahora es la de TMDB (16:9).** Se elige solo si el nombre coincide y es animación (`Horizontal`, con pruebas); si no, el banner de AniList, y si tampoco hay, la vertical difuminada.
385. La sombra de arriba ya no oscurece la portada vertical.
386. Airi ya no dice «te toca el 1» de una serie que solo se abrió: puede que la hayas visto en otra parte.

## Lo que ves llega solo a tu biblioteca

Pedido de Nacho: una serie a medias no aparecía en «Viendo», aunque sí estaba en el historial.

387. **Al terminar un capítulo se cuenta aunque no siguieras la serie:** queda en «Viendo», con «Deshacer» en «Más». Antes solo se avisaba y no se guardaba nada. Si no estaba en el catálogo, se trae sola (`AlDia`).
388. **Si empezaste la serie en otra parte también cuenta**, y los capítulos del medio que viste en el reproductor no son un salto. Con un salto de verdad se ofrece «Marcar hasta el N» en «Más».
389. **Tu historial entra una vez:** lo ya terminado de cada serie pasa a la biblioteca con la fecha en que lo viste. Lo que dejaste a medias no cuenta, y lo abandonado, en pausa o completado no se toca.
390. Sin internet el capítulo queda anotado y se cuenta al volver a abrir la app. Lo terminado en el navegador de Mochi también cuenta.
391. **Tele: ↑ ya no se salta «Seguir viendo».** La portada pedía el foco cada vez que volvía a aparecer, no solo al abrir Inicio.

## Tus aparatos, sincronizados por el Wi-Fi

Pedido de Nacho: la misma biblioteca en el celular y la tele, sin depender de sus cuentas (así la app se la puede pasar a otra persona).

392. **Ajustes › Dispositivos:** se vinculan una vez y después quedan iguales solos: progreso, estados, notas, favoritos, historial (Tu Recap), vistos de cada sitio y «Seguir viendo». Va directo de un aparato al otro; nada pasa por internet ni por una cuenta.
393. **Vincular sin escribir nada:** los dos muestran el mismo número y se confirma en los dos. También por dirección, si la red no deja que se encuentren.
394. **Gana lo último que cambiaste, dato por dato** (`domain/Sincronia.kt`): poner una nota en la tele no pisa el capítulo que marcaste en el celular. En la primera vez gana el capítulo más avanzado y no se borra nada. Lo que quitas en uno se quita en el otro y no vuelve.
395. Las series que un aparato no tiene se traen solas de AniList; las creadas a mano se crean igual.
396. Con la app cerrada, cada 15 minutos o más y solo con Wi-Fi, busca si otro aparato tiene Mochi Play abierto. Sin aviso fijo. Se apaga ahí mismo.
397. **Lo que no viaja:** claves, listas de canales, enlaces sueltos, cabeceras y ajustes de cada aparato.
398. Todo va cifrado con una clave propia de cada pareja de aparatos, guardada en el almacén seguro de Android. Lo que llega se revisa entero antes de usarlo.

## Actualizar desde la app

399. **Ajustes › Actualizar:** busca la versión publicada, la baja y se la entrega a Android, que siempre pregunta. Antes comprueba que llegó entera, que es Mochi Play y que lleva la misma firma. Avisa una vez cuando hay una nueva.
400. «Versiones de prueba» se enciende o apaga aparte. El número de compilación pasa a ser el número interno de la app: siempre sube.

## La barra de la tele

401. Con la imagen de portada detrás, las pestañas, Airi y Ajustes son translúcidas; al bajar vuelven a ser lisas.

## Lo que viste en TMPlayer, a tu biblioteca

Pedido de Nacho: compartir desde Telegram el archivo de TMPlayer y que Mochi Play sume qué vio, qué día y a qué hora.

402. **Telegram › Compartir › Mochi Play** (o «Abrir con») con `tmplayer-sync.json.gz`. Pregunta antes de sumar, sigue en segundo plano y avisa al terminar. También entra por Ajustes › Respaldo › Importar.
403. **Cada capítulo queda con su fecha y hora reales**, así Tu Recap cuenta el día en que lo viste. El avance solo sube; lo abandonado, en pausa o completado no cambia; compartirlo otra vez no duplica nada.
404. **No adivina** (`domain/TmPlayer.kt`): el título tiene que ser exacto, y la temporada y el capítulo tienen que existir. Primero busca en tu biblioteca y después en AniList, comparando también la duración. Lo dudoso se nombra en el resumen y no se toca.
405. Solo anime: las series y películas que AniList no conoce se nombran en el resumen. Lo que quedó a medias no se trae, porque el video vive en Telegram.
406. **El actualizador ya no depende del límite de GitHub.** En la tele fallaba con «¿Hay internet?»: GitHub deja 60 consultas por hora a toda una casa. Ahora cada compilación deja una ficha fija (`mochi-play-versiones`) y la app lee esa.
407. TMPlayer: un especial entre dos temporadas ya no corre la cuenta, «S02E40» se entiende como el 16 si la primera tuvo 24, y una serie que se trajo y no calzó no queda en el catálogo.

## El reproductor, con Mochi Diseño

Pedido de Nacho (25/12): el reproductor seguía con el diseño antiguo, los menús ocupaban mucho y mostraban opciones que no servían.

408. **Controles directo sobre el video**, sin cajas ni bordes, en la tele y el celular: título, barra rosada con lo que va y lo que falta, y botones grises. En el celular, Pausar es el único botón blanco.
409. **Paneles del tamaño de lo que traen.** Velocidad, imagen, audio y minutos para dormir van de a dos o tres por fila. Mientras hay un panel, los controles se esconden. Capítulos, canales y la lista siguen usando todo el alto.
410. **«Idioma» pasa a ser el audio que suena** («Subtitulado», «Doblado» o «Audio») y solo está si hay algo que elegir. Los subtítulos aparecen solo si el video los trae aparte; si es lo único que hay, el botón dice «Subtítulos».
411. **Calidad** solo aparece si hay más de una, y dice cuál está puesta.
412. **Un solo «Información»**: todos los datos en un panel, al día cada segundo, y un interruptor para verlos sobre el video. Antes eran «Datos del video» y «Monitor de FPS y cortes». La tecla INFO abre ese panel.
413. **Más** muestra cada opción con su ícono y cómo está (Dormir: apagado). En vivo no ofrece Descarga.
414. En el celular, Velocidad, Imagen y Más son solo íconos, para que quepan todos sin deslizar.
415. La página de un sitio, BingeAPI y los videos de redes usan las mismas piezas y colores.
416. `DisenoTest` falla si el reproductor inventa un tamaño o una esquina, o si vuelve a mostrar una opción vacía.

## Mantener apretado, en toda la app

Pedido de Nacho (25/12): mantener apretado algo y que aparezcan sus opciones. Antes solo estaba en «En vivo y videos».

417. **Un solo menú** (`Opciones.kt`, en la raíz): mantener apretado una tarjeta, u OK en la tele, abre sus opciones en Inicio, Explorar, Calendario, Biblioteca, las fichas y «Capítulos nuevos». Usa las mismas acciones que ya había: nada tiene dos caminos.
418. **Una serie tuya:** marcar el capítulo que sigue, ficha, estado, favoritos, opinión y quitar (pregunta). **Una que no tienes:** ficha, «Viendo» o «Pendiente». **«Seguir viendo»:** seguir, desde el principio, capítulos, nombre y quitar del historial. **Un canal:** favoritos y grupos. **Un capítulo:** reproducir, marcar y sinopsis. **Películas y series:** reproducir (películas) y ficha.
419. **En el reproductor:** mantener apretado un capítulo del panel permite verlo o marcarlo; en la lista de enlaces, verlo o quitarlo (antes se quitaba sin preguntar qué hacer).
420. La tecla OK que abrió un menú no elige nada hasta soltarla y apretar de nuevo.
421. `OpcionesTest` falla si una tarjeta nueva queda sin opciones.
422. **Tele, capítulos de una ficha:** ↑ y ↓ devolvían siempre al capítulo que te tocaba, y a veces el foco quedaba encerrado en «Volver». Ahora se recorren de a uno.
423. Tele: los menús son más bajos, así caben enteros. «Averiguar qué anime es» solo sale en enlaces sueltos.
424. **Tele, ficha de una serie:** al bajar a las temporadas, la pantalla sube sola y las muestra desde arriba; al volver, la cabecera entera. La portada ya no se borra a medio camino: antes quedaba media pantalla negra y las temporadas cortadas (lo mostró Nacho, 25/12).
425. **Fichas largas sin congelarse:** al abrir InuYasha se armaban sus 167 capítulos de una vez y la tele quedaba unos 9 segundos vacía (visto en video, 25/12). Ahora se arman los de alrededor del que te toca, con «Ver los anteriores» y «Ver los que siguen».
426. **Tele, ficha:** los botones ya no se aplastan ni quedan con la letra diminuta cuando la serie se está actualizando: si falta alto, se acorta la sinopsis (visto en el video de Nacho, 25/12).
427. **La ficha abre siempre en la portada**, venga de donde venga (pedido de Nacho, 25/12). Antes, en la tele, algunas saltaban a la temporada. Así entra más liviana: los capítulos se arman recién al abrir una temporada. OK en «Viendo» va directo a la que estás viendo.
428. **Ranma ½ (1989) sí se puede ver.** La ficha decía «AnimeAV1 no tiene esta temporada»: el buscador del sitio la daba octava y solo se miraban seis. Ahora se miran hasta doce, de la más parecida a la menos, siempre comprobando el número de MyAnimeList (lo mostró Nacho, 26/12).
429. **El «½» no se repite en los nombres.** Al unificar los nombres de una serie, el «½» no contaba como parte del nombre y se agregaba otro en cada pasada («Ranma ½ ½ ½»). Ahora vale lo mismo que «1/2» y lo ya guardado se repara solo (visto en la tele al probar la b204, 26/12).
430. **Dos temporadas que AnimeAV1 junta en una.** Una temporada sin número de MyAnimeList que es secuela directa de otra que sí lo tiene se ubica a continuación de ella, solo si las dos terminaron y la suma es justo el último capítulo del sitio (Ranma ½ de 1989: 18 + 143 = 161). Vale para la ficha, el panel «Capítulos» y lo que se marca como visto (idea de Nacho, 26/12).
431. **Capítulos repetidos.** En Ranma ½ el 15 mostraba los datos del 14: TMDB trae mal su fecha y la app usaba un mismo capítulo para dos (lo mostró Nacho, 1/1). Ahora un capítulo de una fuente se usa una sola vez, el hueco se llena solo si los vecinos calzan, y lo guardado con repetidos se vuelve a pedir.
432. **Videos guardados:** salir con Inicio o apagar la tele no los borraba (hasta 1 GB). Ahora se borran a la media hora si no volviste, o al abrir la app si quedó pendiente (`LimpiezaVideos`). «Conservar lo descargado al salir» sigue mandando. Las carátulas del reproductor tienen tope de 40 MB.
433. **Ver la portada en grande** (pedido de Nacho, 1/1): franquicia, temporada, película y OVA, con un solo visor (`VerImagen.kt`). Muestra la imagen guardada: AniList no publica una mayor.
434. **Series derivadas con ficha propia** (pedido de Nacho, 1/1): lo que AniList llama derivado y es una serie completa va aparte, con todas sus temporadas, y se une con «Del mismo mundo». Las versiones nuevas de una misma historia siguen juntas. Lo que ya seguías se muda con su avance; queda una copia de la base antes de la primera mudanza.
435. **Un solo sistema de avisos** (`Avisador`): avisa de lo que está en «Viendo» o «Repitiendo», menos lo silenciado. «Avisarme» pone la serie en «Viendo»; lo marcado antes se pasa solo, y lo que no se puede pasar con certeza sigue avisando y se ve en Ajustes. El silencio se comparte entre tus aparatos.
436. **Ajustes compacto, como el de Mochi Tube** (pedido de Nacho, 1/1): título al lado de Volver, cuatro tarjetas por fila en la tele y dos en el celular, menos aire en los bloques. «Apariencia» y «Uso» pasan a ser una sección, «Tu app».
437. **Medidas de la tele elegidas por Nacho en la muestra** (1/1): videos 232, separación 18, margen 21, aro 1 y menú de arriba solo con íconos (la pestaña abierta conserva su nombre). Están en `MedidasTele`, un solo lugar. El celular no cambia.
438. **Permiso para actualizar en teles TCL:** muestran «Permitida» con el permiso sin definir, y «Dar permiso» no llevaba a ninguna parte. Al volver sin el permiso, la app dice que hay que apagarlo y prenderlo (lo mostró Nacho, 1/1).
439. **Tele: lo elegido brilla en vez de llevar aro** (elegido por Nacho en la muestra, 1/1): la tarjeta entera crece a 116 % en 400 ms con un resplandor gris; los botones se ponen blancos y el principal, rosado; las filas largas apenas crecen y se aclaran. La imagen de Inicio empieza en el 22 % del ancho y se funde durante un 38 %. Todo en `MedidasTele` y `focusRing`. El celular y el reproductor no cambian.
440. **Volumen estable** (2/1/2027): el mismo de Mochi Tube, con un solo dueño (`GustosVideo`). No se ofrece si el aparato no lo permite o si el sonido va directo al equipo de audio.
441. **Subtítulos a tu gusto** (2/1): tres tamaños, con o sin fondo y dos alturas, con muestra en Ajustes y cambio al momento en el reproductor.
442. **Buscar en la tele desde el celular y por voz** (2/1): una orden más en la conversación entre aparatos vinculados, limpia y de 100 letras como máximo; la tele solo la cumple si Mochi Play está a la vista.
443. **Descargas** (idea de Nacho, 2/1): cola de a uno, con pausa, temporada completa, SD y tope en GB. Cada capítulo guarda sus trozos y una lista HLS local. No se descargan videos protegidos. «Descargar completo» del reproductor pasa a llamarse «Cargar el video entero».
444. **Borrar los ya vistos** (2/1): en Descargas, cada capítulo dice si está visto (lo decide `Biblioteca`, por `Capitulos.vistos`) y un botón los borra juntos, diciendo cuáles son y cuánto pesan. El que se está viendo no se borra.
445. **Borrar solas las ya vistas** (lo aprobó Nacho, 2/1; apagado de fábrica): un día después de terminar de ver el archivo en el celular. Marcar a mano, sincronizar o verlo en la tele no cuenta. Tiene que seguir visto en la biblioteca, se puede «Conservar», y ni el que suena ni los de una SD afuera se borran. Adelantar la hora no adelanta el borrado.
446. **Reabrir una descarga ya vista** (pedido por el representante, 2/1): el día del borrado automático empieza de nuevo, para que no se borre mientras la vuelves a ver.
447. **«Te toca»** (ronda del 2/1): en Viendo y Repitiendo, la tarjeta dice «Te toca el 8» o «Sale el jueves» en vez del número suelto, y hay un orden que pone primero lo que ya puedes ver. Regla única en `Turno` (núcleo); sin total ni fecha no promete nada.
