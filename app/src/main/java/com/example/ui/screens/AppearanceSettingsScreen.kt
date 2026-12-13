package com.example.ui.screens

import androidx.compose.foundation.border
import com.example.ui.theme.LedgerCoral
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import com.example.util.AppearancePreferences
import androidx.compose.material.icons.filled.ZoomIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerAccent
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerSurfaceHighlight
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.LocalAppearancePreferences
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.bodyFontFamilyFor
import com.example.ui.theme.displayFontFamilyFor
import com.example.util.AppTextFormat
import com.example.util.AppTextSize
import com.example.util.AppThemeMode
import com.example.util.AppearanceManager

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
    currencySymbol: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appearance = LocalAppearancePreferences.current

    BackHandler { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("appearance_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = LedgerTextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Theme & Display",
                    style = MaterialTheme.typography.titleLarge,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = appearance.summaryLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = LedgerDivider)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Preview Card
                AppearanceLivePreviewCard(currencySymbol = currencySymbol)

                // 1. Theme Selector (System / Light / Dark)
                AppearanceSectionHeader(
                    icon = Icons.Filled.Palette,
                    title = "Theme",
                    subtitle = "Choose Light, Dark, or follow your device theme"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        val selected = appearance.themeMode == mode
                        ThemeModeCard(
                            mode = mode,
                            icon = when (mode) {
                                AppThemeMode.SYSTEM -> Icons.Filled.BrightnessAuto
                                AppThemeMode.LIGHT -> Icons.Filled.LightMode
                                AppThemeMode.DARK -> Icons.Filled.DarkMode
                            },
                            selected = selected,
                            onClick = { AppearanceManager.setThemeMode(context, mode) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("theme_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                // Theme colour: the brand accent for buttons, tabs, selection and hero cards.
                AppearanceSectionHeader(
                    icon = Icons.Filled.Palette,
                    title = "Theme Colour",
                    subtitle = "Pick the colour used for buttons, tabs and highlights"
                )
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    com.example.util.AppAccent.entries.forEach { acc ->
                        val selected = appearance.accent == acc
                        val swatch = androidx.compose.ui.graphics.Color(
                            if (com.example.ui.theme.LocalLedgerColors.current.isDark) acc.dark else acc.light
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { AppearanceManager.setAccent(context, acc) }
                                .padding(4.dp)
                                .testTag("theme_accent_${acc.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(swatch, androidx.compose.foundation.shape.CircleShape)
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = if (selected) LedgerTextPrimary else androidx.compose.ui.graphics.Color.Transparent,
                                        shape = androidx.compose.foundation.shape.CircleShape
                                    )
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.75f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                acc.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) LedgerTextPrimary else LedgerTextSecondary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }

                // 2. Display Scale: scales the whole view (spacing, icons, cards and text).
                AppearanceSectionHeader(
                    icon = Icons.Filled.ZoomIn,
                    title = "Display Scale",
                    subtitle = "Make everything bigger or smaller; the layout refits to the point you choose"
                )
                ScaleSliderCard(
                    value = appearance.displayScale,
                    min = AppearancePreferences.MIN_DISPLAY_SCALE,
                    max = AppearancePreferences.MAX_DISPLAY_SCALE,
                    presets = listOf(0.85f to "Compact", 1.0f to "Default", 1.1f to "Roomy", 1.2f to "Large"),
                    onCommit = { AppearanceManager.setDisplayScale(context, it) },
                    testTagPrefix = "display_scale"
                )

                // 3. Text Size: quick presets plus a fine slider.
                AppearanceSectionHeader(
                    icon = Icons.Filled.FormatSize,
                    title = "Text Size",
                    subtitle = "Adjust reading size across entries, accounts & reports"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppTextSize.entries.forEach { size ->
                        val selected = kotlin.math.abs(appearance.textScale - size.scale) < 0.001f
                        TextSizeCard(
                            size = size,
                            selected = selected,
                            onClick = { AppearanceManager.setTextSize(context, size) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("text_size_${size.name.lowercase()}")
                        )
                    }
                }
                ScaleSliderCard(
                    value = appearance.textScale,
                    min = AppearancePreferences.MIN_TEXT_SCALE,
                    max = AppearancePreferences.MAX_TEXT_SCALE,
                    presets = emptyList(),
                    onCommit = { AppearanceManager.setTextScale(context, it) },
                    testTagPrefix = "text_scale"
                )

                // 4. Text Format (Font Style) Selector
                AppearanceSectionHeader(
                    icon = Icons.Filled.TextFields,
                    title = "Text Format",
                    subtitle = "Pick a typeface for headings, notes & ledger figures"
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextFormat.entries.forEach { format ->
                        val selected = appearance.textFormat == format
                        TextFormatOptionCard(
                            format = format,
                            currencySymbol = currencySymbol,
                            selected = selected,
                            onClick = { AppearanceManager.setTextFormat(context, format) },
                            modifier = Modifier.testTag("text_format_${format.name.lowercase()}")
                        )
                    }
                }

                // Reset Button
                val isDefault = appearance.themeMode == AppThemeMode.DARK &&
                    appearance.textScale == 1.0f &&
                    appearance.displayScale == 1.0f &&
                    appearance.textFormat == AppTextFormat.MODERN
                if (!isDefault) {
                    OutlinedButton(
                        onClick = { AppearanceManager.resetDefaults(context) },
                        border = BorderStroke(1.dp, LedgerBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("appearance_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RestartAlt,
                            contentDescription = "Reset appearance defaults",
                            tint = LedgerTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Reset to Default Style",
                            style = MaterialTheme.typography.labelLarge,
                            color = LedgerTextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun AppearanceLivePreviewCard(currencySymbol: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("appearance_live_preview_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerAccent,
                    fontWeight = FontWeight.Medium
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = LedgerSurfaceHighlight
                ) {
                    Text(
                        text = "Monthly Summary",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Income",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )
                    Text(
                        text = "85,000.00",
                        style = TabularAmountStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        color = LedgerBlue
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Expense",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )
                    Text(
                        text = "12,450.00",
                        style = TabularAmountStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        color = LedgerCoral
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Net Balance",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )
                    Text(
                        text = "72,550.00",
                        style = TabularAmountStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        color = LedgerGreen
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = LedgerDivider)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(LedgerAmber)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Groceries & Household",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "HDFC Bank • #Personal",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "2,450.00",
                    style = TabularAmountStyle,
                    color = LedgerCoral
                )
            }
        }
    }
}

@Composable
private fun AppearanceSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = LedgerAccent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = LedgerTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LedgerTextSecondary
            )
        }
    }
}

@Composable
private fun ThemeModeCard(
    mode: AppThemeMode,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) LedgerAccent.copy(alpha = 0.14f) else LedgerSurface,
        animationSpec = LedgerMotion.microTween(110),
        label = "theme_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) LedgerAccent else LedgerBorder,
        animationSpec = LedgerMotion.microTween(110),
        label = "theme_card_border"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = mode.label,
                tint = if (selected) LedgerAccent else LedgerTextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = mode.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) LedgerAccent else LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = mode.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TextSizeCard(
    size: AppTextSize,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) LedgerAccent.copy(alpha = 0.14f) else LedgerSurface,
        animationSpec = LedgerMotion.microTween(110),
        label = "size_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) LedgerAccent else LedgerBorder,
        animationSpec = LedgerMotion.microTween(110),
        label = "size_card_border"
    )
    val sampleSp = when (size) {
        AppTextSize.SMALL -> 14.sp
        AppTextSize.MEDIUM -> 18.sp
        AppTextSize.LARGE -> 22.sp
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier.height(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Aa",
                    fontSize = sampleSp,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) LedgerAccent else LedgerTextPrimary
                )
            }
            Text(
                text = size.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) LedgerAccent else LedgerTextPrimary,
                maxLines = 1
            )
            Text(
                text = size.percentLabel,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TextFormatOptionCard(
    format: AppTextFormat,
    currencySymbol: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) LedgerSurfaceHighlight else LedgerSurface,
        animationSpec = LedgerMotion.microTween(110),
        label = "format_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) LedgerAccent else LedgerDivider,
        animationSpec = LedgerMotion.microTween(110),
        label = "format_card_border"
    )
    val displayFont = displayFontFamilyFor(format)
    val bodyFont = bodyFontFamilyFor(format)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = format.label,
                    fontFamily = displayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = if (selected) LedgerAccent else LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = format.subtitle,
                    fontFamily = bodyFont,
                    fontSize = 12.sp,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "1.25 L",
                fontFamily = bodyFont,
                fontWeight = FontWeight.Normal,
                fontSize = 13.5.sp,
                color = LedgerTextPrimary,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) LedgerAccent else LedgerSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = androidx.compose.ui.graphics.Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/**
 * Slider from [min] to [max] in 5% steps. The value is applied when the finger lifts, so the
 * screen doesn't re-layout under the finger while dragging.
 */
@Composable
private fun ScaleSliderCard(
    value: Float,
    min: Float,
    max: Float,
    presets: List<Pair<Float, String>>,
    onCommit: (Float) -> Unit,
    testTagPrefix: String
) {
    var draft by remember(value) { mutableStateOf(value) }
    val steps = (((max - min) * 20f).roundToInt() - 1).coerceAtLeast(0)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = AppearancePreferences.percent(min),
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted
                )
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = LedgerAccent.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = AppearancePreferences.percent(draft),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = LedgerAccent,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("${testTagPrefix}_value")
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = AppearancePreferences.percent(max),
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted
                )
            }
            Slider(
                value = draft,
                onValueChange = { draft = (it * 20f).roundToInt() / 20f },
                onValueChangeFinished = { onCommit(draft) },
                valueRange = min..max,
                steps = steps,
                colors = SliderDefaults.colors(
                    thumbColor = LedgerAccent,
                    activeTrackColor = LedgerAccent,
                    inactiveTrackColor = LedgerSurfaceHighlight,
                    activeTickColor = Color.White.copy(alpha = 0.5f),
                    inactiveTickColor = LedgerTextMuted.copy(alpha = 0.4f)
                ),
                modifier = Modifier.testTag("${testTagPrefix}_slider")
            )
            if (presets.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (preset, label) ->
                        val selected = kotlin.math.abs(value - preset) < 0.001f
                        Surface(
                            onClick = {
                                draft = preset
                                onCommit(preset)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) LedgerAccent.copy(alpha = 0.16f) else LedgerSurfaceElevated,
                            border = BorderStroke(1.dp, if (selected) LedgerAccent else LedgerBorder.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("${testTagPrefix}_preset_${(preset * 100).roundToInt()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) LedgerAccent else LedgerTextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = AppearancePreferences.percent(preset),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
