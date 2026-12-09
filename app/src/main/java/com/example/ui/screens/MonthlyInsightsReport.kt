package com.example.ui.screens

import com.example.ui.theme.LedgerAccent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.ui.components.rememberRollingAmount
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.LedgerFormatters
import com.example.viewmodel.InsightCategoryDelta
import com.example.viewmodel.InsightNote
import com.example.viewmodel.InsightTone
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.MonthlyInsights
import com.example.viewmodel.MonthlyInsightsCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val MONTH_SHORT = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/**
 * Monthly Insights report: savings rate, spending pace, category movers, weekday pattern,
 * biggest expenses and a 12-month trend for one month. All maths runs off the main thread.
 */
@Composable
fun MonthlyInsightsContent(
    bundle: LedgerDataBundle,
    initialYear: Int,
    initialMonth: Int,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    var monthIndex by rememberSaveable { mutableIntStateOf(initialYear * 12 + initialMonth) }
    val year = monthIndex / 12
    val month = monthIndex % 12

    val insights by produceState<MonthlyInsights?>(null, bundle.transactions, bundle.categories, monthIndex) {
        value = withContext(Dispatchers.Default) {
            MonthlyInsightsCalculator.compute(bundle, year, month)
        }
    }

    val revealed = remember { HashSet<String>() }
    val symbol = bundle.settings.mainCurrencySymbol

    Column(modifier = modifier.fillMaxSize()) {
        // Month stepper
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(50))
                .background(LedgerSurface)
                .border(1.dp, LedgerBorder.copy(alpha = 0.45f), RoundedCornerShape(50))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { monthIndex -= 1 }, modifier = Modifier.testTag("insights_prev_month")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month", tint = LedgerTextPrimary)
            }
            AnimatedContent(
                targetState = monthIndex,
                transitionSpec = { LedgerMotion.headerStepTransform(forward = targetState >= initialState) },
                label = "insights_month_label"
            ) { idx ->
                Text(
                    text = LedgerFormatters.formatMonthYear(idx / 12, idx % 12),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = LedgerTextPrimary,
                    modifier = Modifier.widthIn(min = 120.dp),
                    textAlign = TextAlign.Center
                )
            }
            IconButton(onClick = { monthIndex += 1 }, modifier = Modifier.testTag("insights_next_month")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month", tint = LedgerTextPrimary)
            }
        }

        val data = insights
        if (data == null) {
            InsightsSkeleton()
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val cardModifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
            item(key = "hero", contentType = "hero") {
                SavingsHeroCard(data, symbol, cardModifier.entrance("hero", 0, revealed))
            }
            if (!data.hasData) {
                item(key = "empty", contentType = "empty") {
                    InsightCard(title = "Nothing to analyse yet", modifier = cardModifier.entrance("empty", 1, revealed)) {
                        Text(
                            text = "Add income or expense entries for ${data.label} to see your savings rate, spending pace and trends here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LedgerTextSecondary
                        )
                    }
                }
            }
            if (data.notes.isNotEmpty()) {
                item(key = "notes", contentType = "notes") {
                    SmartNotesCard(data.notes, cardModifier.entrance("notes", 1, revealed))
                }
            }
            if (data.expense > 0.0 || data.previousExpense > 0.0) {
                item(key = "pace", contentType = "pace") {
                    SpendingPaceCard(data, symbol, cardModifier.entrance("pace", 2, revealed))
                }
            }
            if (data.categoryDeltas.isNotEmpty()) {
                item(key = "movers", contentType = "movers") {
                    CategoryMoversCard(data, symbol, cardModifier.entrance("movers", 3, revealed))
                }
            }
            if (data.expense > 0.0) {
                item(key = "weekday", contentType = "weekday") {
                    WeekdayCard(data, symbol, cardModifier.entrance("weekday", 4, revealed))
                }
            }
            if (data.topExpenses.isNotEmpty()) {
                item(key = "top", contentType = "top") {
                    TopExpensesCard(data, symbol, onEditTransaction, cardModifier.entrance("top", 5, revealed))
                }
            }
            item(key = "trend", contentType = "trend") {
                TrendCard(
                    data = data,
                    symbol = symbol,
                    onSelectMonth = { y, m -> monthIndex = y * 12 + m },
                    modifier = cardModifier.entrance("trend", 6, revealed)
                )
            }
            item(key = "footer", contentType = "footer") {
                Text(
                    text = "Transfers between your own accounts are not counted as income or spending.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/** Fades and lifts a card in once, staggered by [index]. Cards already shown stay put when scrolled back. */
@Composable
private fun Modifier.entrance(key: String, index: Int, revealed: MutableSet<String>): Modifier {
    val alreadyShown = key in revealed
    val progress = remember { Animatable(if (alreadyShown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index * 55L)
            progress.animateTo(1f, tween(460, easing = LedgerMotion.SnappyDecelerate))
        }
        revealed.add(key)
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 26.dp.toPx()
        val s = 0.985f + 0.015f * p
        scaleX = s
        scaleY = s
    }
}

@Composable
private fun InsightCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = LedgerTextPrimary
            )
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = LedgerTextSecondary)
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun netColor(value: Double): Color = when {
    value.roundToLong() < 0L -> LedgerCoral
    value.roundToLong() > 0L -> LedgerBlue
    else -> LedgerTextPrimary
}

@Composable
private fun SavingsHeroCard(data: MonthlyInsights, symbol: String, modifier: Modifier) {
    val accent = netColor(data.net)
    val rolling by rememberRollingAmount(data.net)
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.20f), LedgerSurface, LedgerSurface)
                )
            )
            .border(1.dp, accent.copy(alpha = 0.28f), shape)
            .padding(18.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (data.net.roundToLong() < 0L) "Overspent in ${data.label}" else "Saved in ${data.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = LedgerTextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = LedgerFormatters.formatLakhs(rolling, symbol),
                        style = TabularAmountStyle.copy(fontSize = 30.sp, fontWeight = FontWeight.SemiBold),
                        color = accent,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${data.transactionCount} ${if (data.transactionCount == 1) "entry" else "entries"}" +
                            if (data.isCurrentMonth) " • day ${data.daysElapsed} of ${data.daysInMonth}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextMuted
                    )
                }
                SavingsRing(rate = data.savingsRate, color = accent, size = 88.dp)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val prevLabel = MONTH_SHORT[Math.floorMod(data.monthZeroBased - 1, 12)]
                HeroStat(
                    label = "Income",
                    amount = data.income,
                    color = LedgerBlue,
                    change = MonthlyInsightsCalculator.percentChange(data.income, data.previousIncome),
                    higherIsGood = true,
                    prevLabel = prevLabel,
                    symbol = symbol,
                    modifier = Modifier.weight(1f)
                )
                HeroStat(
                    label = "Expense",
                    amount = data.expense,
                    color = LedgerCoral,
                    change = MonthlyInsightsCalculator.percentChange(data.expense, data.previousExpense),
                    higherIsGood = false,
                    prevLabel = prevLabel,
                    symbol = symbol,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SavingsRing(rate: Double?, color: Color, size: Dp) {
    val target = ((rate ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
    val sweep by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(900, easing = LedgerMotion.SnappyDecelerate),
        label = "savings_ring"
    )
    val track = LedgerBorder.copy(alpha = 0.5f)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(track, -90f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
            if (sweep > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (rate == null) "–" else "${abs(rate).roundToInt()}%",
                style = TabularAmountStyle.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                color = if (rate == null) LedgerTextMuted else color
            )
            Text(
                text = if (rate != null && rate < 0) "over" else "saved",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = LedgerTextMuted
            )
        }
    }
}

@Composable
private fun HeroStat(
    label: String,
    amount: Double,
    color: Color,
    change: Double?,
    higherIsGood: Boolean,
    prevLabel: String,
    symbol: String,
    modifier: Modifier = Modifier
) {
    val rolling by rememberRollingAmount(amount)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = LedgerSurfaceElevated.copy(alpha = 0.85f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = label, style = MaterialTheme.typography.labelMedium, color = LedgerTextSecondary)
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = LedgerFormatters.formatLakhs(rolling, symbol),
                style = TabularAmountStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                color = color,
                maxLines = 1,
                softWrap = false
            )
            val changeText: String
            val changeColor: Color
            if (change == null || abs(change) < 0.5) {
                changeText = if (change == null) "No data for $prevLabel" else "Same as $prevLabel"
                changeColor = LedgerTextMuted
            } else {
                val up = change > 0
                changeText = "${abs(change).roundToInt()}% ${if (up) "more" else "less"} than $prevLabel"
                changeColor = if (up == higherIsGood) LedgerBlue else LedgerCoral
            }
            Text(
                text = changeText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = changeColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmartNotesCard(notes: List<InsightNote>, modifier: Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = LedgerBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Smart insights",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = LedgerTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            notes.forEachIndexed { idx, note ->
                if (idx > 0) HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 34.dp))
                NoteRow(note)
            }
        }
    }
}

