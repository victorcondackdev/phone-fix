package com.vctech.phonefix

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vctech.phonefix.tests.BatteryTest
import com.vctech.phonefix.tests.ButtonsTest
import com.vctech.phonefix.tests.CameraTest
import com.vctech.phonefix.tests.DeviceInfoScreen
import com.vctech.phonefix.tests.EarpieceTest
import com.vctech.phonefix.tests.MicTest
import com.vctech.phonefix.tests.ScreenTest
import com.vctech.phonefix.tests.SensorsTest
import com.vctech.phonefix.tests.SpeakerTest
import com.vctech.phonefix.tests.TouchTest
import com.vctech.phonefix.tests.VibrationTest
import com.vctech.phonefix.tests.deviceInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface Route {
    data object Home : Route
    data class Test(val id: TestId) : Route
    data object Report : Route
    data object Info : Route
}

@Composable
fun PhoneFixApp() {
    var route by remember { mutableStateOf<Route>(Route.Home) }
    var sequential by remember { mutableStateOf(false) }

    val goHome = {
        sequential = false
        route = Route.Home
    }

    fun finish(id: TestId, s: Status) {
        Results.set(id, s)
        route = if (sequential) {
            val next = TestId.entries.dropWhile { it != id }.drop(1).firstOrNull()
            if (next != null) Route.Test(next) else {
                sequential = false
                Route.Report
            }
        } else Route.Home
    }

    // Telas internas registram o próprio BackHandler depois deste, então têm prioridade.
    BackHandler(enabled = route != Route.Home) { goHome() }

    when (val r = route) {
        Route.Home -> HomeScreen(
            onTest = { route = Route.Test(it) },
            onRunAll = {
                sequential = true
                route = Route.Test(TestId.entries.first())
            },
            onReport = { route = Route.Report },
            onInfo = { route = Route.Info },
        )
        is Route.Test -> key(r.id) {
            TestHost(r.id, onBack = goHome, onResult = { finish(r.id, it) })
        }
        Route.Report -> ReportScreen(onBack = goHome)
        Route.Info -> DeviceInfoScreen(onBack = goHome)
    }
}

@Composable
private fun TestHost(id: TestId, onBack: () -> Unit, onResult: (Status) -> Unit) {
    when (id) {
        TestId.BATTERY -> BatteryTest(onBack, onResult)
        TestId.SCREEN -> ScreenTest(onBack, onResult)
        TestId.TOUCH -> TouchTest(onBack, onResult)
        TestId.SPEAKER -> SpeakerTest(onBack, onResult)
        TestId.EARPIECE -> EarpieceTest(onBack, onResult)
        TestId.MIC -> MicTest(onBack, onResult)
        TestId.VIBRATION -> VibrationTest(onBack, onResult)
        TestId.BUTTONS -> ButtonsTest(onBack, onResult)
        TestId.CAMERA -> CameraTest(onBack, onResult)
        TestId.SENSORS -> SensorsTest(onBack, onResult)
    }
}

@Composable
private fun HomeScreen(
    onTest: (TestId) -> Unit,
    onRunAll: () -> Unit,
    onReport: () -> Unit,
    onInfo: () -> Unit,
) {
    val total = TestId.entries.size
    val done = Results.passed + Results.failed
    var confirmReset by remember { mutableStateOf(false) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Phone Fix", style = MaterialTheme.typography.headlineLarge, color = Brand)
                    Text(
                        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
                        color = Muted,
                    )
                }
                androidx.compose.material3.IconButton(onClick = onInfo) {
                    Icon(Icons.Rounded.Info, contentDescription = "Informações do aparelho", tint = Muted)
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Panel {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${Results.passed}", style = MaterialTheme.typography.headlineLarge, color = PassColor)
                    Text(" de $total OK", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
                    Spacer(Modifier.weight(1f))
                    if (Results.failed > 0) {
                        Text("${Results.failed} com defeito", color = FailColor, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
                LinearProgressIndicator(
                    progress = { done / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = if (Results.failed > 0) WarnColor else PassColor,
                    trackColor = Panel2,
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = onRunAll, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Diagnóstico completo", style = MaterialTheme.typography.titleMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onReport, modifier = Modifier.weight(1f)) { Text("Relatório") }
                    OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.weight(1f), enabled = done > 0) {
                        Text("Zerar testes")
                    }
                }
            }
        }

        items(TestId.entries, key = { it.name }) { id -> TestCard(id) { onTest(id) } }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Zerar todos os testes?") },
            text = { Text("Use antes de diagnosticar outro aparelho ou depois de um reparo.") },
            confirmButton = { TextButton(onClick = { Results.reset(); confirmReset = false }) { Text("Zerar") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun TestCard(id: TestId, onClick: () -> Unit) {
    val s = Results.get(id)
    Column(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(PanelBg)
            .clickable(onClick = onClick)
            .heightIn(min = 150.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Panel2),
            contentAlignment = Alignment.Center,
        ) { Icon(id.icon, null, tint = Brand) }
        Text(id.title, style = MaterialTheme.typography.titleMedium)
        Text(id.subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted, maxLines = 2)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(s)
            Spacer(Modifier.width(6.dp))
            Text(
                statusLabel(s),
                style = MaterialTheme.typography.bodyMedium,
                color = when (s) { Status.PASS -> PassColor; Status.FAIL -> FailColor; else -> Muted },
            )
        }
    }
}

fun buildReport(ctx: android.content.Context): String {
    val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR")).format(Date())
    val sb = StringBuilder()
    sb.appendLine("PHONE FIX · Relatório de diagnóstico")
    sb.appendLine(date)
    sb.appendLine()
    deviceInfo(ctx).take(6).forEach { (k, v) -> sb.appendLine("$k: $v") }
    sb.appendLine()
    TestId.entries.forEach { id ->
        val s = Results.get(id)
        val mark = when (s) { Status.PASS -> "✔"; Status.FAIL -> "✘"; Status.PENDING -> "–" }
        sb.appendLine("$mark ${id.title}: ${statusLabel(s)}")
    }
    Results.batterySummary.value?.let {
        sb.appendLine()
        sb.appendLine("Bateria")
        sb.appendLine(it)
    }
    sb.appendLine()
    sb.appendLine("Resultado: ${Results.passed} de ${TestId.entries.size} OK, ${Results.failed} com defeito")
    return sb.toString().trimEnd()
}

@Composable
private fun ReportScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val report = remember(Results.map.toMap(), Results.batterySummary.value) { buildReport(ctx) }
    TestScaffold(
        "Relatório",
        onBack,
        bottom = {
            Box(Modifier.padding(16.dp)) {
                BigButton("Compartilhar relatório") {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico Phone Fix")
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    ctx.startActivity(Intent.createChooser(send, "Compartilhar relatório"))
                }
            }
        },
    ) {
        Panel {
            TestId.entries.forEach { id ->
                val s = Results.get(id)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(id.icon, null, tint = Muted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(id.title, modifier = Modifier.weight(1f))
                    StatusDot(s)
                    Spacer(Modifier.width(6.dp))
                    Text(statusLabel(s), color = when (s) { Status.PASS -> PassColor; Status.FAIL -> FailColor; else -> Muted })
                }
            }
        }
        Hint("Prévia do texto que será enviado:")
        Panel {
            Text(report, style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Share, null, tint = Muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Hint("Mande pelo WhatsApp ou e-mail para o cliente.")
        }
    }
}
