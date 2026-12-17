package com.mochi.twitch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

/** Temperatura (última hora), RAM y almacenamiento de la tele. Se abre tocando la temperatura en Inicio. */
@Composable
fun SystemPanel(s: JSONObject) {
    val p = LocalPal.current
    Card(Modifier.fillMaxWidth(), pad = 22.dp) {
        val hist = s.optJSONObject("temp")?.optJSONArray("history")
        val cutoff = System.currentTimeMillis() / 1000.0 - 3600
        val all = (0 until (hist?.length() ?: 0)).mapNotNull { i -> hist!!.optJSONArray(i)?.let { it.optDouble(0) to it.optDouble(1) } }
        val pts = all.filter { it.first >= cutoff }.ifEmpty { all.takeLast(1) }
        if (pts.isNotEmpty()) {
            val last = pts.last().second
            val peak = pts.maxOf { it.second }
            Row(verticalAlignment = Alignment.Bottom) {
                Num("${Math.round(last)} °C", 32f, tempColor(last))
                Fill()
                Sub("máx. ${Math.round(peak)} °C\núltima hora", maxLines = 2)
            }
            Gap(8.dp)
            Spark(pts)
            Gap(6.dp)
            Bar(((last - 40) / 48).toFloat(), tempColor(last))
            Gap(4.dp)
            Row { Sub("40 °C"); Fill(); Sub("se frena a los 88 °C") }
        } else Sub("Todavía no hay temperatura")
        val sys = s.optJSONObject("sys")
        if (sys != null && sys.optDouble("ram_total_mb") > 0) {
            Gap(18.dp)
            UsageRow("Memoria RAM", sys.optDouble("ram_used_mb"), sys.optDouble("ram_total_mb"), p.blue)
            Gap(14.dp)
            UsageRow("Almacenamiento", sys.optDouble("disk_used_mb"), sys.optDouble("disk_total_mb"), p.violet)
        }
        Gap(10.dp)
        Sub("La tele mide la temperatura cada minuto. Esta pantalla se actualiza cada 10 s por Wi‑Fi y cada 30 s por Telegram.", maxLines = 3)
    }
}

@Composable
private fun UsageRow(label: String, used: Double, total: Double, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label, modifier = Modifier.weight(1f))
        Text(mb(used) + " / " + mb(total), color = LocalPal.current.on, fontFamily = Fonts.semi, fontSize = 13.sp)
    }
    Gap(8.dp)
    Bar((used / total).toFloat(), color)
}

/** Línea de temperatura de la última hora. */
@Composable
private fun Spark(pts: List<Pair<Double, Double>>) {
    val p = LocalPal.current
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        if (pts.size < 2) return@Canvas
        val t0 = pts.first().first
        val t1 = maxOf(pts.last().first, t0 + 1)
        fun x(t: Double) = ((t - t0) / (t1 - t0) * size.width).toFloat()
        fun y(v: Double) = (size.height - ((v - 40) / 48).coerceIn(0.0, 1.0) * size.height).toFloat()
        val line = Path()
        pts.forEachIndexed { i, (t, v) -> if (i == 0) line.moveTo(x(t), y(v)) else line.lineTo(x(t), y(v)) }
        val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(area, p.pri.copy(alpha = .18f))
        drawPath(line, p.pri, style = Stroke(width = 3.dp.toPx()))
        val (lt, lv) = pts.last()
        drawCircle(p.pri, 5.dp.toPx(), Offset(x(lt), y(lv)))
    }
}
