package com.example.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Centralized soft, high-responsiveness motion system for Money Ledger.
 * Pairs cushioned critically-damped springs for spatial movement with
 * smooth decelerate opacity curves for gentle 60/120Hz fluidity.
 */
object LedgerMotion {
    val SnappyDecelerate = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val QuickAccelerate = CubicBezierEasing(0.32f, 0.0f, 0.67f, 0.0f)

    private fun spatialSlideSpring(): SpringSpec<IntOffset> = spring(
        dampingRatio = 0.96f,
        stiffness = 410f,
        visibilityThreshold = IntOffset(1, 1)
    )

    private fun sizeSpring(): SpringSpec<IntSize> = spring(
        dampingRatio = 0.96f,
        stiffness = 400f,
        visibilityThreshold = IntSize(1, 1)
    )

    fun <T> microTween(durationMs: Int = 130): TweenSpec<T> =
        tween(durationMillis = durationMs, easing = SnappyDecelerate)

    fun <T> snappyTween(durationMs: Int = 175): TweenSpec<T> =
        tween(durationMillis = durationMs, easing = SnappyDecelerate)

    fun <T> chartTween(durationMs: Int = 320): TweenSpec<T> =
        tween(durationMillis = durationMs, easing = SnappyDecelerate)

    fun <T> smoothSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.96f,
        stiffness = 380f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> quickSpring(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.94f,
        stiffness = 520f,
        visibilityThreshold = visibilityThreshold
    )

    fun tabSwitchTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(
                animationSpec = spatialSlideSpring(),
                initialOffsetX = { dir * (it / 26) }
            ) + fadeIn(animationSpec = tween(165, easing = SnappyDecelerate)),
            initialContentExit = slideOutHorizontally(
                animationSpec = tween(135, easing = QuickAccelerate),
                targetOffsetX = { -dir * (it / 32) }
            ) + fadeOut(animationSpec = tween(115, easing = QuickAccelerate)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    fun periodSwitchTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(
                animationSpec = spatialSlideSpring(),
                initialOffsetX = { dir * (it / 12) }
            ) + fadeIn(animationSpec = tween(170, easing = SnappyDecelerate)),
            initialContentExit = slideOutHorizontally(
                animationSpec = tween(135, easing = QuickAccelerate),
                targetOffsetX = { -dir * (it / 16) }
            ) + fadeOut(animationSpec = tween(115, easing = QuickAccelerate)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    fun headerStepTransform(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInVertically(
                animationSpec = tween(175, easing = SnappyDecelerate),
                initialOffsetY = { dir * (it / 4) }
            ) + fadeIn(animationSpec = tween(155, easing = SnappyDecelerate)),
            initialContentExit = slideOutVertically(
                animationSpec = tween(120, easing = QuickAccelerate),
                targetOffsetY = { -dir * (it / 4) }
            ) + fadeOut(animationSpec = tween(100, easing = QuickAccelerate)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    fun pushPopTransform(goingBack: Boolean): ContentTransform {
        val dir = if (goingBack) -1 else 1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(
                animationSpec = spatialSlideSpring(),
                initialOffsetX = { dir * (it / 11) }
            ) + fadeIn(animationSpec = tween(180, easing = SnappyDecelerate)),
            initialContentExit = slideOutHorizontally(
                animationSpec = tween(140, easing = QuickAccelerate),
                targetOffsetX = { -dir * (it / 16) }
            ) + fadeOut(animationSpec = tween(115, easing = QuickAccelerate)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    fun overlayTransform(entering: Boolean, exiting: Boolean): ContentTransform = when {
        entering -> {
            (slideInVertically(
                animationSpec = spatialSlideSpring(),
                initialOffsetY = { it / 24 }
            ) + scaleIn(
                animationSpec = tween(195, easing = SnappyDecelerate),
                initialScale = 0.988f
            ) + fadeIn(animationSpec = tween(180, easing = SnappyDecelerate)))
                .togetherWith(
                    scaleOut(
                        animationSpec = tween(140, easing = QuickAccelerate),
                        targetScale = 0.99f
                    ) + fadeOut(animationSpec = tween(120, easing = QuickAccelerate))
                )
        }
        exiting -> {
            (scaleIn(
                animationSpec = tween(180, easing = SnappyDecelerate),
                initialScale = 0.99f
            ) + fadeIn(animationSpec = tween(165, easing = SnappyDecelerate)))
                .togetherWith(
                    slideOutVertically(
                        animationSpec = tween(155, easing = QuickAccelerate),
                        targetOffsetY = { it / 24 }
                    ) + scaleOut(
                        animationSpec = tween(145, easing = QuickAccelerate),
                        targetScale = 0.988f
                    ) + fadeOut(animationSpec = tween(125, easing = QuickAccelerate))
                )
        }
        else -> {
            fadeIn(animationSpec = tween(160, easing = SnappyDecelerate))
                .togetherWith(fadeOut(animationSpec = tween(115, easing = QuickAccelerate)))
        }
    }

    fun fastFadeTransform(): ContentTransform =
        fadeIn(tween(160, easing = SnappyDecelerate)) togetherWith
            fadeOut(tween(115, easing = QuickAccelerate))

    fun expandEnter(): EnterTransition =
        expandVertically(animationSpec = sizeSpring()) +
            fadeIn(tween(170, easing = SnappyDecelerate))

    fun shrinkExit(): ExitTransition =
        shrinkVertically(animationSpec = tween(145, easing = QuickAccelerate)) +
            fadeOut(tween(115, easing = QuickAccelerate))
}

@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.965f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = LedgerMotion.quickSpring(visibilityThreshold = 0.002f),
        label = "press_scale"
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
