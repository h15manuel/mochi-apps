package com.mochi.guide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mochi.player.GustosVideo

/** Cómo se oye y se lee un video en este aparato. Lo mismo está a mano en el reproductor; el dueño es [GustosVideo]. */
@Composable
internal fun VideoPage() {
    val c = LocalContext.current
    var volumen by remember { mutableStateOf(GustosVideo.volumen(c)) }
    var tamano by remember { mutableIntStateOf(GustosVideo.tamano(c)) }
    var fondo by remember { mutableIntStateOf(GustosVideo.fondo(c)) }
    var altura by remember { mutableIntStateOf(GustosVideo.altura(c)) }
    fun guardar() = GustosVideo.ponerSubtitulos(c, tamano, fondo, altura)
    ColumnasAjustes {
        if (GustosVideo.admiteVolumen()) {
            Rotulo("Sonido")
            SettingBlock {
                ToggleRow(GustosVideo.VOLUMEN, "Empareja las partes fuertes y las bajas", volumen) { volumen = it; GustosVideo.ponerVolumen(c, it) }
            }
            Hairline()
        }
        Rotulo("Subtítulos")
        SettingBlock {
            MuestraSubtitulo(tamano, fondo, altura)
            Opcion("Tamaño")
            PillChoice(GustosVideo.TAMANOS.toList(), tamano) { tamano = it; guardar() }
            Opcion("Fondo")
            PillChoice(GustosVideo.FONDOS.toList(), fondo) { fondo = it; guardar() }
            Opcion("Altura")
            PillChoice(GustosVideo.ALTURAS.toList(), altura) { altura = it; guardar() }
            Text("En muchos animes los subtítulos vienen pegados a la imagen: esos no se pueden cambiar.", color = Pal.Muted, fontSize = Letra.Detalle)
        }
    }
}

/** Un video de mentira con las mismas proporciones que usa el reproductor. */
@Composable
private fun MuestraSubtitulo(tamano: Int, fondo: Int, altura: Int) {
    BoxWithConstraints(
        Modifier.fillMaxWidth(if (anchoTele()) 0.6f else 1f).aspectRatio(16f / 9f).clip(Forma.Portada)
            .background(Brush.linearGradient(listOf(Color(0xFF8FA7C4), Color(0xFFE8C9B0), Color(0xFF4A3B52)))),
    ) {
        val alto = maxHeight
        val letra = with(LocalDensity.current) { (alto * GustosVideo.letra(tamano)).toSp() }
        Box(Modifier.fillMaxSize().padding(bottom = alto * GustosVideo.margen(altura)), contentAlignment = Alignment.BottomCenter) {
            Text(
                "Así se van a leer", color = Color.White, textAlign = TextAlign.Center,
                style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = letra,
                    shadow = if (fondo == 1) Shadow(Color.Black, Offset.Zero, 6f) else null),
                modifier = Modifier.background(if (fondo == 0) Color(0xA6101018) else Color.Transparent).padding(horizontal = 4.dp),
            )
        }
    }
}
