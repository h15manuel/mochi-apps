package com.mochi.guide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochi.guide.enlace.Dispositivos
import com.mochi.guide.enlace.Vinculado
import com.mochi.guide.net.Actualizador

/** Ajustes › Dispositivos: el celular y la tele con la misma biblioteca, directo por el Wi-Fi. */
@Composable
internal fun DispositivosPage() {
    val d = LocalGraph.current.dispositivos
    var menuDe by remember { mutableStateOf<String?>(null) }
    var renombrando by remember { mutableStateOf<Vinculado?>(null) }
    var miNombre by remember { mutableStateOf(false) }
    var quitando by remember { mutableStateOf<Vinculado?>(null) }

    ColumnasAjustes {
        SettingBlock {
            DibujoDosAparatos(d.vinculados.isNotEmpty())
            Text(
                "Lo que ves, tu lista, tus notas y «Seguir viendo» quedan iguales en tus aparatos. Va directo de uno a otro por el Wi-Fi de tu casa: sin cuentas y sin pasar por internet.",
                color = Pal.Muted, fontSize = Letra.Detalle, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
        Hairline()
        Rotulo("Mis dispositivos")
        d.vinculados.forEach { v -> TarjetaDispositivo(v, d.activa) { menuDe = v.id } }
        AgregarPunteado { d.abrirAnadir() }
        Hairline()
        Rotulo("Opciones")
        SettingBlock {
            FilaValor("Nombre de este aparato", "Así lo ven los demás al vincularlo", d.nombre) { miNombre = true }
            Divider()
            ToggleRow("Sincronizar", "Mientras Mochi Play está abierto en los dos", d.activa) { d.ponerActiva(it) }
            Divider()
            ToggleRow("También con la app cerrada", "Cada 15 minutos o más, solo con Wi-Fi, busca si otro de tus aparatos tiene Mochi Play abierto", d.activa && d.fondo) { if (d.activa) d.ponerFondo(it) }
        }
        Hint("No se comparten tus claves, tus listas de canales, los enlaces sueltos ni los ajustes de cada aparato.")
    }

    if (d.anadiendo) HojaAnadir(d)
    menuDe?.let { id ->
        val v = d.vinculados.firstOrNull { it.id == id }
        if (v == null) menuDe = null
        else HojaMenu(v.nombre, listOf(
            Accion("Sincronizar ahora", AppIcons.Refresh) { menuDe = null; d.sincronizarAhora(id) },
            Accion("Cambiar el nombre", AppIcons.Edit) { menuDe = null; renombrando = v },
            Accion("Desvincular", AppIcons.Borrar, peligro = true) { menuDe = null; quitando = v },
        )) { menuDe = null }
    }
    quitando?.let { v ->
        HojaConfirmar("¿Desvincular ${v.nombre}?", "Dejan de sincronizarse. Tu biblioteca queda como está en los dos, no se borra nada.", "Desvincular", { quitando = null }) { quitando = null; d.desvincular(v.id) }
    }
    renombrando?.let { v -> PedirNombreAparato("Nombre de este dispositivo", v.nombre, { renombrando = null }) { d.renombrar(v.id, it) } }
    if (miNombre) PedirNombreAparato("Nombre de este aparato", d.nombre, { miNombre = false }) { d.ponerNombre(it) }
}

/** Celular y tele unidos por puntos: llenos cuando hay algo vinculado. */
@Composable
private fun DibujoDosAparatos(unidos: Boolean) {
    val linea = Pal.Text; val punto = if (unidos) Pal.Sakura else Pal.Alta
    Row(
        Modifier.fillMaxWidth().padding(vertical = 14.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 38.dp, height = 70.dp).border(2.dp, linea, Forma.Chica), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.padding(bottom = 6.dp).size(width = 12.dp, height = 2.dp).background(linea))
        }
        repeat(4) { Box(Modifier.size(6.dp).clip(Forma.Completa).background(punto)) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(width = 112.dp, height = 66.dp).border(2.dp, linea, Forma.Chica))
            Box(Modifier.padding(top = 5.dp).size(width = 42.dp, height = 2.dp).background(linea))
        }
    }
}

