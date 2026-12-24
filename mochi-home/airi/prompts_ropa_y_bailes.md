# Airi — prompts para ropa nueva y bailes con poses nuevas

Están hechos en el mismo formato que usaste para Airi v3 (`airi_v3/prompts/`), así que el pipeline de ChatGPT funciona igual.
Adjunta siempre `references/canonical-base.png` como referencia de identidad.

**Cómo se usa cada traje:**
1. Genera primero la **base** del traje (prompt de abajo) y apruébala.
2. Genera las 11 filas usando los prompts de `airi_v3/prompts/rows/`. Lo único que cambia es la línea `Identity:`: reemplázala por la del traje.
3. Arma la hoja igual que antes (8×11 cuadros de 192×208). Me la pasas y yo la integro en Mochi Home como traje elegible. En la tele solo se carga el traje puesto, así que no gasta memoria extra.

Los colores de pelo de la versión 6.15 también funcionan sobre los trajes nuevos si el pelo sigue siendo castaño con mechones turquesa.

---

## Trajes

### 1. Pijama (para la noche)
**Identity:**
> Mujer adulta waifu anime original inspirada en energía streamer y cosplay, sin copiar a persona real. Pelo castaño oscuro con mechones turquesa, recogido cerca de hombros, ojos marrones, lentes redondos finos. Pijama de dos piezas color lavanda pastel con estampado de nubes blancas pequeñas: camisa abotonada manga larga y pantalón largo holgado. Pantuflas blancas esponjosas. Estilo sticker anime de cuerpo entero. Al revisar ajusta los lentes.

### 2. Invierno (abrigo, bufanda y gorro)
**Identity:**
> Mujer adulta waifu anime original inspirada en energía streamer y cosplay, sin copiar a persona real. Pelo castaño oscuro con mechones turquesa, suelto bajo el gorro, ojos marrones, lentes redondos finos. Gorro de lana color crema con pompón, bufanda gruesa lavanda, abrigo corto acolchado blanco cerrado, falda negra, medias opacas, botines café. Estilo sticker anime de cuerpo entero. Al revisar ajusta los lentes.

### 3. Fiestas Patrias (huasa)
**Identity:**
> Mujer adulta waifu anime original inspirada en energía streamer y cosplay, sin copiar a persona real. Pelo castaño oscuro con mechones turquesa, trenza al costado, ojos marrones, lentes redondos finos. Vestido de huasa chilena: blusa blanca, falda amplia roja con flores pequeñas, delantal blanco corto, pañuelo blanco en una mano, zapatos negros de tacón bajo. Estilo sticker anime de cuerpo entero. Al revisar ajusta los lentes.

### 4. Verano
**Identity:**
> Mujer adulta waifu anime original inspirada en energía streamer y cosplay, sin copiar a persona real. Pelo castaño oscuro con mechones turquesa, tomado en cola alta, ojos marrones, lentes redondos finos. Polera blanca holgada con dibujo de helado, short de mezclilla, sombrero de paja, sandalias blancas. Estilo sticker anime de cuerpo entero. Al revisar ajusta los lentes.

### Prompt de la base (igual para todos; pega la Identity del traje)

```
Create one clean full-body reference sprite for ChatGPT pet Airi.

Pet identity: <PEGA AQUÍ LA IDENTITY DEL TRAJE>
Use the attached canonical base only to keep the same face, eyes, glasses, hair, body proportions and art style; change only the outfit.
Style: Pet-safe sprite: compact full-body mascot, readable in a 192x208 cell, clear silhouette, simple face, stable palette/materials, and crisp edges for chroma-key extraction. Style `sticker`: Polished sticker mascot with bold clean shapes, crisp outline, flat colors, and minimal highlight detail.

Place a single centered pose on a perfectly flat pure magenta #FF00FF chroma-key background. Keep the full pet visible, compact, readable at 192x208, and easy to animate. Preserve approved reference identity cues. No scenery, text, borders, checkerboard transparency, shadows, glows, detached effects, or extra props. Keep #FF00FF and close colors out of the pet, props, highlights, and effects.
```

---

## Bailes con poses nuevas (filas extra)

Los bailes de la 6.15 usan los cuadros que ya existen. Con estas 3 filas extra, Airi tendría poses de baile de verdad. Van como filas 11, 12 y 13 de la hoja (debajo de las 11 actuales). Cuando me la pases, las conecto al motor de bailes, que ya marca el ritmo, los rebotes y las vueltas.

### Fila 11 · `dance-groove` (8 cuadros)
```
Create one horizontal animation strip for ChatGPT pet `airi`, state `dance-groove`.

Use the attached canonical base for identity. Use the attached layout guide only for slot count, spacing, centering, and padding; do not draw the guide.

Output exactly 8 full-body frames in one left-to-right row on flat pure magenta #FF00FF. Treat the row as 8 invisible equal-width slots: one centered complete pose per slot, evenly spaced, with no overlap, clipping, empty slots, labels, or borders.

Identity: same pet in every frame: <IDENTITY DEL TRAJE>. Preserve silhouette, face, proportions, markings, palette, material, style, and props.
Style: Pet-safe sprite: compact full-body mascot, readable in a 192x208 cell, clear silhouette, simple face, stable palette/materials, and crisp edges for chroma-key extraction. Style `sticker`: Polished sticker mascot with bold clean shapes, crisp outline, flat colors, and minimal highlight detail.
Animation continuity: keep apparent pet scale and baseline stable within the row. Feet stay on the same ground line.

State action: Happy pop dance loop on the beat: frame 1 both arms down, hips left; frame 2 right arm up pointing to the sky, hips right; frame 3 both arms up, small bounce; frame 4 left arm up pointing, hips left; frame 5 hands on hips, knee bent; frame 6 both arms out to the sides; frame 7 clap in front of chest; frame 8 return to frame 1. Joyful smiling face.

State requirements:
- Show the dance through body and limb poses only.
- Do not draw music notes, motion arcs, lines, sparkles, symbols, or floating effects.

Clean extraction: crisp opaque edges, safe padding, no scenery, text, guide marks, checkerboard, shadows, glows, motion blur, speed lines, dust, detached effects, stray pixels, or chroma-key colors inside the pet.
```

### Fila 12 · `spin` (8 cuadros, vuelta completa de verdad)
Igual que el anterior, cambiando el estado y la acción:
```
State action: Full 360° turn in place: frame 1 front view; frame 2 three-quarter view turning right; frame 3 right side profile; frame 4 three-quarter back view; frame 5 back view (hair visible, face hidden); frame 6 three-quarter back view from the left; frame 7 left side profile; frame 8 three-quarter front view. Arms slightly open for balance, same height and baseline in every frame.
```

### Fila 13 · `cueca` (6 cuadros, con pañuelo)
```
State action: Chilean cueca dance loop holding a small white handkerchief in the right hand: frame 1 handkerchief raised above the head, left hand on the waist; frame 2 small step to the right, handkerchief circling; frame 3 half turn, looking over the shoulder; frame 4 handkerchief low at hip height, playful smile; frame 5 small stomp (zapateo) with knee lifted; frame 6 handkerchief raised again. The handkerchief stays attached to the hand (not floating).
```
