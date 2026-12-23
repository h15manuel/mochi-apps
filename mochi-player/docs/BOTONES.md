# Inventario de botones de Mochi Play

Inventario hecho por un agente ECC leyendo el código (23/12/2026, madrugada), sin probar en aparatos. Sirve para la etapa 5: lo marcado «SE VA» ya está decidido en el plan; lo «SOBRA?» se le pregunta a Nacho antes de quitarlo.

## Cómo leerlo

Rutas:
- Guide: `app/src/main/java/com/mochi/guide/ui/` y `app/src/main/java/com/mochi/guide/MainActivity.kt`
- Motor: `motor/src/main/java/com/mochi/player/`

Clases:
- **SE VA**: ya está en la tabla «Botones que se van» del plan.
- **SOBRA?**: parece sobrar; se indica qué repite o por qué. No se quita sin permiso de Nacho.
- **QUEDA**: se mantiene (a veces se mueve o se une).
- **[DOBLE]**: cambia la misma preferencia o el mismo dato que otro control.

## Resumen de dobles (regla «un control por función»)

| Qué se cambia | Dónde hoy | Nota |
|---|---|---|
| Monitor de FPS (5 controles) | PlayerActivity:2983 y :3032; CatalogScreen:980; EmbedActivity:459/481; WebVideoActivity:255 | El plan: uno solo, dentro de «Información». En Embed se llama «Monitor de cortes» |
| Fuente de películas y series | CatalogScreen:266, :281 (abre :500), :976; PlayerActivity:2980 (lleva a esos ajustes) | |
| Subtítulos de BingeAPI | CatalogScreen:269, :502, :977; EmbedActivity:458 | |
| Servidor de BingeAPI | CatalogScreen:272, :503, :978; EmbedActivity:460-464 | |
| Audio de AnimeAV1 | PlayerActivity menuLang:1620; WebVideoActivity:254 | El dueño es `Preferencias` |
| Opening y ending | PlayerActivity:3177 (barra) y :3023 (Más) | Los dos abren menuSaltar:726 |
| Borrar caché de videos | PlayerActivity:1714, :2985, :4199 | «Liberar espacio» de Guide (SettingsCards:526) no borra esa caché |
| Airi | PlayerActivity:2984, :3034, :4372 | |
| Clave TMDB propia | CatalogScreen:991; SettingsScreen:387 | |
| Avisos de capítulos | FichaAv1; PlayerActivity:2982 (+:2965); DetailScreen:1465-1466; SettingsCards:455-460 | Son dos sistemas de avisos distintos |
| Estado en la biblioteca | DetailScreen:844-869 y :873 «Agregar» | |
| Capítulos vistos | DetailScreen:875/:884 (− +), :1133 (marca), HomeScreen:582; CapituloFila (✓) | Acción de contexto, pero con formas distintas |

## Guide: barra y Inicio

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Pestañas Inicio, Explorar, Calendario, Biblioteca (tele) | MainActivity:420-457 | Cambia de pantalla | QUEDA |
| Engranaje Ajustes (tele) | MainActivity:460-473 | Abre Ajustes | QUEDA |
| Barra inferior (celular) | MainActivity:477-520 | Cambia de pantalla | QUEDA |
| Engranaje Ajustes (celular) | HomeScreen:293-299 | Abre Ajustes | QUEDA |
| Ir a Explorar (lista vacía) | HomeScreen:207 | Lleva a Explorar | QUEDA |
| Carrusel: deslizar, puntos, tocar | HomeScreen:449 | Cambia o abre la ficha | QUEDA |
| Marcar ep. N visto | HomeScreen:582 | Marca el capítulo | QUEDA (el plan pide que el principal sea «Reproducir»; hoy no está) |
| Dejar en ep. N | HomeScreen:590 | Deshace la marca | QUEDA |
| Ficha | HomeScreen:596 | Abre la ficha | SOBRA? en celular: tocar la portada hace lo mismo |
| Tarjetas «Seguir viendo» | HomeScreen:218/:667 | Abre lo reciente (sin «mantener» para opciones) | QUEDA |
| Tarjetas de cine | HomeScreen:232/:683 | Abre horarios | QUEDA |
| Biblioteca (junto a «También estás viendo») | HomeScreen:239 | Lleva a Biblioteca | SOBRA?: repite la pestaña Biblioteca |
| Tarjeta «Tu biblioteca» | HomeScreen:262 | Lleva a Biblioteca | SOBRA?: repite la pestaña y :239 |
| Tarjetas chicas y «Porque viste» | HomeScreen:616-624, :256/:651 | Abre la ficha | QUEDA |

