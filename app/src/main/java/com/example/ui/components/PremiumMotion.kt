package com.example.ui.components

import com.example.ui.theme.LedgerAccentDeep
import com.example.ui.theme.LedgerAccent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.example.ui.theme.LedgerMotion
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerCoralDark
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerSurfaceHighlight
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary

/**
 * Smoothly "rolls" a money amount from its previous value to [target] whenever it changes,
 * like the balance counters in premium banking apps. The first value is shown instantly.
 *
 * The animation is driven by a 0..1 progress so large amounts stay exact (no Float rounding),
 * and only the composable that reads the returned state recomposes per frame.
 */
@Composable
fun rememberRollingAmount(target: Double, durationMs: Int = 520): State<Double> {
    var from by remember { mutableDoubleStateOf(target) }
    var to by remember { mutableDoubleStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        val current = from + (to - from) * progress.value
        from = current
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMs, easing = LedgerMotion.SnappyDecelerate))
    }
    return remember {
        derivedStateOf { from + (to - from) * progress.value }
    }
}

/** Light, consistent haptics used across the app. Falls back silently on devices without support. */
object LedgerHaptics {
    fun tap(haptics: HapticFeedback) {
        runCatching { haptics.performHapticFeedback(HapticFeedbackType.ContextClick) }
    }

    fun tick(haptics: HapticFeedback) {
        runCatching { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }

    fun toggle(haptics: HapticFeedback, on: Boolean) {
        runCatching {
            haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        }
    }

    fun confirm(haptics: HapticFeedback) {
        runCatching { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    }
}


/**
 * A rounded placeholder block with a soft light sweep, used while content is being prepared.
 */
@Composable
fun ShimmerBlock(modifier: Modifier = Modifier, cornerRadius: Dp = 20.dp) {
    val base = LedgerSurfaceElevated
    val highlight = LedgerSurfaceHighlight
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(animation = tween(1300, easing = LinearEasing)),
        label = "shimmer_shift"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .drawBehind {
                val w = size.width
                drawRect(base)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = Offset(w * shift - w * 0.5f, 0f),
                        end = Offset(w * shift + w * 0.5f, size.height)
                    )
                )
            }
    )
}

/**
 * Branded launch screen shown while the ledger loads: the app logo breathing gently above
 * shimmering placeholders shaped like the first screen, instead of a bare spinner.
 */
@Composable
fun LedgerLoadingScreen(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "launch")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LedgerMotion.SnappyDecelerate),
            repeatMode = RepeatMode.Reverse
        ),
        label = "launch_pulse"
    )
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(420, easing = LedgerMotion.SnappyDecelerate)) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(16.dp)
            .graphicsLayer { alpha = appear.value },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(36.dp))
        val coral = LedgerAccent
        Box(
            modifier = Modifier
                .size(72.dp)
                .graphicsLayer {
                    scaleX = pulse
                    scaleY = pulse
                }
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(coral, LedgerAccentDeep))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.AccountBalanceWallet,
                contentDescription = "Money Ledger",
                tint = Color.White,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Money Ledger",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = LedgerTextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        PremiumBadge()
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Preparing your ledger…",
            style = MaterialTheme.typography.bodySmall,
            color = LedgerTextSecondary
        )
        Spacer(modifier = Modifier.height(28.dp))
        Column(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShimmerBlock(Modifier.fillMaxWidth().height(96.dp))
            repeat(5) { ShimmerBlock(Modifier.fillMaxWidth().height(56.dp), cornerRadius = 14.dp) }
        }
    }
}


/**
 * Gold "Premium" chip with a soft light sweep, shown to paying members (Settings card,
 * launch screen). The sweep is drawn in the draw phase only, so it never recomposes.
 */
@Composable
fun PremiumBadge(modifier: Modifier = Modifier, label: String = "PREMIUM") {
    val transition = rememberInfiniteTransition(label = "premium_badge")
    val sweep by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2.6f,
        animationSpec = infiniteRepeatable(animation = tween(2800, easing = LinearEasing)),
        label = "premium_sweep"
    )
    val ink = Color(0xFF3B2604)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                Brush.linearGradient(listOf(Color(0xFFFDE68A), Color(0xFFF5C451), Color(0xFFC9902B)))
            )
            .drawWithContent {
                drawContent()
                val w = size.width
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent),
                        start = Offset(w * sweep - w * 0.45f, 0f),
                        end = Offset(w * sweep, size.height)
                    )
                )
            }
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.WorkspacePremium,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp),
            fontWeight = FontWeight.ExtraBold,
            color = ink,
            maxLines = 1
        )
    }
}
