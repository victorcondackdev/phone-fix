package com.vctech.phonefix.tests

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.Bg
import com.vctech.phonefix.Brand
import com.vctech.phonefix.Ink
import com.vctech.phonefix.Line
import com.vctech.phonefix.Hint
import com.vctech.phonefix.ImmersiveMode
import com.vctech.phonefix.Muted
import com.vctech.phonefix.Panel
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.PassFailBar
import com.vctech.phonefix.Status
import com.vctech.phonefix.TestScaffold
import kotlinx.coroutines.delay
import kotlin.math.max

private val testColors = listOf(
    Color.Red to "Vermelho",
    Color.Green to "Verde",
    Color.Blue to "Azul",
    Color.White to "Branco",
    Color.Black to "Preto",
    Color(0xFF808080) to "Cinza",
)

@Composable
fun ScreenTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    var idx by remember { mutableIntStateOf(-1) } // -1 = instruções
    val showing = idx in testColors.indices
    ImmersiveMode(enabled = showing, maxBrightness = true)

    if (showing) {
        BackHandler { idx = testColors.size }
        val (color, name) = testColors[idx]
        val label = if (color == Color.White || color == Color.Green) Color(0x88000000) else Color(0x88FFFFFF)
        Box(
            Modifier
                .fillMaxSize()
                .background(color)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { idx++ },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text("$name · ${idx + 1}/${testColors.size} · toque para avançar",
                color = label, fontSize = 13.sp, modifier = Modifier.padding(bottom = 32.dp))
        }
        return
    }

    if (idx < 0) {
        TestScaffold("Tela", onBack) {
            Panel {
                Text("Como fazer", style = MaterialTheme.typography.titleMedium)
                Text("A tela vai ficar inteira de uma cor, com brilho máximo. Toque para passar para a próxima.")
                Text("Procure pontos que não acendem (pixels mortos), pontos sempre acesos, manchas, listras, sombras amareladas ou marcas de imagem fantasma (burn-in), principalmente no cinza e no branco.")
            }
            BigButton("Começar") { idx = 0 }
        }
    } else {
        TestScaffold(
            "Tela",
            onBack,
            bottom = { PassFailBar(onResult, passLabel = "Sem falhas", failLabel = "Vi falhas") },
        ) {
            Text("Você viu alguma falha?", style = MaterialTheme.typography.headlineMedium)
            Hint("Pixels mortos, manchas, listras, burn-in ou cores irregulares.")
            OutlinedButton(onClick = { idx = 0 }) { Text("Ver as cores de novo") }
        }
    }
}

@Composable
fun TouchTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    ImmersiveMode(enabled = true)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val cols = 7
    val cellW = if (size.width > 0) size.width / cols.toFloat() else 1f
    val rows = if (size.width > 0) max(1, (size.height / cellW).toInt()) else 1
    val cellH = if (size.height > 0) size.height / rows.toFloat() else 1f
    val filled = remember(rows) { mutableStateListOf<Boolean>().apply { repeat(cols * rows) { add(false) } } }
    var maxFingers by remember { mutableIntStateOf(0) }
    var showExit by remember { mutableStateOf(false) }
    val count = filled.count { it }
    val ready = size.width > 0 && filled.isNotEmpty()

    LaunchedEffect(count, ready) {
        if (ready && count == filled.size) {
            delay(500)
            onResult(Status.PASS)
        }
    }
    BackHandler { showExit = true }

    Box(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .onSizeChanged { size = it }
            .pointerInput(rows, cellW, cellH) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val down = ev.changes.filter { it.pressed }
                        if (down.size > maxFingers) maxFingers = down.size
                        down.forEach { c ->
                            val col = (c.position.x / cellW).toInt().coerceIn(0, cols - 1)
                            val row = (c.position.y / cellH).toInt().coerceIn(0, rows - 1)
                            val i = row * cols + col
                            if (i < filled.size && !filled[i]) filled[i] = true
                            c.consume()
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = 2.dp.toPx()
            for (r in 0 until rows) for (c in 0 until cols) {
                val i = r * cols + c
                if (i >= filled.size) continue
                val tl = Offset(c * cellW + gap, r * cellH + gap)
                val sz = Size(cellW - gap * 2, cellH - gap * 2)
                if (filled[i]) drawRect(Brand, tl, sz)
                else drawRect(Line, tl, sz, style = Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (filled.isEmpty()) "0%" else "${count * 100 / filled.size}%",
                fontSize = 56.sp, fontWeight = FontWeight.Black, color = Ink)
            Text("Arraste o dedo por todos os quadrados", color = Muted, textAlign = TextAlign.Center)
            Text("Multitoque: $maxFingers ${if (maxFingers == 1) "dedo" else "dedos"} ao mesmo tempo",
                color = Muted, fontSize = 13.sp)
        }
    }

    if (showExit) {
        AlertDialog(
            onDismissRequest = { showExit = false },
            title = { Text("Encerrar teste de touch?") },
            text = { Text("Se algum ponto da tela não responde ao toque, marque como defeito.") },
            confirmButton = { TextButton(onClick = { onResult(Status.FAIL) }) { Text("Marcar defeito") } },
            dismissButton = {
                Column {
                    TextButton(onClick = { showExit = false }) { Text("Continuar testando") }
                    TextButton(onClick = onBack) { Text("Sair sem marcar") }
                }
            },
        )
    }
}