## Guide: Explorar

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Buscar anime, películas, series o canales | ExploreScreen | Busca en todo; un enlace pegado se ofrece abrir | QUEDA |
| Tarjetas «Películas y series» | ExploreScreen | Abre su ficha (`FichaTitulo`) | QUEDA |
| Ver los N | ExploreScreen | Muestra el resto de un grupo largo | QUEDA |
| Fuente: servidor y subtítulos | FichaTitulo | Con qué se ven películas y series (no en el anime) | QUEDA |
| Tarjetas «Tu catálogo» | ExploreScreen:202/:311 | Abre lo tuyo | QUEDA (el plan lo pasa a Biblioteca) |
| Resultados AniList, canales y temporada | ExploreScreen:211/:272, :229/:339, :239 | Abre | QUEDA |
| ¿No está en AniList? Agrégalo a mano | ExploreScreen:246-247 | Crea la ficha a mano | QUEDA |

## Guide: Calendario

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Semana, Temporadas, Próximamente | CalendarScreen:130 | Cambia de vista | QUEDA |
| Semana anterior y siguiente, días | CalendarScreen:241, :252, :271 | Navega | QUEDA |
| Todo el anime, Solo mi lista | CalendarScreen:292-293 | Filtra | QUEDA |
| Actualizar | CalendarScreen:295 | Vuelve a pedir datos | SE VA— **quitado (6.0)** |
| Reintentar | CalendarScreen:301, :433, :532 | Solo tras un error | QUEDA |
| Tarjeta de emisión | CalendarScreen:317/:333 | Abre | QUEDA |
| + Viendo / agregar | CalendarScreen:348/:357, :563-595 | Agrega a la biblioteca | QUEDA (acción de contexto) |
| Años, estaciones, formatos | CalendarScreen:400, :408, :415 | Filtra | QUEDA |
| Tarjetas y filas | CalendarScreen:439, :541 | Abre | QUEDA |

## Guide: Biblioteca

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Reproductor | OtherScreens:109-118 | Abre la portada vieja | QUEDA por ahora (provisorio; se va en la etapa 5) |
| Tu Recap | OtherScreens:121 | Abre el resumen | QUEDA |
| Favoritos y filtros de estado | OtherScreens:139-144 | Filtra | QUEDA |
| Recientes, Mi nota, A-Z, Progreso | OtherScreens:151-153 | Ordena | QUEDA |
| Tarjetas | OtherScreens:171-177 | Abre la ficha | QUEDA |

