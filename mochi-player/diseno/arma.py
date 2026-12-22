#!/usr/bin/env python3
"""Arma la base de diseño para otras apps a partir de Mochi Play, que es donde vive el diseño.
Uso: python3 arma.py            -> actualiza src/ desde la app
     python3 arma.py <carpeta>  -> además deja ahí la carpeta lista para compartir y su zip"""
import base64, os, re, shutil, sys, zipfile
AQUI = os.path.dirname(os.path.abspath(__file__)); RAIZ = os.path.dirname(AQUI)
UI = RAIZ + '/app/src/main/java/com/mochi/guide/ui/'
SRC = AQUI + '/src/main/java/com/mochi/diseno/'
lee = lambda f: open(f, encoding='utf-8').read()

def escribe(f, t):
    os.makedirs(os.path.dirname(f), exist_ok=True); open(f, 'w', encoding='utf-8').write(t)

def limpia(t):
    t = t.replace('package com.mochi.guide.ui', 'package com.mochi.diseno').replace('import com.mochi.guide.R\n', '')
    t = re.sub(r'^import com\.mochi\.guide\..*\n', '', t, flags=re.M)
    t = re.sub(r'^.*AiriEventos.*\n', '', t, flags=re.M)
    t = re.sub(r'^\s*// Airi .*\n', '', t, flags=re.M)
    return t.replace('Mochi Play', 'la app').replace('ajustás', 'ajustas').replace('apretás', 'aprietas').replace('.esPanel()', '')

def pieza(t, nombre):
    """Una función o clase de primer nivel, con su comentario y sus anotaciones."""
    l = t.split('\n')
    i = next(n for n, x in enumerate(l) if re.match(r'(internal |private )?(fun|object|class) (<T> )?(Modifier\.)?' + nombre + r'\b', x))
    a = i
    while a > 0 and l[a-1].strip() and (l[a-1].startswith('@') or l[a-1].startswith('/**') or l[a-1].startswith(' *')): a -= 1
    b, hondo = i, 0
    while True:
        hondo += sum(l[b].count(c) for c in '({[') - sum(l[b].count(c) for c in ')}]')
        if hondo == 0 and not l[b].rstrip().endswith('=') and not (b + 1 < len(l) and l[b+1].startswith((' ', ')', '}'))): break
        b += 1
    return '\n'.join(l[a:b+1]) + '\n'

comp, aj = lee(UI + 'Components.kt'), lee(UI + 'SettingsScreen.kt')
# Primero los de Components: si dos se llaman igual (hay dos «offset»), manda el suyo.
imports = [x for t in (comp, aj, lee(UI + 'SettingsCards.kt')) for x in re.findall(r'^import (?!com\.mochi|androidx\.compose\.material\.icons).*$', t, flags=re.M)]
QUITA = re.compile(r'\.(alpha|blur|asAndroidBitmap|KeyboardOptions|collectAsState)$')

tema = limpia(lee(UI + 'Theme.kt')).replace('fun AppTheme(', 'fun MochiTema(')
tema = re.sub(r'^val LocalGraph.*\n\n?', '', tema, flags=re.M)
escribe(SRC + 'Tema.kt', tema)
escribe(SRC + 'TonoLimpio.kt', limpia(lee(UI + 'TonoLimpio.kt')).replace('internal fun', 'fun'))
escribe(SRC + 'Movimiento.kt', limpia(lee(UI + 'Motion.kt')))
escribe(SRC + 'Hoja.kt', limpia(lee(UI + 'Hoja.kt')))
aviso = limpia(lee(UI + 'Aviso.kt')); aviso = aviso[:aviso.index('/** «Deshacer» se puede tocar después')]
aviso = aviso.replace('import kotlinx.coroutines.launch\n', '').replace('internal object Avisador', 'object Avisador')
escribe(SRC + 'Aviso.kt', aviso)

nombres = ['anchoTele', 'focusRing', 'clickFoco', 'filaFoco', 'FocoSurface', 'GlassCard', 'PrimaryButton', 'GhostButton', 'Boton', 'RoundIconButton', 'BotonTexto',
           'elegirAlEnfocar', 'TeclaTele', 'volverAlElegido', 'Pill', 'rememberToque', 'PillRow', 'quedaEnLaFila', 'MemoriaFila', 'rememberMemoriaFila', 'entraDondeEstaba', 'enFila',
           'ProgressLine', 'SectionTitle', 'Siluetas', 'EmptyNote', 'toast', 'TextoJusto', 'FitText', 'tarjetaClic', 'anilloPortada', 'tecladoConOk', 'elegidoFondo', 'elegidoTexto', 'acento']
