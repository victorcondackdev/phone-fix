package com.vctech.phonefix.tests

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.Hint
import com.vctech.phonefix.LevelMeter
import com.vctech.phonefix.Panel
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.PassFailBar
import com.vctech.phonefix.Status
import com.vctech.phonefix.TestScaffold
import com.vctech.phonefix.WarnColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---------- Geração e reprodução de som ----------

private fun tone(freq: Double, ms: Int, rate: Int = 44_100): ShortArray {
    val n = rate * ms / 1000
    val fade = rate / 100 // 10 ms de rampa para não estalar
    return ShortArray(n) { i ->
        val env = min(1.0, min(i, n - i).toDouble() / fade)
        (sin(2 * PI * freq * i / rate) * env * Short.MAX_VALUE * 0.85).toInt().toShort()
    }
}

private suspend fun playPcm(data: ShortArray, rate: Int, usage: Int) = withContext(Dispatchers.IO) {
    if (data.isEmpty()) return@withContext
    val track = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(
                    if (usage == AudioAttributes.USAGE_VOICE_COMMUNICATION) AudioAttributes.CONTENT_TYPE_SPEECH
                    else AudioAttributes.CONTENT_TYPE_SONIFICATION
                )
                .build()
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(data.size * 2)
        .build()
    try {
        track.write(data, 0, data.size)
        track.play()
        delay(data.size * 1000L / rate + 150)
        track.stop()
    } finally {
        track.release()
    }
}

private suspend fun beeps(n: Int, usage: Int) {
    val b = tone(1000.0, 220)
    repeat(n) {
        playPcm(b, 44_100, usage)
        delay(280)
    }
}

private fun ensureVolume(ctx: Context, stream: Int) {
    val am = ctx.getSystemService(AudioManager::class.java) ?: return
    val maxV = am.getStreamMaxVolume(stream)
    if (am.getStreamVolume(stream) < maxV * 0.6) {
        runCatching { am.setStreamVolume(stream, (maxV * 0.8).toInt(), 0) }
    }
}

private suspend fun withEarpiece(ctx: Context, block: suspend () -> Unit) {
    val am = ctx.getSystemService(AudioManager::class.java)
    val oldMode = am.mode
    am.mode = AudioManager.MODE_IN_COMMUNICATION
    if (Build.VERSION.SDK_INT >= 31) {
        am.availableCommunicationDevices
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            ?.let { am.setCommunicationDevice(it) }
    } else {
        @Suppress("DEPRECATION")
        am.isSpeakerphoneOn = false
    }
    ensureVolume(ctx, AudioManager.STREAM_VOICE_CALL)
    try {
        block()
    } finally {
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
        am.mode = oldMode
    }
}

