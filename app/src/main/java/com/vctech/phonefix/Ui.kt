package com.vctech.phonefix

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

val Corner = RoundedCornerShape(10.dp)

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Esconde as barras do sistema e, se pedido, joga o brilho no máximo. */
@Composable
fun ImmersiveMode(enabled: Boolean, maxBrightness: Boolean = false) {
    val view = LocalView.current
    DisposableEffect(enabled, maxBrightness) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (enabled && window != null && controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (maxBrightness) {
                window.attributes = window.attributes.apply { screenBrightness = 1f }
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (maxBrightness && window != null) {
                window.attributes = window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }
}

@Composable
fun BackSquare(onBack: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(Corner)
            .border(1.dp, Line, Corner)
            .background(PanelBg)
            .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Voltar", tint = Ink) }
}

@Composable
fun TestScaffold(
    title: String,
    onBack: () -> Unit,
    bottom: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackSquare(onBack)
            Spacer(Modifier.width(14.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Ink)
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
        Box(Modifier.fillMaxWidth().navigationBarsPadding()) { bottom() }
    }
}

@Composable
fun SectionTitle(text: String, note: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text, style = MaterialTheme.typography.titleLarge, color = Ink, modifier = Modifier.weight(1f))
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = Ink, thickness = 1.5.dp)
    }
}

@Composable
fun PassFailBar(
    onResult: (Status) -> Unit,
    passLabel: String = "Funcionou",
    failLabel: String = "Com defeito",
) {
    Column(Modifier.fillMaxWidth().background(Bg)) {
        HorizontalDivider(color = Line)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { onResult(Status.FAIL) },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = Corner,
                border = BorderStroke(1.dp, Line),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = PanelBg, contentColor = FailColor),
            ) {
                Icon(Icons.Rounded.Close, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(failLabel, style = MaterialTheme.typography.labelLarge)
            }
            Button(
                onClick = { onResult(Status.PASS) },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = Corner,
                colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
            ) {
                Icon(Icons.Rounded.Check, null, tint = Color(0xFF6BE3A4), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(passLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(Corner)
            .background(PanelBg)
            .border(1.dp, Line, Corner)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Hint(text: String, color: Color = Muted) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = Corner,
        colors = ButtonDefaults.buttonColors(
            containerColor = Ink, contentColor = Color.White,
            disabledContainerColor = Line, disabledContentColor = Muted,
        ),
    ) { Text(text, style = MaterialTheme.typography.titleMedium) }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = Corner,
        border = BorderStroke(1.dp, if (enabled) Ink else Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = PanelBg, contentColor = Ink),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Ink) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(
            value, color = valueColor, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End,
            modifier = Modifier.weight(1.3f),
        )
    }
}

@Composable
fun LevelMeter(level: Float, color: Color = Brand) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Panel2)
            .border(1.dp, Line, RoundedCornerShape(3.dp))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(level.coerceIn(0f, 1f))
                .background(color)
        )
    }
}

fun statusColor(s: Status) = when (s) {
    Status.PASS -> PassColor
    Status.FAIL -> FailColor
    Status.PENDING -> Muted
}

@Composable
fun StatusDot(status: Status, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier
            .size(10.dp)
            .clip(shape)
            .then(
                if (status == Status.PENDING) Modifier.border(1.5.dp, Muted, shape)
                else Modifier.background(statusColor(status))
            )
    )
}

@Composable
fun Tag(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

fun statusLabel(s: Status) = when (s) {
    Status.PASS -> "Aprovado"
    Status.FAIL -> "Defeito"
    Status.PENDING -> "Não testado"
}
