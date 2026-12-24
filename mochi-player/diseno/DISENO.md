# Reglas de diseño de las Mochi Apps

**La idea:** fondo negro, el color lo ponen las imágenes, letra redonda y grande, pocas cosas por pantalla. Tranquila, cariñosa y pareja: un control se comporta igual en toda la app.

## 1. Color (`Pal`)
| Uso | Valor |
|---|---|
| Fondo | `#000000` |
| Tarjetas y filas | `#141416` |
| Botones, filtros y campos | `#1F1F23` |
| Encima de una tarjeta | `#2C2C31` |
| Lo elegido | `#4A4A52` con letra blanca |
| Texto / texto tenue | `#F5F5F7` / `#A6A6AE` |
| Detalle rosado: avance, fechas, enlaces | `#F7CFE0` |
| Peligro | `#FF8A80` sobre `#FF453A` al 20 % |

- El **blanco lleno** es solo del botón principal y del aro de foco.
- Sin bordes en tarjetas ni botones. Una línea fina solo si una imagen oscura se pierde sobre el negro.
- Arriba va **un poco del color de la imagen principal**, que baja parejo hasta el negro cerca de la mitad de la pantalla (`AnimeBackground`). Siempre pasa por `tonoLimpio`: oscuro, sin saturar y nunca café. Al deslizar se apaga.

## 2. Letra (`Letra`)
Quicksand. Solo seis tamaños: **32** pantalla, **20** sección, **17** título, **15** texto, **13** detalle, **12** mínimo. En la tele nada baja de 14. Títulos en negrita y apretados; textos normales.

## 3. Forma (`Forma`) y espacio
- Esquinas: **12** imagen chica, **20** portada, **28** tarjeta y hoja, y **completa** para botones y filtros.
- Espacios: 4, 8, 12, 16, 20, 24, 32. Margen de pantalla: 20 en el celular, 40 en la tele.
- Todo lo que se toca mide al menos 48.

## 4. Un comportamiento por control
| Control | Siempre igual |
|---|---|
| Botón principal (`PrimaryButton`) | blanco, **uno por pantalla** |
| Botón secundario (`GhostButton`) | gris liso |
| Filtro (`Pill`) | gris; el elegido, gris claro |
| ⋮ y mantener apretado | abren la misma `HojaMenu`, con ícono y texto |
| Borrar | rojo suave, al final, y **siempre pregunta** (`HojaConfirmar`, el foco parte en «No») |
| Menús, preguntas y formularios | `Hoja`: sube desde abajo en el celular, centrada en la tele. Nunca ventanas del sistema |
| Aviso corto (`toast`) | propio, arriba, con «Deshacer» cuando corresponde |
| Cargando | `Siluetas` con la forma de lo que viene |
| Vacío o error | `EmptyNote`, con un botón para salir de ahí |
| Apagado | atenuado y con el motivo escrito |

Íconos de trazo de un mismo estilo (`AppIcons`). **Emojis solo en frases con cariño**, nunca en botones ni menús.

## 5. Celular
- Barra de abajo con 3 a 5 secciones y una píldora que se desliza (`BarraAbajo`).
- Lo importante al alcance del pulgar. Vibración corta al elegir.
- La barra oscurece lo que queda detrás: nunca se lee texto sobre texto.

## 6. Tele y control remoto
- Se maneja entero con flechas, OK y Atrás. **El foco siempre se ve**: aro blanco de 3.
- El menú va arriba. Atrás vuelve de a un paso y al mismo lugar donde estabas.
- **↓ y ↑ pasan de fila en fila.** Al entrar a una fila, el foco cae en su primera tarjeta o en la última que usaste (`entraDondeEstaba` + `enFila`).
- **← y → no se salen de la fila** (`quedaEnLaFila`). En un carrusel, los botones de las páginas que no se ven no reciben el foco.
- Pasar por una pestaña con ← → ya la elige; bajar de pasada no cambia nada.
- Dos imágenes oficiales: la **horizontal** de fondo y la **vertical** completa a un lado. Nunca una encima de la otra transparentándose.
- Un campo de texto no abre el teclado al pasar: solo con OK.
- Nada de desenfoques en vivo ni animaciones de fondo: las teles son lentas.

## 7. Movimiento
Resortes suaves (`Motion`). Las tarjetas suben al aparecer y se hunden al tocarlas. Con «Reducir animaciones», todo queda quieto y funciona igual.

## 8. Cómo habla
Español de Chile, de «tú», simple y corto. Dice qué pasó y qué hacer: «No pude cargar la lista. Revisa el internet». Sin palabras técnicas, sin culpar y sin adivinar el género de nadie. Si algo falla, se dice.

## 9. Antes de entregar
- [ ] Un solo botón blanco por pantalla.
- [ ] Ningún color, tamaño o esquina fuera de esta base (`ReglasTest`).
- [ ] Probado con letra grande del sistema y textos largos.
- [ ] Con imagen clara, oscura y sin imagen.
- [ ] Sin internet, vacío y cargando.
- [ ] En la tele: recorrido completo solo con el control, sin que el foco se pierda.
- [ ] Borrar pregunta, y Atrás vuelve al mismo lugar.