private fun vibrator(ctx: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

// ---------- Teste de contagem (bipes ou vibrações) ----------

@Composable
private fun CountTest(
    title: String,
    instructions: String,
    action: String,
    unit: String,
    onBack: () -> Unit,
    onResult: (Status) -> Unit,
    unavailable: String? = null,
    play: suspend (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var target by remember { mutableIntStateOf(Random.nextInt(2, 6)) }
    var playing by remember { mutableStateOf(false) }
    var played by remember { mutableStateOf(false) }
    var misses by remember { mutableIntStateOf(0) }

    TestScaffold(
        title,
        onBack,
        bottom = {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { onResult(Status.FAIL) }) {
                    Text("Não ${if (unit == "bipes") "ouvi" else "senti"} nada · marcar defeito", color = FailColor)
                }
            }
        },
    ) {
        Panel { Text(instructions) }
        if (unavailable != null) {
            Text(unavailable, color = FailColor, style = MaterialTheme.typography.titleMedium)
        }
        BigButton(if (played) "$action de novo" else action, enabled = !playing && unavailable == null) {
            scope.launch {
                playing = true
                play(target)
                playing = false
                played = true
            }
        }
        if (playing) Hint("Prestando atenção…")
        if (played && !playing) {
            Text("Quantos $unit você ${if (unit == "bipes") "ouviu" else "sentiu"}?", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                (1..5).forEach { n ->
                    OutlinedButton(
                        onClick = {
                            if (n == target) onResult(Status.PASS)
                            else {
                                misses++
                                target = Random.nextInt(2, 6)
                                played = false
                            }
                        },
                        modifier = Modifier.weight(1f).height(56.dp),
                    ) { Text("$n", style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
        if (misses == 1) Hint("Não bateu. A quantidade mudou: toque de novo e conte com atenção.", WarnColor)
        if (misses >= 2) Hint("Errou $misses vezes. Se o som/vibração está falhando, fraco ou chiando, marque como defeito.", FailColor)
    }
}

@Composable
fun SpeakerTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    CountTest(
        title = "Alto-falante",
        instructions = "O alto-falante principal vai tocar alguns bipes. Conte quantos ouviu. Repare também se o som sai chiado, rachado ou muito baixo.",
        action = "Tocar bipes",
        unit = "bipes",
        onBack = onBack,
        onResult = onResult,
    ) { n ->
        ensureVolume(ctx, AudioManager.STREAM_MUSIC)
        beeps(n, AudioAttributes.USAGE_MEDIA)
    }
}

@Composable
fun EarpieceTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    CountTest(
        title = "Auricular",
        instructions = "Encoste a orelha na parte de cima da tela, onde fica o alto-falante de ligação. Os bipes saem baixinho, só por ali.",
        action = "Tocar no auricular",
        unit = "bipes",
        onBack = onBack,
        onResult = onResult,
    ) { n ->
        withEarpiece(ctx) {
            delay(400)
            beeps(n, AudioAttributes.USAGE_VOICE_COMMUNICATION)
        }
    }
}

@Composable
fun VibrationTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    val vib = remember { vibrator(ctx) }
    CountTest(
        title = "Vibração",
        instructions = "Segure o aparelho na mão. Ele vai vibrar algumas vezes; conte quantas.",
        action = "Vibrar",
        unit = "vibrações",
        onBack = onBack,
        onResult = onResult,
        unavailable = if (vib?.hasVibrator() == true) null else "Este aparelho informa que não tem motor de vibração.",
    ) { n ->
        repeat(n) {
            vib?.vibrate(VibrationEffect.createOneShot(280, VibrationEffect.DEFAULT_AMPLITUDE))
            delay(750)
        }
    }
}

// ---------- Microfone ----------

private const val MIC_RATE = 16_000

@SuppressLint("MissingPermission")
private suspend fun record(ms: Int, source: Int, onLevel: (Float) -> Unit): ShortArray = withContext(Dispatchers.IO) {
    val minBuf = AudioRecord.getMinBufferSize(MIC_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    val rec = AudioRecord(source, MIC_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minBuf, 4096))
    if (rec.state != AudioRecord.STATE_INITIALIZED) {
        rec.release()
        return@withContext ShortArray(0)
    }
    val out = ShortArray(MIC_RATE * ms / 1000)
    val chunk = ShortArray(1024)
    var off = 0
    try {
        rec.startRecording()
        while (off < out.size) {
            val r = rec.read(chunk, 0, min(chunk.size, out.size - off))
            if (r <= 0) break
            System.arraycopy(chunk, 0, out, off, r)
            off += r
            var peak = 0
            for (k in 0 until r) peak = max(peak, abs(chunk[k].toInt()))
            val l = peak / 32767f
            withContext(Dispatchers.Main) { onLevel(l) }
        }
        rec.stop()
    } finally {
        rec.release()
    }
    // Amplifica a gravação para facilitar ouvir de volta.
    val peakAll = out.take(off).maxOfOrNull { abs(it.toInt()) } ?: 0
    val gain = if (peakAll in 1..16000) min(4f, 26000f / peakAll) else 1f
    ShortArray(off) { (out[it] * gain).toInt().coerceIn(-32768, 32767).toShort() }
}

@Composable
fun MicTest(onBack: () -> Unit, onResult: (Status) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var phase by remember { mutableStateOf("idle") } // idle, rec, play, done
    var level by remember { mutableFloatStateOf(0f) }
    var peak by remember { mutableFloatStateOf(0f) }
    var secondary by remember { mutableStateOf(false) }

    TestScaffold(
        "Microfone",
        onBack,
        bottom = { if (phase == "done") PassFailBar(onResult, passLabel = "Ouvi minha voz", failLabel = "Não ouvi") },
    ) {
        Panel {
            Text("Toque em gravar e fale normalmente por 4 segundos. Em seguida o app toca a gravação no alto-falante.")
            Hint("O principal é o de baixo (ligações). O secundário costuma ficar em cima ou perto da câmera e é usado em vídeos.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(selected = !secondary, onClick = { secondary = false }, label = { Text("Principal") }, enabled = phase == "idle" || phase == "done")
            FilterChip(selected = secondary, onClick = { secondary = true }, label = { Text("Secundário") }, enabled = phase == "idle" || phase == "done")
        }
        LevelMeter(level, if (phase == "rec") PassColor else com.vctech.phonefix.Brand)
        Text(
            when (phase) {
                "rec" -> "Gravando… fale agora"
                "play" -> "Tocando a gravação…"
                "done" -> "Você ouviu sua voz com clareza?"
                else -> "Pronto para gravar"
            },
            style = MaterialTheme.typography.titleLarge,
        )
        BigButton(
            text = when {
                !granted -> "Permitir acesso ao microfone"
                phase == "done" -> "Gravar de novo"
                else -> "Gravar 4 segundos"
            },
            enabled = phase == "idle" || phase == "done",
        ) {
            if (!granted) {
                launcher.launch(Manifest.permission.RECORD_AUDIO)
                return@BigButton
            }
            scope.launch {
                phase = "rec"
                peak = 0f
                val src = if (secondary) MediaRecorder.AudioSource.CAMCORDER else MediaRecorder.AudioSource.MIC
                val data = record(4000, src) { l ->
                    level = l
                    if (l > peak) peak = l
                }
                level = 0f
                phase = "play"
                ensureVolume(ctx, AudioManager.STREAM_MUSIC)
                playPcm(data, MIC_RATE, AudioAttributes.USAGE_MEDIA)
                phase = "done"
            }
        }
        if (phase == "done" && peak < 0.03f) {
            Hint("Quase nenhum som foi captado. Se você falou perto do aparelho, o microfone provavelmente está com defeito ou obstruído.", FailColor)
        }
        if (!granted) Hint("Sem essa permissão não dá para testar o microfone.", WarnColor)
    }
}
