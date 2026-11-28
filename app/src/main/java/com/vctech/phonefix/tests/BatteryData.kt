package com.vctech.phonefix.tests

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

val ptBR: Locale = Locale.forLanguageTag("pt-BR")

// ---------------------------------------------------------------- leitura da bateria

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

    /** Carga restante em mAh: contador do sistema ou, se faltar, estimativa pela porcentagem. */
    val remainingMah: Int?
        get() = chargeMah ?: designMah?.let { it * level.coerceAtLeast(0) / 100 }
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

    // Ciclos: Android 14+ (EXTRA_CYCLE_COUNT); alguns aparelhos mais antigos já enviam.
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

fun statusText(s: Int) = when (s) {
    BatteryManager.BATTERY_STATUS_CHARGING -> "Carregando"
    BatteryManager.BATTERY_STATUS_DISCHARGING -> "Descarregando"
    BatteryManager.BATTERY_STATUS_FULL -> "Completa"
    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Não está carregando"
    else -> "Desconhecido"
}

fun healthText(h: Int) = when (h) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
    BatteryManager.BATTERY_HEALTH_DEAD -> "Morta"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Falha"
    BatteryManager.BATTERY_HEALTH_COLD -> "Muito fria"
    else -> "Desconhecida"
}

fun pluggedText(p: Int) = when (p) {
    BatteryManager.BATTERY_PLUGGED_AC -> "Tomada"
    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Sem fio"
    8 -> "Dock" // BATTERY_PLUGGED_DOCK (API 33)
    else -> "Desconectado"
}

// ---------------------------------------------------------------- formatação

fun fmtInt(n: Int) = "%,d".format(ptBR, n)

fun fmtDuration(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "menos de 1 min"
        min < 60 -> "$min min"
        min % 60 == 0L -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }
}

fun fmtBytes(b: Long): String = when {
    b >= 1_000_000_000 -> "%.1f GB".format(ptBR, b / 1e9)
    b >= 1_000_000 -> "${b / 1_000_000} MB"
    else -> "${b / 1000} KB"
}

// ---------------------------------------------------------------- fatores do aparelho

enum class Impact(val label: String, val rank: Int) { HIGH("Alto", 0), MEDIUM("Médio", 1), LOW("Baixo", 2) }

data class Factor(
    val title: String,
    val detail: String,
    val impact: Impact,
    val action: String,
    val intent: Intent,
)

