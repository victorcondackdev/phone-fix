package com.vctech.phonefix

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF0E1116)
val PanelBg = Color(0xFF171C24)
val Panel2 = Color(0xFF212833)
val Ink = Color(0xFFE9EDF2)
val Muted = Color(0xFF98A2B0)
val Brand = Color(0xFFFF8A3D)
val PassColor = Color(0xFF34D17E)
val FailColor = Color(0xFFFF5A5F)
val WarnColor = Color(0xFFFFC542)

private val scheme = darkColorScheme(
    primary = Brand,
    onPrimary = Color(0xFF1A0E05),
    secondary = Color(0xFF59C3FF),
    background = Bg,
    onBackground = Ink,
    surface = PanelBg,
    onSurface = Ink,
    surfaceVariant = Panel2,
    onSurfaceVariant = Muted,
    surfaceContainer = PanelBg,
    surfaceContainerHigh = Panel2,
    outline = Color(0xFF3A4350),
    error = FailColor,
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun PhoneFixTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
