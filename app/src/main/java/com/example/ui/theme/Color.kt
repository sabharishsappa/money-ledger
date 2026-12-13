package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class LedgerColorPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceHighlight: Color,
    val navBar: Color,
    val divider: Color,
    val border: Color,
    val coral: Color,
    val coralDark: Color,
    val blue: Color,
    val blueDark: Color,
    val green: Color,
    val amber: Color,
    /** Brand accent: navigation, primary buttons, selection and focus. Never used for money direction. */
    val accent: Color,
    /** Second stop of the brand gradient used on hero cards. */
    val accentDeep: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

// "Aurum" identity: deep ink surfaces, an indigo brand accent and soft jewel tones for money.
// Income = teal, expense = rose, positive = mint, tags = gold.
val DarkLedgerPalette = LedgerColorPalette(
    isDark = true,
    // Pure black base with neutral (untinted) greys for cards and lines.
    background = Color(0xFF000000),
    surface = Color(0xFF0C0C0C),
    surfaceElevated = Color(0xFF141414),
    surfaceHighlight = Color(0xFF1C1C1C),
    navBar = Color(0xFF0A0A0A),
    divider = Color(0xFF1E1E1E),
    border = Color(0xFF2A2A2A),
    coral = Color(0xFFFF6B81),
    coralDark = Color(0xFFE04E66),
    blue = Color(0xFF2FC7B2),
    blueDark = Color(0xFF1FA593),
    green = Color(0xFF6BDB97),
    amber = Color(0xFFE9BE5C),
    accent = Color(0xFF8C7BFF),
    accentDeep = Color(0xFF5B45E0),
    textPrimary = Color(0xFFF1F3F8),
    textSecondary = Color(0xFFA0A8B8),
    textMuted = Color(0xFF6E7687)
)

val LightLedgerPalette = LedgerColorPalette(
    isDark = false,
    background = Color(0xFFF4F5F9),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF2F3F8),
    surfaceHighlight = Color(0xFFE8EAF3),
    navBar = Color(0xFFFFFFFF),
    divider = Color(0xFFE7E9F1),
    border = Color(0xFFD7DBE7),
    coral = Color(0xFFE1405E),
    coralDark = Color(0xFFC22F4B),
    blue = Color(0xFF0E9A88),
    blueDark = Color(0xFF0A7E6F),
    green = Color(0xFF168A4E),
    amber = Color(0xFFB27A12),
    accent = Color(0xFF5B45E0),
    accentDeep = Color(0xFF3A27B8),
    textPrimary = Color(0xFF151923),
    textSecondary = Color(0xFF555E70),
    textMuted = Color(0xFF7E8698)
)

// Static fallback color for non-Composable utility defaults
val DefaultLedgerCoral = Color(0xFFFF6B81)

val LocalLedgerColors = staticCompositionLocalOf { DarkLedgerPalette }

// Theme-reactive palette tokens (automatically switch between Dark & Light modes)
val LedgerBackground: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.background

val LedgerSurface: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.surface

val LedgerSurfaceElevated: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.surfaceElevated

val LedgerSurfaceHighlight: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.surfaceHighlight

val LedgerNavBar: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.navBar

val LedgerDivider: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.divider

val LedgerBorder: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.border

val LedgerCoral: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.coral

val LedgerCoralDark: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.coralDark

val LedgerBlue: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.blue

val LedgerBlueDark: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.blueDark

val LedgerGreen: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.green

val LedgerAmber: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.amber

val LedgerAccent: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.accent

val LedgerAccentDeep: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.accentDeep

val LedgerTextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.textPrimary

val LedgerTextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.textSecondary

val LedgerTextMuted: Color
    @Composable @ReadOnlyComposable get() = LocalLedgerColors.current.textMuted

// Pie Chart & Category Badge Palette
val ChartColorPalette = listOf(
    Color(0xFFF06458), // Coral Red
    Color(0xFFF5974E), // Warm Orange
    Color(0xFFF4CE47), // Golden Yellow
    Color(0xFFA8D456), // Fresh Lime
    Color(0xFF4CC9B0), // Teal Mint
    Color(0xFF5C9DF5), // Azure Blue
    Color(0xFF7B8AF7), // Periwinkle Indigo
    Color(0xFFA875F2), // Soft Violet
    Color(0xFFE86B9D), // Rose Pink
    Color(0xFF63B8D6)  // Sky Cyan
)

val ChartColorHexes = listOf(
    "#F06458",
    "#F5974E",
    "#F4CE47",
    "#A8D456",
    "#4CC9B0",
    "#5C9DF5",
    "#7B8AF7",
    "#A875F2",
    "#E86B9D",
    "#63B8D6"
)