cuerpo = '\n'.join(pieza(comp, n) for n in nombres)
todo = {f: lee(UI + f) for f in sorted(os.listdir(UI))}
extra = '\n'.join(pieza(next(t for t in todo.values() if re.search(r'^(internal |private )?fun ' + n + r'\b', t, flags=re.M)), n) for n in ['ToggleRow', 'MochiSwitch', 'coloresCampo', 'tecladoOpciones'])
main = lee(RAIZ + '/app/src/main/java/com/mochi/guide/MainActivity.kt')
barra = pieza(main, 'BottomBar').replace('private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit,', 'fun BarraAbajo(secciones: List<Seccion>, actual: Int, onSelect: (Int) -> Unit,')
for a, b in (('Tab.entries.indexOf(current)', 'actual'), ('Tab.entries.forEach { t ->', 'secciones.forEachIndexed { i, t ->'), ('t == current', 'i == actual'), ('onSelect(t)', 'onSelect(i)'), ('Tab.entries.size', 'secciones.size')):
    assert a in barra, a
    barra = barra.replace(a, b)
imp_main = {x for x in re.findall(r'^import (?!com\.mochi).*$', main, flags=re.M) if re.search(r'\.(drawBehind|Brush|selectable|navigationBarsPadding|fillMaxWidth|fillMaxHeight)$', x)}
imps = list(dict.fromkeys(imports + sorted(imp_main | {'import androidx.compose.ui.draw.drawBehind', 'import androidx.compose.ui.graphics.Brush', 'import androidx.compose.foundation.selection.selectable', 'import androidx.compose.foundation.layout.navigationBarsPadding'})))
vistos, unicos = set(), []
for x in imps:
    k = x.split('.')[-1]
    if QUITA.search(x) or k in vistos and k not in ('getValue', 'setValue'): continue
    if k not in ('getValue', 'setValue') and not re.search(r'\b' + re.escape(k) + r'\b', cuerpo + extra + barra): continue
    vistos.add(k); unicos.append(x)
escribe(SRC + 'Piezas.kt', limpia('package com.mochi.guide.ui\n\n' + '\n'.join(sorted(unicos)) + '\n\n' + cuerpo + '\n' + extra.replace('internal fun', 'fun') + '''
/** Una sección de la barra de abajo. */
class Seccion(val label: String, val icon: ImageVector)

/** La barra del teléfono: de tres a cinco secciones, con una píldora que se desliza a la elegida. */
''' + barra))
shutil.copytree(RAIZ + '/app/src/main/res/anim', AQUI + '/src/main/res/anim', dirs_exist_ok=True)
estilos = lee(RAIZ + '/app/src/main/res/values/styles.xml')
escribe(AQUI + '/src/main/res/values/styles.xml', re.sub(r'    <style name="Anime".*?</style>\n', '', estilos, flags=re.S))
os.makedirs(AQUI + '/src/main/assets/fuentes', exist_ok=True)
for f in ('Quicksand.ttf', 'Quicksand-LICENCIA.txt'): shutil.copy(RAIZ + '/motor/src/main/assets/fuentes/' + f, AQUI + '/src/main/assets/fuentes/' + f)

# Los mismos colores para lo que no es Android.
pal = re.findall(r'val (\w+) = Color\(0x([0-9A-F]{2})([0-9A-F]{6})\)', tema[tema.index('object Pal'):tema.index('/** Las cuatro formas')])
css = ':root {\n' + ''.join(f'  --{n[0].lower() + n[1:]}: #{c}{"" if a == "FF" else a};\n' for n, a, c in pal)
css += '''  --chica: 12px; --portada: 20px; --tarjeta: 28px; --completa: 999px;
  --pantalla: 32px; --seccion: 20px; --titulo: 17px; --texto: 15px; --detalle: 13px; --minimo: 12px;
}
'''
escribe(AQUI + '/web/colores.css', css)

if len(sys.argv) > 1:
    d = sys.argv[1]; os.makedirs(d, exist_ok=True)
    for x in ('codigo', 'web'): shutil.rmtree(os.path.join(d, x), ignore_errors=True)
    shutil.copytree(AQUI + '/src/main', d + '/codigo/src/main')
    shutil.copy(AQUI + '/build.gradle.kts', d + '/codigo/build.gradle.kts')
    shutil.copy(AQUI + '/src/test/java/com/mochi/diseno/ReglasTest.kt', d + '/codigo/ReglasTest.kt')
    os.makedirs(d + '/web'); shutil.copy(AQUI + '/web/colores.css', d + '/web/')
    letra = base64.b64encode(open(AQUI + '/src/main/assets/fuentes/Quicksand.ttf', 'rb').read()).decode()
    escribe(d + '/MUESTRA.html', lee(AQUI + '/web/muestra.html').replace('/*COLORES*/', css).replace('LETRA64', letra))
    for f in ('LEEME.md', 'DISENO.md', 'PARA-LA-IA.md'): shutil.copy(f'{AQUI}/{f}', d)
    z = d + '/Mochi-Diseno.zip'
    with zipfile.ZipFile(z, 'w', zipfile.ZIP_DEFLATED) as zf:
        for r, _, fs in os.walk(d):
            for f in sorted(fs):
                p = os.path.join(r, f)
                if p != z: zf.write(p, 'Mochi-Diseno/' + os.path.relpath(p, d))
    print(z, os.path.getsize(z) // 1024, 'KB')
