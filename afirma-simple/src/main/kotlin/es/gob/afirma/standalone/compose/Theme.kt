package es.gob.afirma.standalone.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp

/**
 * Tinta palette: deep petrol blue with warm amber highlights, a personal take on a
 * document-signing studio. Light and dark variants share the same semantic roles.
 */
data class Tinta(
    val canvas: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val line: Color,
    val lineStrong: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val onAccent: Color,
    val success: Color,
    val successBg: Color,
    val warning: Color,
    val warningBg: Color,
    val error: Color,
    val errorBg: Color,
    val sidebarTop: Color,
    val sidebarBottom: Color,
    val sidebarInk: Color,
    val sidebarMuted: Color,
    val sidebarActive: Color,
    val dark: Boolean,
)

val LightTinta = Tinta(
    canvas = Color(0xFFF3F6FB),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFE8EEF7),
    line = Color(0xFFD9E2F0),
    lineStrong = Color(0xFFB8C6DB),
    ink = Color(0xFF132238),
    inkMuted = Color(0xFF53647C),
    inkFaint = Color(0xFF8797AD),
    primary = Color(0xFF0E666B),
    onPrimary = Color(0xFFFFFFFF),
    accent = Color(0xFFE08A2E),
    onAccent = Color(0xFFFFFFFF),
    success = Color(0xFF1E7A4B),
    successBg = Color(0xFFE0F2E8),
    warning = Color(0xFF96610F),
    warningBg = Color(0xFFFBF0DC),
    error = Color(0xFFB03A3A),
    errorBg = Color(0xFFFBE6E6),
    sidebarTop = Color(0xFF0A3A43),
    sidebarBottom = Color(0xFF102B39),
    sidebarInk = Color(0xFFF1FAFA),
    sidebarMuted = Color(0xFFA5C4C9),
    sidebarActive = Color(0xFF1A5661),
    dark = false,
)

val DarkTinta = Tinta(
    canvas = Color(0xFF0B1420),
    surface = Color(0xFF132033),
    surfaceAlt = Color(0xFF1B2B42),
    line = Color(0xFF243651),
    lineStrong = Color(0xFF365073),
    ink = Color(0xFFEAF1FB),
    inkMuted = Color(0xFFA6B8CF),
    inkFaint = Color(0xFF7388A3),
    primary = Color(0xFF5DCBC4),
    onPrimary = Color(0xFF062225),
    accent = Color(0xFFF2A65A),
    onAccent = Color(0xFF2A1803),
    success = Color(0xFF7AD6A4),
    successBg = Color(0xFF123024),
    warning = Color(0xFFF0C074),
    warningBg = Color(0xFF322614),
    error = Color(0xFFF08A85),
    errorBg = Color(0xFF361C1E),
    sidebarTop = Color(0xFF071E27),
    sidebarBottom = Color(0xFF0C1724),
    sidebarInk = Color(0xFFEDF7F7),
    sidebarMuted = Color(0xFF86A5AD),
    sidebarActive = Color(0xFF14414C),
    dark = true,
)

val LocalTinta = staticCompositionLocalOf { LightTinta }

private fun interFont(file: String, weight: FontWeight) =
    Font("com/formdev/flatlaf/fonts/inter/$file", weight)

val Inter = FontFamily(
    interFont("Inter-Regular.otf", FontWeight.Normal),
    interFont("Inter-SemiBold.otf", FontWeight.SemiBold),
    interFont("Inter-Bold.otf", FontWeight.Bold),
    interFont("Inter-Light.otf", FontWeight.Light),
)

private fun scheme(t: Tinta): ColorScheme {
    val base = if (t.dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = t.primary, onPrimary = t.onPrimary,
        secondary = t.accent, onSecondary = t.onAccent,
        background = t.canvas, onBackground = t.ink,
        surface = t.surface, onSurface = t.ink,
        surfaceVariant = t.surfaceAlt, onSurfaceVariant = t.inkMuted,
        outline = t.lineStrong, outlineVariant = t.line,
        error = t.error, onError = t.onPrimary,
        surfaceContainerHigh = t.surface, surfaceContainerHighest = t.surfaceAlt,
        surfaceContainer = t.surface, surfaceContainerLow = t.surface,
    )
}

private fun typography(): Typography {
    fun s(size: Int, weight: FontWeight, line: Int, track: Double = 0.0) =
        TextStyle(fontFamily = Inter, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, letterSpacing = track.sp)
    return Typography(
        displaySmall = s(38, FontWeight.Bold, 42, -0.9),
        headlineMedium = s(27, FontWeight.Bold, 33, -0.4),
        headlineSmall = s(22, FontWeight.SemiBold, 29, -0.2),
        titleLarge = s(19, FontWeight.SemiBold, 25),
        titleMedium = s(15, FontWeight.SemiBold, 22),
        titleSmall = s(13, FontWeight.SemiBold, 18),
        bodyLarge = s(15, FontWeight.Normal, 24),
        bodyMedium = s(14, FontWeight.Normal, 21),
        bodySmall = s(12, FontWeight.Normal, 17),
        labelLarge = s(14, FontWeight.SemiBold, 20),
        labelMedium = s(12, FontWeight.SemiBold, 16, 0.25),
        labelSmall = s(11, FontWeight.SemiBold, 14, 0.8),
    )
}

@Composable
fun TintaTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = if (dark) DarkTinta else LightTinta
    androidx.compose.runtime.CompositionLocalProvider(LocalTinta provides t) {
        MaterialTheme(colorScheme = scheme(t), typography = typography(), content = content)
    }
}
