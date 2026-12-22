# Mochi Diseño

La base para que cualquier IA haga una app nueva con el mismo diseño de Mochi Play.

## Cómo se usa
1. Sube **Mochi-Diseno.zip** al chat de la IA (Claude, ChatGPT o Gemini).
2. Pega el texto de **PARA-LA-IA.md** y escribe abajo qué app quieres.

Para ver cómo se ve, abre **MUESTRA.html**.

## Qué trae
| Archivo | Para qué |
|---|---|
| `MUESTRA.html` | verlo: colores, letras, botones, filas y menú |
| `DISENO.md` | las reglas completas, con medidas |
| `PARA-LA-IA.md` | el texto para pegar |
| `codigo/` | las piezas listas para Android (celular y tele), con una pantalla de ejemplo (`Muestra.kt`) y una prueba que revisa las reglas |
| `web/colores.css` | los mismos colores para páginas y programas de escritorio |

## Para actualizarlo
El diseño vive en Mochi Play. `python3 mochi-player/diseno/arma.py "<esta carpeta>"` rehace todo desde ahí: no se corrige aquí a mano.

La letra es Quicksand, con licencia libre (OFL, incluida). Nada viene del código de Mochy Music, que es GPL-3: solo se tomaron ideas.
