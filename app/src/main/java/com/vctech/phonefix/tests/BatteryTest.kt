package com.vctech.phonefix.tests

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vctech.phonefix.Brand
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.Hint
import com.vctech.phonefix.InfoRow
import com.vctech.phonefix.Muted
import com.vctech.phonefix.Panel
import com.vctech.phonefix.Panel2
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.PassFailBar
import com.vctech.phonefix.Results
import com.vctech.phonefix.Status
import com.vctech.phonefix.TestScaffold
import com.vctech.phonefix.WarnColor
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

private val ptBR: Locale = Locale.forLanguageTag("pt-BR")

data class BatteryInfo(
    val level: Int,
    val status: Int,
    val health: Int,
    val plugged: Int,
    val tempC: Float,
    val voltageMv: Int,
    val technology: String,
    val currentMa: Int?,
    val chargeMah: Int?,
    val cycles: Int?,
    val designMah: Int?,
) {
    /** Capacidade cheia estimada a partir da carga atual (contador de carga ÷ porcentagem). */
    val fullMah: Int? get() = if (chargeMah != null && level >= 5) chargeMah * 100 / level else null

    val healthPct: Int?
        get() {
            val d = designMah ?: return null
            val f = fullMah ?: return null
            if (d <= 0) return null
            return (f * 100 / d).coerceIn(1, 100)
        }

    val charging get() = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
}

fun readBattery(ctx: Context): BatteryInfo {
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val raw = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val level = if (raw >= 0 && scale > 0) raw * 100 / scale else -1

    val bm = ctx.getSystemService(BatteryManager::class.java)

    // A maioria informa µA; alguns fabricantes informam mA direto.
    val rawCur = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
    val currentMa = when {
        rawCur == Int.MIN_VALUE || rawCur == 0 -> null
        abs(rawCur) > 10_000 -> rawCur / 1000
        else -> rawCur
    }

    // Contador de carga em µAh (alguns em mAh).
    val rawCc = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE
    val chargeMah = when {
        rawCc == Int.MIN_VALUE || rawCc <= 0 -> null
        rawCc > 100_000 -> rawCc / 1000
        else -> rawCc
    }

    // Ciclos: Android 14+ (EXTRA_CYCLE_COUNT); em versões anteriores alguns aparelhos já enviam.
    val cycles = i?.getIntExtra("android.os.extra.CYCLE_COUNT", -1)?.takeIf { it >= 0 }

    return BatteryInfo(
        level = level,
        status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1,
        health = i?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1,
        plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0,
        tempC = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
        voltageMv = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0,
        technology = i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "—",
        currentMa = currentMa,
        chargeMah = chargeMah,
        cycles = cycles,
        designMah = designCapacity(ctx),
    )
}

private var cachedDesign: Int? = null
private var designRead = false

/** Capacidade de fábrica, lida do PowerProfile do sistema (funciona na maioria dos aparelhos). */
private fun designCapacity(ctx: Context): Int? {
    if (designRead) return cachedDesign
    designRead = true
    cachedDesign = runCatching {
        val c = Class.forName("com.android.internal.os.PowerProfile")
        val pp = c.getConstructor(Context::class.java).newInstance(ctx)
        (c.getMethod("getBatteryCapacity").invoke(pp) as Double).toInt()
    }.getOrNull()?.takeIf { it in 500..20_000 }
    return cachedDesign
}

private fun statusText(s: Int) = when (s) {
    BatteryManager.BATTERY_STATUS_CHARGING -> "Carregando"
    BatteryManager.BATTERY_STATUS_DISCHARGING -> "Descarregando"
    BatteryManager.BATTERY_STATUS_FULL -> "Completa"
    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Não está carregando"
    else -> "Desconhecido"
}

private fun healthText(h: Int) = when (h) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
    BatteryManager.BATTERY_HEALTH_DEAD -> "Morta"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Falha"
    BatteryManager.BATTERY_HEALTH_COLD -> "Muito fria"
    else -> "Desconhecida"
}

private fun pluggedText(p: Int) = when (p) {
    BatteryManager.BATTERY_PLUGGED_AC -> "Tomada"
    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Sem fio"
    BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
    else -> "Desconectado"
}

private data class Verdict(val title: String, val detail: String, val color: Color, val ok: Boolean)

private fun verdict(b: BatteryInfo): Verdict {
    val problems = mutableListOf<String>()
    if (b.health != BatteryManager.BATTERY_HEALTH_GOOD && b.health != BatteryManager.BATTERY_HEALTH_UNKNOWN && b.health != -1) {
        problems += "o sistema marca a bateria como ${healthText(b.health).lowercase(ptBR)}"
    }
    if (b.tempC >= 45f) problems += "temperatura alta (${"%.1f".format(ptBR, b.tempC)} °C)"
    val hp = b.healthPct
    if (hp != null && hp < 60) problems += "capacidade em $hp% da original"
    if (b.cycles != null && b.cycles >= 800) problems += "${b.cycles} ciclos de carga"

    return when {
        problems.isNotEmpty() -> Verdict("Recomendado trocar", problems.joinToString("; ").replaceFirstChar { it.uppercase() } + ".", FailColor, false)
        hp != null && hp < 80 -> Verdict("Bateria desgastada", "Capacidade em $hp% da original. Funciona, mas dura menos.", WarnColor, true)
        else -> Verdict("Bateria em bom estado", "Nenhum sinal de problema nas leituras do sistema.", PassColor, true)
    }
}

