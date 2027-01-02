# Mochi Play: arquitectura

**Regla de Nacho:** cada dato tiene un solo dueño, cada acción un solo camino, y todas las pantallas solo muestran lo que dice el dueño. Si dos documentos o agentes se contradicen, manda este.

## Módulos

```
nucleo/  Kotlin: dueños del estado, reglas, base de datos y fuentes. Sin pantallas
motor/   Java de Player: reproductor, sitios, IPTV, Muvix, enlaces y providers. Usa nucleo
app/     Compose, desde Guide: pantallas y componentes. Usa nucleo y motor
```

Las dependencias van en un solo sentido: `app` → `motor` → `nucleo`. Las pantallas no tocan la base, las preferencias ni ExoPlayer.

## Dueños del estado

| Dueño | Dónde | De qué responde | Estado |
|---|---|---|---|
| `Biblioteca` | nucleo/data/Biblioteca.kt | series, progreso, notas, favoritos e historial de seguimiento | **hecho**: es el único que escribe (prueba `DuenosTest`) |
| `Db` | nucleo/data/Db.kt | la base SQLite; solo la usan los dueños | **hecho**: nadie más abre la base |
| `Capitulos` | nucleo/data/Capitulos.kt | temporadas y capítulos (imagen, nombre, duración, visto, motivo) para la ficha y el panel del reproductor; no guarda nada propio | **hecho** |
| `Destinos` | app/ui/Destinos.kt | qué pantalla está abierta y a dónde vuelve Atrás | **hecho** |
| `Reproducir` | motor/Reproducir.java | fuente, servidor, subtítulos y último capítulo de películas y series; cómo se abre un título (`Titulos` lo ofrece a las pantallas) | **hecho** |
| `Secrets` (Claves) | nucleo/net/Net.kt, `Secrets.de(c)` | claves de las fuentes, cifradas | **hecho**: una sola instancia; la clave vieja de Player se migra con `ClaveVieja` |
| `Preferencias` | motor/Preferencias.java | audio preferido por sitio y monitor de FPS | **hecho**: el proceso `:web` pide por la puerta interna |
| `Reproduccion` | motor (pendiente) | qué suena, pausa, minuto, velocidad, calidad, temporizador y continuar | pendiente; es lo más delicado y va al final |
| `Canales` | motor/Canales.java | listas IPTV, favoritos, grupos, vistos y señal; las pantallas solo reciben ids opacos | **hecho** (el guardado de listas está en `Iptv`) |
| `Novedades` | motor/Novedades.java | capítulos nuevos de AnimeAV1 con su hora, hasta dos semanas; lo leen Inicio, su pantalla, los avisos y la portada anterior | **hecho** |
| `AiriCasa` | motor/AiriCasa.java | cuánto habla Airi, su look y lo que ya dijo; lo usan `AiriViva` (la capa que vive en todas las pantallas), Ajustes y el reproductor | **hecho** (prueba `DuenosTest`) |
| `GustosVideo` | motor/GustosVideo.java | volumen estable y aspecto de los subtítulos; los cambian Ajustes, el reproductor y la IA | **hecho** |
| `Descargas` | motor/Descargas.java | capítulos para ver sin internet, dónde quedan y sus ajustes; solo `Bajada` los baja. Nunca usa la caché de `Media` | **hecho** |
| `Historial` | motor/Historial.java | videos y canales recientes, nombre y foto de cada video; lee la cola del reproductor | **hecho** |
| `Avisos` | nucleo (pendiente) | qué se avisa y qué ya se avisó | en parte: `notified` ya guarda el orden; falta unir los dos revisores (etapa 7) |
| `Ajustes` | nucleo (pendiente) | las demás preferencias, incluido el permiso de la IA | pendiente |
| `Avisador` | nucleo/data/Avisador.kt | de qué series se avisa y cuáles silenciaste. Avisa de «Viendo» y «Repitiendo» menos lo silenciado; `notif/Avisos.kt` solo manda |
| `Dispositivos` | nucleo (`enlace/`) | aparatos vinculados, estado y conversación por el Wi-Fi. Las reglas, en `domain/Sincronia.kt`; los sellos y lo quitado, en `Db` (`sync_seg`, `borrado`); escribe `Biblioteca`. «Seguir viendo» entra por `RecientesSync` (motor) | 6.0 |
| `Actualizador` | nucleo (`net/`) | versión nueva: buscar, bajar, comprobar y pasársela a Android (elección en `domain/Versiones.kt`) | 6.0 |
| Google Drive | pendiente | podría usar las mismas reglas de `Sincronia` | espera el proyecto de Google Cloud |

**Excepciones conocidas** (dentro de `Db`, al sincronizar con AniList, no por una pantalla): `mergeParts` une las partes de una temporada (regla en `domain/Unir.kt`) y la sincronización recorta el episodio si el total publicado bajó. Pasarán a `Biblioteca` cuando se rehaga la sincronización (etapa 6).

**Marcar solo (etapa 3):** el reproductor mide lo visto de verdad (`Reproducido`) en su tic de cada segundo. Al cumplirse `Visto.terminado`, llama a `AlDia.terminadoLuego(serie, mal, número)`: anota el capítulo, trae la serie si no está en el catálogo y pide a `Biblioteca.alTerminar`, que la agrega si no la seguías, ubica el capítulo con `Visto.ubicar` (por MyAnimeList) y decide con `Visto.paso`.

