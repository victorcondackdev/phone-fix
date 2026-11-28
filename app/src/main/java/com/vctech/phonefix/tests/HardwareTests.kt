package com.vctech.phonefix.tests

import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.Hint
import com.vctech.phonefix.InfoRow
import com.vctech.phonefix.KeyBus
import com.vctech.phonefix.Muted
import com.vctech.phonefix.Panel
import com.vctech.phonefix.Panel2
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.PassFailBar
import com.vctech.phonefix.Status
import com.vctech.phonefix.TestScaffold
import kotlinx.coroutines.delay
import java.util.Locale

// ---------- Botões ----------

@Composable
fun ButtonsTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    var up by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        KeyBus.capture = true
        onDispose { KeyBus.capture = false }
    }
    LaunchedEffect(Unit) {
        KeyBus.events.collect {
            when (it) {
                KeyEvent.KEYCODE_VOLUME_UP -> up = true
                KeyEvent.KEYCODE_VOLUME_DOWN -> down = true
            }
        }
    }
    LaunchedEffect(up, down) {
        if (up && down) {
            delay(700)
            onResult(Status.PASS)
        }
    }

    TestScaffold(
        "Botões",
        onBack,
        bottom = {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { onResult(Status.FAIL) }) { Text("Algum botão não responde · marcar defeito", color = FailColor) }
            }
        },
    ) {
        Text("Aperte os dois botões de volume", style = MaterialTheme.typography.headlineMedium)
        KeyLight("Volume +", up)
        KeyLight("Volume −", down)
        Hint("O teste passa sozinho quando os dois forem detectados.")
        Panel {
            Text("Botão liga/desliga", style = MaterialTheme.typography.titleMedium)
            Hint("O Android não deixa apps lerem esse botão. Teste bloqueando e desbloqueando a tela; se tiver leitor de digital no botão, teste também.")
        }
    }
}

@Composable
private fun KeyLight(label: String, on: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (on) PassColor.copy(alpha = 0.18f) else Panel2)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Rounded.Check, null, tint = PassColor)
        else Text("aguardando", color = Muted)
    }
}

// ---------- Câmera e lanterna ----------

@Composable
fun CameraTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) {
        if (it != null) photo = it
    }
    val cm = remember { ctx.getSystemService(CameraManager::class.java) }
    val cams = remember {
        runCatching {
            cm.cameraIdList.map { id ->
                when (cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "frontal"
                    CameraCharacteristics.LENS_FACING_BACK -> "traseira"
                    else -> "externa"
                }
            }
        }.getOrDefault(emptyList())
    }
    val torchId = remember {
        runCatching {
            cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }
    var torch by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { torchId?.let { id -> runCatching { cm.setTorchMode(id, false) } } }
    }

    TestScaffold(
        "Câmera e lanterna",
        onBack,
        bottom = { PassFailBar(onResult, passLabel = "Tudo certo", failLabel = "Com defeito") },
    ) {
        Panel {
            val counts = cams.groupingBy { it }.eachCount()
            InfoRow("Câmeras visíveis ao sistema", "${cams.size}")
            if (counts.isNotEmpty()) {
                Hint(counts.entries.joinToString(" · ") { "${it.value} ${it.key}" })
            }
            Hint("Muitos aparelhos agrupam as lentes extras (ultrawide, macro) numa câmera só; teste-as trocando o zoom no app de câmera.")
        }

        BigButton("Tirar foto de teste") {
            try {
                launcher.launch(null)
            } catch (e: ActivityNotFoundException) {
                error = "Nenhum app de câmera encontrado."
            }
        }
        error?.let { Hint(it, FailColor) }
        photo?.let { bmp ->
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Foto de teste",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                    .clip(RoundedCornerShape(18.dp)),
            )
            Hint("Confira foco, manchas, poeira dentro da lente e cores. No app de câmera, troque para a frontal e tire outra.")
        }

        Panel {
            Text("Lanterna (flash)", style = MaterialTheme.typography.titleMedium)
            if (torchId == null) {
                Hint("Este aparelho não informa ter flash.")
            } else {
                OutlinedButton(
                    onClick = {
                        torch = !torch
                        runCatching { cm.setTorchMode(torchId, torch) }
                            .onFailure { error = "Não foi possível acionar a lanterna (câmera em uso?)." }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Icon(if (torch) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (torch) "Desligar lanterna" else "Ligar lanterna")
                }
            }
        }
    }
}

// ---------- Sensores ----------

private data class SensorDef(val type: Int, val name: String, val unit: String, val tip: String)

