package com.example.ui.screens

import com.example.ui.theme.LedgerAccent
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerSurfaceHighlight
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.LedgerFormatters
import com.example.viewmodel.LedgerDataBundle
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToLong

@Immutable
private data class RawDetailEntry(
    val tx: LedgerTransaction,
    val tagKeys: Set<String>,
    val fromTagKey: String,
    val toTagKey: String?,
    val tagDisplayName: String,
    val isUntagged: Boolean
)

@Immutable
private data class TransactionDetailRow(
    val rowKey: String,
    val tx: LedgerTransaction,
    val tagDisplayName: String,
    val isUntagged: Boolean,
    val signedDelta: Double,
    val isDirectionalTransfer: Boolean,
    val accumulatedBalance: Double
)

@Composable
private fun DetailDateColumnHeader(
    entryCount: Int,
    selectedFields: Set<TransactionDetailField>,
    valueColWidth: Dp,
    accColWidth: Dp,
    modifier: Modifier = Modifier
) {
    val leftFields = remember(selectedFields) {
        TransactionDetailField.entries.filter { it.isLeftColumnField && it in selectedFields }
    }
    val leftHeaderLabel = remember(leftFields, entryCount) {
        when (leftFields.size) {
            0 -> "$entryCount ${if (entryCount == 1) "entry" else "entries"}"
            1 -> "${leftFields.first().label} ($entryCount)"
            else -> "Details ($entryCount)"
        }
    }
    val showValue = TransactionDetailField.VALUE in selectedFields
    val showAcc = TransactionDetailField.ACCUMULATED in selectedFields

    Column(modifier = modifier.fillMaxWidth().background(LedgerSurfaceElevated)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = leftHeaderLabel,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextSecondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showValue || showAcc) 6.dp else 0.dp)
            )
            if (showValue) {
                Text(
                    text = "Value",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(valueColWidth)
                )
            }
            if (showValue && showAcc) {
                Spacer(modifier = Modifier.width(6.dp))
            }
            if (showAcc) {
                Text(
                    text = "Cumulative (L)",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(accColWidth)
                )
            }
        }
        HorizontalDivider(color = LedgerDivider, thickness = 1.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailTransactionRow(
    row: TransactionDetailRow,
    bundle: LedgerDataBundle,
    symbol: String,
    selectedFields: Set<TransactionDetailField>,
    valueColWidth: Dp,
    accColWidth: Dp,
    isNestedUnderMonth: Boolean = false,
    extraIndent: Dp = 0.dp,
    showDate: Boolean = false,
    onClick: () -> Unit
) {
    val tx = row.tx
    val dateText = remember(tx.epochDay, showDate) {
        if (showDate) "${LedgerFormatters.formatShortDate(tx.epochDay)} · ${LedgerFormatters.weekdayShort(tx.epochDay)}" else ""
    }
    val txType = tx.txType()
    val category = bundle.categoryById(tx.categoryId)

    val showNote1 = TransactionDetailField.NOTE_1 in selectedFields && tx.note.isNotBlank()
    val showNote2 = TransactionDetailField.NOTE_2 in selectedFields && tx.note2.isNotBlank()
    val showType = TransactionDetailField.TYPE in selectedFields
    val showTag = TransactionDetailField.TAG in selectedFields
    val showAccount = TransactionDetailField.ACCOUNT in selectedFields
    val showCategory = TransactionDetailField.CATEGORY in selectedFields && !category?.name.isNullOrBlank()
    val showDescription = TransactionDetailField.DESCRIPTION in selectedFields && !tx.description.isNullOrBlank()

    val hasAnyLeftSelected = remember(selectedFields) {
        selectedFields.any { it.isLeftColumnField }
    }
    val showValueCol = TransactionDetailField.VALUE in selectedFields
    val showAccCol = TransactionDetailField.ACCUMULATED in selectedFields

    val accountText = remember(tx.id, txType, tx.accountId, tx.toAccountId, bundle.accounts) {
        when (txType) {
            TransactionType.TRANSFER ->
                "${bundle.accountName(tx.accountId)} → ${bundle.accountName(tx.toAccountId)}"
            else -> bundle.accountName(tx.accountId)
        }
    }

    val categoryText = remember(category?.name, tx.subcategory) {
        val catName = category?.name?.trim().orEmpty()
        val sub = tx.subcategory?.trim().orEmpty()
        when {
            catName.isNotEmpty() && sub.isNotEmpty() -> "$catName / $sub"
            catName.isNotEmpty() -> catName
            else -> ""
        }
    }

    val typeLabel = when (txType) {
        TransactionType.INCOME -> "Income"
        TransactionType.EXPENSE -> "Expense"
        TransactionType.TRANSFER -> "Transfer"
    }
    val typeAccent = when (txType) {
        TransactionType.INCOME -> LedgerBlue
        TransactionType.EXPENSE -> LedgerCoral
        TransactionType.TRANSFER -> LedgerTextSecondary
    }

    val hasAnyLeftContent = showNote1 || showNote2 || showType || showTag ||
        showAccount || showCategory || showDescription

    val deltaRounded = row.signedDelta.roundToLong()
    val deltaColor = when {
        txType == TransactionType.TRANSFER && !row.isDirectionalTransfer -> LedgerTextPrimary
        deltaRounded > 0L -> LedgerBlue
        deltaRounded < 0L -> LedgerCoral
        else -> LedgerTextSecondary
    }
    val accRounded = row.accumulatedBalance.roundToLong()
    val accColor = when {
        accRounded < 0L -> LedgerCoral
        accRounded > 0L -> LedgerGreen
        else -> LedgerTextPrimary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(LedgerSurface)
            .clickable(onClick = onClick)
            .padding(
                start = (if (isNestedUnderMonth) 22.dp else 12.dp) + extraIndent,
                end = 12.dp,
                top = 10.dp,
                bottom = 10.dp
            )
            .testTag("tag_report_row_${row.rowKey}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasAnyLeftSelected || showDate) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showValueCol || showAccCol) 8.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (showDate) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontWeight = FontWeight.Medium,
                        color = LedgerAccent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (showNote1) {
                    Text(
                        text = tx.note.trim(),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 19.sp
                        ),
                        color = LedgerTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showNote2) {
                    Text(
                        text = tx.note2.trim(),
                        style = if (showNote1) {
                            MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                        } else {
                            MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal,
                                lineHeight = 18.sp
                            )
                        },
                        color = if (showNote1) LedgerTextSecondary else LedgerTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showType || showTag || showAccount || showCategory) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showType) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (txType == TransactionType.TRANSFER) LedgerSurfaceHighlight
                                        else typeAccent.copy(alpha = 0.13f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Normal,
                                    color = typeAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (showTag) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (row.isUntagged) LedgerSurfaceHighlight
                                        else LedgerAmber.copy(alpha = 0.15f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = row.tagDisplayName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = if (row.isUntagged) LedgerTextSecondary else LedgerAmber,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (showAccount) {
                            Text(
                                text = accountText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = LedgerTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }

                        if (showCategory && categoryText.isNotEmpty()) {
                            Text(
                                text = if (showAccount) "• $categoryText" else categoryText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = LedgerTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }

                if (showDescription) {
                    Text(
                        text = tx.description!!.trim(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = LedgerTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!hasAnyLeftContent && !showDate) {
                    Text(
                        text = "—",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextMuted
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        if (showValueCol) {
            val valueText = LedgerFormatters.formatAmount(
                if (txType == TransactionType.TRANSFER && !row.isDirectionalTransfer) tx.amount else row.signedDelta
            )
            val valueFontSize = if (valueText.length > 11) 11.5.sp else 12.5.sp
            Column(
                modifier = Modifier.width(valueColWidth),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = valueText,
                    style = TabularAmountStyle.copy(fontSize = valueFontSize, fontWeight = FontWeight.Normal),
                    color = deltaColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (txType == TransactionType.TRANSFER && tx.feeAmount > 0.0 && row.signedDelta <= 0.0) {
                    Text(
                        text = "Fee ${LedgerFormatters.formatAmount(tx.feeAmount)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (showValueCol && showAccCol) {
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (showAccCol) {
            val accText = LedgerFormatters.formatSignedLakhs(row.accumulatedBalance, symbol, showPlus = false)
            val accFontSize = if (accText.length > 10) 11.5.sp else 12.5.sp
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = LedgerSurfaceElevated,
                border = BorderStroke(0.75.dp, LedgerBorder.copy(alpha = 0.55f)),
                modifier = Modifier.width(accColWidth)
            ) {
                Text(
                    text = accText,
                    style = TabularAmountStyle.copy(fontSize = accFontSize, fontWeight = FontWeight.Medium),
                    color = accColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
}
