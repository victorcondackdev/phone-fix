package com.vctech.phonefix

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Paleta "bancada": papel cinza-quente, tinta preta, cobalto como sinal.
val Bg = Color(0xFFECEBE6)
val PanelBg = Color(0xFFFFFFFF)
val Panel2 = Color(0xFFF3F2EE)
val Line = Color(0xFFD9D7CF)
val Ink = Color(0xFF15161A)
val Muted = Color(0xFF6E6F73)
val Brand = Color(0xFF2347F5)
val PassColor = Color(0xFF14935A)
val FailColor = Color(0xFFD8392B)
val WarnColor = Color(0xFFC27C00)

val Condensed = FontFamily(
    Font(R.font.barlowcondensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlowcondensed_bold, FontWeight.Bold),
)
val Body = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

private val scheme = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    secondary = Brand,
    onSecondary = Color.White,
    background = Bg,
    onBackground = Ink,
    surface = PanelBg,
    onSurface = Ink,
    surfaceVariant = Panel2,
    onSurfaceVariant = Muted,
    surfaceContainer = PanelBg,
    surfaceContainerHigh = PanelBg,
    surfaceContainerHighest = Panel2,
    outline = Line,
    outlineVariant = Line,
    error = FailColor,
)

private val type = Typography(
    displayLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 72.sp, lineHeight = 68.sp),
    displayMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 52.sp, lineHeight = 50.sp),
    headlineLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = Body, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Body, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp),
)

@Composable
fun PhoneFixTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