/** Configurações e estados do aparelho que aumentam o consumo agora. */
fun detectFactors(ctx: Context, b: BatteryInfo): List<Factor> {
    val out = mutableListOf<Factor>()
    val cr = ctx.contentResolver
    val display = Intent(Settings.ACTION_DISPLAY_SETTINGS)

    // Brilho
    val auto = runCatching {
        Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    }.getOrDefault(false)
    val bright = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
    val maxB = runCatching {
        val res = Resources.getSystem()
        val id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        if (id != 0) res.getInteger(id) else 255
    }.getOrDefault(255).coerceAtLeast(1)
    val pct = bright?.let { (it * 100 / maxB).coerceIn(0, 100) }
    if (!auto && pct != null && pct >= 55) {
        out += Factor(
            "Brilho fixo em $pct%",
            "A tela é o que mais gasta com o aparelho ligado. Cada 10% de brilho a mais pode somar dezenas de mA.",
            if (pct >= 75) Impact.HIGH else Impact.MEDIUM, "Ajustar brilho", display,
        )
    } else if (auto && pct != null && pct >= 80) {
        out += Factor(
            "Brilho automático lá em cima ($pct%)",
            "O ambiente está claro ou o ajuste automático aprendeu a deixar a tela forte. Puxe a barra de brilho para baixo uma vez para ele reaprender.",
            Impact.MEDIUM, "Ajustar brilho", display,
        )
    }

    // Taxa de atualização
    val hz = runCatching {
        @Suppress("DEPRECATION")
        ctx.getSystemService(WindowManager::class.java).defaultDisplay.refreshRate
    }.getOrNull()
    if (hz != null && hz >= 89f) {
        out += Factor(
            "Tela a ${hz.toInt()} Hz",
            "Taxa alta deixa tudo mais fluido, mas faz a tela e o processador trabalharem mais. Em 60 Hz a economia costuma ser de 5 a 15%.",
            Impact.MEDIUM, "Mudar taxa", display,
        )
    }

    // Rede
    runCatching {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) {
            out += Factor(
                "Usando dados móveis",
                "A rede celular gasta bem mais que o Wi-Fi, principalmente em 5G ou com sinal fraco, quando o rádio força a potência.",
                Impact.MEDIUM, "Abrir Wi-Fi", Intent(Settings.ACTION_WIFI_SETTINGS),
            )
        }
    }

    // Temperatura
    val thermal = if (Build.VERSION.SDK_INT >= 29) {
        runCatching { ctx.getSystemService(PowerManager::class.java).currentThermalStatus }.getOrDefault(0)
    } else 0
    if (thermal >= PowerManager.THERMAL_STATUS_MODERATE || b.tempC >= 40f) {
        out += Factor(
            "Aparelho quente (${"%.0f".format(ptBR, b.tempC)} °C)",
            "Calor aumenta o consumo e desgasta a bateria. Feche jogos e câmera, tire a capa e evite usar carregando.",
            if (b.tempC >= 43f || thermal >= PowerManager.THERMAL_STATUS_SEVERE) Impact.HIGH else Impact.MEDIUM,
            "Ver apps abertos", Intent(Settings.ACTION_APPLICATION_SETTINGS),
        )
    }

    // Economia de bateria
    val saver = runCatching { ctx.getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false)
    if (!saver && b.level in 0..30 && !b.charging) {
        out += Factor(
            "Economia de bateria desligada",
            "Com ${b.level}% restantes, ligar a economia limita o segundo plano e o processador.",
            Impact.MEDIUM, "Ligar economia", Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        )
    }

    // Localização
    val loc = runCatching {
        val lm = ctx.getSystemService(LocationManager::class.java)
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
    }.getOrDefault(false)
    if (loc) {
        out += Factor(
            "Localização ligada",
            "Sozinha gasta pouco, mas apps de mapa, transporte e redes sociais podem ficar pedindo GPS em segundo plano.",
            Impact.LOW, "Ver permissões", Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        )
    }

    // Tempo para apagar a tela
    val timeout = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull()
    if (timeout != null && timeout > 60_000) {
        out += Factor(
            "Tela apaga só depois de ${fmtDuration(timeout.toLong())}",
            "Toda vez que você larga o celular, a tela fica acesa à toa. 30 segundos já basta.",
            Impact.LOW, "Ajustar", display,
        )
    }

    // Tema escuro (OLED)
    val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    if (!night) {
        out += Factor(
            "Tema escuro desligado",
            "Em telas OLED/AMOLED, pixel preto fica apagado. O tema escuro economiza bastante com o brilho alto.",
            Impact.LOW, "Ativar", display,
        )
    }

    // Bluetooth
    val bt = runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
    if (bt) {
        out += Factor(
            "Bluetooth ligado",
            "Gasta pouco quando parado. Só vale desligar se não usa fone, relógio ou carro.",
            Impact.LOW, "Abrir Bluetooth", Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
        )
    }

    return out.sortedBy { it.impact.rank }
}

/** Classificação do consumo com a tela ligada. */
fun activeDrainLabel(ma: Int): Pair<String, Impact> = when {
    ma < 250 -> "Consumo leve" to Impact.LOW
    ma < 500 -> "Consumo moderado" to Impact.LOW
    ma < 800 -> "Consumo alto" to Impact.MEDIUM
    else -> "Consumo muito alto" to Impact.HIGH
}

