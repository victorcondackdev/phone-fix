package com.vctech.phonefix.tests

import android.Manifest
import android.app.Activity
import android.app.usage.StorageStatsManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.Brand
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.GhostButton
import com.vctech.phonefix.Hint
import com.vctech.phonefix.Ink
import com.vctech.phonefix.LevelMeter
import com.vctech.phonefix.Line
import com.vctech.phonefix.Muted
import com.vctech.phonefix.Panel
import com.vctech.phonefix.Panel2
import com.vctech.phonefix.PassColor
import com.vctech.phonefix.Results
import com.vctech.phonefix.SectionTitle
import com.vctech.phonefix.Tag
import com.vctech.phonefix.TestScaffold
import com.vctech.phonefix.ToolId
import com.vctech.phonefix.WarnColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.random.Random

// ---------------------------------------------------------------- dados

private data class Space(val total: Long, val free: Long) {
    val used get() = total - free
    val freePct get() = if (total > 0) (free * 100 / total).toInt() else 0
}

private fun readSpace(ctx: Context): Space = runCatching {
    val ssm = ctx.getSystemService(StorageStatsManager::class.java)
    Space(ssm.getTotalBytes(StorageManager.UUID_DEFAULT), ssm.getFreeBytes(StorageManager.UUID_DEFAULT))
}.getOrElse {
    val f = ctx.filesDir
    Space(f.totalSpace, f.usableSpace)
}

private data class AppSize(
    val pkg: String, val label: String, val app: Long, val data: Long, val cache: Long,
    val icon: ImageBitmap? = null,
) {
    val total get() = app + data
}

private suspend fun loadAppSizes(ctx: Context): Pair<Long, List<AppSize>> = withContext(Dispatchers.IO) {
    val ssm = ctx.getSystemService(StorageStatsManager::class.java)
    val pm = ctx.packageManager
    val user = Process.myUserHandle()
    val all = pm.getInstalledApplications(0).mapNotNull { ai ->
        runCatching {
            val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, user)
            AppSize(ai.packageName, pm.getApplicationLabel(ai).toString(), st.appBytes, st.dataBytes, st.cacheBytes)
        }.getOrNull()
    }
    val sum = all.sumOf { it.total }
    sum to all.sortedByDescending { it.total }.take(12).map {
        it.copy(icon = runCatching { pm.getApplicationIcon(it.pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull())
    }
}

private data class MediaFile(val uri: Uri, val name: String, val size: Long, val mime: String?, val date: Long, val kind: String)

private data class MediaScan(val totals: Map<String, Long>, val big: List<MediaFile>)

private suspend fun scanMedia(ctx: Context): MediaScan = withContext(Dispatchers.IO) {
    val cr = ctx.contentResolver
    val sources = linkedMapOf(
        "Fotos" to MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        "Vídeos" to MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        "Áudio" to MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
    )
    val totals = linkedMapOf<String, Long>()
    val big = mutableListOf<MediaFile>()
    val cols = arrayOf(
        MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.DATE_MODIFIED,
    )
    sources.forEach { (kind, uri) ->
        runCatching {
            cr.query(uri, cols, null, null, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                var sum = 0L
                while (c.moveToNext()) {
                    val sz = c.getLong(iSize)
                    sum += sz
                    if (sz >= 25_000_000) {
                        big += MediaFile(
                            ContentUris.withAppendedId(uri, c.getLong(iId)), c.getString(iName) ?: "sem nome",
                            sz, c.getString(iMime), c.getLong(iDate) * 1000, kind,
                        )
                    }
                }
                totals[kind] = sum
            }
        }
    }
    MediaScan(totals, big.sortedByDescending { it.size }.take(15))
}

private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO,
    ) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

