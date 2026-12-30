package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LedgerAccent
import com.example.ui.theme.LedgerAccentDeep
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import java.text.DateFormatSymbols
import java.util.Locale

/**
 * Large-title page header used by every main tab: a bold title with an optional subtitle on the
 * page background, and round action buttons on the right.
 */
@Composable
fun LargeTitleHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(LedgerBackground)
            .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp, fontSize = 10.5.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = LedgerAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                color = LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

/** Round, softly filled icon button for headers. */
@Composable
fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    tint: Color? = null
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) LedgerAccent.copy(alpha = 0.18f) else LedgerSurface,
        border = BorderStroke(1.dp, if (active) LedgerAccent.copy(alpha = 0.55f) else LedgerBorder.copy(alpha = 0.55f)),
        modifier = modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint ?: if (active) LedgerAccent else LedgerTextPrimary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

/**
 * Horizontal strip of month pills (about two years back and one year ahead of the selected
 * month). The selected month is a filled accent pill and is scrolled into view.
 */
@Composable
fun MonthStrip(
    selectedYear: Int,
    selectedMonth: Int,
    dimmed: Boolean,
    onSelect: (year: Int, month: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shortMonths = remember { DateFormatSymbols(Locale.US).shortMonths }
    val selectedKey = selectedYear * 12 + selectedMonth
    val keys = remember(selectedKey) { ((selectedKey - 24)..(selectedKey + 12)).toList() }
    // Starts already at the selected month, so opening the app never shows the strip rushing past.
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = 22)
    LaunchedEffect(selectedKey) {
        val idx = keys.indexOf(selectedKey)
        if (idx >= 0) listState.animateScrollToItem((idx - 2).coerceAtLeast(0))
    }
    val (thisYear, thisMonth) = com.example.util.LedgerFormatters.todayYearMonth()
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    // One tap back to the current month after browsing other months.
    AnimatedVisibility(
        visible = selectedKey != thisYear * 12 + thisMonth,
        enter = expandHorizontally() + fadeIn(),
        exit = shrinkHorizontally() + fadeOut()
    ) {
        Surface(
            onClick = { onSelect(thisYear, thisMonth) },
            shape = RoundedCornerShape(50),
            color = LedgerAccent.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, LedgerAccent.copy(alpha = 0.5f)),
            modifier = Modifier.padding(start = 16.dp).testTag("month_strip_today")
        ) {
            Text(
                text = "Today",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                fontWeight = FontWeight.SemiBold,
                color = LedgerAccent,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
    }
    LazyRow(
        state = listState,
        modifier = Modifier.weight(1f).testTag("month_strip"),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(keys, key = { it }) { key ->
            val y = key / 12
            val m = key % 12
            val selected = key == selectedKey && !dimmed
            val showYear = m == 0 || key == keys.first()
            Surface(
                onClick = { onSelect(y, m) },
                shape = RoundedCornerShape(50),
                color = if (selected) Color.Transparent else LedgerSurface,
                border = if (selected) null else BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.5f)),
                modifier = Modifier.testTag("month_pill_${y}_${m + 1}")
            ) {
                Column(
                    modifier = Modifier
                        .then(
                            if (selected) Modifier.background(Brush.linearGradient(listOf(LedgerAccentDeep, LedgerAccent)))
                            else Modifier
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = shortMonths[m],
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else LedgerTextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = if (showYear || selected) y.toString() else "'" + (y % 100).toString().padStart(2, '0'),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = if (selected) Color.White.copy(alpha = 0.8f) else LedgerTextMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
    }
}

/** "1 ledger", "2 ledgers". */
fun countLabel(count: Int, singular: String, plural: String = singular + "s"): String =
    "$count ${if (count == 1) singular else plural}"

/** Letter (or icon) avatar circle used at the start of list rows. */
@Composable
fun LedgerAvatar(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    icon: ImageVector? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(
                text = text.trim().take(1).uppercase(Locale.getDefault()).ifEmpty { "•" },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = (size.value * 0.42f).sp),
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
}

/** Section title shown above a group of cards. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp, fontSize = 10.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = LedgerTextSecondary,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted
            )
        }
    }
}

/** Rounded card container for grouped rows. */
@Composable
fun LedgerCard(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 760.dp,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.4f)),
        modifier = modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        Column { content() }
    }
}

/** A tappable settings-style row with an icon squircle, title, subtitle and trailing text. */
@Composable
fun LedgerListRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    trailingColor: Color? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LedgerAvatar(text = title, color = iconTint, icon = icon, size = 38.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = LedgerTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = trailingColor ?: LedgerTextSecondary,
                maxLines = 1
            )
        }
    }
}

/** Card-surface helper colour for subtle inner panels. */
val LedgerInnerPanel: Color
    @Composable get() = LedgerSurfaceElevated

/**
 * Friendly empty state: a glowing icon badge, a title, a hint and an optional action button.
 */
@Composable
fun LedgerEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    tint: Color = LedgerAccent,
    actionLabel: String? = null,
    actionTestTag: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.0f)))
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.12f)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = LedgerTextPrimary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = com.example.ui.theme.LedgerTextSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Surface(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                color = tint.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
                modifier = if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = tint,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }
    }
}