## Guide: Ficha

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Volver | DetailScreen:627, :432 | Atrás | SOBRA? en tele: el control ya tiene Atrás (en celular, el gesto) |
| Actualizar desde AniList | DetailScreen:629 | Recarga datos; ya se hace solo cada 12 h (:207-212) | SOBRA? (la tabla solo nombra «Actualizar» de cartelera y estrenos) |
| Imágenes: poner o cambiar portada y logo, quitar logo | DetailScreen:631-642 | Cambia imágenes | QUEDA |
| Editar ficha | DetailScreen:646 | Edita la franquicia | QUEDA |
| Sinopsis | DetailScreen:747/:756 | Despliega | QUEDA |
| Viendo (tarjeta) | DetailScreen:259 | En tele, salta a la sección | QUEDA |
| Reproducir ep. N | DetailScreen:293 | Reproduce | QUEDA (botón principal) |
| TMPlayer | DetailScreen:307, :315 | Abre Telegram (también copia el título) | QUEDA |
| Copiar título | DetailScreen:322 | Copia al portapapeles | SOBRA? en la tele: ahí el portapapeles casi no sirve |
| Servicios | DetailScreen:325, :1206, :1233 | Abre el servicio | QUEDA |
| Producción (agregar) | DetailScreen:326 | Crea una producción | QUEDA |
| Tipos (pastillas) | DetailScreen:371 | Filtra | QUEDA |
| Agregar (nota vacía) | DetailScreen:387 | Crea una producción | SOBRA?: repite «Producción» :326 |
| Tarjeta de producción | DetailScreen:795/:800 | Despliega | QUEDA |
| Estado, «Tu opinión», «Quitar de la biblioteca» | DetailScreen:844-869 | Menú de estado | QUEDA |
| Agregar | DetailScreen:873 | Agrega a la biblioteca | SOBRA? [DOBLE]: elegir un estado ya agrega |
| − y + | DetailScreen:875, :884 | Sube o baja capítulos vistos | SOBRA? [DOBLE]: repite la marca por capítulo y «Marcar ep.» |
| Línea de opinión | DetailScreen:900 | Abre la opinión | SOBRA?: repite «Tu opinión» del menú |
| Opinión: nota, favorito, notas, Guardar, Cancelar | DetailScreen:1413-1435 | Guarda tu opinión | QUEDA |
| Editar | DetailScreen:1081 | Edita la producción (nombre casi igual a «Editar ficha») | QUEDA |
| Recargar episodios | DetailScreen:1083 | Ya cargan solos | SOBRA? |
| Fila de capítulo | DetailScreen:1110 | Despliega (el plan: tocar reproduce) | QUEDA |
| Marca de visto | DetailScreen:1133 | Marca | QUEDA |
| Ya no avisar, Avisame cuando salga | DetailScreen:1465-1466 | Aviso de estreno | QUEDA [DOBLE: un solo sistema de avisos] |
| Según JustWatch | DetailScreen:1327 | Abre JustWatch | QUEDA |
| Recomendaciones | DetailScreen:1366 | Abre la ficha | QUEDA |

## Guide: Recap

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Tocar o flechas | RecapScreen:227-252 | Pasa de página | QUEDA |
| Silenciar | RecapScreen:298 | Apaga la música del Recap | QUEDA (solo vale aquí) |
| Cerrar | RecapScreen:303 | Sale | QUEDA |
| Períodos | RecapScreen:356 | Cambia el período | QUEDA |
| Ver ficha | RecapScreen:432/:445 | Abre la ficha | QUEDA |
| Volver a la biblioteca | RecapScreen:554 | Sale | SOBRA?: repite Cerrar |