@Composable
private fun TarjetaDispositivo(v: Vinculado, activa: Boolean, onClick: () -> Unit) {
    val ahora = System.currentTimeMillis()
    val texto = when {
        !activa -> "Sincronización apagada"
        v.estado == Vinculado.Estado.LEJOS && v.ultima > 0 -> "Sincronizado ${hace(ahora - v.ultima)}"
        v.estado == Vinculado.Estado.AL_DIA -> "Al día · ${hace(ahora - v.ultima)}"
        else -> v.estado.texto
    }
    val trabajando = v.estado == Vinculado.Estado.SINCRONIZANDO || v.estado == Vinculado.Estado.TRAYENDO
    FocoSurface(onClick = onClick, shape = Forma.Tarjeta, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${v.nombre}. $texto. Opciones" }, color = Pal.Card, contentColor = Pal.Text) {
        Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconoAparato(v.tele)
            Column(Modifier.weight(1f)) {
                Text(v.nombre, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(texto, color = if (activa && v.estado == Vinculado.Estado.AL_DIA) Pal.Ok else Pal.Muted, fontSize = Letra.Detalle)
            }
            if (activa && trabajando) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Pal.Sakura)
            Icon(AppIcons.More, contentDescription = null, tint = Pal.Muted, modifier = Modifier.size(20.dp))
        }
    }
}

private fun hace(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "recién"
        min < 60 -> "hace $min min"
        min < 48 * 60 -> "hace ${min / 60} h"
        else -> "hace ${min / 1440} días"
    }
}

@Composable
private fun IconoAparato(tele: Boolean) {
    if (tele) Icon(AppIcons.Tv, contentDescription = null, modifier = Modifier.size(24.dp))
    else Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(width = 13.dp, height = 21.dp).border(2.dp, Pal.Text, Forma.Completa.copy(all = androidx.compose.foundation.shape.CornerSize(4.dp)))) }
}

@Composable
private fun AgregarPunteado(onClick: () -> Unit) {
    val color = Pal.Muted
    Box(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .drawBehind {
                val g = 1.5.dp.toPx(); val r = 28.dp.toPx()
                drawRoundRect(color, topLeft = androidx.compose.ui.geometry.Offset(g / 2, g / 2), size = androidx.compose.ui.geometry.Size(size.width - g, size.height - g), cornerRadius = CornerRadius(r),
                    style = Stroke(g, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))))
            }
            .clickFoco(Forma.Tarjeta, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(AppIcons.Plus, contentDescription = null, modifier = Modifier.size(20.dp))
            Text("Añadir un dispositivo", fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto)
        }
    }
}

@Composable
private fun PedirNombreAparato(titulo: String, inicial: String, onCerrar: () -> Unit, onListo: (String) -> Unit) {
    var texto by remember { mutableStateOf(inicial) }
    Hoja(
        escribe = true, onDismissRequest = onCerrar, title = { Text(titulo) },
        text = {
            TextField(
                value = texto, onValueChange = { texto = it.take(40) }, singleLine = true, keyboardOptions = tecladoOpciones(ImeAction.Done),
                modifier = Modifier.fillMaxWidth().tecladoConOk(), colors = coloresCampo(), shape = Forma.Portada,
            )
        },
        confirmButton = { BotonTexto(onClick = { if (texto.isNotBlank()) { onListo(texto.trim()); onCerrar() } }, enabled = texto.isNotBlank()) { Text("Guardar") } },
        dismissButton = { BotonTexto(onClick = onCerrar) { Text("Cancelar") } },
    )
}

