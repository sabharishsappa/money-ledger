package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.util.AppThemeMode
import com.example.util.AppearancePreferences

val LocalAppearancePreferences = staticCompositionLocalOf { AppearancePreferences() }

private fun buildDarkScheme(p: LedgerColorPalette) = darkColorScheme(
    primary = p.accent,
    onPrimary = Color.White,
    primaryContainer = p.accentDeep,
    onPrimaryContainer = Color.White,
    secondary = p.blue,
    onSecondary = Color.White,
    secondaryContainer = p.blueDark,
    onSecondaryContainer = Color.White,
    tertiary = p.amber,
    onTertiary = p.background,
    background = p.background,
    onBackground = p.textPrimary,
    surface = p.surface,
    onSurface = p.textPrimary,
    surfaceVariant = p.surfaceElevated,
    onSurfaceVariant = p.textSecondary,
    outline = p.border,
    outlineVariant = p.divider,
    error = p.coral,
    onError = Color.White
)

private fun buildLightScheme(p: LedgerColorPalette) = lightColorScheme(
    primary = p.accent,
    onPrimary = Color.White,
    primaryContainer = p.accent.copy(alpha = 0.14f),
    onPrimaryContainer = p.accentDeep,
    secondary = p.blue,
    onSecondary = Color.White,
    secondaryContainer = p.blue.copy(alpha = 0.14f),
    onSecondaryContainer = p.blueDark,
    tertiary = p.amber,
    onTertiary = Color.White,
    background = p.background,
    onBackground = p.textPrimary,
    surface = p.surface,
    onSurface = p.textPrimary,
    surfaceVariant = p.surfaceElevated,
    onSurfaceVariant = p.textSecondary,
    outline = p.border,
    outlineVariant = p.divider,
    error = p.coral,
    onError = Color.White
)


val LedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun MoneyLedgerTheme(
    appearance: AppearancePreferences = AppearancePreferences(),
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (appearance.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }

    val palette = remember(useDark, appearance.accent) {
        val base = if (useDark) DarkLedgerPalette else LightLedgerPalette
        val a = appearance.accent
        base.copy(
            accent = Color(if (useDark) a.dark else a.light),
            accentDeep = Color(a.deep)
        )
    }
    val colorScheme = remember(palette) { if (useDark) buildDarkScheme(palette) else buildLightScheme(palette) }
    val typography = remember(appearance.textFormat) {
        buildLedgerTypography(appearance.textFormat)
    }
    val tabularStyle = remember(appearance.textFormat) {
        buildTabularAmountStyle(appearance.textFormat)
    }

    val baseDensity = LocalDensity.current
    // Display scale grows or shrinks the whole layout (like Android's "display size");
    // text scale applies on top of it, only to text.
    val scaledDensity = remember(baseDensity, appearance.textScale, appearance.displayScale) {
        Density(
            density = baseDensity.density * appearance.displayScale,
            fontScale = (baseDensity.fontScale * appearance.textScale).coerceIn(0.7f, 2.0f)
        )
    }

    CompositionLocalProvider(
        LocalAppearancePreferences provides appearance,
        LocalLedgerColors provides palette,
        LocalTabularAmountStyle provides tabularStyle,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = LedgerShapes,
            content = content
        )
    }
}
