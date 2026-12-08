package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Where a list item sits inside a card that spans several lazy-list items. */
enum class CardSegment { TOP, MIDDLE, BOTTOM, SINGLE;

    companion object {
        fun of(index: Int, count: Int): CardSegment = when {
            count <= 1 -> SINGLE
            index == 0 -> TOP
            index == count - 1 -> BOTTOM
            else -> MIDDLE
        }
    }
}

/**
 * Draws one slice of a rounded, outlined card. Consecutive items (a heading, its rows, the last
 * row) line up into a single card, so each day / group reads as its own separate block while the
 * list stays lazy and fast.
 */
fun Modifier.ledgerCardSegment(
    segment: CardSegment,
    background: Color,
    border: Color,
    radius: Dp = 14.dp,
    borderWidth: Dp = 1.dp
): Modifier {
    val shape = when (segment) {
        CardSegment.TOP -> RoundedCornerShape(topStart = radius, topEnd = radius)
        CardSegment.BOTTOM -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        CardSegment.SINGLE -> RoundedCornerShape(radius)
        CardSegment.MIDDLE -> RectangleShape
    }
    return this
        .clip(shape)
        .background(background)
        // The outline is built once per size and reused on every frame (scrolling stays cheap).
        .drawWithCache {
            val sw = borderWidth.toPx()
            val half = sw / 2f
            val r = radius.toPx().coerceAtMost(size.minDimension / 2f)
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = sw)
            val path: Path? = when (segment) {
                CardSegment.TOP -> Path().apply {
                    moveTo(half, h)
                    lineTo(half, r)
                    arcTo(Rect(half, half, 2 * r - half, 2 * r - half), 180f, 90f, false)
                    lineTo(w - r, half)
                    arcTo(Rect(w - 2 * r + half, half, w - half, 2 * r - half), 270f, 90f, false)
                    lineTo(w - half, h)
                }
                CardSegment.BOTTOM -> Path().apply {
                    moveTo(half, 0f)
                    lineTo(half, h - r)
                    arcTo(Rect(half, h - 2 * r + half, 2 * r - half, h - half), 180f, -90f, false)
                    lineTo(w - r, h - half)
                    arcTo(Rect(w - 2 * r + half, h - 2 * r + half, w - half, h - half), 90f, -90f, false)
                    lineTo(w - half, 0f)
                }
                else -> null
            }
            onDrawWithContent {
                drawContent()
                when (segment) {
                    CardSegment.SINGLE -> drawRoundRect(
                        color = border,
                        topLeft = Offset(half, half),
                        size = Size(w - sw, h - sw),
                        cornerRadius = CornerRadius(r - half, r - half),
                        style = stroke
                    )
                    CardSegment.MIDDLE -> {
                        drawLine(border, Offset(half, 0f), Offset(half, h), sw)
                        drawLine(border, Offset(w - half, 0f), Offset(w - half, h), sw)
                    }
                    else -> path?.let { drawPath(it, border, style = stroke) }
                }
            }
        }
}