/** Buscar el otro aparato, comparar el número y listo. */
@Composable
private fun HojaAnadir(d: Dispositivos) {
    val v = d.vinculo
    val recien = d.recien
    var porDireccion by remember { mutableStateOf(false) }
    if (porDireccion && v == null && recien == null) { HojaDireccion(d) { porDireccion = false }; return }
    // Al cambiar de paso el foco del control cae en la primera opción del paso nuevo.
    val foco = remember { FocusRequester() }
    LaunchedEffect(v?.numero, v?.yaDijeSi, recien) { if (v != null || recien != null) { kotlinx.coroutines.delay(150); runCatching { foco.requestFocus() } } }
    Hoja(
        onDismissRequest = { d.cerrarAnadir() },
        title = { Text(if (recien != null) "Listo" else if (v != null) "¿Es el mismo número?" else "Añadir un dispositivo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    recien != null -> {
                        DibujoDosAparatos(true)
                        Text("Quedó vinculado con $recien. La primera vez puede tardar unos minutos: se traen las series que falten en cada uno.", color = Pal.Muted, fontSize = Letra.Texto)
                    }
                    v != null -> {
                        Text("Mira la pantalla de ${v.nombre}: tiene que mostrar este número.", color = Pal.Muted, fontSize = Letra.Texto)
                        Text(
                            v.numero.chunked(3).joinToString(" "), fontSize = Letra.Pantalla, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics { contentDescription = v.numero.toList().joinToString(" ") },
                        )
                        if (v.yaDijeSi) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Pal.Sakura)
                            Text("Falta que lo confirmes en ${v.nombre}", fontSize = Letra.Detalle, color = Pal.Muted)
                        }
                    }
                    else -> {
                        Text("En el otro aparato abre Mochi Play › Ajustes › Dispositivos › Añadir un dispositivo.", color = Pal.Muted, fontSize = Letra.Texto)
                        val lista = d.cercanos.filter { it.nombre != null }
                        lista.forEach { c ->
                            FocoSurface(onClick = { d.vincular(c.host, c.puerto) }, shape = Forma.Portada, modifier = Modifier.fillMaxWidth(), color = Pal.CardStrong, contentColor = Pal.Text) {
                                Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    IconoAparato(c.tele)
                                    Text(c.nombre!!, fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Vincular", color = Pal.Sakura, fontSize = Letra.Detalle, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (lista.isEmpty()) Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Pal.Sakura)
                            Text("Buscando dispositivos…", fontSize = Letra.Texto)
                        }
                        d.aviso?.let { Text(it, color = Pal.Sakura, fontSize = Letra.Detalle) }
                        Text(d.direccion?.let { "Dirección de este aparato: $it" } ?: "Este aparato no está en una red Wi-Fi", color = Pal.Muted, fontSize = Letra.Detalle)
                        BotonTexto(onClick = { porDireccion = true }, modifier = Modifier.fillMaxWidth()) { Text("Vincular por dirección") }
                    }
                }
            }
        },
        confirmButton = {
            when {
                recien != null -> BotonTexto(onClick = { d.cerrarAnadir() }, modifier = Modifier.focusRequester(foco)) { Text("Listo") }
                v != null -> if (!v.yaDijeSi) BotonTexto(onClick = { d.responder(true) }) { Text("Sí, es el mismo") }
                else -> BotonTexto(onClick = { d.cerrarAnadir() }) { Text("Cerrar") }
            }
        },
        dismissButton = if (v != null && recien == null) ({ BotonTexto(onClick = { d.responder(false) }, modifier = Modifier.focusRequester(foco)) { Text(if (v.yaDijeSi) "Cancelar" else "No") } }) else null,
    )
}

@Composable
private fun HojaDireccion(d: Dispositivos, onCerrar: () -> Unit) {
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Hoja(
        escribe = true, onDismissRequest = onCerrar, title = { Text("Vincular por dirección") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Escribe la que aparece en el otro aparato, en «Añadir un dispositivo».", color = Pal.Muted, fontSize = Letra.Texto)
                TextField(
                    value = texto, onValueChange = { texto = it.take(24); error = null }, singleLine = true, placeholder = { Text("192.168.0.15") }, isError = error != null,
                    supportingText = error?.let { { Text(it) } }, keyboardOptions = tecladoOpciones(ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().tecladoConOk(), colors = coloresCampo(), shape = Forma.Portada,
                )
            }
        },
        confirmButton = { BotonTexto(onClick = { if (d.vincularPorDireccion(texto)) onCerrar() else error = "No es una dirección de tu casa" }) { Text("Vincular") } },
        dismissButton = { BotonTexto(onClick = onCerrar) { Text("Cancelar") } },
    )
}

