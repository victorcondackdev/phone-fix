package com.vctech.phonefix.tests

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.Brand
import com.vctech.phonefix.Condensed
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.GhostButton
import com.vctech.phonefix.Hint
import com.vctech.phonefix.InfoRow
import com.vctech.phonefix.Ink
import com.vctech.phonefix.Line
import com.vctech.phonefix.Muted
import com.vctech.phonefix.Panel
import com.vctech.phonefix.Panel2
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.PassFailBar
import com.vctech.phonefix.Results
import com.vctech.phonefix.SectionTitle
import com.vctech.phonefix.Status
import com.vctech.phonefix.Tag
import com.vctech.phonefix.TestScaffold
import com.vctech.phonefix.WarnColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs

private const val HISTORY = 120 // 2 minutos, uma leitura por segundo

private fun impactColor(i: Impact) = when (i) {
    Impact.HIGH -> FailColor
    Impact.MEDIUM -> WarnColor
    Impact.LOW -> Muted
}

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private data class Verdict(val title: String, val detail: String, val color: Color)

private fun healthVerdict(b: BatteryInfo): Verdict {
    val problems = mutableListOf<String>()
    if (b.health != BatteryManager.BATTERY_HEALTH_GOOD && b.health != BatteryManager.BATTERY_HEALTH_UNKNOWN && b.health != -1) {
        problems += "o sistema marca a bateria como ${healthText(b.health).lowercase(ptBR)}"
    }
    if (b.tempC >= 45f) problems += "temperatura alta (${"%.1f".format(ptBR, b.tempC)} °C)"
    val hp = b.healthPct
    if (hp != null && hp < 60) problems += "capacidade em $hp% da original"
    if (b.cycles != null && b.cycles >= 800) problems += "${b.cycles} ciclos de carga"
    return when {
        problems.isNotEmpty() -> Verdict("Recomendado trocar", problems.joinToString("; ").replaceFirstChar { it.uppercase() } + ".", FailColor)
        hp != null && hp < 80 -> Verdict("Bateria desgastada", "Capacidade em $hp% da original. Funciona, mas dura menos que nova.", WarnColor)
        else -> Verdict("Bateria em bom estado", "Nenhum sinal de desgaste ou falha nas leituras do sistema.", PassColor)
    }
}

private fun summary(b: BatteryInfo, avgMa: Int?, idle: IdleResult?): String = buildString {
    append("Nível ${b.level}% · ${statusText(b.status)}\n")
    append("Saúde (sistema): ${healthText(b.health)}\n")
    b.healthPct?.let { append("Capacidade estimada: $it% (${fmtInt(b.fullMah ?: 0)} de ${fmtInt(b.designMah ?: 0)} mAh)\n") }
    b.cycles?.let { append("Ciclos: $it\n") }
    avgMa?.let { append("Consumo com tela ligada: $it mA\n") }
    idle?.let { append("Consumo com tela desligada: ${it.avgMa} mA (${it.minutes} min)\n") }
    append("Temperatura: ${"%.1f".format(ptBR, b.tempC)} °C · Tensão: ${"%.2f".format(ptBR, b.voltageMv / 1000f)} V")
}

