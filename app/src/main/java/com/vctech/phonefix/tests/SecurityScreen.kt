package com.vctech.phonefix.tests

import android.Manifest
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vctech.phonefix.BigButton
import com.vctech.phonefix.Brand
import com.vctech.phonefix.FailColor
import com.vctech.phonefix.GhostButton
import com.vctech.phonefix.Hint
import com.vctech.phonefix.Ink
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
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------- varredura

private data class Signal(val text: String, val weight: Int)

private data class AppRisk(
    val pkg: String,
    val label: String,
    val source: String,
    val fromStore: Boolean,
    val signals: List<Signal>,
    val accessibility: Boolean,
    val admin: Boolean,
    val icon: ImageBitmap? = null,
) {
    val score get() = signals.sumOf { it.weight }
    val high get() = score >= 6
}

private data class Scan(
    val checked: Int,
    val risky: List<AppRisk>,
    val sideloaded: List<AppRisk>,
    val installers: List<String>,
)

private val STORES = setOf(
    "com.android.vending", "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.market",
    "com.xiaomi.mipicks", "com.amazon.venezia", "com.oppo.market", "com.heytap.market", "com.bbk.appstore",
    "com.google.android.feedback", "com.motorola.appdirectedsmsproxy",
)

private fun opAllowed(aom: AppOpsManager?, op: String, uid: Int, pkg: String): Boolean = runCatching {
    val mode = if (Build.VERSION.SDK_INT >= 29) aom!!.unsafeCheckOpNoThrow(op, uid, pkg)
    else @Suppress("DEPRECATION") aom!!.checkOpNoThrow(op, uid, pkg)
    mode == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

private fun installerOf(pm: PackageManager, pkg: String): String? = runCatching {
    if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
    else @Suppress("DEPRECATION") pm.getInstallerPackageName(pkg)
}.getOrNull()

private fun labelOf(pm: PackageManager, pkg: String): String =
    runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

private fun enabledPackages(raw: String?): Set<String> =
    raw.orEmpty().split(':').mapNotNull { it.substringBefore('/').takeIf { p -> p.isNotBlank() } }.toSet()

private suspend fun scanApps(ctx: Context): Scan = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    val cr = ctx.contentResolver
    val aom = ctx.getSystemService(AppOpsManager::class.java)
    val dpm = ctx.getSystemService(DevicePolicyManager::class.java)

    val accessibility = enabledPackages(Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
    val listeners = enabledPackages(Settings.Secure.getString(cr, "enabled_notification_listeners"))
    val admins = runCatching { dpm?.activeAdmins?.map { it.packageName }?.toSet() }.getOrNull() ?: emptySet()
    val smsApp = runCatching { Telephony.Sms.getDefaultSmsPackage(ctx) }.getOrNull()
    val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.packageName }.toSet()

    @Suppress("DEPRECATION")
    val packages: List<PackageInfo> = runCatching { pm.getInstalledPackages(PackageManager.GET_PERMISSIONS) }.getOrDefault(emptyList())

    val installersAllowed = mutableListOf<String>()
    val results = mutableListOf<AppRisk>()
    var checked = 0

    for (pi in packages) {
        val ai = pi.applicationInfo ?: continue
        val pkg = pi.packageName
        if (pkg == ctx.packageName) continue
        val req = pi.requestedPermissions?.toSet() ?: emptySet()
        fun granted(p: String) = p in req && pm.checkPermission(p, pkg) == PackageManager.PERMISSION_GRANTED

        // Quem pode instalar APKs (inclui apps do sistema, como navegadores).
        if ("android.permission.REQUEST_INSTALL_PACKAGES" in req && opAllowed(aom, "android:request_install_packages", ai.uid, pkg)) {
            installersAllowed += labelOf(pm, pkg)
        }
        val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (system) continue
        checked++

        val inst = installerOf(pm, pkg)
        val fromStore = inst != null && inst in STORES
        val source = when {
            fromStore -> "Loja (${labelOf(pm, inst!!)})"
            inst == null -> "Origem desconhecida (APK ou cabo USB)"
            inst.contains("packageinstaller") -> "Arquivo APK instalado à mão"
            else -> "Baixado pelo ${labelOf(pm, inst)}"
        }

        val s = mutableListOf<Signal>()
        val acc = pkg in accessibility
        val adm = pkg in admins
        if (acc) s += Signal("Acessibilidade ligada: vê tudo o que aparece na tela e pode tocar por você", 4)
        if (adm) s += Signal("É administrador do aparelho: consegue bloquear a própria desinstalação", 4)
        if (pkg in listeners) s += Signal("Lê todas as notificações, inclusive códigos do banco", 2)
        if (Manifest.permission.SYSTEM_ALERT_WINDOW in req && opAllowed(aom, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, ai.uid, pkg)) {
            s += Signal("Pode abrir telas por cima de outros apps (truque do banco falso)", 2)
        }
        if ((granted(Manifest.permission.READ_SMS) || granted(Manifest.permission.RECEIVE_SMS)) && pkg != smsApp) {
            s += Signal("Lê seus SMS", 2)
        }
        if (!fromStore) s += Signal("Instalado fora da loja", 2)
        if (pkg !in launchable) s += Signal("Não aparece na lista de apps (sem ícone)", 1)
        if ("android.permission.REQUEST_INSTALL_PACKAGES" in req && opAllowed(aom, "android:request_install_packages", ai.uid, pkg)) {
            s += Signal("Pode instalar outros apps", 1)
        }
        if (granted(Manifest.permission.RECORD_AUDIO) && granted(Manifest.permission.CAMERA) &&
            (granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)) &&
            granted(Manifest.permission.READ_CONTACTS)
        ) s += Signal("Microfone, câmera, localização e contatos liberados", 1)
        if (granted(Manifest.permission.READ_CALL_LOG)) s += Signal("Lê o histórico de ligações", 1)
        val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - pi.firstInstallTime)
        if (days <= 7 && s.sumOf { it.weight } >= 3) s += Signal("Instalado há ${if (days == 0L) "menos de 1 dia" else "$days dias"}", 1)

        if (s.isNotEmpty()) results += AppRisk(pkg, labelOf(pm, pkg), source, fromStore, s, acc, adm)
    }

    fun withIcon(a: AppRisk) = a.copy(icon = runCatching { pm.getApplicationIcon(a.pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull())
    val risky = results.filter { it.score >= 3 }.sortedByDescending { it.score }.map(::withIcon)
    val sideloaded = results.filter { it.score < 3 && !it.fromStore }.sortedBy { it.label }.map(::withIcon)
    Scan(checked, risky, sideloaded, installersAllowed.distinct().sorted())
}

// ---------------------------------------------------------------- ajustes do aparelho

private data class Check(val title: String, val ok: Boolean?, val detail: String, val action: String? = null, val intent: Intent? = null)

private fun isRooted(): Boolean {
    if (Build.TAGS?.contains("test-keys") == true) return true
    val paths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk")
    return paths.any { runCatching { File(it).exists() }.getOrDefault(false) }
}

private fun playProtectIntent(): Intent =
    Intent().setComponent(ComponentName("com.google.android.gms", "com.google.android.gms.security.settings.VerifyAppsSettingsActivity"))

private fun deviceChecks(ctx: Context, installers: List<String>): List<Check> {
    val out = mutableListOf<Check>()
    val km = ctx.getSystemService(KeyguardManager::class.java)
    val secure = km?.isDeviceSecure == true
    out += Check(
        "Bloqueio de tela", secure,
        if (secure) "Senha, PIN, padrão ou biometria configurados."
        else "Sem bloqueio: quem pegar o celular entra no WhatsApp, e-mail e banco.",
        if (secure) null else "Configurar", Intent(Settings.ACTION_SECURITY_SETTINGS),
    )

    val patch = runCatching { SimpleDateFormat("yyyy-MM-dd", ptBR).parse(Build.VERSION.SECURITY_PATCH) }.getOrNull()
    if (patch != null) {
        val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - patch.time)
        val ok = days <= 120
        out += Check(
            "Atualização de segurança", ok,
            "Patch de ${SimpleDateFormat("MMMM 'de' yyyy", ptBR).format(patch)} (há $days dias)." +
                if (ok) "" else " Aparelhos sem atualização ficam expostos a falhas já conhecidas.",
            if (ok) null else "Procurar atualização", Intent("android.settings.SYSTEM_UPDATE_SETTINGS"),
        )
    }
    if (Build.VERSION.SDK_INT < 31) {
        out += Check(
            "Versão do Android", false,
            "Android ${Build.VERSION.RELEASE} não recebe mais correções de segurança do Google. Cuidado redobrado com apps e links.",
        )
    }
    out += Check(
        "Instalar apps desconhecidos", installers.isEmpty(),
        if (installers.isEmpty()) "Nenhum app tem permissão para instalar APKs."
        else "${installers.size} ${if (installers.size == 1) "app pode" else "apps podem"} instalar APKs: ${installers.take(5).joinToString(", ")}. É por aí que muito golpe entra (APK mandado no WhatsApp ou baixado no navegador).",
        if (installers.isEmpty()) null else "Revisar", Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
    )
    val adb = runCatching { Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED) == 1 }.getOrDefault(false)
    out += Check(
        "Depuração USB", !adb,
        if (adb) "Ligada: qualquer computador autorizado instala e controla apps pelo cabo. Desligue se não estiver desenvolvendo."
        else "Desligada.",
        if (adb) "Desligar" else null, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
    )
    val rooted = isRooted()
    out += Check(
        "Sistema original", !rooted,
        if (rooted) "Sinais de root ou sistema modificado. Apps de banco podem recusar funcionar e as proteções do Android ficam desligadas."
        else "Nenhum sinal de root ou sistema modificado.",
    )
    val enc = runCatching { ctx.getSystemService(DevicePolicyManager::class.java).storageEncryptionStatus }.getOrNull()
    if (enc != null) {
        val ok = enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE ||
            enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER ||
            enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY
        out += Check("Criptografia", ok, if (ok) "Dados do aparelho criptografados." else "Armazenamento sem criptografia ativa.")
    }
    out += Check(
        "Play Protect", null,
        "Apps comuns não conseguem ler o estado do Play Protect. Abra e toque em \"Verificar\" para a varredura do Google.",
        "Abrir Play Protect", playProtectIntent(),
    )
    return out
}