## Guide: Ajustes

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Volver | SettingsScreen:130, :160 | Atrás | SOBRA? en tele: repite Atrás del control |
| Buscar ajustes y borrar texto | SettingsScreen:132/:190, :210 | Busca | QUEDA |
| Grupos: Personalización, Botones de la ficha, Avisos, Respaldo, Fuentes y claves | SettingsScreen:81-92, :217 | Abre el grupo. No hay grupo para reproductor, IA, Airi ni monitor | QUEDA |
| Buscar logos | SettingsScreen:375 | Ya se hace una vez al día (MainActivity:121-128) | SOBRA? |
| Clave TMDB, Guardar clave | SettingsScreen:390-391 | Guarda la clave | QUEDA |
| Borrar clave | SettingsScreen:387 | Borra la clave TMDB | QUEDA (es la copia que debe quedar) [DOBLE] |
| Client ID: campo, Guardar, Borrar | SettingsScreen:405-408 | Clave de MAL | QUEDA |
| Completar episodios (Jikan) | SettingsScreen:419 | Activa Jikan | QUEDA |
| Incluir portadas en el ZIP | SettingsScreen:498 | Opción del respaldo | QUEDA |
| Exportar ZIP, JSON, CSV, Importar, ¡Genial! | SettingsScreen:499-505, :518 | Respaldo | QUEDA |
| Apodo (Guardar, Cancelar) | SettingsCards:200, :305-307 | Cambia el apodo | QUEDA |
| Color, intensidad, tono de fondo, minutos, colores fijos | SettingsCards:220-227, :333-347 | Apariencia | QUEDA |
| Desenfoque, progresivo, calidad, fuerza, animaciones, velocidad | SettingsCards:239-285 | Apariencia | QUEDA (no comprobé cuáles no sirven en la tele) |
| TMPlayer y servicios (tarjeta e interruptor) | SettingsCards:401, :422/:429 | Qué botones salen en la ficha | QUEDA |
| Episodios nuevos, Estrenos de la semana | SettingsCards:455, :460 | Avisos | QUEDA |
| Probar aviso | SettingsCards:469-482 | Manda un aviso de prueba | SOBRA?: es para pruebas |
| Liberar espacio | SettingsCards:526 | Limpia caché de Guide | QUEDA (aquí va el único «Borrar caché») |
| Interruptor de Drive | SettingsCards:595 | Activa la copia | QUEDA |
| Copiar ahora | SettingsCards:616 | La copia ya es automática | SOBRA? |
| Restaurar, Usar una copia que ya está en Drive | SettingsCards:619, :627 | Restaura | QUEDA (se reemplaza con la sincronización) |

## Guide: Diálogos

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Ficha: campos, Borrar ficha, Borrar, Cancelar, Guardar | Dialogs:48-70 | Edita o borra | QUEDA |
| Producción: tipos, relación, Mover antes/después, portada, Borrar, Guardar, Cancelar | Dialogs:116-164 | Edita la producción | QUEDA |