/** Ajustes › Actualizar: buscar, bajar e instalar la versión nueva sin salir de la app. */
@Composable
internal fun ActualizarPage() {
    val a = LocalGraph.current.actualizador
    val context = LocalContext.current
    LaunchedEffect(Unit) { a.buscar() }
    // Al volver de darle el permiso, sigue solo.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        a.volvioDelPermiso()
        onPauseOrDispose { }
    }
    ColumnasAjustes {
        SettingBlock {
            val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?" }
            Text("Tienes la $version (compilación ${a.instalada})", fontWeight = FontWeight.SemiBold, fontSize = Letra.Texto)
            when (val p = a.paso) {
                Actualizador.Paso.Nada, Actualizador.Paso.AlDia -> Text("Es la última versión", color = Pal.Muted, fontSize = Letra.Detalle)
                Actualizador.Paso.Buscando -> Text("Buscando una versión nueva…", color = Pal.Muted, fontSize = Letra.Detalle)
                is Actualizador.Paso.Hay -> Nueva(p.v)
                is Actualizador.Paso.Bajando -> {
                    Nueva(p.v)
                    ProgressLine(p.parte, Modifier.fillMaxWidth())
                    Text("Bajando… ${(p.parte * 100).toInt()} %", color = Pal.Muted, fontSize = Letra.Detalle)
                }
                is Actualizador.Paso.Confirmando -> Text("Confírmalo en la pregunta de Android. La app se cierra al instalarse: ábrela de nuevo.", color = Pal.Muted, fontSize = Letra.Detalle)
                is Actualizador.Paso.FaltaPermiso -> Text(
                    if (p.insiste) "Android todavía no lo anotó, aunque ahí diga «Permitida». Entra de nuevo, apaga Mochi Play, préndela otra vez y vuelve aquí."
                    else "Android necesita tu permiso, una sola vez, para que Mochi Play instale sus versiones nuevas. Actívalo en la pantalla que se abre y vuelve aquí.", color = Pal.Muted, fontSize = Letra.Detalle)
                is Actualizador.Paso.Fallo -> Text(p.porque, color = Pal.Peligro, fontSize = Letra.Detalle)
            }
            // Un solo botón, siempre en el mismo lugar: el foco del control no se pierde al cambiar de paso.
            val p = a.paso
            PrimaryButton(
                when (p) { is Actualizador.Paso.Hay -> "Actualizar"; is Actualizador.Paso.FaltaPermiso -> "Dar permiso"; is Actualizador.Paso.Bajando -> "Bajando…"; is Actualizador.Paso.Confirmando -> "Esperando a Android"; else -> "Buscar versión nueva" },
                AppIcons.Bajar,
                onClick = {
                    when (p) {
                        is Actualizador.Paso.Hay -> a.actualizar(p.v)
                        is Actualizador.Paso.FaltaPermiso -> if (a.puedeInstalar()) a.actualizar(p.v) else if (!a.pedirPermiso(context)) toast(context, "Este aparato no tiene esa pantalla: instala el archivo a mano")
                        is Actualizador.Paso.Bajando, is Actualizador.Paso.Confirmando, Actualizador.Paso.Buscando -> {}
                        else -> a.buscar()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Hairline()
        SettingBlock {
            ToggleRow("Versiones de prueba", "Llegan antes, pero pueden traer fallas", a.conPruebas) { a.ponerPruebas(it) }
        }
        Hint("Antes de instalar se comprueba que el archivo llegó entero y que lleva la firma de Mochi Play. Tu biblioteca no cambia.")
    }
}

@Composable
private fun Nueva(v: com.mochi.guide.domain.Versiones.Version) {
    Text("Hay una versión nueva: ${v.nombre} (compilación ${v.numero})${if (v.prueba) ", de prueba" else ""} · ${v.peso / 1_048_576} MB", fontSize = Letra.Texto)
    if (v.novedades.isNotEmpty()) Text(v.novedades.replace("- ", "• "), color = Pal.Muted, fontSize = Letra.Detalle)
}
