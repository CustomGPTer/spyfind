// SPDX-License-Identifier: GPL-3.0-only
// SpyFind – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.spyfind.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import uk.jj.spyfind.R
import uk.jj.spyfind.core.Risk
import uk.jj.spyfind.data.ThemeMode

val Display = FontFamily(
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold)
)
val Body = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold)
)

@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val bg2: Color,
    val surface: Color,
    val surfaceHi: Color,
    val outline: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    val accent2: Color,
    val danger: Color,
    val warn: Color,
    val ok: Color,
    val grid: Color
) {
    fun risk(r: Risk): Color = when (r) {
        Risk.HIGH -> danger
        Risk.MEDIUM -> warn
        Risk.LOW -> accent
        Risk.NONE -> ok
    }
}

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF060A14), bg2 = Color(0xFF0B1222),
    surface = Color(0xFF0F172A), surfaceHi = Color(0xFF16213A),
    outline = Color(0xFF223154), text = Color(0xFFE8EEF8), muted = Color(0xFF8C9BB8), faint = Color(0xFF51607E),
    accent = Color(0xFF22D3EE), accent2 = Color(0xFF2DD4BF),
    danger = Color(0xFFF43F5E), warn = Color(0xFFF59E0B), ok = Color(0xFF34D399),
    grid = Color(0x1422D3EE)
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF3F6FB), bg2 = Color(0xFFE8EEF7),
    surface = Color(0xFFFFFFFF), surfaceHi = Color(0xFFF1F5FB),
    outline = Color(0xFFD5DEEB), text = Color(0xFF0B1222), muted = Color(0xFF5A6A86), faint = Color(0xFF9AA7BD),
    accent = Color(0xFF0891B2), accent2 = Color(0xFF0D9488),
    danger = Color(0xFFE11D48), warn = Color(0xFFD97706), ok = Color(0xFF059669),
    grid = Color(0x140891B2)
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }

object SF {
    val c: Palette @Composable get() = LocalPalette.current
}

private fun typography(p: Palette) = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = (-1).sp, color = p.text),
    displayMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.6).sp, color = p.text),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = (-0.4).sp, color = p.text),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.3).sp, color = p.text),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 20.sp, color = p.text),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 19.sp, color = p.text),
    titleMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = p.text),
    titleSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = p.text),
    bodyLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, color = p.text),
    bodyMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp, color = p.text),
    bodySmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp, color = p.muted),
    labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 1.2.sp)
)

@Composable
fun SpyFindTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(
        primary = p.accent, onPrimary = Color(0xFF031018), secondary = p.accent2, background = p.bg, onBackground = p.text,
        surface = p.surface, onSurface = p.text, surfaceVariant = p.surfaceHi, onSurfaceVariant = p.muted,
        outline = p.outline, error = p.danger, surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceHi
    ) else lightColorScheme(
        primary = p.accent, onPrimary = Color.White, secondary = p.accent2, background = p.bg, onBackground = p.text,
        surface = p.surface, onSurface = p.text, surfaceVariant = p.surfaceHi, onSurfaceVariant = p.muted,
        outline = p.outline, error = p.danger, surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceHi
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = typography(p), content = content)
    }
}