## Portada vieja (PlayerActivity, Movil)

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Inicio, Buscar, IPTV, Videos | PlayerActivity:3309-3313, :3478; Movil:136-173 | Pestañas viejas | SOBRA?: repiten la navegación de Guide |
| Engranaje (solo celular) | Movil:143-148 | Abre ajustes viejos | SOBRA?: debe haber un solo Ajustes |
| Ver ahora (mantener: ficha) | PlayerActivity:4524-4525, :4604 | Destacado en tele | QUEDA hasta migrar |
| Seguir, Ver, Capítulos, tarjeta | PlayerActivity:4391-4406, :4303 | Destacado y «Seguir viendo» en celular | SOBRA?: repiten «Seguir viendo» de Guide |
| Tarjeta de video | PlayerActivity:4020-4022 | Abre; mantener muestra opciones | QUEDA |
| Seguir viendo (menú) | PlayerActivity:4033 | Abre | SOBRA?: repite tocar la tarjeta |
| Ver desde el principio, Averiguar qué anime es, Ponerle nombre, Quitar del historial | PlayerActivity:4034-4051 | Opciones del video | QUEDA |
| Capítulos nuevos, cartelera, Próximamente, filas TMDB | PlayerActivity:4319-4353, :4418 | Abre | QUEDA |
| Actualizar (cartelera) | PlayerActivity:4348, :4371 | Recarga | SE VA— **quitado (6.0)** |
| Reintentar TMDB | PlayerActivity:4365 | Tras un error | QUEDA |
| Airi | PlayerActivity:4372 | Guía Airi | SE VA [DOBLE] |
| Canal (tocar y mantener) | PlayerActivity:3884-3890 | Reproduce u opciones | QUEDA |
| Ver todos (favoritos) | PlayerActivity:4133 | Muestra favoritos | QUEDA (no comprobé si repite otro acceso) |
| Acciones de grupo, Nuevo grupo | PlayerActivity:4144-4146 | Grupos | QUEDA |
| Buscar (dentro de la lista) | PlayerActivity:4157 | Busca canales | SE VA— **quitado (6.0)** |
| Todos | PlayerActivity:4158 | Abre la lista; mantener, opciones | QUEDA |
| Favoritos (de cada lista) | PlayerActivity:4160 | Filtra favoritos | SOBRA?: repite la sección Favoritos y el filtro del navegador |
| Categorías | PlayerActivity:4166 | Abre un grupo | QUEDA |
| Opciones | PlayerActivity:4168 | Opciones de la lista | SOBRA?: repite mantener «Todos» |
| Añadir lista, campo «Añadir a la lista» | PlayerActivity:4172, :3256-3279 | Agrega lista | QUEDA |
| Videos | PlayerActivity:4177-4180 | Abre | QUEDA |
| Tu lista de capítulos | PlayerActivity:4193 | La cola | SOBRA?: repite la cola del reproductor |
| Abrir enlace | PlayerActivity:4197, :4650 | Pide un enlace | SE VA— **quitado (6.0)** |
| Pegar y ver | PlayerActivity:4198, :4654 | Abre lo copiado | SE VA— **quitado (6.0)** |
| Borrar caché | PlayerActivity:4199 | Borra la caché | SE VA [DOBLE] — **quitado (6.0): queda «Liberar espacio»** |
| Revisar la señal ahora | PlayerActivity:4662 | La revisión ya corre sola | SOBRA? |
| Actualizar la lista | PlayerActivity:4667 | Vuelve a bajar la lista | SOBRA? (la tabla no la nombra) |
| Cambiarle el nombre, Borrar la lista (con confirmación) | PlayerActivity:4668-4672 | Edita | QUEDA |
| Grupo: cambiar nombre, borrar | PlayerActivity:4689, :4694 | Edita | QUEDA |
| Aceptar (diálogo) | PlayerActivity:3640 | Igual que «Listo» del teclado (:3635) | QUEDA |
| Pegar del portapapeles | PlayerActivity:3641 | Pega | SE VA— **quitado (6.0)** |
| Sí, el siguiente capítulo / No, salir | PlayerActivity:768-769 | «¿Sigues ahí?» | QUEDA |

## Navegador de canales

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Buscar canal | PlayerActivity:2063-2086 | Busca en la lista | SOBRA?: repite Explorar (la tabla habla de buscar dentro de cada lista; conviene confirmar el cuadro) |
| Ver o esconder sin señal | PlayerActivity:2087, :2209 | Filtra | QUEDA |
| Columna de grupos, botón «Todos» | PlayerActivity:2132-2136, :2150 | Filtra | QUEDA |
| Canal (tocar y mantener) | PlayerActivity:2115-2116 | Reproduce u opciones | QUEDA |
| Favorito, Poner primero, grupos, Nuevo grupo con este canal | PlayerActivity:2329-2353 | Opciones del canal | QUEDA (acciones de contexto) |

## Ajustes del reproductor (celular, PlayerActivity:2972-2987)

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Permitir que la IA controle esta app | :2975 | Permiso de la IA; único control, solo en celular | **movido (6.0) a Ajustes › IA** |
| Abrir un enlace | :2979 | Pide un enlace | SE VA— **quitado (6.0)** |
| Fuente de películas y series | :2980 | Abre ajustes del catálogo | SOBRA? [DOBLE] |
| Avisos de capítulos nuevos, Quitar «X» | :2982, :2965-2968 | Lista de avisos | SOBRA? [DOBLE]: repite los avisos de Guide |
| Monitor de FPS y cortes | :2983 | Monitor | **quitado (6.0)**: lo decide la tabla «Lo que hoy se contradice» del plan |
| Airi | :2984 | Guía | SE VA aquí (queda una sola en Ajustes) |
| Borrar la caché de videos | :2985 | Borra la caché | SE VA aquí — **quitado (6.0)** |