@Composable
fun BatteryTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf(readBattery(ctx)) }
    val history = remember { mutableStateListOf<Int>() }
    var factors by remember { mutableStateOf(detectFactors(ctx, info)) }
    var access by remember { mutableStateOf(hasUsageAccess(ctx)) }
    var apps by remember { mutableStateOf<List<AppDrain>?>(null) }
    var showAllApps by remember { mutableStateOf(false) }
    var idleStart by remember { mutableStateOf(IdleMeter.startedAt(ctx)) }
    var idleResult by remember { mutableStateOf(IdleMeter.last(ctx)) }
    var idleError by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    // Ao voltar para o app: relê permissões, fatores, apps e fecha a medição com tela desligada.
    LifecycleResumeEffect(Unit) {
        val now = readBattery(ctx)
        info = now
        factors = detectFactors(ctx, now)
        IdleMeter.tryFinish(ctx, now)?.let { (res, err) ->
            if (res != null) idleResult = res
            idleError = err
        }
        idleStart = IdleMeter.startedAt(ctx)
        access = hasUsageAccess(ctx)
        if (access) scope.launch { apps = loadAppDrain(ctx) }
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        while (true) {
            info = readBattery(ctx)
            info.currentMa?.let {
                history.add(abs(it))
                if (history.size > HISTORY) history.removeAt(0)
            }
            tick++
            if (tick % 10 == 0) factors = detectFactors(ctx, info)
            delay(1000)
        }
    }

    val avgMa = history.takeLast(30).takeIf { it.size >= 3 }?.average()?.toInt()
    LaunchedEffect(tick / 5) { Results.setBatterySummary(summary(info, avgMa, idleResult)) }

    TestScaffold(
        "Bateria",
        onBack,
        bottom = { PassFailBar(onResult, passLabel = "Bateria OK", failLabel = "Com problema") },
    ) {
        // ------------------------------------------------ consumo agora
        Panel {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(if (info.charging) "Entrando agora" else "Consumo agora", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(info.currentMa?.let { fmtInt(abs(it)) } ?: "—", style = MaterialTheme.typography.displayLarge, color = Ink)
                        Text(" mA", style = MaterialTheme.typography.headlineMedium, color = Muted, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    if (avgMa != null && !info.charging) {
                        val (label, impact) = activeDrainLabel(avgMa)
                        Tag(label, if (impact == Impact.LOW) PassColor else impactColor(impact))
                    } else if (info.charging) {
                        Tag("Carregando", PassColor)
                    }
                }
                BatteryGlyph(info.level, info.charging)
            }
            ScopeChart(history)
            val remaining = info.remainingMah
            when {
                info.currentMa == null ->
                    Hint("Este aparelho não informa a corrente da bateria. Os fatores e o ranking de apps abaixo continuam valendo.")
                info.charging ->
                    Hint(chargeHint(abs(info.currentMa!!), info.plugged))
                avgMa != null && remaining != null && avgMa > 0 -> {
                    val hours = remaining.toDouble() / avgMa
                    Text(
                        "Nesse ritmo, os ${fmtInt(remaining)} mAh restantes duram cerca de ${fmtDuration((hours * 3_600_000).toLong())} com a tela ligada.",
                        style = MaterialTheme.typography.bodyLarge, color = Ink,
                    )
                    Hint("Média dos últimos 30 s: $avgMa mA. Com a tela ligada, tela e processador são a maior parte desse número; o que acontece com ela apagada você mede mais abaixo.")
                }
                else -> Hint("Medindo… deixe alguns segundos nesta tela.")
            }
        }

        // ------------------------------------------------ fatores
        SectionTitle("Por que está gastando", note = if (factors.isEmpty()) null else "${factors.size} pontos")
        if (factors.isEmpty()) {
            Panel { Hint("Nenhum ajuste do aparelho chamando atenção agora. Se o consumo continua alto, o culpado provavelmente é um app: veja o ranking abaixo.") }
        } else {
            Panel(padding = PaddingValues(0.dp)) {
                factors.forEachIndexed { i, f ->
                    if (i > 0) HorizontalDivider(color = Line)
                    FactorRow(f) { ctx.open(f.intent) }
                }
            }
        }

        // ------------------------------------------------ apps
        SectionTitle("Apps que mais gastaram", note = "últimas 24 h")
        if (!access) {
            Panel {
                Text("Liberar acesso ao uso", style = MaterialTheme.typography.titleMedium, color = Ink)
                Hint("Para ver quais apps ficaram mais tempo na tela, trabalhando em segundo plano e gastando dados, o Android pede que você libere o \"Acesso ao uso\" para o Phone Fix. Nada sai do aparelho.")
                BigButton("Abrir configuração") { ctx.open(usageAccessIntent(ctx)) }
            }
        } else {
            val list = apps
            when {
                list == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Ink, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Hint("Lendo o uso dos apps…")
                }
                list.isEmpty() -> Panel { Hint("Nenhum app com uso relevante nas últimas 24 horas.") }
                else -> {
                    val top = list.first().score.coerceAtLeast(1.0)
                    Panel(padding = PaddingValues(0.dp)) {
                        (if (showAllApps) list else list.take(6)).forEachIndexed { i, a ->
                            if (i > 0) HorizontalDivider(color = Line)
                            AppRow(a, (a.score / top).toFloat()) { ctx.open(appSettingsIntent(a.pkg)) }
                        }
                    }
                    if (list.size > 6) {
                        GhostButton(if (showAllApps) "Mostrar menos" else "Ver mais ${list.size - 6} apps", Modifier.fillMaxWidth()) {
                            showAllApps = !showAllApps
                        }
                    }
                }
            }
        }
        GhostButton("Abrir uso de bateria do sistema", Modifier.fillMaxWidth()) {
            ctx.open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        }
        Hint("O Android não informa a apps de terceiros quantos mAh cada app gastou. O ranking soma tempo de tela, tempo em segundo plano e dados; o número exato por app fica na tela do sistema.")

        // ------------------------------------------------ tela desligada
        SectionTitle("Consumo com a tela desligada")
        Panel {
            val started = idleStart
            if (started != null) {
                val since = SimpleDateFormat("HH:mm", ptBR).format(Date(started))
                Text("Medindo desde $since", style = MaterialTheme.typography.titleMedium, color = Brand)
                Text("Bloqueie a tela agora e deixe o celular parado, fora do carregador, por pelo menos 15 minutos. Quando voltar a esta tela, o resultado aparece aqui.")
                Hint("Quanto mais tempo, mais preciso. Uma noite inteira mostra exatamente o que drena enquanto você dorme.")
                GhostButton("Cancelar medição", Modifier.fillMaxWidth()) {
                    IdleMeter.cancel(ctx); idleStart = null
                }
            } else {
                idleResult?.let { r ->
                    val (title, detail, impact) = idleDrainVerdict(r.avgMa)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(fmtInt(r.avgMa), style = MaterialTheme.typography.displayMedium, color = Ink)
                        Text(" mA", style = MaterialTheme.typography.titleLarge, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
                        Spacer(Modifier.width(12.dp))
                        Tag(title, if (impact == Impact.LOW) PassColor else impactColor(impact))
                    }
                    Text(detail)
                    Hint("Média de ${r.minutes} min, medida em ${SimpleDateFormat("dd/MM HH:mm", ptBR).format(Date(r.at))}. Referência: até 15 mA é ótimo, até 40 mA é normal.")
                    HorizontalDivider(color = Line)
                }
                idleError?.let { Hint(it, FailColor) }
                if (idleResult == null) {
                    Text("O número mais importante para achar dreno escondido.", style = MaterialTheme.typography.titleMedium, color = Ink)
                    Hint("Com a tela apagada, um celular saudável gasta de 5 a 40 mA. Se passar disso, tem app ou serviço acordando o aparelho.")
                }
                BigButton(if (idleResult == null) "Começar medição" else "Medir de novo", enabled = !info.charging) {
                    IdleMeter.start(ctx, info); idleStart = IdleMeter.startedAt(ctx); idleError = null
                }
                if (info.charging) Hint("Desconecte o carregador para medir.", WarnColor)
            }
        }

        // ------------------------------------------------ saúde
        val v = healthVerdict(info)
        SectionTitle("Saúde da bateria")
        Panel {
            Text(v.title, style = MaterialTheme.typography.headlineMedium, color = v.color)
            Hint(v.detail)
            HorizontalDivider(color = Line)
            val hp = info.healthPct
            if (hp != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$hp%", style = MaterialTheme.typography.displayMedium,
                        color = when { hp >= 80 -> PassColor; hp >= 60 -> WarnColor; else -> FailColor })
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.padding(bottom = 6.dp)) {
                        Text("da capacidade original", style = MaterialTheme.typography.titleMedium)
                        Text("${fmtInt(info.fullMah ?: 0)} de ${fmtInt(info.designMah ?: 0)} mAh", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Hint("Estimativa pelo contador de carga; fica mais precisa acima de 50% e com o aparelho parado.")
            } else {
                Hint("Este aparelho não expõe a capacidade de fábrica ou o contador de carga, então não dá para calcular o desgaste em %.")
            }
            HorizontalDivider(color = Line)
            InfoRow("Estado (sistema)", healthText(info.health), if (info.health == BatteryManager.BATTERY_HEALTH_GOOD) PassColor else WarnColor)
            InfoRow("Ciclos de carga", info.cycles?.toString() ?: "Não informado")
            InfoRow("Temperatura", "%.1f °C".format(ptBR, info.tempC),
                when { info.tempC >= 45 -> FailColor; info.tempC >= 40 -> WarnColor; else -> Ink })
            InfoRow("Tensão", "%.2f V".format(ptBR, info.voltageMv / 1000f))
            InfoRow("Carga atual", info.chargeMah?.let { "${fmtInt(it)} mAh" } ?: "Não informado")
            InfoRow("Fonte", pluggedText(info.plugged))
            InfoRow("Tecnologia", info.technology)
        }

        // ------------------------------------------------ carregamento
        SectionTitle("Teste de carregamento")
        Panel {
            Hint(
                if (info.plugged == 0) "Conecte o carregador: em poucos segundos o número lá em cima deve virar \"Entrando agora\". Se não virar, o problema pode ser cabo, fonte ou conector."
                else chargeHint(abs(info.currentMa ?: 0), info.plugged)
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

private fun chargeHint(ma: Int, plugged: Int): String = when {
    plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Carregando sem fio a $ma mA. Sem fio é naturalmente mais lento e esquenta mais."
    ma >= 1500 -> "Carga rápida funcionando ($ma mA)."
    ma >= 700 -> "Carga normal ($ma mA). Para carga rápida, use a fonte e o cabo originais."
    ma >= 1 -> "Carga lenta ($ma mA). Troque o cabo e a fonte; se continuar, limpe ou revise o conector."
    else -> "Carregador conectado, mas sem corrente entrando. Verifique cabo, fonte e conector."
}

@Composable
private fun FactorRow(f: Factor, onAction: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onAction).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.title, style = MaterialTheme.typography.titleMedium, color = Ink, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Tag(f.impact.label, impactColor(f.impact))
        }
        Text(f.detail, style = MaterialTheme.typography.bodyMedium, color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.action, style = MaterialTheme.typography.labelLarge, color = Brand)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AppRow(a: AppDrain, share: Float, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        val icon = a.icon
        if (icon != null) {
            Image(icon, null, Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)))
        } else {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)).background(Panel2))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (a.heavy) {
                    Spacer(Modifier.width(6.dp))
                    Tag("Atenção", WarnColor)
                }
            }
            // barra de participação relativa
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)).background(Panel2)) {
                Box(Modifier.fillMaxWidth(share.coerceIn(0.03f, 1f)).height(5.dp)
                    .background(if (a.heavy) WarnColor else Ink))
            }
            val reasons = a.reasons()
            if (reasons.isNotEmpty()) {
                Text(reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Text(a.advice(), style = MaterialTheme.typography.bodySmall,
                color = if (a.heavy) Ink else Muted, fontWeight = if (a.heavy) FontWeight.Medium else FontWeight.Normal)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
    }
}

