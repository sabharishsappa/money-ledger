package com.example.ui.components

import androidx.compose.ui.unit.dp

/**
 * Shared horizontal geometry for grouped lists (Transactions, account statements, Transactions Details).
 *
 * A heading strip and the rows beneath it use the same two numbers, so the strip's text and the rows'
 * text start on one vertical line and the strip's totals end exactly where the row amounts end.
 *
 *   screen edge ── [Gutter] ── strip / row edge ── [Inset] ── content … content ── [Inset] ── [Gutter]
 */
object ListGeometry {
    /** Screen edge to the edge of a heading strip, card, or a row's tap area. */
    val Gutter = 14.dp

    /** Edge of a strip or row to its first and last piece of content. */
    val Inset = 10.dp

    /** Screen edge to content: where text starts and amounts end. */
    val ContentEdge = Gutter + Inset
}