## Barra de video en tele (PlayerActivity:3174-3180, :4779-4793)

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Capítulos / Canales / Lista | :3174 | Abre la lista según el caso | QUEDA |
| Idioma | :3175 | Audio y subtítulos | QUEDA |
| Velocidad | :3176 | Velocidad | QUEDA |
| Opening | :3177 | Saltar opening; solo en video web | SOBRA? [DOBLE] con «Más» (el plan no lo pone en la barra) |
| Más | :3178 | Panel Más | QUEDA |
| Ir al directo | :3179 | Vuelve al vivo | QUEDA |
| Canales (segundo botón) | :3180 | Siempre oculto (:4786), código muerto | SE VA— **quitado (6.0)** |
| Barra de avance | :3164, :4863 | Adelantar | QUEDA |

El plan agrega «Imagen» a la barra; hoy no está.

## Barra y gestos en celular (Tactil)

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Volver | Tactil:80, :179 | Sale | QUEDA |
| Ventana flotante | Tactil:89 | Desde Android 12 puede entrar sola (Movil.pipAuto) | SOBRA? |
| Girar pantalla | Tactil:90 | Gira a mano | SOBRA?: el sistema puede girar solo |
| Bloquear y Desbloquear | Tactil:92, :154 | Bloquea los toques | QUEDA |
| Capítulo anterior y siguiente, Pausa | Tactil:96-98 | Control | QUEDA |
| −10 y +10 | Tactil:99, :237-246 | Salta | SOBRA?: repiten el doble toque |
| Barra de avance | Tactil:105 | Adelantar | QUEDA |
| Ir al directo | Tactil:112 | Vuelve al vivo | QUEDA |
| Canales | Tactil:113 | Panel de canales | QUEDA (solo en vivo) |
| Audio / Doblado / Subtitulado | Tactil:114, :309 | Igual que «Idioma» de la tele | QUEDA (usar el mismo nombre) |
| Capítulos / Lista | Tactil:115, :306 | Lista; se oculta con canales | QUEDA (no salen los dos a la vez) |
| Velocidad, Más | Tactil:116-117 | Paneles | QUEDA |
| Siguiente o saltar, Ocultar, Deshacer salto | Tactil:139-151 | Ofertas sobre el video | QUEDA |
| Tocar para reintentar | Tactil:420 | Tras un error | QUEDA |
| Gestos: toque, doble toque, mantener 2x, deslizar, pellizco | Tactil | Control táctil | QUEDA |
| En tele: OK o arriba sobre la oferta; OK tras fallo | PlayerActivity:745-761, :2801/:2837 | Acepta o reintenta | QUEDA |