/** Bateria desenhada na vertical, com o nível preenchido. */
@Composable
private fun BatteryGlyph(level: Int, charging: Boolean) {
    val color = when {
        charging -> PassColor
        level <= 15 -> FailColor
        level <= 30 -> WarnColor
        else -> Ink
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(width = 46.dp, height = 78.dp)) {
            val s = 2.dp.toPx()
            val capW = size.width * 0.4f
            val capH = 5.dp.toPx()
            drawRoundRect(Ink, Offset((size.width - capW) / 2, 0f), Size(capW, capH + 2.dp.toPx()), CornerRadius(2.dp.toPx()))
            val top = capH
            val bodyH = size.height - top
            drawRoundRect(Color.White, Offset(0f, top), Size(size.width, bodyH), CornerRadius(6.dp.toPx()))
            drawRoundRect(Ink, Offset(s / 2, top + s / 2), Size(size.width - s, bodyH - s), CornerRadius(6.dp.toPx()), style = Stroke(s))
            val pad = 4.dp.toPx()
            val innerH = bodyH - pad * 2
            val fillH = innerH * (level.coerceIn(0, 100) / 100f)
            drawRoundRect(color, Offset(pad, top + pad + innerH - fillH), Size(size.width - pad * 2, fillH), CornerRadius(3.dp.toPx()))
        }
        Spacer(Modifier.height(4.dp))
        Text(if (level >= 0) "$level%" else "—", style = MaterialTheme.typography.titleLarge, color = Ink)
    }
}

