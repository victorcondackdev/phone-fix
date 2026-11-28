package com.vctech.phonefix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot

/** Ponto de teste no desenho: posição relativa ao corpo do aparelho e altura do rótulo. */
private data class Probe(val id: TestId, val x: Float, val y: Float, val left: Boolean, val labelY: Float, val label: String)

private val probes = listOf(
    Probe(TestId.SENSORS, 0.34f, 0.075f, true, 0.06f, "Sensores"),
    Probe(TestId.SCREEN, 0.50f, 0.30f, true, 0.24f, "Tela"),
    Probe(TestId.TOUCH, 0.34f, 0.50f, true, 0.45f, "Touch"),
    Probe(TestId.BATTERY, 0.50f, 0.74f, true, 0.70f, "Bateria"),
    Probe(TestId.MIC, 0.28f, 0.968f, true, 0.95f, "Microfone"),
    Probe(TestId.EARPIECE, 0.50f, 0.032f, false, 0.02f, "Auricular"),
    Probe(TestId.CAMERA, 0.68f, 0.075f, false, 0.11f, "Câmera"),
    Probe(TestId.BUTTONS, 1.0f, 0.255f, false, 0.255f, "Botões"),
    Probe(TestId.VIBRATION, 0.66f, 0.56f, false, 0.52f, "Vibração"),
    Probe(TestId.SPEAKER, 0.72f, 0.968f, false, 0.95f, "Alto-falante"),
)

/**
 * Desenho técnico do celular com os pontos de teste.
 * Cada ponto pega a cor do resultado; tocar num ponto ou no rótulo abre o teste.
 */
@Composable
fun PhoneSchematic(statuses: Map<TestId, Status>, onProbe: (TestId) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = remember { TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Ink) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(340.dp)
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val g = geometry(size.width.toFloat(), size.height.toFloat(), density)
                    val hit = probes.minByOrNull { p ->
                        val d = g.dot(p)
                        val l = g.labelAnchor(p)
                        minOf(hypot(tap.x - d.x, tap.y - d.y), hypot(tap.x - l.x, tap.y - l.y))
                    }
                    if (hit != null) {
                        val d = g.dot(hit)
                        val l = g.labelAnchor(hit)
                        val dist = minOf(hypot(tap.x - d.x, tap.y - d.y), hypot(tap.x - l.x, tap.y - l.y))
                        if (dist < 40.dp.toPx()) onProbe(hit.id)
                    }
                }
            }
    ) {
        val g = geometry(size.width, size.height, density)
        drawPhone(g)

        probes.forEach { p ->
            val d = g.dot(p)
            val elbowX = if (p.left) g.left - 12.dp.toPx() else g.right + 12.dp.toPx()
            val y = g.top + p.labelY * g.h
            val endX = if (p.left) g.left - 18.dp.toPx() else g.right + 18.dp.toPx()
            drawLine(Ink.copy(alpha = 0.55f), d, Offset(elbowX, y), strokeWidth = 1.dp.toPx())
            drawLine(Ink.copy(alpha = 0.55f), Offset(elbowX, y), Offset(endX, y), strokeWidth = 1.dp.toPx())

            val maxW = (if (p.left) endX - 6.dp.toPx() else size.width - endX - 6.dp.toPx()).toInt().coerceAtLeast(10)
            val layout = measurer.measure(
                p.label, labelStyle, overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = Constraints(maxWidth = maxW),
            )
            val tx = if (p.left) endX - 6.dp.toPx() - layout.size.width else endX + 6.dp.toPx()
            drawText(layout, topLeft = Offset(tx, y - layout.size.height / 2f))

            val s = statuses[p.id] ?: Status.PENDING
            val r = 7.dp.toPx()
            drawCircle(Color.White, r + 2.5.dp.toPx(), d)
            when (s) {
                Status.PENDING -> {
                    drawCircle(Color.White, r, d)
                    drawCircle(Ink, r, d, style = Stroke(1.6.dp.toPx()))
                }
                else -> drawCircle(statusColor(s), r, d)
            }
        }
    }
}

private class Geo(val left: Float, val top: Float, val w: Float, val h: Float, val density: Float) {
    val right get() = left + w
    val bottom get() = top + h
    fun at(x: Float, y: Float) = Offset(left + x * w, top + y * h)
    fun dot(p: Probe) = at(p.x, p.y)
    fun labelAnchor(p: Probe): Offset {
        val y = top + p.labelY * h
        return if (p.left) Offset(left - 50 * density, y) else Offset(right + 50 * density, y)
    }
}

private fun geometry(width: Float, height: Float, density: Float): Geo {
    val pad = 8 * density
    val h = height - pad * 2
    val w = minOf(h / 2.05f, width * 0.42f)
    return Geo((width - w) / 2f, pad + (h - w * 2.05f).coerceAtLeast(0f) / 2f, w, w * 2.05f, density)
}

private fun DrawScope.drawPhone(g: Geo) {
    val stroke = 2.2.dp.toPx()
    val radius = CornerRadius(g.w * 0.16f)

    // botões laterais (atrás do corpo)
    drawRoundRect(Ink, Offset(g.right - 1.dp.toPx(), g.top + g.h * 0.19f), Size(4.dp.toPx(), g.h * 0.13f), CornerRadius(2.dp.toPx()))
    drawRoundRect(Ink, Offset(g.right - 1.dp.toPx(), g.top + g.h * 0.36f), Size(4.dp.toPx(), g.h * 0.07f), CornerRadius(2.dp.toPx()))

    // corpo
    drawRoundRect(Color.White, Offset(g.left, g.top), Size(g.w, g.h), radius)
    drawRoundRect(Ink, Offset(g.left, g.top), Size(g.w, g.h), radius, style = Stroke(stroke))

    // tela
    val inset = g.w * 0.055f
    val screenTop = g.top + g.h * 0.05f
    val screenBottom = g.bottom - g.h * 0.06f
    drawRoundRect(
        Panel2, Offset(g.left + inset, screenTop), Size(g.w - inset * 2, screenBottom - screenTop),
        CornerRadius(g.w * 0.1f),
    )

    // bateria em "raio-x" e motor de vibração
    val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
    drawRoundRect(
        Muted, g.at(0.17f, 0.55f), Size(g.w * 0.66f, g.h * 0.36f), CornerRadius(4.dp.toPx()),
        style = Stroke(1.2.dp.toPx(), pathEffect = dash),
    )
    drawCircle(Muted, g.w * 0.07f, g.at(0.66f, 0.56f), style = Stroke(1.2.dp.toPx(), pathEffect = dash))

    // auricular, câmera frontal
    drawRoundRect(Ink, g.at(0.38f, 0.026f), Size(g.w * 0.24f, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
    drawCircle(Ink, g.w * 0.035f, g.at(0.68f, 0.075f))

    // conector e furos do alto-falante / microfone
    drawRoundRect(Ink, g.at(0.42f, 0.962f), Size(g.w * 0.16f, 4.dp.toPx()), CornerRadius(2.dp.toPx()))
    for (i in 0 until 5) drawCircle(Ink, 1.6.dp.toPx(), g.at(0.64f + i * 0.04f, 0.968f))
    drawCircle(Ink, 1.6.dp.toPx(), g.at(0.28f, 0.968f))
}