## Paneles del reproductor

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Temporizador para dormir | PlayerActivity:3022, :855-860 | 15 a 90 min, al terminar, apagar | QUEDA |
| Opening y ending | :3023, :726-731 | Botón, solo o no ofrecer | QUEDA (la copia que debe quedar) |
| Imagen | :3024, :1681-1687 | Ajuste de imagen (el pellizco hace zoom) | QUEDA (pasa a la barra) |
| Calidad | :3025, :1588-1617 | Sale aunque haya una sola | QUEDA, mostrar solo si hay más de una |
| Caché y descarga | :3026 | Abre el panel | QUEDA |
| Descargar completo, Conservar al salir, Tope de caché | :1696-1711 | Opciones de caché | QUEDA |
| Borrar caché ahora | :1714 | Borra | SE VA [DOBLE] — **quitado (6.0)** |
| Lista de enlaces | :3027 | La cola | QUEDA |
| Buscar películas y series (tele) | :3028 | Abre el catálogo | QUEDA (el plan: panel sobre el video) |
| Deshacer | :3029 | Deshace un salto | QUEDA |
| Información del video | :3030 | Datos | QUEDA (ahí entra el monitor) |
| Monitor de FPS y cortes | :3032 | Monitor | **movido (6.0) dentro de Más › Información** |
| Ver en el navegador de Mochi | :3033 | Abre la página | QUEDA |
| Airi | :3034 | Guía | SE VA aquí |
| Audio, pistas, subtítulos | :1620-1669 | Idioma | QUEDA (subtítulos solo si hay) |
| Velocidades 0,5 a 2 | :1671-1678 | Velocidad (guarda distinto que ponerVelocidad :735) | QUEDA |
| Ir al capítulo, Capítulo N | :2941-2955 | Elige capítulo | QUEDA |
| + añadir enlace | :2578 | Agrega a la cola | SOBRA?: repite «Añadir a la lista» y el buscador |
| + pegar del portapapeles | :2579 | Pega | SE VA— **quitado (6.0)** |
| Entradas de la cola | :2618-2619 | Reproduce; mantener quita | QUEDA |
| Ver la lista completa, canales | :2989-3017 | Panel de canales | QUEDA |

## Video web (WebVideoActivity, VideoRed, EmbedActivity)

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Opciones de audio | WebVideoActivity:245-260 (:254), abre :624 | Idioma | QUEDA (mismo dato que «Idioma») |
| Monitor de FPS y cortes | WebVideoActivity:255 | Monitor | QUEDA hasta la etapa 4 |
| VideoRed: toque pausa, doble toque salta, barra | VideoRed:370-395 | Control de videos de redes | QUEDA |
| VideoRed: Reintentar, Abrir la página, Volver (solo si falla) | VideoRed:442-447 | Salida de un error | QUEDA |
| VideoRed: tecla MENU, puntero | VideoRed:516 | Manejar la página con el control (tele) | QUEDA |
| Embed: Reintentar, Otro servidor, Ver la página, Volver (solo si falla) | EmbedActivity:210-213 | Salida de un error | QUEDA |
| Subtítulos en español | EmbedActivity:458 | Subtítulos | QUEDA como atajo del mismo dato [DOBLE] |
| Monitor de cortes | EmbedActivity:459/481 | Monitor | QUEDA hasta la etapa 4; renombrado «Monitor de FPS y cortes» |
| HD primero, 4K primero, Orden del sitio, servidores | EmbedActivity:460-464 | Elige servidor | QUEDA como atajo del mismo dato [DOBLE] |

## Catálogo de películas y series (CatalogScreen)

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Campo de búsqueda, Buscar (tele) | :134-147, :515 | Busca | ya está en Explorar (6.0): se borra cuando Nacho apruebe el nuevo |
| Ajustes | :151, :516 | Ajustes propios del catálogo | SOBRA?: debe haber un solo Ajustes |
| Volver al reproductor | :155 | Atrás | SOBRA?: repite Atrás del sistema |
| Reintentar | :177, :294 | Tras un error | QUEDA |
| Pósters, Ver, Seguir/Ver T E | :193, :264, :277 | Abre o reproduce | QUEDA |
| Fuente, subtítulos, servidor (en la ficha) | :266-272 | Elige | SOBRA? [DOBLE] con sus ajustes :976-978 |
| Opciones (celular) | :281, :498-505 | Fuente, subtítulos, servidor | SOBRA? [DOBLE] |
| Temporadas, capítulos | :319, :335, :348 | Elige | QUEDA |
| Elegir fuente y servidor («Varios, en orden») | :937-967 | Listas | QUEDA |
| Ajustes: Fuente, Subtítulos, Servidor | :976-978 | Preferencias | QUEDA (pasar al Ajustes único) [DOBLE] |
| Monitor de FPS | :980 | Monitor | **quitado (6.0)** |
| Páginas web en Mochi Player: siempre, nunca, según la red | :986 | Cómo abrir páginas | QUEDA |
| Borrar la clave propia de esta tele | :991 | Borra la clave TMDB | SOBRA? [DOBLE] con Ajustes de Guide |

