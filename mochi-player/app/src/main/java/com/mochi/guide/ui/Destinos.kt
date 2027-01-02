package com.mochi.guide.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

/**
 * Lo que está abierto encima de las cuatro secciones, en orden: fichas, Tu Recap, Ajustes. Atrás siempre saca lo último y
 * deja lo de abajo como estaba (su posición y, en la tele, su foco). Es la única forma de abrir y cerrar pantallas.
 */
class Destinos internal constructor(inicial: List<String>, val guardado: SaveableStateHolder) {
    var pila by mutableStateOf(inicial)
        private set

    /** Lo último fue volver: la animación va al revés. */
    var volviendo by mutableStateOf(false)
        private set

    val cima: String? get() = pila.lastOrNull()

    /** La serie de la ficha abierta, si lo que está arriba es una ficha de tu catálogo. */
    val ficha: Long? get() = cima?.takeIf { it.startsWith(FICHA) }?.removePrefix(FICHA)?.toLongOrNull()

    fun abrir(destino: String) {
        if (destino == cima) return
        volviendo = false
        pila = apilar(pila, destino)
    }

    /** Lo de arriba resultó ser otra cosa (la serie de AnimeAV1 sí estaba en tu catálogo): ocupa su lugar. */
    fun reemplazar(destino: String) {
        val sale = cima
        volviendo = false
        pila = apilar(pila.dropLast(1), destino)
        if (sale != null && sale !in pila) guardado.removeState(sale)
    }

    fun atras() {
        val sale = cima ?: return
        volviendo = true
        pila = pila.dropLast(1)
        guardado.removeState(sale)
    }

    /** Un aviso o una sección piden partir de cero. */
    fun cerrarTodo() {
        volviendo = true
        pila.forEach(guardado::removeState)
        pila = emptyList()
    }

    companion object {
        const val FICHA = "ficha:"
        const val AV1 = "av1:"
        /** Película o serie: «titulo:pelicula:299536», «titulo:serie:1396». */
        const val TITULO = "titulo:"
        /** Tus canales y los videos que has visto. */
        const val EN_VIVO = "envivo"
        /** Los capítulos guardados para ver sin internet (solo en el celular). */
        const val DESCARGAS = "descargas"
        /** Una lista, tus favoritos o un grupo: «canales:l…», «canales:fav», «canales:g…». */
        const val CANALES = "canales:"
        /** Una película de la cartelera de Muvix: «cine:avengers doomsday». */
        const val CINE = "cine:"
        /** Los capítulos nuevos de AnimeAV1, hora por hora. */
        const val NUEVOS = "nuevos"
        const val RECAP = "recap"
        const val AJUSTES = "ajustes"

        fun ficha(id: Long) = "$FICHA$id"

        /** Nunca dos veces la misma: si ya estaba más abajo, sube (de ficha en ficha, Atrás no da vueltas en círculo). */
        internal fun apilar(pila: List<String>, destino: String): List<String> = pila - destino + destino
    }
}

@Composable
fun rememberDestinos(): Destinos {
    val guardado = rememberSaveableStateHolder()
    return rememberSaveable(saver = listSaver<Destinos, String>({ it.pila }, { Destinos(it, guardado) })) { Destinos(emptyList(), guardado) }
}

/** Dónde quedó el foco de cada pantalla, para dejarlo ahí mismo al volver (tele). */
class Focos {
    internal var ultimo: String? = null
    internal var alVolver by mutableStateOf<String?>(null)
    private val de = HashMap<String, String?>()

    fun salir(pantalla: String) { de[pantalla] = ultimo; ultimo = null }
    fun volver(pantalla: String) { alVolver = de.remove(pantalla) }
}

val LocalFocos = androidx.compose.runtime.staticCompositionLocalOf { Focos() }

/** Tarjeta que abre una ficha: al volver, el foco cae en ella y no en lo primero de la pantalla. */
@Composable
fun Modifier.recordarFoco(clave: String): Modifier {
    if (!anchoTele()) return this
    val focos = LocalFocos.current
    val foco = remember { FocusRequester() }
    LaunchedEffect(focos.alVolver) {
        if (focos.alVolver != clave) return@LaunchedEffect
        // Un poco después del foco inicial de cada pantalla (350 ms en Inicio): manda el lugar donde estabas.
        kotlinx.coroutines.delay(460)
        focos.alVolver = null
        runCatching { foco.requestFocus() }
    }
    return this.focusRequester(foco).onFocusChanged { if (it.hasFocus) focos.ultimo = clave else if (focos.ultimo == clave) focos.ultimo = null }
}