@Composable
private fun NoteRow(note: InsightNote) {
    val (icon: ImageVector, tint: Color) = when (note.tone) {
        InsightTone.GOOD -> Icons.Filled.CheckCircle to LedgerBlue
        InsightTone.BAD -> Icons.Filled.Warning to LedgerCoral
        InsightTone.NEUTRAL -> Icons.Filled.Info to LedgerTextSecondary
    }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier.size(24.dp).clip(CircleShape).background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = note.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = LedgerTextPrimary
            )
            Text(text = note.detail, style = MaterialTheme.typography.bodySmall, color = LedgerTextSecondary)
        }
    }
}

@Composable
private fun SpendingPaceCard(data: MonthlyInsights, symbol: String, modifier: Modifier) {
    val coral = LedgerCoral
    val muted = LedgerTextMuted
    val grid = LedgerDivider
    val progress = remember(data.year, data.monthZeroBased) { Animatable(0f) }
    LaunchedEffect(data.year, data.monthZeroBased) {
        progress.animateTo(1f, tween(950, easing = LedgerMotion.SnappyDecelerate))
    }

    val shownDays = if (data.daysElapsed == 0 && !data.isCurrentMonth) data.daysInMonth else data.daysElapsed
    val cumThis = remember(data) {
        var run = 0.0
        data.dailyExpense.take(shownDays).map { run += it; run }
    }
    val cumPrev = remember(data) {
        var run = 0.0
        data.previousDailyExpense.map { run += it; run }
    }
    val prevLabel = MONTH_SHORT[Math.floorMod(data.monthZeroBased - 1, 12)]

    InsightCard(
        title = "Spending pace",
        subtitle = "Running total this month vs $prevLabel",
        modifier = modifier
    ) {
        val maxDaily = data.dailyExpense.maxOrNull() ?: 0.0
        val maxY = max(
            max(cumThis.lastOrNull() ?: 0.0, cumPrev.lastOrNull() ?: 0.0),
            if (data.isCurrentMonth) data.projectedExpense else 0.0
        ).coerceAtLeast(1.0)
        Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
            val w = size.width
            val h = size.height
            val totalDays = max(data.daysInMonth, cumPrev.size).coerceAtLeast(2)
            fun x(dayIdx: Int) = w * dayIdx / (totalDays - 1).toFloat()
            fun y(v: Double) = h - (v / maxY * h * 0.92).toFloat()

            for (g in 1..3) {
                val gy = h * g / 4f
                drawLine(grid, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }

            clipRect(right = w * progress.value) {
                // Daily bars (faint) on their own scale.
                if (maxDaily > 0.0) {
                    val barW = (w / totalDays) * 0.55f
                    data.dailyExpense.forEachIndexed { i, v ->
                        if (v > 0.0) {
                            val bh = (v / maxDaily * h * 0.32).toFloat()
                            drawRoundRect(
                                color = coral.copy(alpha = 0.18f),
                                topLeft = Offset(x(i) - barW / 2f, h - bh),
                                size = Size(barW, bh),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                            )
                        }
                    }
                }
                // Previous month (dashed).
                if (cumPrev.size >= 2) {
                    val p = Path()
                    cumPrev.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
                    drawPath(
                        p,
                        color = muted.copy(alpha = 0.8f),
                        style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
                    )
                }
                // This month with gradient fill.
                if (cumThis.isNotEmpty()) {
                    val line = Path()
                    cumThis.forEachIndexed { i, v -> if (i == 0) line.moveTo(x(i), y(v)) else line.lineTo(x(i), y(v)) }
                    val fill = Path().apply {
                        addPath(line)
                        lineTo(x(cumThis.lastIndex), h)
                        lineTo(x(0), h)
                        close()
                    }
                    drawPath(fill, Brush.verticalGradient(listOf(coral.copy(alpha = 0.26f), Color.Transparent)))
                    drawPath(line, coral, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
                    val lastX = x(cumThis.lastIndex)
                    val lastY = y(cumThis.last())
                    // Projection to month end.
                    if (data.isCurrentMonth && data.daysElapsed < data.daysInMonth) {
                        drawLine(
                            color = coral.copy(alpha = 0.55f),
                            start = Offset(lastX, lastY),
                            end = Offset(x(data.daysInMonth - 1), y(data.projectedExpense)),
                            strokeWidth = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)),
                            cap = StrokeCap.Round
                        )
                    }
                    drawCircle(coral, radius = 4.5.dp.toPx(), center = Offset(lastX, lastY))
                    drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(lastX, lastY))
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendDot(coral, "This month")
            Spacer(modifier = Modifier.width(14.dp))
            LegendDot(muted, prevLabel)
            if (data.isCurrentMonth && data.daysElapsed < data.daysInMonth) {
                Spacer(modifier = Modifier.width(14.dp))
                LegendDot(coral.copy(alpha = 0.55f), "Projected")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("Avg / day", LedgerFormatters.formatLakhs(data.averageDailyExpense, symbol), Modifier.weight(1f))
            MiniStat(
                if (data.isCurrentMonth && data.daysElapsed < data.daysInMonth) "Month-end" else "Total",
                LedgerFormatters.formatLakhs(data.projectedExpense, symbol),
                Modifier.weight(1f)
            )
            MiniStat("No-spend days", data.noSpendDays.toString(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(width = 12.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(modifier = Modifier.width(5.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = LedgerTextSecondary)
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = LedgerSurfaceElevated) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = LedgerTextMuted,
                maxLines = 1
            )
            Text(
                text = value,
                style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = LedgerTextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CategoryMoversCard(data: MonthlyInsights, symbol: String, modifier: Modifier) {
    val prevLabel = MONTH_SHORT[Math.floorMod(data.monthZeroBased - 1, 12)]
    val rows = data.categoryDeltas.take(7)
    val maxAmount = rows.maxOfOrNull { max(it.current, it.previous) }?.coerceAtLeast(1.0) ?: 1.0
    InsightCard(
        title = "Where the money went",
        subtitle = "Top spending groups, compared with $prevLabel",
        modifier = modifier
    ) {
        rows.forEachIndexed { idx, d ->
            if (idx > 0) Spacer(modifier = Modifier.height(12.dp))
            MoverRow(d, maxAmount, prevLabel, symbol, idx)
        }
    }
}

@Composable
private fun MoverRow(d: InsightCategoryDelta, maxAmount: Double, prevLabel: String, symbol: String, index: Int) {
    val color = LedgerFormatters.parseColorHex(d.colorHex)
    val fraction by animateFloatAsState(
        targetValue = (d.current / maxAmount).toFloat().coerceIn(0f, 1f),
        animationSpec = tween(700 + index * 60, easing = LedgerMotion.SnappyDecelerate),
        label = "mover_bar"
    )
    val prevFraction = (d.previous / maxAmount).toFloat().coerceIn(0f, 1f)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = d.name,
                style = MaterialTheme.typography.bodyMedium,
                color = LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = LedgerFormatters.formatLakhs(d.current, symbol),
                style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = LedgerTextPrimary,
                maxLines = 1,
                softWrap = false
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        val track = LedgerSurfaceElevated
        val marker = LedgerTextMuted
        Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(track, cornerRadius = r)
            if (fraction > 0f) drawRoundRect(color, size = Size(size.width * fraction, size.height), cornerRadius = r)
            if (prevFraction > 0f) {
                val mx = size.width * prevFraction
                drawLine(marker, Offset(mx, -2f), Offset(mx, size.height + 2f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        val change = d.change
        val (text, tint) = when {
            d.previous <= 0.0 && d.current > 0.0 -> "New this month" to LedgerTextMuted
            d.current <= 0.0 -> "Nothing this month (${LedgerFormatters.formatLakhs(d.previous, symbol)} in $prevLabel)" to LedgerBlue
            abs(change) < 0.5 -> "Same as $prevLabel" to LedgerTextMuted
            change > 0 -> "Up ${LedgerFormatters.formatLakhs(change, symbol)} vs $prevLabel" to LedgerCoral
            else -> "Down ${LedgerFormatters.formatLakhs(change, symbol)} vs $prevLabel" to LedgerBlue
        }
        Text(text = text, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp), color = tint)
    }
}

@Composable
private fun WeekdayCard(data: MonthlyInsights, symbol: String, modifier: Modifier) {
    val maxV = data.weekdayExpense.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val maxIdx = data.weekdayExpense.indexOf(data.weekdayExpense.maxOrNull() ?: 0.0)
    InsightCard(
        title = "Spending by weekday",
        subtitle = "Busiest day: ${MonthlyInsightsCalculator.WEEKDAYS[maxIdx]} • ${LedgerFormatters.formatLakhs(data.weekdayExpense[maxIdx], symbol)}",
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            data.weekdayExpense.forEachIndexed { i, v ->
                val target = (v / maxV).toFloat().coerceIn(0f, 1f)
                val frac by animateFloatAsState(
                    targetValue = target,
                    animationSpec = tween(650 + i * 50, easing = LedgerMotion.SnappyDecelerate),
                    label = "weekday_bar"
                )
                val barColor = if (i == maxIdx) LedgerCoral else LedgerCoral.copy(alpha = 0.32f)
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(frac.coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                .background(barColor)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = MonthlyInsightsCalculator.WEEKDAYS[i],
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (i == maxIdx) LedgerTextPrimary else LedgerTextMuted,
                        fontWeight = if (i == maxIdx) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun TopExpensesCard(
    data: MonthlyInsights,
    symbol: String,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier
) {
    InsightCard(title = "Biggest expenses", subtitle = "Tap an entry to open it", modifier = modifier) {
        data.topExpenses.forEachIndexed { idx, item ->
            if (idx > 0) HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 46.dp))
            val tx = item.transaction
            val color = LedgerFormatters.parseColorHex(item.colorHex)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onEditTransaction(tx) }
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = color
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val title = tx.note.ifBlank { tx.subcategory?.takeIf { it.isNotBlank() } ?: item.categoryName }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${LedgerFormatters.formatShortDate(tx.epochDay)} • ${item.categoryName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = LedgerFormatters.formatLakhs(tx.amount, symbol),
                    style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = LedgerCoral,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun TrendCard(
    data: MonthlyInsights,
    symbol: String,
    onSelectMonth: (Int, Int) -> Unit,
    modifier: Modifier
) {
    val blue = LedgerBlue
    val coral = LedgerCoral
    val grid = LedgerDivider
    val bars = data.trend
    val maxV = bars.maxOfOrNull { max(it.income, it.expense) }?.coerceAtLeast(1.0) ?: 1.0
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(900, easing = LedgerMotion.SnappyDecelerate)) }
    val active = bars.filter { it.income > 0.0 || it.expense > 0.0 }
    val avgNet = if (active.isNotEmpty()) active.sumOf { it.net } / active.size else 0.0

    InsightCard(
        title = "12-month trend",
        subtitle = "Tap a month to analyse it",
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .pointerInput(bars) {
                    detectTapGestures { pos ->
                        if (bars.isEmpty()) return@detectTapGestures
                        val idx = (pos.x / (size.width / bars.size.toFloat())).toInt().coerceIn(0, bars.lastIndex)
                        onSelectMonth(bars[idx].year, bars[idx].monthZeroBased)
                    }
                }
        ) {
            if (bars.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            for (g in 1..3) {
                val gy = h * g / 4f
                drawLine(grid, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }
            val slot = w / bars.size
            val barW = slot * 0.3f
            val p = progress.value
            bars.forEachIndexed { i, b ->
                val selected = b.year == data.year && b.monthZeroBased == data.monthZeroBased
                val alpha = if (selected) 1f else 0.45f
                if (selected) {
                    drawRoundRect(
                        color = grid.copy(alpha = 0.7f),
                        topLeft = Offset(slot * i + slot * 0.06f, 0f),
                        size = Size(slot * 0.88f, h),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }
                val cx = slot * i + slot / 2f
                val ih = (b.income / maxV * h * 0.9 * p).toFloat()
                val eh = (b.expense / maxV * h * 0.9 * p).toFloat()
                val r = CornerRadius(barW / 2f, barW / 2f)
                if (ih > 0f) drawRoundRect(blue.copy(alpha = alpha), Offset(cx - barW - 1.5f, h - ih), Size(barW, ih), r)
                if (eh > 0f) drawRoundRect(coral.copy(alpha = alpha), Offset(cx + 1.5f, h - eh), Size(barW, eh), r)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            bars.forEachIndexed { i, b ->
                val selected = b.year == data.year && b.monthZeroBased == data.monthZeroBased
                Text(
                    text = if (selected || i % 2 == bars.lastIndex % 2) MONTH_SHORT[b.monthZeroBased].take(3) else "",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = if (selected) LedgerTextPrimary else LedgerTextMuted,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendDot(blue, "Income")
            Spacer(modifier = Modifier.width(14.dp))
            LegendDot(coral, "Expense")
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Avg ${if (avgNet.roundToLong() < 0L) "overspend" else "saved"} ",
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextSecondary
            )
            Text(
                text = LedgerFormatters.formatLakhs(avgNet, symbol),
                style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = netColor(avgNet)
            )
        }
    }
}

/** Shimmering placeholder cards shown for the brief moment the insights are being computed. */
@Composable
private fun InsightsSkeleton() {
    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        com.example.ui.components.ShimmerBlock(Modifier.fillMaxWidth().widthIn(max = 760.dp).height(168.dp))
        com.example.ui.components.ShimmerBlock(Modifier.fillMaxWidth().widthIn(max = 760.dp).height(120.dp))
        com.example.ui.components.ShimmerBlock(Modifier.fillMaxWidth().widthIn(max = 760.dp).height(220.dp))
    }
}

/** Hero card at the top of the Reports list: this month's savings at a glance. */
@Composable
fun MonthlyInsightsPreviewCard(
    bundle: LedgerDataBundle,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preview by produceState<MonthlyInsights?>(null, bundle.transactions, bundle.categories) {
        value = withContext(Dispatchers.Default) {
            val (y, m) = LedgerFormatters.todayYearMonth()
            MonthlyInsightsCalculator.compute(bundle, y, m, trendMonths = 6)
        }
    }
    val symbol = bundle.settings.mainCurrencySymbol
    val data = preview
    if (data == null) {
        com.example.ui.components.ShimmerBlock(modifier.height(132.dp), cornerRadius = 22.dp)
        return
    }
    val accent = netColor(data.net)
    val rolling by rememberRollingAmount(data.net)
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.22f), LedgerSurface, LedgerSurface)))
            .border(1.dp, accent.copy(alpha = 0.28f), shape)
            .clickable(onClick = onOpen)
            .padding(16.dp)
            .testTag("reports_insights_hero")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Monthly Insights • ${data.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = LedgerTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = LedgerFormatters.formatLakhs(rolling, symbol),
                    style = TabularAmountStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                    color = accent,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = when {
                        !data.hasData -> "No entries yet this month"
                        data.net.roundToLong() < 0L -> "Overspent so far • tap for details"
                        else -> "Saved so far • tap for pace, movers & trends"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val first = data.notes.firstOrNull { it.tone != InsightTone.NEUTRAL } ?: data.notes.firstOrNull()
                if (first != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = first.title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = when (first.tone) {
                            InsightTone.GOOD -> LedgerBlue
                            InsightTone.BAD -> LedgerCoral
                            InsightTone.NEUTRAL -> LedgerTextSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            SavingsRing(rate = data.savingsRate, color = accent, size = 74.dp)
        }
    }
}