## Ficha de cine, ficha de anime y Airi

| Texto | Archivo:línea | Qué hace | Clase |
|---|---|---|---|
| Tráiler, días, horas, Listo (QR) | CineScreen:110, :305, :347/:380, :174 | Cine | QUEDA |
| Volver (tele) | CineScreen:112 | Atrás | SOBRA?: repite Atrás del control |
| Reintentar | CineScreen:224 | Tras un error | QUEDA |
| Resumen | FichaAv1 (antes AnimeScreen) | Despliega | HECHO |
| Reproducir ep. N / Seguir / Reintentar | FichaAv1 (antes AnimeScreen) | Botón principal | HECHO |
| Otras temporadas | FichaAv1 y panel Capítulos (antes AnimeScreen) | Elige temporada | HECHO |
| Avisarme / Te aviso | FichaAv1 (antes AnimeScreen) | Aviso (solo celular) | HECHO [DOBLE: un solo sistema] |
| Primero el último / el 1 | FichaAv1 (antes AnimeScreen); se guarda en `Prefs` | Orden | HECHO |
| Capítulo: ▶ y ✓ | CapituloFila (antes AnimeScreen, manteniendo apretado) | Reproduce; el ✓ marca visto | HECHO: igual que la ficha de Guide |
| Menú Airi: modo y aspecto | AiriGuia:56-71 | Ajusta la guía | QUEDA (una sola entrada, en Ajustes de Guide, que aún no existe) |

## Para preguntarle a Nacho

Son los SOBRA? que no están en la tabla del plan. No se quitan sin su permiso.

**A. El plan ya habla de unirlos en otra sección (solo confirmar)**
1. ¿Dejamos un solo monitor de FPS, dentro de «Información», y quitamos los otros 5 accesos sueltos?
2. ¿Un solo Ajustes, sin el engranaje viejo ni los ajustes del catálogo?
3. ¿Fuente, subtítulos y servidor en un solo lugar (ficha, «Opciones», Ajustes y el acceso desde ajustes del reproductor)?
4. ¿Un solo sistema de avisos, sin la lista «Avisos de capítulos nuevos» del reproductor?
5. ¿La clave TMDB se borra solo desde «Fuentes y claves»?
6. ¿«Opening» sale de la barra de la tele y queda en «Más»?
7. ¿Se van las pestañas y el «Seguir viendo» de la portada vieja, y el buscador y el «Volver al reproductor» del catálogo, al pasar todo a Guide?

**B. No están en el plan**

8. «Copiar título» en la tele.
9. Actualizar desde AniList y «Recargar episodios».
10. «Actualizar la lista» y «Revisar la señal ahora».
11. Buscar logos, Copiar ahora (Drive) y Probar aviso.
12. «Ficha» en Inicio (celular).
13. «Biblioteca» y la tarjeta «Tu biblioteca» en Inicio.
14. En la ficha: «Agregar» (los dos), los botones − y +, y la línea de opinión.
15. «Volver a la biblioteca» al final del Recap.
16. Botones «Volver» en la tele (ficha, Ajustes, cine).
17. Ventana flotante y Girar pantalla.
18. −10 y +10 en el celular.
19. «Favoritos» y «Opciones» de cada lista IPTV.
20. El cuadro «Buscar canal» del navegador.
21. «Seguir viendo» en el menú de un video y «Tu lista de capítulos» en Videos.
22. «+ añadir enlace» en la cola.

## Dos avisos al quitar cosas

- El permiso «Permitir que la IA controle esta app» solo existe en los ajustes viejos (PlayerActivity:2975). Hay que pasarlo a Guide antes de quitar esa pantalla.
- Airi y las opciones del reproductor tampoco tienen lugar todavía en el Ajustes de Guide.
