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
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

val DarkLedgerPalette = LedgerColorPalette(
    isDark = true,
    background = Color(0xFF191B20),
    surface = Color(0xFF202229),
    surfaceElevated = Color(0xFF272A32),
    surfaceHighlight = Color(0xFF30343E),
    navBar = Color(0xFF16181D),
    divider = Color(0xFF2A2E38),
    border = Color(0xFF363B47),
    coral = Color(0xFFF06C62),
    coralDark = Color(0xFFD6544A),
    blue = Color(0xFF639FF2),
    blueDark = Color(0xFF457FD8),
    green = Color(0xFF52C89D),
    amber = Color(0xFFF0CB58),
    textPrimary = Color(0xFFF2F4F8),
    textSecondary = Color(0xFF9AA1AE),
    textMuted = Color(0xFF707683)
)

val LightLedgerPalette = LedgerColorPalette(
    isDark = false,
    background = Color(0xFFF5F6FA),
    surface = Color(0xFFFCFDFE),
    surfaceElevated = Color(0xFFF1F4F9),
    surfaceHighlight = Color(0xFFE7ECF5),
    navBar = Color(0xFFFCFDFE),
    divider = Color(0xFFE6EAF2),
    border = Color(0xFFD5DCE8),
    coral = Color(0xFFE05246),
    coralDark = Color(0xFFC53E33),
    blue = Color(0xFF2F6EEB),
    blueDark = Color(0xFF2258CC),
    green = Color(0xFF199B6F),
    amber = Color(0xFFC2820A),
    textPrimary = Color(0xFF181D27),
    textSecondary = Color(0xFF576072),
    textMuted = Color(0xFF7D8699)
)

// Static fallback color for non-Composable utility defaults
val DefaultLedgerCoral = Color(0xFFF06C62)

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