// ---------------------------------------------------------------- tela

private fun Context.go(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

@Composable
fun SecurityScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var scan by remember { mutableStateOf<Scan?>(null) }
    var checks by remember { mutableStateOf<List<Check>>(emptyList()) }
    var run by remember { mutableIntStateOf(0) }
    var showSide by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        run++
        onPauseOrDispose { }
    }
    LaunchedEffect(run) {
        if (run == 0) return@LaunchedEffect
        val s = scanApps(ctx)
        scan = s
        checks = deviceChecks(ctx, s.installers)
        val bad = checks.count { it.ok == false }
        Results.setNote(
            ToolId.SECURITY,
            "${s.checked} apps verificados · ${s.risky.count { it.high }} suspeitos · ${s.risky.count { !it.high }} para revisar · $bad ajustes a corrigir",
        )
    }

    TestScaffold("Segurança", onBack) {
        val s = scan
        if (s == null) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = Ink, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Verificando apps e ajustes…", style = MaterialTheme.typography.titleMedium)
                }
            }
            return@TestScaffold
        }

        val high = s.risky.count { it.high }
        val review = s.risky.size - high
        val badChecks = checks.count { it.ok == false }
        Panel {
            val (title, color) = when {
                high > 0 -> "$high ${if (high == 1) "app suspeito" else "apps suspeitos"}" to FailColor
                review > 0 || badChecks > 0 -> "Atenção em ${review + badChecks} ${if (review + badChecks == 1) "ponto" else "pontos"}" to WarnColor
                else -> "Nenhum sinal de ameaça" to PassColor
            }
            Text(title, style = MaterialTheme.typography.headlineLarge, color = color)
            Text("${s.checked} apps instalados verificados · ${checks.size} ajustes de proteção", color = Muted)
            Hint(
                when {
                    high > 0 -> "Esses apps juntam permissões que golpes e trojans bancários usam. Se você não reconhece, desinstale."
                    review > 0 -> "Apps com permissões fortes. Podem ser legítimos (gerenciador de senha, app do trabalho); confirme se você reconhece cada um."
                    else -> "Nenhum app com combinação perigosa de permissões."
                }
            )
            GhostButton("Verificar de novo", Modifier.fillMaxWidth()) { scan = null; run++ }
        }

        if (s.risky.isNotEmpty()) {
            SectionTitle("Apps que merecem atenção")
            s.risky.forEach { a -> RiskCard(a, ctx) }
        }

        SectionTitle("Ajustes de proteção", note = if (badChecks > 0) "$badChecks a corrigir" else "tudo certo")
        Panel(padding = PaddingValues(0.dp)) {
            checks.forEachIndexed { i, c ->
                if (i > 0) HorizontalDivider(color = Line)
                CheckRow(c) { c.intent?.let { ctx.go(it) } }
            }
        }

        if (s.sideloaded.isNotEmpty()) {
            SectionTitle("Instalados fora da loja", note = "${s.sideloaded.size}")
            Hint("Sem permissões perigosas, mas vieram de fora da loja oficial. Mantenha só os que você instalou de propósito.")
            Panel(padding = PaddingValues(0.dp)) {
                (if (showSide) s.sideloaded else s.sideloaded.take(4)).forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = Line)
                    SmallAppRow(a) { ctx.go(appSettingsIntent(a.pkg)) }
                }
            }
            if (s.sideloaded.size > 4) {
                GhostButton(if (showSide) "Mostrar menos" else "Ver todos", Modifier.fillMaxWidth()) { showSide = !showSide }
            }
        }

        SectionTitle("Se o celular foi invadido")
        Panel {
            Step("1", "Desconecte da internet (modo avião) para o app parar de mandar dados.")
            Step("2", "Se o app não deixa desinstalar: tire a acessibilidade e o administrador dele primeiro, ou reinicie no modo seguro (segure Desligar no menu de energia).")
            Step("3", "Desinstale o app e rode o Play Protect.")
            Step("4", "De outro aparelho, troque as senhas do e-mail, banco e WhatsApp e ative a verificação em duas etapas.")
            Step("5", "Avise seu banco se o app teve acesso a SMS ou notificações.")
        }
        Hint("O Phone Fix não é um antivírus com base de assinaturas: o Android não deixa um app inspecionar o código de outro. Ele procura os sinais que os golpes de celular mais usam. Para a varredura do Google, use o Play Protect.")
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RiskCard(a: AppRisk, ctx: Context) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(a.icon, 42)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.source, style = MaterialTheme.typography.bodySmall, color = if (a.fromStore) Muted else WarnColor)
            }
            Tag(if (a.high) "Suspeito" else "Revisar", if (a.high) FailColor else WarnColor)
        }
        a.signals.sortedByDescending { it.weight }.forEach { sig ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.padding(top = 7.dp).size(6.dp).clip(RoundedCornerShape(1.dp))
                        .background(if (sig.weight >= 4) FailColor else if (sig.weight >= 2) WarnColor else Muted)
                )
                Spacer(Modifier.width(10.dp))
                Text(sig.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (a.accessibility || a.admin) {
            Hint(
                buildString {
                    append("Para conseguir desinstalar, desligue antes ")
                    if (a.accessibility) append("a acessibilidade")
                    if (a.accessibility && a.admin) append(" e ")
                    if (a.admin) append("o administrador do aparelho")
                    append(" deste app.")
                },
                Ink,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (a.accessibility) GhostButton("Acessibilidade", Modifier.weight(1f)) { ctx.go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            if (a.admin) GhostButton("Administrador", Modifier.weight(1f)) { ctx.go(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            GhostButton("Detalhes", Modifier.weight(1f)) { ctx.go(appSettingsIntent(a.pkg)) }
        }
        BigButton("Desinstalar") {
            ctx.go(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.pkg, null)))
        }
    }
}

@Composable
private fun AppIcon(icon: ImageBitmap?, sizeDp: Int) {
    if (icon != null) Image(icon, null, Modifier.size(sizeDp.dp).clip(RoundedCornerShape(9.dp)))
    else Box(Modifier.size(sizeDp.dp).clip(RoundedCornerShape(9.dp)).background(Panel2))
}

@Composable
private fun SmallAppRow(a: AppRisk, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(a.icon, 32)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(a.source, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
    }
}

@Composable
private fun CheckRow(c: Check, onAction: () -> Unit) {
    val color = when (c.ok) { true -> PassColor; false -> FailColor; null -> Muted }
    Row(
        Modifier.fillMaxWidth()
            .then(if (c.action != null) Modifier.clickable(onClick = onAction) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when (c.ok) { true -> Icons.Rounded.Check; false -> Icons.Rounded.PriorityHigh; null -> Icons.Rounded.QuestionMark },
                null, tint = color, modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(c.title, style = MaterialTheme.typography.titleMedium)
            Text(c.detail, style = MaterialTheme.typography.bodyMedium, color = Muted)
            if (c.action != null) Text(c.action, style = MaterialTheme.typography.labelLarge, color = Brand)
        }
    }
}

@Composable
private fun Step(n: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(n, style = MaterialTheme.typography.titleLarge, color = Ink, modifier = Modifier.width(22.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
