package com.vctech.phonefix.tests

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.Brand
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.GhostButton
import com.vctech.phonefix.Hint
import com.vctech.phonefix.InfoRow
import com.vctech.phonefix.Ink
import com.vctech.phonefix.Line
import com.vctech.phonefix.Muted
import com.vctech.phonefix.Panel
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.Results
import com.vctech.phonefix.SectionTitle
import com.vctech.phonefix.Tag
import com.vctech.phonefix.TestScaffold
import com.vctech.phonefix.ToolId
import com.vctech.phonefix.WarnColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

// ---------------------------------------------------------------- estado da conexão

private data class NetState(
    val type: String,
    val online: Boolean,
    val validated: Boolean,
    val vpn: Boolean,
    val metered: Boolean,
    val wifiRssi: Int?,
    val wifiLinkMbps: Int?,
    val wifiFreqMhz: Int?,
    val cellLevel: Int?,
)

private fun readNet(ctx: Context): NetState {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
    val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val cell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val type = when {
        caps == null -> "Sem conexão"
        wifi -> "Wi-Fi"
        cell -> "Dados móveis"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Cabo de rede"
        else -> "Outra"
    }
    @Suppress("DEPRECATION")
    val info = if (wifi) runCatching { ctx.applicationContext.getSystemService(WifiManager::class.java).connectionInfo }.getOrNull() else null
    val level = if (Build.VERSION.SDK_INT >= 28) {
        runCatching { ctx.getSystemService(TelephonyManager::class.java).signalStrength?.level }.getOrNull()
    } else null
    return NetState(
        type = type,
        online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
        validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
        vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
        metered = runCatching { cm.isActiveNetworkMetered }.getOrDefault(false),
        wifiRssi = info?.rssi?.takeIf { it in -126..-1 },
        wifiLinkMbps = info?.linkSpeed?.takeIf { it > 0 },
        wifiFreqMhz = info?.frequency?.takeIf { it > 0 },
        cellLevel = level,
    )
}

private fun rssiQuality(rssi: Int): Pair<String, Int> = when {
    rssi >= -55 -> "Excelente" to 4
    rssi >= -67 -> "Bom" to 3
    rssi >= -75 -> "Fraco" to 2
    else -> "Muito fraco" to 1
}

private fun band(freq: Int) = when {
    freq >= 5925 -> "6 GHz"
    freq >= 4900 -> "5 GHz"
    else -> "2,4 GHz"
}

// ---------------------------------------------------------------- teste de velocidade

private data class SpeedResult(val pingMs: Int?, val jitterMs: Int?, val downMbps: Double?, val upMbps: Double?)

private suspend fun measurePing(): Pair<Int, Int>? = withContext(Dispatchers.IO) {
    val times = (1..7).mapNotNull {
        runCatching {
            val t = System.nanoTime()
            val c = URL("https://www.google.com/generate_204").openConnection() as HttpURLConnection
            c.connectTimeout = 4000; c.readTimeout = 4000; c.useCaches = false
            c.responseCode
            c.inputStream.close()
            ((System.nanoTime() - t) / 1_000_000).toInt()
        }.getOrNull()
    }.drop(1) // a primeira inclui o aperto de mão TLS
    if (times.isEmpty()) null else times.sorted()[times.size / 2] to (times.max() - times.min())
}

private suspend fun measureDown(maxBytes: Long, onLive: (Double) -> Unit): Double? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL("https://speed.cloudflare.com/__down?bytes=$maxBytes").openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000; c.useCaches = false
        val buf = ByteArray(64 * 1024)
        var total = 0L
        val t0 = System.nanoTime()
        var lastUi = t0
        c.inputStream.use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                total += n
                val now = System.nanoTime()
                if (now - lastUi > 250_000_000) {
                    lastUi = now
                    val live = total * 8 / ((now - t0) / 1e9) / 1e6
                    withContext(Dispatchers.Main) { onLive(live) }
                }
                if (now - t0 > 10_000_000_000) break
            }
        }
        c.disconnect()
        total * 8 / ((System.nanoTime() - t0) / 1e9) / 1e6
    }.getOrNull()
}

