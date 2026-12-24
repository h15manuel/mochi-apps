package com.mochi.guide.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mochi.guide.domain.intentar
import com.mochi.player.Cine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Una película de Muvix Talca: la misma ficha que las demás, con sus días, salas y horarios, y cómo comprar. */
@Composable
fun FichaCine(clave: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val tele = anchoTele()
    var ficha by remember(clave) { mutableStateOf<Cine.Ficha?>(null) }
    var error by remember(clave) { mutableStateOf<String?>(null) }
    var noEsta by remember(clave) { mutableStateOf(false) }
    var intento by remember(clave) { mutableIntStateOf(0) }
    // Al volver a la app se arma de nuevo: las funciones que ya pasaron dejan de ofrecerse.
    val vuelta = vueltas()
    LaunchedEffect(clave, intento, vuelta) {
        error = null
        if (ficha == null) ficha = withContext(Dispatchers.IO) { intentar { Cine.ficha(context, clave, false) }.getOrNull() }
        val r = withContext(Dispatchers.IO) { intentar { Cine.ficha(context, clave, true) } }
        val nueva = r.getOrNull()
        when {
            nueva != null -> { ficha = nueva; noEsta = false }
            r.isSuccess -> noEsta = true
            // Con horarios ya a la vista, un corte de red no los borra.
            ficha?.leida != true -> error = "No pude leer las funciones en muvix.cl. Revisa la conexión."
        }
    }
    var dia by rememberSaveable(clave) { mutableIntStateOf(0) }
    var elegida by remember { mutableStateOf<Triple<Cine.Dia, Cine.Sala, Cine.Funcion>?>(null) }
    val foco = remember { FocusRequester() }
    val f = ficha
    val listo = f?.leida == true || error != null || noEsta
    val volver = LocalFocos.current
    LaunchedEffect(listo) { if (tele && listo && volver.alVolver == null) { kotlinx.coroutines.delay(250); runCatching { foco.requestFocus() } } }
    val lista = rememberLazyListState()
    val margen = Modifier.padding(horizontal = margenFicha())

    Box(Modifier.fillMaxSize()) {
        Fondo(f?.fondo ?: f?.imagen) {
            if (lista.firstVisibleItemIndex > 0) 1f else (lista.firstVisibleItemScrollOffset / (lista.layoutInfo.viewportSize.height * 0.4f).coerceAtLeast(1f)).coerceAtMost(1f)
        }
        LazyColumn(state = lista, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "cabecera") {
                Column(margen.statusBarsPadding().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoundIconButton(AppIcons.Back, "Volver", onBack, modifier = if (f?.leida == true && f.trailer == null && f.dias.isEmpty()) Modifier.focusRequester(foco) else Modifier)
                    Spacer(Modifier.height(if (tele) 40.dp else 96.dp))
                    if (f != null) Cabecera(f, if (f.leida && f.trailer != null) Modifier.focusRequester(foco) else Modifier)
                }
            }
            when {
                f == null && noEsta -> item(key = "no-esta") { EmptyNote("Ya no está en cartelera", "Muvix sacó esta película de su página.", margen, action = { PrimaryButton("Volver", AppIcons.Back, onClick = onBack, modifier = Modifier.focusRequester(foco)) }) }
                error != null -> item(key = "error") {
                    EmptyNote("No pude ver los horarios", error.orEmpty(), margen, action = { PrimaryButton("Reintentar", AppIcons.Refresh, onClick = { intento++ }, modifier = Modifier.focusRequester(foco)) })
                }
                f == null || !f.leida -> item(key = "cargando") { Siluetas("Buscando las funciones de Talca", margen, filas = 3, ancho = 76.dp, alto = 48.dp) }
                f.dias.isEmpty() -> {}
                else -> {
                    val d = dia.coerceIn(0, f.dias.size - 1)
                    item(key = "t-funciones") { SectionTitle("Funciones", margen) }
                    item(key = "dias") {
                        PillRow(padding = PaddingValues(horizontal = margenFicha())) {
                            f.dias.forEachIndexed { i, x -> Pill(x.nombre, i == d, onClick = { dia = i }, count = x.funciones, alEnfocar = true, modifier = if (i == d && f.trailer == null) Modifier.focusRequester(foco) else Modifier) }
                        }
                    }
                    items(f.dias[d].salas, key = { "${f.dias[d].nombre}-${it.nombre}" }) { s -> Horarios(s, margen) { fn ->
                        if (fn.enlace == null) toast(context, "Ese horario no trae un enlace de compra de Muvix") else elegida = Triple(f.dias[d], s, fn)
                    } }
                    item(key = "nota") { Text("${Cine.LUGAR} · se compra en muvix.cl", margen, color = Pal.Muted, fontSize = Letra.Minimo) }
                    item(key = "airi") { AiriEnCine(margen) }
                }
            }
        }
        BarraFicha(lista, f?.titulo, onBack)
    }
    elegida?.let { (d, s, fn) -> if (f != null) Comprar(f.titulo, d, s, fn) { elegida = null } }
}