Mientras un dueño no exista, `DuenosTest` congela cuántas escrituras de preferencias hay en cada archivo: ese número puede bajar, nunca subir.

## Acciones de Biblioteca

`marcar`, `corregir`, `paso`, `cambiarEstado`, `verViendo`, `agregar`, `quitar`, `opinar`, `editarProduccion` y `deshacer`. Cada una:
1. lee el dato actual dentro de la transacción (`store.transaccion`);
2. decide con una función pura de `domain/Marcar.kt`, que tiene sus pruebas;
3. guarda el seguimiento y el historial juntos;
4. corre los efectos (`efectos()`): por ahora la copia a la nube.

`Marcar.subir` nunca baja. Lo automático (`Origen.AUTOMATICO`) solo marca el siguiente capítulo; si hay un salto, pregunta (`Visto.paso`).

## La puerta interna

`Preferencias` es un `ContentProvider` **no exportado** (`com.mochi.player.interno`) que corre en el proceso principal. Los reproductores web (`WebVideoActivity`, `EmbedActivity`, proceso `:web`) leen y piden cambios por ahí; nunca escriben el archivo. Solo acepta:

| Método | Argumento | Valor |
|---|---|---|
| `audio_leer` | `av1_audio` o `audio_<sitio>` | — |
| `audio_poner` | igual | `SUB` o `DUB` |
| `monitor_leer` | — | — |
| `monitor_poner` | — | sí o no |

Cualquier otra cosa se rechaza (`PreferenciasTest`).

## Efectos de cada acción

| Acción | Qué más tiene que cambiar | Estado |
|---|---|---|
| Terminar o marcar un capítulo | progreso, historial, «Seguir viendo» pasa al siguiente, se retira su aviso, Recap, Drive | progreso, historial y copia: hecho; aviso e Inicio: etapa 3 |
| Desmarcar o Deshacer | lo mismo hacia atrás, sin borrar el minuto guardado | `deshacer` hecho |
| Quitar una serie de la biblioteca | sus avisos, Inicio, sugerencias, Drive (con fecha de borrado) | etapa 6 y 7 |
| Apagar avisos | se cancelan los programados; el botón de cada ficha lo refleja | etapa 7 |
| Cambiar audio | el video actual, la preferencia, la ficha y lo que responde la IA | preferencia única: hecho |
| Apagar la IA | se rechaza todo pedido desde ese momento, en celular y tele | celular sí; en la tele lo decide Nacho |
| Desconectar Drive | se detiene la sincronización; la biblioteca local queda intacta | etapa 6 |
| Borrar una lista IPTV | favoritos, recientes y resultados de esa lista; si está sonando, sigue hasta salir | **hecho**: `Canales.borrar` (vuelven si se agrega la misma lista) |

## Diseño

Todo sale de `app/.../ui/Theme.kt`; `motor/Ui.java` usa los mismos valores y `DisenoTest` lo comprueba.

| Qué | Dónde | Regla |
|---|---|---|
| Colores | `Pal` | negro, tres grises, texto y rosado. El blanco lleno es del botón principal y del foco |
| Letra | `Letra`, `letra()` | seis tamaños; en la tele, nunca menos de 14. Un `TextStyle` suelto pierde la fuente: usar `letra()` |
| Esquinas | `Forma` | Chica 12, Portada 20, Tarjeta 28, Completa |
| Color de la portada | `tonoLimpio` + `AnimeBackground` | se limpia al dibujar, nunca al guardar; una sola capa, desde arriba |
| Menús, preguntas y formularios | `Hoja`, `HojaMenu`, `HojaConfirmar` | nada de `AlertDialog` ni menús de Material. Con algo que escribir, `escribe = true` |
| Mantener apretado | `Opciones.abrir(Sobre…)` → `OpcionesMantener` en la raíz | toda tarjeta lo tiene (`OpcionesTest`); solo acciones que ya existen |
| Avisos cortos | `toast()` → `Aviso.kt` | propio si la app está a la vista; si no, el de Android |
| Botones | `PrimaryButton`, `GhostButton`, `BotonTexto`, `RoundIconButton` | uno blanco por pantalla; `peligro = true` para lo que borra, que siempre pregunta |
| Filtros | `Pill` | elegido = `elegidoFondo()` / `elegidoTexto()` |
| Reproductor | `Ui.java`, `PlayerActivity.opcion` y `showPanel` | sin cajas sobre el video; panel del alto de sus opciones; lo que el video no trae no se ofrece |
| Cargando | `Siluetas` | con la forma de lo que viene |

La base para otras apps es el módulo `diseno/`: `arma.py` la saca de aquí y deja la carpeta y el zip. No se corrige a mano ni la usa Mochi Play; aquí solo se comprueba que compile.

Mochy Music es GPL-3: se tomaron ideas y proporciones, no su código ni sus dibujos. Quicksand es OFL (`assets/fuentes`).

## Lo que no se toca

- El motor del reproductor: `PuenteWeb`, `FuenteWeb`, `FuenteAv1`, `AnimeAv1`, `Media`, `Prefetcher`, reconexión, reanudar y saltos. Lo que se centraliza lo envuelve, no lo reescribe.
- Compartir enlaces del teléfono a la tele: el paquete, `PlayerActivity`, `SetupReceiver` (`DESPIERTA`), `PuenteProvider` con sus acciones y los enlaces que acepta.