private fun hasMediaAccess(ctx: Context): Boolean {
    if (Build.VERSION.SDK_INT >= 34 &&
        ContextCompat.checkSelfPermission(ctx, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED
    ) return true
    return mediaPermissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
}

private data class Speed(val writeMBs: Double, val readMBs: Double, val sizeMb: Int)

/** Grava e lê um arquivo temporário para medir a velocidade da memória interna. */
private suspend fun measureSpeed(ctx: Context, onProgress: (Float) -> Unit): Speed = withContext(Dispatchers.IO) {
    val free = readSpace(ctx).free
    val sizeMb = if (free > 3_000_000_000) 256 else 64
    val f = File(ctx.cacheDir, "phonefix_speed.bin")
    val buf = ByteArray(4 * 1024 * 1024).also { Random.nextBytes(it) }
    val total = sizeMb * 1024L * 1024L
    try {
        val t0 = System.nanoTime()
        FileOutputStream(f).use { out ->
            var w = 0L
            while (w < total) {
                out.write(buf)
                w += buf.size
                val p = w.toFloat() / total * 0.5f
                withContext(Dispatchers.Main) { onProgress(p) }
            }
            out.fd.sync()
        }
        val write = sizeMb / ((System.nanoTime() - t0) / 1e9)
        val t1 = System.nanoTime()
        FileInputStream(f).use { inp ->
            var r = 0L
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                r += n
                val p = 0.5f + r.toFloat() / total * 0.5f
                if (r % (32L * 1024 * 1024) == 0L) withContext(Dispatchers.Main) { onProgress(p) }
            }
        }
        val read = sizeMb / ((System.nanoTime() - t1) / 1e9)
        Speed(write, read, sizeMb)
    } finally {
        f.delete()
    }
}

private fun speedVerdict(w: Double): Triple<String, String, Color> = when {
    w >= 150 -> Triple("Rápida", "Memória do tipo UFS em boa forma.", PassColor)
    w >= 50 -> Triple("Normal", "Velocidade comum para aparelhos intermediários.", PassColor)
    w >= 20 -> Triple("Lenta", "Explica travadas ao abrir apps e salvar fotos. Liberar espaço costuma ajudar.", WarnColor)
    else -> Triple("Muito lenta", "Memória desgastada ou quase cheia. Faça backup; se continuar lenta com espaço livre, a memória pode estar falhando.", FailColor)
}