@Composable
private fun Cabecera(f: Cine.Ficha, foco: Modifier) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
        RemoteCover(f.imagen, null, f.titulo, Modifier.width(96.dp).height(144.dp).clip(Forma.Portada))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(
                f.titulo, style = MaterialTheme.typography.headlineMedium.copy(color = Pal.Text, lineHeight = TextUnit.Unspecified), maxLines = 3, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = Letra.Seccion, maxFontSize = Letra.Pantalla),
            )
            if (f.datos.isNotEmpty()) Text(f.datos, color = Pal.Muted, fontSize = Letra.Detalle)
        }
    }
    f.venta?.let { Text(it, color = acento(), fontSize = Letra.Texto, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp)) }
    // En cartelera la fecha de estreno ya pasó: solo se dice si todavía importa.
    if (f.estreno != null && (f.preventa || f.dias.isEmpty())) Text("Estreno: ${f.estreno}", color = Pal.Muted, fontSize = Letra.Detalle, modifier = Modifier.padding(top = 4.dp))
    if (f.trailer != null) PrimaryButton(
        "Ver tráiler", AppIcons.Play, modifier = (if (anchoTele()) Modifier else Modifier.fillMaxWidth()).padding(top = 12.dp).then(foco),
        onClick = { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(f.trailer))) } catch (e: android.content.ActivityNotFoundException) { toast(context, "No encontré una app para abrir YouTube") } },
    )
    if (f.sinopsis.isNotBlank()) ExpandableText(f.sinopsis, collapsedLines = 4, modifier = Modifier.padding(top = 12.dp))
    if (f.personas.isNotBlank()) Text(f.personas, color = Pal.Muted, fontSize = Letra.Detalle, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
}

/** Una sala con sus horarios. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Horarios(s: Cine.Sala, modifier: Modifier, onElegir: (Cine.Funcion) -> Unit) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(s.nombre, style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                s.funciones.forEach { fn ->
                    FocoSurface(onClick = { onElegir(fn) }, shape = Forma.Completa, color = Pal.Alta, contentColor = if (fn.enlace == null) Pal.Muted else Pal.Text) {
                        Text(if (fn.madrugada) "${fn.hora} madrugada" else fn.hora, style = MaterialTheme.typography.titleMedium, modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                }
            }
        }
    }
}

/** Comprar esa función: en el teléfono se abre la boletería; el código sirve para seguir en otro teléfono (y en la tele, es la forma). */
@Composable
private fun Comprar(titulo: String, d: Cine.Dia, s: Cine.Sala, fn: Cine.Funcion, onCerrar: () -> Unit) {
    val context = LocalContext.current
    // Por el aparato y no por el ancho: un teléfono acostado también compra con un toque.
    val tele = com.mochi.guide.notif.Avisos.esTele(context)
    val px = with(LocalDensity.current) { 220.dp.roundToPx() }
    val qr = remember(fn) { Cine.qr(fn.enlace, px)?.asImageBitmap() }
    Hoja(
        onDismissRequest = onCerrar,
        title = { Text(titulo, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${d.nombre} · ${fn.hora}\n${s.nombre}\n${Cine.LUGAR}", color = Pal.Muted, modifier = Modifier.fillMaxWidth())
                if (qr != null) {
                    // Sin suavizar: los cuadros quedan nítidos y la cámara lo lee al tiro.
                    Box(Modifier.clip(Forma.Portada).background(Color.White).padding(6.dp)) {
                        Image(qr, contentDescription = "Código QR para comprar en muvix.cl", modifier = Modifier.size(220.dp), filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
                    }
                    Text(
                        if (tele) "Escanéalo con la cámara del teléfono para elegir asientos y pagar en muvix.cl" else "O escanéalo con otro teléfono",
                        color = Pal.Muted, fontSize = Letra.Detalle, textAlign = TextAlign.Center,
                    )
                } else Text("No pude crear el código QR.", color = Pal.Muted, fontSize = Letra.Detalle)
            }
        },
        confirmButton = {
            if (tele) BotonTexto(onClick = onCerrar) { Text("Listo") }
            else BotonTexto(onClick = {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fn.enlace))); onCerrar() } catch (e: android.content.ActivityNotFoundException) { toast(context, "No encontré un navegador para comprar") }
            }) { Text("Comprar en Muvix") }
        },
        dismissButton = if (tele) null else ({ BotonTexto(onClick = onCerrar) { Text("Cerrar") } }),
    )
}
