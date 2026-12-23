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

## Reglas nuevas de Nacho
- Si una compilación o prueba pasa de una hora, un vigilante la corta y un agente ECC revisa si estaba trabada.
- Sin emuladores de GitHub: se prueba en su celular y en la TCL. Se quitaron el flujo y sus scripts.
