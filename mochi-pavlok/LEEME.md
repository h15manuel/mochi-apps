# Mochi Pavlok

Reemplazo propio de la app de Pavlok para lo que se usa de verdad: **despertador** y **avisos por notificación**
(estilo Rutinas de Samsung). Habla **directo por Bluetooth** con la Pavlok 3, sin internet ni nube.
Reemplaza a la app oficial (probado sin ella: conecta, lee, escribe alarmas y manda estímulos).

**Versión actual: 1.3 (versionCode 25) — 22/12/2026**, paquete `com.mochi.pavlok` (hasta la 1.1, `com.casita.pavlok`).

## Control por IA (MCP, vía Mochi Puente) — nuevo en 1.3
Apagado por defecto: **Ajustes › «Permitir que la IA controle esta app»**. Solo Mochi Puente (misma llave `mochi`,
permiso de firma `com.mochi.pavlok.permission.PUENTE` + revisión del paquete) entra por `content://com.mochi.pavlok.puente`
(`ProveedorIA.java`). Herramientas MCP (worker `mochi-puente/worker/src/modulos/pavlok.js`):
- `pavlok_estado`: conectada, batería, pausa, si suena una alarma.
- `pavlok_alarmas` / `pavlok_reglas`: solo lectura (las reglas sin remitentes ni palabras). Las alarmas se cambian en la app.
- `pavlok_avisar`: **solo vibrar o pitido**, 5–100 %, 1–5 veces; máximo 1 cada 5 s y 20 por hora. **Nunca zap.**
- `pavlok_detener`: detiene la alarma que suena (si no suena, no hace nada).
- `pavlok_pausar_avisos`: pausar sí; reanudar solo si no hay reglas con zap activas (eso lo decide Nacho en la app).
Sin claves, sin vincular la pulsera, sin cambiar botones ni el zap máximo.

**1.2 (17/12/2026):**
- **Seguridad de la pulsera:** los zaps ya no quedan «en espera»: si la pulsera no está conectada se descartan (antes se
  guardaban hasta 2 min y salían todos juntos al reconectar, aunque ya hubieras apagado la alarma). Lo demás (vibrar,
  pitido) guarda solo el último aviso y por 10 s. Apagar la alarma o «Pausar avisos» borra lo que estaba en espera.
- **Detener:** la orden de parar va primero en la cola y se repite cada 3 s (hasta 30 s) mientras la pulsera siga
  sonando. La notificación «Detener» ya no desaparece si la orden no pudo salir.
- **Reconexión:** con el error 133 de Samsung ya no reintenta sin parar (espera 3 s, 6 s… hasta 60 s); si la pulsera
  no muestra sus servicios, reconecta en vez de quedar «Conectando…» para siempre.
- La pantalla de pruebas (`Instruccion`) ya no la puede abrir otra app.
- Se compila y firma en GitHub Actions con la llave `mochi` (`.github/workflows/mochi-pavlok.yml`); ya no se compila en
  el teléfono. La 1.1 agregó la pantalla de batería y mejoras al buscar la pulsera.
- Al instalar: dar acceso a notificaciones (`adb shell cmd notification allow_listener com.mochi.pavlok/com.mochi.pavlok.Oyente`)
  y volver a configurar los botones: la app no puede leerlos de la pulsera (el botón central trae **zap** de fábrica).

## Qué hace
- **Pulsera**: la busca (o la toma de las emparejadas), se conecta y se reconecta sola (servicio en primer plano).
  Muestra batería y firmware. Diagnóstico: servicios, «Leer todo», «Reconectar» y registro.
- **Probar**: vibración, pitido o zap con la intensidad que elijas.
- **Avisos por notificación**: reglas estilo Rutinas, tarjeta **Si…** (app; **De** persona/grupo solo en apps de
  mensajería; **Y el mensaje dice** palabras) y tarjeta **Entonces…** (vibración/pitido/zap, intensidad, veces).
  Mensajería = lista conocida (WhatsApp, Telegram, Signal, Mensajes…) + cualquier app que mande notificaciones tipo chat.
  Solo en esas apps se leen y guardan nombres (en el teléfono), para tocarlos en «Te escribieron hace poco».
  Sin mayúsculas ni tildes, separadas por coma; las reglas con palabras ganan a las generales.
  Siempre ignora las notificaciones fijas (música, descargas: se reenvían a cada rato) y repeticiones del mismo texto.
- **Despertador**: las alarmas se guardan **dentro de la pulsera** (suenan con el teléfono apagado): hora, días,
  nombre, vibración/pitido/zap en % (0 = apagado), cada cuánto repite y posponer. Sin «garantías».
  **La pulsera manda**: en cada conexión pone su reloj en hora, manda los cambios pendientes (si los hay) y lee sus alarmas.
- **Botones de la pulsera**: qué hace la presión rápida y la pulsación larga de cada uno de los 3 botones
  (vibrar / bip / zap con intensidad y repeticiones, o nada). Al guardar, la pulsera vibra 2 veces para confirmar.