private val sensorDefs = listOf(
    SensorDef(Sensor.TYPE_ACCELEROMETER, "Acelerômetro", "m/s²", "Gire o aparelho: os valores mudam."),
    SensorDef(Sensor.TYPE_GYROSCOPE, "Giroscópio", "rad/s", "Gire rápido: os valores saem do zero."),
    SensorDef(Sensor.TYPE_MAGNETIC_FIELD, "Bússola", "µT", "Aproxime de algo metálico."),
    SensorDef(Sensor.TYPE_PROXIMITY, "Proximidade", "cm", "Cubra a parte de cima da tela com a mão."),
    SensorDef(Sensor.TYPE_LIGHT, "Luz ambiente", "lx", "Tape o topo da tela ou aponte para uma lâmpada."),
    SensorDef(Sensor.TYPE_PRESSURE, "Barômetro", "hPa", "Só existe em alguns modelos."),
)

@Composable
fun SensorsTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    val sm = remember { ctx.getSystemService(SensorManager::class.java) }
    val values = remember { mutableStateMapOf<Int, FloatArray>() }
    val changed = remember { mutableStateMapOf<Int, Boolean>() }

    DisposableEffect(Unit) {
        val first = HashMap<Int, FloatArray>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val t = e.sensor.type
                val v = e.values.copyOf()
                values[t] = v
                val f = first.getOrPut(t) { v }
                if (changed[t] != true && f.indices.any { kotlin.math.abs(f[it] - v[it]) > 0.5f }) changed[t] = true
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        sensorDefs.forEach { d -> sm?.getDefaultSensor(d.type)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) } }
        onDispose { sm?.unregisterListener(listener) }
    }

    TestScaffold(
        "Sensores",
        onBack,
        bottom = { PassFailBar(onResult, passLabel = "Todos respondem", failLabel = "Algum falhou") },
    ) {
        Hint("Cada sensor fica verde quando o valor muda. Siga a dica de cada um.")
        sensorDefs.forEach { d ->
            val sensor = sm?.getDefaultSensor(d.type)
            val v = values[d.type]
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(
                            when {
                                sensor == null -> Muted
                                changed[d.type] == true -> PassColor
                                else -> com.vctech.phonefix.WarnColor
                            }
                        )
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(d.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            sensor == null -> "não encontrado"
                            v == null -> "sem leitura"
                            d.type == Sensor.TYPE_PROXIMITY ->
                                if (v[0] < (sensor.maximumRange.takeIf { it > 0 } ?: 5f)) "PERTO" else "longe"
                            v.size >= 3 && d.type != Sensor.TYPE_LIGHT && d.type != Sensor.TYPE_PRESSURE ->
                                "%.1f  %.1f  %.1f".format(Locale.US, v[0], v[1], v[2])
                            else -> "%.0f %s".format(Locale.US, v[0], d.unit)
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = if (sensor == null) Muted else com.vctech.phonefix.Ink,
                    )
                }
                if (sensor != null) Hint(d.tip)
            }
        }
    }
}

// ---------- Informações do aparelho ----------

private fun gb(bytes: Long) = "%.1f GB".format(Locale.forLanguageTag("pt-BR"), bytes / 1_000_000_000.0)

fun deviceInfo(ctx: Context): List<Pair<String, String>> {
    val out = mutableListOf<Pair<String, String>>()
    out += "Fabricante" to Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    out += "Modelo" to "${Build.MODEL} (${Build.DEVICE})"
    out += "Android" to "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}"
    out += "Patch de segurança" to (Build.VERSION.SECURITY_PATCH ?: "—")

    runCatching {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        out += "RAM" to "${gb(mi.totalMem)} · ${gb(mi.availMem)} livre"
    }
    runCatching {
        val st = StatFs(Environment.getDataDirectory().path)
        out += "Armazenamento" to "${gb(st.totalBytes)} · ${gb(st.availableBytes)} livre"
    }
    val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
    out += "Processador" to "$soc · ${Runtime.getRuntime().availableProcessors()} núcleos"
    runCatching {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
        @Suppress("DEPRECATION")
        val hz = wm.defaultDisplay.refreshRate
        out += "Tela" to "$w × $h px · ${ctx.resources.displayMetrics.densityDpi} dpi · ${hz.toInt()} Hz"
    }
    return out
}

@Composable
fun DeviceInfoScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val info = remember { deviceInfo(ctx) }
    TestScaffold("Informações do aparelho", onBack) {
        Panel { info.forEach { (k, v) -> InfoRow(k, v) } }
        Hint("Confira se o modelo e a memória batem com o que o cliente informou ou com a caixa do aparelho.")
    }
}