/** Classificação do consumo com a tela desligada. */
fun idleDrainVerdict(ma: Int): Triple<String, String, Impact> = when {
    ma <= 15 -> Triple("Excelente", "O aparelho dorme direito quando a tela apaga.", Impact.LOW)
    ma <= 40 -> Triple("Normal", "Dentro do esperado para um celular com notificações e rede ligadas.", Impact.LOW)
    ma <= 80 -> Triple("Alto", "Algo está acordando o aparelho com a tela apagada. Veja os apps com mais tempo em segundo plano.", Impact.MEDIUM)
    else -> Triple("Muito alto", "Tem app ou serviço drenando em segundo plano. Restrinja os primeiros da lista e meça de novo.", Impact.HIGH)
}

// ---------------------------------------------------------------- apps

data class AppDrain(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val fgMs: Long,
    val bgMs: Long,
    val mobileBytes: Long,
    val wifiBytes: Long,
    val icon: ImageBitmap? = null,
) {
    /** Pontuação relativa: o Android não entrega mAh por app, então combinamos os sinais que mais gastam. */
    val score: Double
        get() = fgMs / 60_000.0 + bgMs / 60_000.0 * 0.6 + mobileBytes / 1e6 * 0.4 + wifiBytes / 1e6 * 0.05

    fun reasons(): List<String> {
        val r = mutableListOf<String>()
        if (fgMs >= 60_000) r += "${fmtDuration(fgMs)} de tela"
        if (bgMs >= 60_000) r += "${fmtDuration(bgMs)} em segundo plano"
        if (mobileBytes >= 5_000_000) r += "${fmtBytes(mobileBytes)} de dados móveis"
        if (wifiBytes >= 50_000_000) r += "${fmtBytes(wifiBytes)} no Wi-Fi"
        return r
    }

    fun advice(): String = when {
        bgMs >= 30 * 60_000 && system ->
            "Serviço do sistema muito ativo. Atualize o app e reinicie o aparelho; se continuar, limpe o cache dele."
        bgMs >= 30 * 60_000 ->
            "Muito tempo trabalhando escondido. Toque e restrinja: Bateria › Restrito (ou Otimizada)."
        mobileBytes >= 150_000_000 ->
            "Muitos dados móveis. Desative \"dados em segundo plano\" para ele ou use no Wi-Fi."
        fgMs >= 2 * 3_600_000 ->
            "O gasto vem do tempo de tela. Brilho menor e tema escuro no app ajudam."
        else -> "Uso dentro do normal."
    }

    val heavy get() = bgMs >= 30 * 60_000 || mobileBytes >= 150_000_000 || fgMs >= 2 * 3_600_000
}

fun hasUsageAccess(ctx: Context): Boolean {
    val aom = ctx.getSystemService(AppOpsManager::class.java) ?: return false
    val mode = if (Build.VERSION.SDK_INT >= 29) {
        aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    } else {
        @Suppress("DEPRECATION")
        aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

fun usageAccessIntent(ctx: Context): Intent =
    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
        if (Build.VERSION.SDK_INT >= 29) data = Uri.fromParts("package", ctx.packageName, null)
    }

fun appSettingsIntent(pkg: String): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))