private suspend fun measureUp(maxBytes: Long, onLive: (Double) -> Unit): Double? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 10000; c.doOutput = true; c.requestMethod = "POST"
        c.setFixedLengthStreamingMode(maxBytes)
        c.setRequestProperty("Content-Type", "application/octet-stream")
        val chunk = ByteArray(64 * 1024).also { Random.nextBytes(it) }
        var sent = 0L
        val t0 = System.nanoTime()
        var lastUi = t0
        c.outputStream.use { out ->
            while (sent < maxBytes) {
                val n = minOf(chunk.size.toLong(), maxBytes - sent).toInt()
                out.write(chunk, 0, n)
                sent += n
                val now = System.nanoTime()
                if (now - lastUi > 250_000_000) {
                    lastUi = now
                    val live = sent * 8 / ((now - t0) / 1e9) / 1e6
                    withContext(Dispatchers.Main) { onLive(live) }
                }
            }
        }
        c.responseCode
        c.disconnect()
        sent * 8 / ((System.nanoTime() - t0) / 1e9) / 1e6
    }.getOrNull()
}

private fun downVerdict(mbps: Double): Pair<String, Color> = when {
    mbps >= 50 -> "Ótima: vídeo em 4K, chamadas e downloads grandes sem sofrer" to PassColor
    mbps >= 15 -> "Boa: vídeo em HD, chamadas de vídeo e redes sociais" to PassColor
    mbps >= 5 -> "Básica: navegação e vídeo em qualidade baixa" to WarnColor
    else -> "Lenta: até mensagens e fotos demoram" to FailColor
}

private fun fmtMbps(v: Double) = if (v >= 100) "%.0f".format(ptBR, v) else "%.1f".format(ptBR, v)

