# Decisiones de la noche del 23/12/2026

Consultas al representante de Nacho (agente ECC) y reglas que Nacho agregó mientras se trabajaba.

| # | Pregunta | Prueba | Respuesta | Motivo y qué se hizo |
|---|---|---|---|---|
| 1 | ¿La base (código en tres módulos) conserva todo lo de la 5.7? | Lectura del manifiesto y de los llamados de Hija, TV, Home y Puente | Sí por lectura; falta en el aparato | Permisos, filtros, providers y actividades están completos |
| 2 | ¿Puede el ícono abrir Guide sin entrada a la portada vieja? | `app/src` no nombraba `PlayerActivity` | **No** | Quitaría funciones. Se agregó «Reproductor» en Biblioteca, provisional hasta la etapa 5 |
| 3 | (hallazgo) Tocar el ícono puede cerrar el video | `MainActivity` y `PlayerActivity` eran `singleTask` en la misma tarea | Corregir y probar | `singleTop`; falta comprobar en la TCL |
| 4 | (hallazgo) El trabajo 51 de los avisos puede chocar con WorkManager en Android 11 | Mismo programador y mismos números | Corregir | WorkManager usa del 10.000 en adelante |
| 5 | ¿Marcar hasta el 8 si iba en el 3 y vio el 8 completo? | El seguimiento es un solo número: marcar 8 dice que vio del 4 al 7; el Recap suma el máximo y no resta al deshacer | **No** | El siguiente se marca solo, con Deshacer. Si se salta capítulos, se pregunta «¿Marcar hasta el 8?»; sin respuesta no marca. Nacho puede cambiarlo |
| 6 | (hallazgo) Lo visto sumaba repeticiones | Retroceder y volver a ver sumaba dos veces | Corregir | Se cuentan tramos distintos; al marcar empieza de cero; ending válido desde el 75 % |
| 7 | (pendiente) ¿La parte 2 de AnimeAV1 viene numerada desde 1 o sigue la cuenta? | Sin comprobar en el sitio | Falta probar | Al unir con la biblioteca se usa el primer número de la lista del sitio |

## Revisión del lote del núcleo (23/12, representante nuevo: el primero ya había terminado; leyó este archivo antes)

Veredicto: **no**, hasta arreglar la prueba mal nombrada; después, «falta probar».

| Hallazgo | Qué se hizo |
|---|---|
| Grave: `PreferenciasTest` usaba una clase que no existe (`ReglasReglasPreferencias`) | Corregido (error al renombrar) |
| Medio: `mergeParts` perdía el progreso si solo seguías la parte 2 | Corregido con `domain/Unir.kt` y pruebas (CAMBIOS 47) |
| Medio: temporada ya unida + parte nueva bajaba a 12 | Corregido igual; la fila principal reconoce que ya estaba unida |
| Medio: `Db` escribe el seguimiento al sincronizar, fuera de Biblioteca | Anotado como excepción en ARQUITECTURA.md; pasa a Biblioteca en la etapa 6 |
| Menor: lectura fallida de vistos se guardaba como vacía; carrera con la importación | Corregido con un contador (CAMBIOS 48) |
| Menor: la puerta se llama desde el hilo principal de `:web` | Falta probar en la tele (matar el proceso principal con el navegador abierto) |
| Menor: faltan pruebas de importar una sola vez, transacción y v8→v9 | Pendiente: necesitan la base real; se comprueban en los aparatos |

Sobre la decisión 7: marcar solo usa el número de MyAnimeList de la parte. Si AnimeAV1 numera la parte 2 desde 1, suma las anteriores. Si sigue la cuenta (13, 14…), el número no cabe en la parte y **no marca**. Nunca marca mal; en el peor caso no marca.

## Herramientas de IA nuevas (etapa 7, adelantada)
- `player_viendo`, `player_proximos` y `player_marcar` quedan listas en la rama, en tres lugares: Mochi Play (`ProveedorIA` + `GuiaIA`), la app Mochi Puente (lista de acciones permitidas) y el worker (`modulos/player.js`, 80 pruebas en verde).
- **No están activas:** el worker solo se publica desde `main`, y la app Mochi Puente necesita su propia versión nueva. Queda para cuando Nacho apruebe pasar a `main`.
- Se llaman `player_*` (y no `guia_*` como decía el plan) porque el puente exige ese prefijo en cada herramienta del módulo.

- Si una compilación o prueba pasa de una hora, un vigilante la corta y un agente ECC revisa si estaba trabada.
- Sin emuladores de GitHub: se prueba en su celular y en la TCL. Se quitaron el flujo y sus scripts.

## Revisión del lote 60–81 (Inicio, IA por biblioteca, cartelera)
- **Respuesta:** «no» hasta arreglar «Seguir viendo» (mostraba un capítulo viejo), más 4 hallazgos medios y 5 menores, y 4 frases de CAMBIOS que prometían más que el código.
- **Hecho:** arreglados 1 a 9 (CAMBIOS 90–98) y corregido el texto de 60, 61 y 66. Revisión en GitHub en verde.
- **Queda para probar en aparato:** Atrás desde «Seguir viendo» y desde una película, en el celular y en la TCL; memoria de la TCL cuando Inicio lee Muvix (abre un WebView). Ese es el hallazgo 10.

## Ronda 3 (lote 113–146, ~06:15)

**Pregunta:** ¿se puede compilar el lote de botones quitados, Explorar sin escribir, Calendario › Cine, Biblioteca Canales y Videos?
**Respuesta del representante:** no todavía. Pidió corregir primero Calendario › Cine, que mostraba «ningún estreno» mientras cargaba.
**Corregido (147–154):**
- Cine muestra «cargando» y tiene «Reintentar».
- «Sin estado» en Biblioteca, porque las series sin seguimiento habían quedado sin lugar.
- Atrás desde una lista con un video debajo.
- Conteo de canales sin leer la lista entera.
- Explorar no lee listas si no hay favoritos.
- Se acepta `www.`.
- Una lista .m3u que falla vuelve a Mochi Play.
- LEEME.
**Queda para la etapa 4:** Más › Información › Atrás cierra todo el panel en vez de volver a «Más».
**Duda para Nacho:** la tabla decía «Actualizar (cartelera y estrenos)», y también se quitó el «Actualizar» del calendario de anime. La función sigue: se renueva sola pasada una hora y hay «Reintentar» si falla.

## Ronda 4 (lote 147–162, ~06:50)

**Respuesta del representante:** no. Hubo tres fallas graves.
- La unión de avisos podía dejar en conflicto el respaldo de Guide.
- Podía apagar todos los avisos si tras actualizar no se abre el ícono.
- Atrás desde «Canales» cerraba el reproductor.

**Decisión:** se deshizo la unión de avisos (155–161, revert 9897d22). El «Avisarme» de la 5.7 sigue igual y se arregló Atrás (163–164). No se puede cerrar sin Nacho, porque perdería una función que no está en ninguna tabla: silenciar los avisos de una serie sin sacarla de «Viendo».

**Pregunta para Nacho:** ¿quieres poder silenciar los avisos de una serie sin sacarla de «Viendo», con el botón y por voz?
- (A, recomendada) Sí, con «silenciar» por serie.
- (B) Basta con ponerla en Pausa.

**Al rehacerlo:**
- Programar el revisor al actualizar (MY_PACKAGE_REPLACED).
- Que el respaldo gane sobre una serie migrada vacía (Respaldo.plan, con prueba).
- Éxito solo si la serie queda en Viendo (no tocar «Volviendo a ver»).
- Buscar también por id de AniList.
- Decir qué no se pudo migrar.
- Airi no debe contar el registro viejo.