private fun Context.launch(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

// ---------------------------------------------------------------- tela

private val catColors = mapOf(
    "Apps" to Color(0xFF15161A),
    "Fotos" to Color(0xFF2347F5),
    "Vídeos" to Color(0xFF7C93FF),
    "Áudio" to Color(0xFF14935A),
    "Sistema e outros" to Color(0xFFB9B7AE),
)

@Composable
fun StorageScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var space by remember { mutableStateOf(readSpace(ctx)) }
    var usage by remember { mutableStateOf(hasUsageAccess(ctx)) }
    var media by remember { mutableStateOf(hasMediaAccess(ctx)) }
    var apps by remember { mutableStateOf<Pair<Long, List<AppSize>>?>(null) }
    var scan by remember { mutableStateOf<MediaScan?>(null) }
    var speed by remember { mutableStateOf<Speed?>(null) }
    var testing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var reload by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        media = hasMediaAccess(ctx)
        reload++
    }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) reload++
    }

    LifecycleResumeEffect(Unit) {
        space = readSpace(ctx)
        usage = hasUsageAccess(ctx)
        media = hasMediaAccess(ctx)
        reload++
        onPauseOrDispose { }
    }
    LaunchedEffect(reload) {
        if (reload == 0) return@LaunchedEffect
        space = readSpace(ctx)
        if (usage) apps = loadAppSizes(ctx)
        if (media) scan = scanMedia(ctx)
    }

    // categorias da barra
    val appsBytes = apps?.first
    val mediaTotals = scan?.totals ?: emptyMap()
    val cats: List<Pair<String, Long>> = buildList<Pair<String, Long>> {
        if (appsBytes != null) add("Apps" to appsBytes)
        mediaTotals.forEach { (k, v) -> add(k to v) }
        val known = fold(0L) { acc, p -> acc + p.second }
        add("Sistema e outros" to (space.used - known).coerceAtLeast(0))
    }

    LaunchedEffect(space, speed) {
        Results.setNote(
            ToolId.STORAGE,
            "Usado ${fmtBytes(space.used)} de ${fmtBytes(space.total)} (${space.freePct}% livre)" +
                (speed?.let { " · gravação %.0f MB/s".format(ptBR, it.writeMBs) } ?: ""),
        )
    }

    TestScaffold("Armazenamento", onBack) {
        // ------------------------------------------------ visão geral
        Panel {
            Text("Em uso", color = Muted, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(fmtBytes(space.used), style = MaterialTheme.typography.displayMedium, color = Ink)
                Text("  de ${fmtBytes(space.total)}", style = MaterialTheme.typography.titleLarge, color = Muted,
                    modifier = Modifier.padding(bottom = 6.dp))
            }
            StackBar(cats, space.total)
            cats.forEach { (name, bytes) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(catColors[name] ?: Muted))
                    Spacer(Modifier.width(8.dp))
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(fmtBytes(bytes), style = MaterialTheme.typography.bodyMedium, color = Ink)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(Panel2))
                Spacer(Modifier.width(8.dp))
                Text("Livre", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${fmtBytes(space.free)} · ${space.freePct}%", style = MaterialTheme.typography.bodyMedium,
                    color = if (space.freePct < 10) FailColor else Ink)
            }
            if (space.freePct < 10) {
                Hint("Pouco espaço livre. Abaixo de 10%, o Android fica lento, a câmera pode falhar ao salvar e as atualizações não instalam.", FailColor)
            } else if (space.freePct < 20) {
                Hint("Espaço ficando apertado. Mantenha pelo menos 15% livre para o aparelho não perder desempenho.", WarnColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("Liberar espaço", Modifier.weight(1f)) { ctx.launch(Intent(StorageManager.ACTION_MANAGE_STORAGE)) }
                GhostButton("Ajustes", Modifier.weight(1f)) { ctx.launch(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
            }
        }

        // ------------------------------------------------ apps
        SectionTitle("Apps que mais ocupam")
        if (!usage) {
            Panel {
                Hint("Para medir o tamanho de cada app, libere o \"Acesso ao uso\" para o Phone Fix (é a mesma permissão do ranking da bateria).")
                BigButton("Liberar acesso") { ctx.launch(usageAccessIntent(ctx)) }
            }
        } else {
            val list = apps?.second
            if (list == null) Loading("Medindo os apps…")
            else Panel(padding = PaddingValues(0.dp)) {
                list.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = Line)
                    AppSizeRow(a, (a.total.toDouble() / list.first().total.coerceAtLeast(1)).toFloat()) {
                        ctx.launch(appSettingsIntent(a.pkg))
                    }
                }
            }
            Hint("Toque num app e use Armazenamento › Limpar cache. \"Limpar dados\" apaga login e arquivos do app.")
        }

        // ------------------------------------------------ arquivos grandes
        SectionTitle("Arquivos grandes", note = "acima de 25 MB")
        if (!media) {
            Panel {
                Hint("Para achar vídeos, fotos e áudios pesados, o Phone Fix precisa de acesso às suas mídias. Nada é enviado para fora do aparelho.")
                BigButton("Permitir acesso às mídias") { permLauncher.launch(mediaPermissions()) }
            }
        } else {
            val list = scan?.big
            when {
                list == null -> Loading("Procurando arquivos…")
                list.isEmpty() -> Panel { Hint("Nenhum arquivo acima de 25 MB nas suas fotos, vídeos e áudios.") }
                else -> Panel(padding = PaddingValues(0.dp)) {
                    list.forEachIndexed { i, f ->
                        if (i > 0) HorizontalDivider(color = Line)
                        FileRow(
                            f,
                            onOpen = {
                                ctx.launch(Intent(Intent.ACTION_VIEW).setDataAndType(f.uri, f.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            },
                            onDelete = if (Build.VERSION.SDK_INT >= 30) {
                                {
                                    if (Build.VERSION.SDK_INT >= 30) {
                                        val pi = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(f.uri))
                                        deleteLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                                    }
                                }
                            } else null,
                        )
                    }
                }
            }
            Hint("Antes de apagar, confira se o arquivo está no backup (Google Fotos, Drive ou computador). O Android pede confirmação.")
        }

        // ------------------------------------------------ velocidade
        SectionTitle("Velocidade da memória")
        Panel {
            val s = speed
            if (s != null && !testing) {
                val (title, detail, color) = speedVerdict(s.writeMBs)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%.0f".format(ptBR, s.writeMBs), style = MaterialTheme.typography.displayMedium, color = Ink)
                    Text(" MB/s gravando", style = MaterialTheme.typography.titleLarge, color = Muted, modifier = Modifier.padding(bottom = 6.dp))
                }
                Tag(title, color)
                Text(detail)
                Hint("Leitura: %.0f MB/s (pode vir do cache, por isso costuma ser maior). Teste com arquivo de ${s.sizeMb} MB.".format(ptBR, s.readMBs))
                HorizontalDivider(color = Line)
            }
            if (testing) {
                Text(if (progress < 0.5f) "Gravando…" else "Lendo…", style = MaterialTheme.typography.titleMedium)
                LevelMeter(progress, Brand)
            } else {
                if (s == null) Hint("Grava e lê um arquivo temporário para medir a memória interna. Leva alguns segundos e o arquivo é apagado no fim.")
                BigButton(if (s == null) "Testar velocidade" else "Testar de novo") {
                    testing = true
                    progress = 0f
                    scope.launch {
                        speed = runCatching { measureSpeed(ctx) { progress = it } }.getOrNull()
                        testing = false
                        space = readSpace(ctx)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Loading(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = Ink, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Hint(text)
    }
}

@Composable
private fun StackBar(cats: List<Pair<String, Long>>, total: Long) {
    Row(
        Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(4.dp)).background(Panel2),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        cats.forEach { (name, bytes) ->
            val w = if (total > 0) bytes.toFloat() / total else 0f
            if (w > 0.004f) Box(Modifier.weight(w).fillMaxHeight().background(catColors[name] ?: Muted))
        }
        val usedFrac = cats.fold(0L) { acc, p -> acc + p.second }.toFloat() / total.coerceAtLeast(1)
        if (usedFrac < 0.996f) Spacer(Modifier.weight(1f - usedFrac))
    }
}

@Composable
private fun AppSizeRow(a: AppSize, share: Float, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = a.icon
        if (icon != null) Image(icon, null, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)))
        else Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Panel2))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Text(a.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(fmtBytes(a.total), style = MaterialTheme.typography.titleMedium, color = Ink)
            }
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.dp)).background(Panel2)) {
                Box(Modifier.fillMaxWidth(share.coerceIn(0.03f, 1f)).height(5.dp).background(Ink))
            }
            Text(
                "App ${fmtBytes(a.app)} · dados ${fmtBytes(a.data - a.cache)} · cache ${fmtBytes(a.cache)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (a.cache >= 500_000_000) WarnColor else Muted,
            )
        }
    }
}

@Composable
private fun FileRow(f: MediaFile, onOpen: () -> Unit, onDelete: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (f.kind) { "Vídeos" -> Icons.Rounded.Movie; "Áudio" -> Icons.Rounded.AudioFile; else -> Icons.Rounded.Image },
            null, tint = Ink, modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${fmtBytes(f.size)} · ${SimpleDateFormat("dd/MM/yyyy", ptBR).format(Date(f.date))}",
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        if (onDelete != null) TextButton(onClick = onDelete) { Text("Apagar", color = FailColor) }
    }
}