private fun Context.openSettings(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

// ---------------------------------------------------------------- tela

@Composable
fun NetworkScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var net by remember { mutableStateOf(readNet(ctx)) }
    var phase by remember { mutableStateOf("idle") } // idle, ping, down, up, done
    var live by remember { mutableStateOf(0.0) }
    var result by remember { mutableStateOf<SpeedResult?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            net = readNet(ctx)
            delay(2000)
        }
    }

    TestScaffold("Rede e internet", onBack) {
        // ------------------------------------------------ conexão
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Conectado por", color = Muted, style = MaterialTheme.typography.bodyMedium)
                    Text(net.type, style = MaterialTheme.typography.headlineLarge, color = Ink)
                }
                val bars = net.wifiRssi?.let { rssiQuality(it).second } ?: net.cellLevel
                if (bars != null) SignalBars(bars, if (net.wifiRssi != null) 4 else 4)
            }
            when {
                !net.online -> Tag("Sem conexão", FailColor)
                !net.validated -> Tag("Conectado, mas sem internet", FailColor)
                else -> Tag("Internet funcionando", PassColor)
            }
            HorizontalDivider(color = Line)
            net.wifiRssi?.let { r ->
                val (q, _) = rssiQuality(r)
                InfoRow("Sinal do Wi-Fi", "$q ($r dBm)", if (r >= -67) Ink else WarnColor)
            }
            net.wifiFreqMhz?.let { InfoRow("Faixa", band(it)) }
            net.wifiLinkMbps?.let { InfoRow("Velocidade do link", "$it Mbps") }
            if (net.wifiRssi == null) net.cellLevel?.let {
                InfoRow("Sinal da operadora", listOf("Sem sinal", "Muito fraco", "Fraco", "Bom", "Ótimo").getOrElse(it) { "—" } + " ($it/4)")
            }
            InfoRow("VPN", if (net.vpn) "Ativa" else "Desligada")
            InfoRow("Rede tarifada", if (net.metered) "Sim (gasta franquia)" else "Não")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Wi-Fi", Modifier.weight(1f)) { ctx.openSettings(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                GhostButton("Rede móvel", Modifier.weight(1f)) {
                    ctx.openSettings(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
                }
            }
        }

        // ------------------------------------------------ diagnóstico
        val tips = buildList {
            if (net.online && !net.validated) add("A rede está conectada mas não chega na internet. Desligue e ligue o roteador; se for Wi-Fi público, abra o navegador para aceitar os termos.")
            net.wifiRssi?.let { if (it < -70) add("Sinal do Wi-Fi fraco. Chegue mais perto do roteador ou tire o roteador de dentro de armários e de trás da TV.") }
            net.wifiFreqMhz?.let { if (it < 4900 && (net.wifiLinkMbps ?: 0) < 150) add("Conectado na faixa de 2,4 GHz, que é mais lenta e congestionada. Se o roteador tiver rede 5 GHz, use ela quando estiver perto.") }
            if (net.vpn) add("Há uma VPN ativa: ela pode deixar a internet mais lenta e aumentar a latência.")
            if (net.wifiRssi == null && (net.cellLevel ?: 4) <= 1) add("Sinal da operadora muito fraco. O celular gasta mais bateria tentando manter a conexão.")
        }
        if (tips.isNotEmpty()) {
            SectionTitle("O que pode estar atrapalhando")
            Panel { tips.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) } }
        }

        // ------------------------------------------------ velocidade
        SectionTitle("Teste de velocidade")
        Panel {
            val r = result
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Metric(
                    "Download", Modifier.weight(1f),
                    when { phase == "down" -> fmtMbps(live); r?.downMbps != null -> fmtMbps(r.downMbps); else -> "—" },
                    "Mbps", active = phase == "down",
                )
                Metric(
                    "Upload", Modifier.weight(1f),
                    when { phase == "up" -> fmtMbps(live); r?.upMbps != null -> fmtMbps(r.upMbps); else -> "—" },
                    "Mbps", active = phase == "up",
                )
                Metric("Latência", Modifier.weight(0.8f), r?.pingMs?.toString() ?: "—", "ms", active = phase == "ping")
            }
            if (phase == "done" && r != null) {
                HorizontalDivider(color = Line)
                r.downMbps?.let { d ->
                    val (txt, c) = downVerdict(d)
                    Text(txt, style = MaterialTheme.typography.titleMedium, color = c)
                }
                r.pingMs?.let { p ->
                    Hint(
                        when {
                            p <= 40 -> "Latência baixa (variação de ${r.jitterMs} ms): bom para jogos online e chamadas."
                            p <= 100 -> "Latência ok (variação de ${r.jitterMs} ms) para chamadas; em jogos rápidos pode ter algum atraso."
                            else -> "Latência alta: chamadas podem picotar e jogos ficam atrasados."
                        }
                    )
                }
                if (r.downMbps == null && r.pingMs == null) Hint("Não foi possível falar com os servidores de teste. Confira se há internet.", FailColor)
                net.wifiLinkMbps?.let { link ->
                    val d = r.downMbps
                    if (d != null && d < link * 0.25 && link >= 100) {
                        Hint("O Wi-Fi entre o celular e o roteador aguenta $link Mbps, mas a internet entregou ${fmtMbps(d)}. O gargalo provavelmente é o plano ou a operadora, não o celular.")
                    }
                }
            }
            if (phase != "idle" && phase != "done") {
                Hint(when (phase) { "ping" -> "Medindo latência…"; "down" -> "Baixando dados de teste…"; else -> "Enviando dados de teste…" })
            } else {
                if (net.metered) Hint("Você está numa rede tarifada: o teste usa cerca de 40 MB da franquia.", WarnColor)
                BigButton(if (r == null) "Iniciar teste" else "Testar de novo", enabled = net.online) {
                    scope.launch {
                        result = null
                        phase = "ping"
                        val ping = measurePing()
                        phase = "down"; live = 0.0
                        val down = measureDown(if (net.metered) 25_000_000 else 100_000_000) { live = it }
                        phase = "up"; live = 0.0
                        val up = measureUp(if (net.metered) 8_000_000 else 20_000_000) { live = it }
                        val res = SpeedResult(ping?.first, ping?.second, down, up)
                        result = res
                        phase = "done"
                        Results.setNote(
                            ToolId.NETWORK,
                            "${net.type}: download ${down?.let { fmtMbps(it) } ?: "—"} Mbps · upload ${up?.let { fmtMbps(it) } ?: "—"} Mbps · latência ${ping?.first ?: "—"} ms",
                        )
                    }
                }
            }
            Hint("Servidores de teste: Cloudflare (velocidade) e Google (latência).")
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Metric(label: String, modifier: Modifier, value: String, unit: String, active: Boolean) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (active) Brand else Muted)
        Text(value, style = MaterialTheme.typography.headlineLarge, color = if (active) Brand else Ink, maxLines = 1)
        Text(unit, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}

@Composable
private fun SignalBars(level: Int, max: Int) {
    Canvas(Modifier.size(width = 44.dp, height = 36.dp)) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (max - 1)) / max
        for (i in 0 until max) {
            val h = size.height * (i + 1) / max
            drawRoundRect(
                if (i < level) Ink else Line,
                Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(2.dp.toPx()),
            )
        }
    }
    Spacer(Modifier.width(2.dp).padding(0.dp))
}
