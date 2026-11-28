package com.vctech.phonefix

import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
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
import com.vctech.phonefix.tests.StorageScreen
import com.vctech.phonefix.tests.SecurityScreen
import com.vctech.phonefix.tests.NetworkScreen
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
    data class Tool(val id: ToolId) : Route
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
            onTool = { route = Route.Tool(it) },
        )
        is Route.Test -> key(r.id) {
            TestHost(r.id, onBack = goHome, onResult = { finish(r.id, it) })
        }
        Route.Report -> ReportScreen(onBack = goHome)
        Route.Info -> DeviceInfoScreen(onBack = goHome)
        is Route.Tool -> key(r.id) {
            when (r.id) {
                ToolId.STORAGE -> StorageScreen(onBack = goHome)
                ToolId.SECURITY -> SecurityScreen(onBack = goHome)
                ToolId.NETWORK -> NetworkScreen(onBack = goHome)
            }
        }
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
    onTool: (ToolId) -> Unit,
) {
    val total = TestId.entries.size
    val passed = Results.passed
    val failed = Results.failed
    val done = passed + failed
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // cabeçalho
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Phone Fix", style = MaterialTheme.typography.headlineLarge, color = Ink)
                Text(
                    "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
                    style = MaterialTheme.typography.bodyMedium, color = Muted,
                )
            }
            Box(
                Modifier.size(44.dp).clip(Corner).border(1.dp, Line, Corner).background(PanelBg).clickable(onClick = onInfo),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Info, contentDescription = "Informações do aparelho", tint = Ink) }
        }

        // desenho técnico + placar
        Panel(padding = PaddingValues(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
            PhoneSchematic(Results.map.toMap(), onProbe = onTest)
            HorizontalDivider(color = Line)
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.Bottom) {
                Text("$passed", style = MaterialTheme.typography.displayLarge, color = Ink)
                Text("/$total", style = MaterialTheme.typography.headlineMedium, color = Muted,
                    modifier = Modifier.padding(bottom = 8.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.padding(bottom = 8.dp).weight(1f)) {
                    Text("aprovados", style = MaterialTheme.typography.titleMedium, color = Ink)
                    Text(
                        when {
                            done == 0 -> "Nenhum teste feito ainda"
                            failed > 0 -> "$failed com defeito · ${total - done} pendentes"
                            done < total -> "${total - done} pendentes"
                            else -> "Diagnóstico completo"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed > 0) FailColor else Muted,
                    )
                }
            }
            SegmentBar(TestId.entries.map { Results.get(it) })
        }

        BigButton(if (done == 0) "Iniciar diagnóstico completo" else "Rodar todos de novo", onClick = onRunAll)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("Relatório", Modifier.weight(1f), onClick = onReport)
            GhostButton("Zerar", Modifier.weight(1f), enabled = done > 0) { confirmReset = true }
        }

        SectionTitle("Testes", note = "toque para abrir")
        Panel(padding = PaddingValues(0.dp)) {
            TestId.entries.forEachIndexed { i, id ->
                if (i > 0) HorizontalDivider(color = Line, modifier = Modifier.padding(start = 56.dp))
                TestRow(id) { onTest(id) }
            }
        }

        SectionTitle("Manutenção")
        Panel(padding = PaddingValues(0.dp)) {
            ToolId.entries.forEachIndexed { i, t ->
                if (i > 0) HorizontalDivider(color = Line, modifier = Modifier.padding(start = 56.dp))
                ToolRow(t) { onTool(t) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = PanelBg,
            shape = Corner,
            title = { Text("Zerar todos os testes?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Use antes de diagnosticar outro aparelho ou depois de um reparo.") },
            confirmButton = { TextButton(onClick = { Results.reset(); confirmReset = false }) { Text("Zerar", color = FailColor) } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancelar", color = Ink) } },
        )
    }
}

/** Barra com um segmento por teste, na ordem do diagnóstico. */
@Composable
private fun SegmentBar(statuses: List<Status>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        statuses.forEach { s ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (s == Status.PENDING) Line else statusColor(s))
            )
        }
    }
}

@Composable
private fun ToolRow(t: ToolId, onClick: () -> Unit) {
    val note = Results.notes[t]
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(t.icon, null, tint = Ink, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(
                note ?: t.subtitle, style = MaterialTheme.typography.bodySmall,
                color = if (note != null) Ink else Muted, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
    }
}

@Composable
private fun TestRow(id: TestId, onClick: () -> Unit) {
    val s = Results.get(id)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(id.icon, null, tint = Ink, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(id.title, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(id.subtitle, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        if (s == Status.PENDING) Text("—", color = Muted, style = MaterialTheme.typography.titleMedium)
        else Tag(statusLabel(s), statusColor(s))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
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
    ToolId.entries.forEach { t ->
        Results.notes[t]?.let {
            sb.appendLine()
            sb.appendLine(t.title)
            sb.appendLine(it)
        }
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
