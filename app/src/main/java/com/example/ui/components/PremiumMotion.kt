package com.example.ui.components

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
