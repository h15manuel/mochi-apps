# Decisiones de la noche del 23/12/2026

Consultas al representante de Nacho (agente ECC) y reglas que Nacho agregó mientras se trabajaba.

| # | Pregunta | Prueba | Respuesta | Motivo y qué se hizo |
|---|---|---|---|---|
| 1 | ¿La base (código en tres módulos) conserva todo lo de la 5.7? | Lectura del manifiesto y de los llamados de Hija, TV, Home y Puente | Sí por lectura; falta en el aparato | Permisos, filtros, providers y actividades están completos |
| 2 | ¿Puede el ícono abrir Guide sin entrada a la portada vieja? | `app/src` no nombraba `PlayerActivity` | **No** | Quitaría funciones. Se agregó «Reproductor» en Biblioteca, provisional hasta la etapa 5 |
| 3 | (hallazgo) Tocar el ícono puede cerrar el video | `MainActivity` y `PlayerActivity` eran `singleTask` en la misma tarea | Corregir y probar | `singleTop`; falta comprobar en la TCL |
| 4 | (hallazgo) El trabajo 51 de los avisos puede chocar con WorkManager en Android 11 | Mismo programador y mismos números | Corregir | WorkManager usa del 10.000 en adelante |

## Reglas nuevas de Nacho
- Si una compilación o prueba pasa de una hora, un vigilante la corta y un agente ECC revisa si estaba trabada.
- Sin emuladores de GitHub: se prueba en su celular y en la TCL. Se quitaron el flujo y sus scripts.