suspend fun loadAppDrain(ctx: Context, hours: Int = 24): List<AppDrain> = withContext(Dispatchers.IO) {
    val end = System.currentTimeMillis()
    val start = end - hours * 3_600_000L
    val pm = ctx.packageManager
    val usm = ctx.getSystemService(UsageStatsManager::class.java)
    val stats = runCatching { usm.queryAndAggregateUsageStats(start, end) }.getOrDefault(emptyMap())

    val mobile = HashMap<String, Long>()
    val wifi = HashMap<String, Long>()
    val nsm = ctx.getSystemService(NetworkStatsManager::class.java)
    fun collect(type: Int, into: HashMap<String, Long>) {
        runCatching {
            val ns = nsm.querySummary(type, null, start, end)
            val bucket = NetworkStats.Bucket()
            val byUid = HashMap<Int, Long>()
            while (ns.hasNextBucket()) {
                ns.getNextBucket(bucket)
                byUid[bucket.uid] = (byUid[bucket.uid] ?: 0L) + bucket.rxBytes + bucket.txBytes
            }
            ns.close()
            byUid.forEach { (uid, bytes) ->
                pm.getPackagesForUid(uid)?.firstOrNull()?.let { into[it] = (into[it] ?: 0L) + bytes }
            }
        }
    }
    if (nsm != null) {
        @Suppress("DEPRECATION")
        collect(ConnectivityManager.TYPE_WIFI, wifi)
        if (Build.VERSION.SDK_INT >= 29) {
            @Suppress("DEPRECATION")
            collect(ConnectivityManager.TYPE_MOBILE, mobile)
        }
    }

    val pkgs = (stats.keys + mobile.keys + wifi.keys).toSet() - ctx.packageName
    pkgs.mapNotNull { pkg ->
        val u = stats[pkg]
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        AppDrain(
            pkg = pkg,
            label = info?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: pkg,
            system = info != null && (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0,
            fgMs = u?.totalTimeInForeground ?: 0L,
            bgMs = if (Build.VERSION.SDK_INT >= 29) u?.totalTimeForegroundServiceUsed ?: 0L else 0L,
            mobileBytes = mobile[pkg] ?: 0L,
            wifiBytes = wifi[pkg] ?: 0L,
        ).takeIf { it.score >= 2.0 }
    }
        .sortedByDescending { it.score }
        .take(15)
        .map { a ->
            a.copy(icon = runCatching { pm.getApplicationIcon(a.pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull())
        }
}

// ---------------------------------------------------------------- medição com a tela desligada

data class IdleResult(val avgMa: Int, val minutes: Long, val at: Long)

object IdleMeter {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("idle_meter", Context.MODE_PRIVATE)

    fun start(ctx: Context, b: BatteryInfo) {
        prefs(ctx).edit()
            .putLong("t0", System.currentTimeMillis())
            .putInt("mah0", b.chargeMah ?: -1)
            .putInt("lvl0", b.level)
            .apply()
    }

    fun startedAt(ctx: Context): Long? = prefs(ctx).getLong("t0", 0L).takeIf { it > 0 }

    fun cancel(ctx: Context) {
        prefs(ctx).edit().remove("t0").remove("mah0").remove("lvl0").apply()
    }

    fun last(ctx: Context): IdleResult? {
        val p = prefs(ctx)
        val ma = p.getInt("res_ma", -1)
        if (ma < 0) return null
        return IdleResult(ma, p.getLong("res_min", 0), p.getLong("res_at", 0))
    }

    /**
     * Fecha a medição se já passou tempo suficiente.
     * Retorna o resultado, um texto de erro, ou null se ainda é cedo.
     */
    fun tryFinish(ctx: Context, now: BatteryInfo): Pair<IdleResult?, String?>? {
        val p = prefs(ctx)
        val t0 = p.getLong("t0", 0L).takeIf { it > 0 } ?: return null
        val elapsed = System.currentTimeMillis() - t0
        if (elapsed < 3 * 60_000) return null
        val hours = elapsed / 3_600_000.0
        val mah0 = p.getInt("mah0", -1)
        val lvl0 = p.getInt("lvl0", -1)
        cancel(ctx)

        if (now.charging || now.plugged != 0) return null to "O carregador foi conectado durante a medição. Comece de novo com ele desconectado."
        val used: Double? = when {
            mah0 > 0 && now.chargeMah != null -> (mah0 - now.chargeMah).toDouble()
            lvl0 >= 0 && (now.fullMah ?: now.designMah) != null ->
                (lvl0 - now.level) / 100.0 * (now.fullMah ?: now.designMah!!)
            else -> null
        }
        if (used == null) return null to "Este aparelho não informa a carga em mAh, então não dá para medir."
        if (used < 0) return null to "A carga subiu durante a medição. Desconecte o carregador e comece de novo."
        if (mah0 <= 0 && used == 0.0) return null to "Este aparelho só informa a porcentagem. Deixe pelo menos 1 hora para a medição detectar a queda."

        val res = IdleResult((used / hours).toInt(), elapsed / 60_000, System.currentTimeMillis())
        p.edit().putInt("res_ma", res.avgMa).putLong("res_min", res.minutes).putLong("res_at", res.at).apply()
        return res to null
    }
}