- **Temporizador y cronómetro**: corren en la pulsera (sin teléfono). Duración, intervalos (vibrar/bip/zap, %, «cada N»
  o «una vez a los N» seg/min), guardar, iniciar/pausar/reanudar/detener y reloj en vivo. Se pueden asignar a los botones
  superior y del fondo (el central no: su pulsación larga los detiene).
- **Seguridad**: zap máximo global (nada lo supera), espera mínima entre avisos de una regla, pausar avisos.

## Cómo usarla bien (lo que salió de las pruebas del 14/12/2026)
- **Detener la alarma**: aprieta cualquier botón de la pulsera (o «Detener» en la notificación). La pulsera NO se
  detiene sola: le avisa al teléfono y Mochi manda «detener». **Con el teléfono apagado o sin Bluetooth la alarma
  sigue sonando** (probado: >1 min). No apagar el teléfono de noche.
- **Botones**: la presión de un botón también ejecuta lo que tenga asignado. Por eso el botón del medio (corto) quedó
  en «Nada»: si tuviera zap, apagar la alarma con él daría zap.
- **Temporizador por botón**: corre en la pulsera sin teléfono; se detiene manteniendo el botón del medio.
- Pruebas guiadas: `adb shell am start -n com.mochi.pavlok/.Instruccion --es titulo "…" --es texto "…" --ei cuenta 3`
  muestra una instrucción con cuenta regresiva y lo que avisa la pulsera (solo texto, no cambia nada).

## Protocolo (Pavlok 3, modelo «Pavlok-S», firmware 6.10.4)
Servicio `156e1000-a300-4fea-897b-86f698d74461`:
- `00001001-…` vibrar y `00001002-…` pitido: `[0x80+veces, 0x0c, intensidad 5-100, tiempoOn, tiempoOff]` (la app oficial usa tiempo 0x16 ≈ 500 ms)
- `00001003-…` zap: `[0x80+veces, intensidad 5-100]` (misma escala que la app oficial: 5 % = `05`, 100 % = `64`)
- Batería `2a19`, modelo `2a24`, firmware `2a26`.
La pulsera está emparejada (cifrada) en el sistema; no pide clave extra.

### Alarma interna (suena con el teléfono apagado)
Vive en la pulsera como archivo «Single 1», con **un bloque `HA` por alarma** (probado con 3; `ID` 1, 2, 3…). Servicio `156e5000`: `5001` comandos, `5002` datos.
- Leer: `5001 ← 06 00 <nombre>` → llega por avisos de `5001`.
- Escribir: `5001 ← 01 00 <nombre>`, `5002 ←` archivo en trozos de 20 B, `5002` responde `00 00 00 00`, `5001 ← 00 00 <nombre>`.
- Archivo TLV (etiqueta ASCII 2 B + largo 2 B LE): `AH` + CRC | `AP` nombre | `HA` { `AN` nombre, `TM` 00 min hora ff (BCD),
  `WD` días, `WI` intervalo s, `SN` posponer, `AO` activa, `MH{MC}` vibrar, `PH{PC}` pitido, `ZH{ZC}` zap, `ID` }.
- CRC-16/CCITT-FALSE (0x1021, init 0xFFFF) sobre todo el archivo con el CRC en cero.
- Reloj `1005`: seg min hora día díaSemana(lunes=1) mes año en BCD + zona en cuartos de hora (f4 = −3 h).
- `200a`: próxima alarma.

### Botones (`7001`, servicio `156e7000`)
`02 <botón> <acción> …` · botón: `01` sup rápida, `02` central rápida, `03` fondo rápida, `04` sup larga, `05` central larga, `06` fondo larga.
Acción: `01` vibrar / `02` bip + `[0x40+veces, 0c, intensidad, 16, 16]` · `03` zap + `[0x40+veces, intensidad]` · `10` encontrar teléfono · `ff` nada.
Acción `11 02 10 <02 temporizador | 01 cronómetro>` = iniciar/detener (no en el botón central).
La app oficial siempre manda intensidad 100 % y después vibra `82 0c 64 16 16` (1001) para confirmar. La pulsera no deja leer la configuración.

### Temporizador y cronómetro (`7001`)
- Configurar: `22 <largo LE 2B> <13 temporizador | 12 cronómetro> f5 <n> 01 <duración> f0 <4·k> {estímulo, 0x20+%/5, seg LE con bit 15 = «una vez»}…`
  Duración: < 128 s → 1 byte; si no, 2 bytes BE = `0x8000 + (s − 128)` (5 min = `80 ac`, 1 h = `8d 90`). Cronómetro: duración 0.
- Control: `13 03 11 02 <11 iniciar · 13 pausar · 14 reanudar · 12 detener> <02 temporizador | 01 cronómetro>`.
- Estado (aviso `2002`): `0d <cuál> <80 corriendo · 40 pausado · 10 paso de intervalo> <segundos LE>`.
- **Cómo suena**: un estímulo por disparo, separados por `WI` (intervalo): vibración → pitido → zap → vibración…
  hasta que se detiene. Cada estímulo: primer byte = 0x80 + veces (`83` = 3 vibraciones, `84 5a` = 4 zaps al 90 %).