private fun summary(b: BatteryInfo): String = buildString {
    append("Nível ${b.level}% · ${statusText(b.status)}\n")
    append("Saúde (sistema): ${healthText(b.health)}\n")
    b.healthPct?.let { append("Capacidade estimada: $it% (${b.fullMah} de ${b.designMah} mAh)\n") }
    b.cycles?.let { append("Ciclos: $it\n") }
    append("Temperatura: ${"%.1f".format(ptBR, b.tempC)} °C · Tensão: ${"%.2f".format(ptBR, b.voltageMv / 1000f)} V")
}

@Composable
fun BatteryTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(readBattery(ctx)) }
    val history = remember { mutableStateListOf<Int>() }

    LaunchedEffect(Unit) {
        while (true) {
            info = readBattery(ctx)
            info.currentMa?.let {
                history.add(abs(it))
                if (history.size > 60) history.removeAt(0)
            }
            Results.setBatterySummary(summary(info))
            delay(1000)
        }
    }

    val v = verdict(info)

    TestScaffold(
        "Bateria",
        onBack,
        bottom = { PassFailBar(onResult, passLabel = "Bateria OK", failLabel = "Com problema") },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            LevelRing(info.level, info.charging)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(v.title, style = MaterialTheme.typography.headlineMedium, color = v.color)
                Text(v.detail, style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
        }

        Panel {
            Text("Capacidade estimada", color = Muted)
            val hp = info.healthPct
            if (hp != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$hp%", fontSize = 44.sp, fontWeight = FontWeight.Black,
                        color = when { hp >= 80 -> PassColor; hp >= 60 -> WarnColor; else -> FailColor })
                    Text("  ${info.fullMah} de ${info.designMah} mAh", color = Muted,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                }
                Hint("Estimativa pelo contador de carga. Fica mais precisa com a bateria acima de 50% e o aparelho em repouso.")
            } else {
                Text("Indisponível neste aparelho", style = MaterialTheme.typography.titleMedium)
                Hint("O fabricante não expõe a capacidade de fábrica ou o contador de carga. Use o estado do sistema, a temperatura e o teste de carga abaixo.")
            }
        }

        Panel {
            InfoRow("Estado (sistema)", healthText(info.health),
                if (info.health == BatteryManager.BATTERY_HEALTH_GOOD) PassColor else WarnColor)
            InfoRow("Situação", statusText(info.status))
            InfoRow("Fonte", pluggedText(info.plugged))
            InfoRow("Temperatura", "%.1f °C".format(ptBR, info.tempC),
                when { info.tempC >= 45 -> FailColor; info.tempC >= 40 -> WarnColor; else -> com.vctech.phonefix.Ink })
            InfoRow("Tensão", "%.2f V".format(ptBR, info.voltageMv / 1000f))
            InfoRow("Ciclos de carga", info.cycles?.toString() ?: "Não informado")
            InfoRow("Carga atual", info.chargeMah?.let { "$it mAh" } ?: "Não informado")
            InfoRow("Tecnologia", info.technology)
        }

        Panel {
            Text("Teste de carregamento", style = MaterialTheme.typography.titleMedium)
            val cur = info.currentMa
            if (cur == null) {
                Hint("Este aparelho não informa a corrente da bateria.")
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${abs(cur)}", fontSize = 36.sp, fontWeight = FontWeight.Black,
                        color = if (info.charging) PassColor else Brand)
                    Text(" mA ${if (info.charging) "entrando" else "saindo"}", color = Muted,
                        modifier = Modifier.align(Alignment.CenterVertically))
                }
                CurrentChart(history)
                Hint(
                    if (info.plugged == 0) "Conecte o carregador: a corrente deve virar entrada em poucos segundos. Se não virar, o problema pode ser cabo, carregador ou conector."
                    else "Carregador conectado. Acima de 1000 mA é carga rápida; abaixo de 300 mA, desconfie do cabo ou do conector."
                )
            }
        }
    }
}

@Composable
private fun LevelRing(level: Int, charging: Boolean) {
    val color = when {
        level < 0 -> Muted
        level <= 15 -> FailColor
        level <= 35 -> WarnColor
        else -> PassColor
    }
    Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(128.dp)) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(Panel2, 135f, 270f, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (level > 0) {
                drawArc(color, 135f, 270f * level / 100f, false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (level >= 0) "$level%" else "—", fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(if (charging) "carregando" else "bateria", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CurrentChart(values: List<Int>) {
    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1).coerceAtLeast(100).toFloat()
        val step = size.width / 59f
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = i * step
            val y = size.height - (v / max) * size.height * 0.9f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Brand, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}