/** Gráfico estilo osciloscópio: grade fina e a corrente dos últimos 2 minutos. */
@Composable
private fun ScopeChart(values: List<Int>) {
    val labelColor = Muted
    Column {
        Canvas(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(6.dp)).background(Panel2)) {
            val grid = Line
            for (i in 1..3) {
                val y = size.height * i / 4f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            }
            for (i in 1..5) {
                val x = size.width * i / 6f
                drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            }
            if (values.size < 2) return@Canvas
            val max = (values.maxOrNull() ?: 1).coerceAtLeast(200) * 1.15f
            val step = size.width / (HISTORY - 1).toFloat()
            val offset = HISTORY - values.size
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = (offset + i) * step
                val y = size.height - (v / max) * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, Brand, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val last = values.last()
            drawCircle(Brand, 3.5.dp.toPx(), Offset((offset + values.size - 1) * step, size.height - (last / max) * size.height))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("2 min atrás", style = MaterialTheme.typography.bodySmall, color = labelColor, modifier = Modifier.weight(1f))
            Text(values.maxOrNull()?.let { "pico ${fmtInt(it)} mA" } ?: "", style = MaterialTheme.typography.bodySmall, color = labelColor)
            Spacer(Modifier.width(12.dp))
            Text("agora", style = MaterialTheme.typography.bodySmall, color = labelColor, fontFamily = Condensed)
        }
    }
}