- **Estado** (`5003`, avisos): `56 00 00 00` reposo · `54 00 01 00` sonando (llega en cada disparo) · `56 00 01 00` detenida.
- **Detener**: `5001 ← 02 00`. El botón de la pulsera NO la detiene solo: manda un aviso `2002: 0a …` y la app debe
  responder con `02 00` (verificado 14/12: sin respuesta, la alarma siguió 2,5 min con los botonazos).
- Días: 4.º byte de `TM`: bit 0 = domingo, bit 1 = lunes … bit 6 = sábado, bit 7 = se repite (`ff` = todos, `e8` = mié+vie+sáb).
- `AO` = forma de apagarla / garantías (01 normal; 4a con garantías), `SN` posponer, `SM` y `JL` = datos de garantías (se conservan tal cual).
- No hay campo «apagada»: Mochi saca del archivo las alarmas que apagas.

## Cómo compilar
Lo compila GitHub Actions (`.github/workflows/mochi-pavlok.yml` → `build.sh`: aapt2 + javac + d8, sin Gradle) y lo firma
con la llave `mochi` de los secretos. `main` publica la release `mochi-pavlok-<versión>-b<n>`.

## Cómo instalar
```
adb install -r -g MochiPavlok-1.2-b<n>.apk   # bajada de Releases
adb shell cmd notification allow_listener com.mochi.pavlok/com.mochi.pavlok.Oyente
adb shell dumpsys deviceidle whitelist +com.mochi.pavlok
```

## Cambios
- **1.3** (22/12/2026): control por IA vía Mochi Puente (ver arriba), revisado con agentes ECC.
- **1.0** (14/12/2026): versión final. Pruebas guiadas en el teléfono (alarma detenida con el botón, temporizador por botón, alarma sin teléfono). Botón del medio sin zap. Se quitó el código de pruebas.
- **0.20** (14/12/2026): pantalla de pruebas guiadas (`Instruccion`); registro de botones y del temporizador.
- **0.19** (14/12/2026): probado en la pulsera desde Mochi: temporizador (iniciar/pausar/reanudar/detener), cronómetro y botón con temporizador. Arreglos: rueda de horas mostraba vacío; opciones largas se achican en vez de partirse.
- **0.18** (14/12/2026): temporizador y cronómetro (pantalla propia y en los botones); protocolo sacado de la app oficial por adb + registro Bluetooth.
- **0.17** (14/12/2026): mismo diseño en toda la app: editor de alarma con tarjetas «Cuándo» → «La pulsera hace», botones con pastillas, títulos y «+» en morado, deslizadores morados.
- **0.15** (14/12/2026): editor de reglas rediseñado (Si… / Entonces…, pastillas, mensajería primero); «De» solo en apps de mensajería; deslizadores morados.
- **0.14** (14/12/2026): reglas con «De quién» (persona/grupo) y «Que el mensaje diga»; nombres recientes por app.
- **0.13** (14/12/2026): pantalla «Botones de la pulsera» (protocolo sacado manejando la app oficial por adb y comparando con el registro Bluetooth).
- **0.12** (14/12/2026): diagnóstico simplificado (sin botones de prueba ni bytes a mano); lee las alarmas de la pulsera en cada conexión; la lista se actualiza sola.
- **0.11** (14/12/2026): sin el interruptor «Ignorar notificaciones fijas» (queda siempre activo).
- **0.10** (14/12/2026): detiene la alarma de la pulsera con su botón o con «Detener» en la notificación; línea de tiempo vibración→pitido→zap y veces por estímulo en el editor; sin tope de zap.
- **0.8** (14/12/2026): sin «Garantías»; todas las alarmas van a la pulsera; se reconecta sola al apagar/prender el Bluetooth; probado sin la app oficial.
- **0.7** (14/12/2026): pulsos de 500 ms y mínimo 5 % iguales a la app oficial (comparado con sus pruebas de 5 % y 100 %).
- **0.6** (14/12/2026): días confirmados; «AO» ya no se toma como activa; vuelve a traer las alarmas de la pulsera; botón para comparar Mochi con la pulsera.
- **0.5** (14/12/2026): varias alarmas en la pulsera (lista completa, CRC validado); trae las alarmas de la pulsera al conectarse; conserva campos desconocidos.
- **0.4** (14/12/2026): editor de alarma nuevo (días en círculos, nombre, vibración/pitido/zap en %, garantías); guarda la alarma en la pulsera y reintenta al conectar; el teléfono queda como respaldo opcional.
- **0.3** (14/12/2026): lee y escribe la alarma interna de la pulsera y pone su reloj en hora (diagnóstico; validado reescribiendo la alarma idéntica).
- **0.2** (14/12/2026): diagnóstico con lectura de todas las características y handles.
- **0.1** (14/12/2026): primera versión: conexión directa, prueba, reglas por notificación, despertador con zap, diagnóstico.
