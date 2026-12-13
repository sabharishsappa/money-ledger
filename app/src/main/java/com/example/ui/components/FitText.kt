package com.example.ui.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * One line of text (usually an amount) that shrinks its font to fit the space it is given instead of
 * being cut off, ellipsised ("1,23…") or wrapped. Starts at [style]'s font size and steps down to
 * [minFontSize]; when there is enough room it renders exactly like a normal Text.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    fontWeight: FontWeight? = null,
    minFontSize: TextUnit = 8.sp
) {
    val max = if (style.fontSize.isSpecified) style.fontSize else 14.sp
    val resolvedColor = when {
        color.isSpecified -> color
        style.color.isSpecified -> style.color
        else -> LocalContentColor.current
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(
            color = resolvedColor,
            textAlign = textAlign ?: TextAlign.End,
            fontWeight = fontWeight ?: style.fontWeight
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        autoSize = TextAutoSize.StepBased(
            minFontSize = minOf(minFontSize.value, max.value).sp,
            maxFontSize = max,
            stepSize = 0.5.sp
        )
    )
}
