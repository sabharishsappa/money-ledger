package com.example.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import com.example.ui.screens.CategoryBudgetProgress
import com.example.ui.screens.MonthlyBudgetSummary
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class BudgetPdfReportInput(
    val year: Int,
    val monthZeroBased: Int,
    val monthLabel: String,
    val currencyCode: String,
    val currencySymbol: String,
    val summary: MonthlyBudgetSummary,
    val isCurrentMonth: Boolean,
    val remainingDaysInMonth: Int
)

object BudgetPdfExporter {

    const val PDF_MIME_TYPE = "application/pdf"

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 36f
    private const val MARGIN_TOP = 36f
    private const val MARGIN_BOTTOM = 44f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)

    // Clean print palette (dark ink on white paper)
    private val colorInkPrimary = Color.parseColor("#111827")
    private val colorInkSecondary = Color.parseColor("#4B5563")
    private val colorInkMuted = Color.parseColor("#6B7280")
    private val colorBorder = Color.parseColor("#E5E7EB")
    private val colorCardBg = Color.parseColor("#F9FAFB")
    private val colorTableHeaderBg = Color.parseColor("#F3F4F6")
    private val colorStripeBg = Color.parseColor("#FAFAFA")
    private val colorTrackBg = Color.parseColor("#E5E7EB")

    private val colorBlue = Color.parseColor("#2563EB")
    private val colorBlueBg = Color.parseColor("#EFF6FF")
    private val colorAmber = Color.parseColor("#D97706")
    private val colorAmberBg = Color.parseColor("#FFFBEB")
    private val colorCoral = Color.parseColor("#DC2626")
    private val colorCoralBg = Color.parseColor("#FEF2F2")
    private val colorGreen = Color.parseColor("#15803D")

    fun defaultFileName(year: Int, monthZeroBased: Int): String {
        val monthOneBased = (monthZeroBased + 1).coerceIn(1, 12)
        val mm = if (monthOneBased < 10) "0$monthOneBased" else monthOneBased.toString()
        return "MoneyLedger_Budget_${year}_$mm.pdf"
    }

    fun writeBudgetPdf(input: BudgetPdfReportInput, outputStream: OutputStream) {
        val generatedAt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date())
        val totalPages = renderInternal(
            input = input,
            generatedAt = generatedAt,
            pdfDocument = null,
            totalPages = 1
        ).coerceAtLeast(1)

        val document = PdfDocument()
        try {
            renderInternal(
                input = input,
                generatedAt = generatedAt,
                pdfDocument = document,
                totalPages = totalPages
            )
            document.writeTo(outputStream)
            outputStream.flush()
        } finally {
            document.close()
        }
    }

    private fun statusColor(ratio: Float, isOverBudget: Boolean): Int = when {
        isOverBudget -> colorCoral
        ratio >= 0.80f -> colorAmber
        else -> colorBlue
    }

    private fun statusBgColor(ratio: Float, isOverBudget: Boolean): Int = when {
        isOverBudget -> colorCoralBg
        ratio >= 0.80f -> colorAmberBg
        else -> colorBlueBg
    }

    private fun statusLabel(ratio: Float, isOverBudget: Boolean): String = when {
        isOverBudget -> "Over Budget"
        ratio >= 0.80f -> "Near Limit"
        else -> "On Track"
    }

    private fun renderInternal(
        input: BudgetPdfReportInput,
        generatedAt: String,
        pdfDocument: PdfDocument?,
        totalPages: Int
    ): Int {
        val summary = input.summary
        val sym = input.currencySymbol
        val maxY = PAGE_HEIGHT - MARGIN_BOTTOM

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.75f
            color = colorBorder
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkPrimary
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkSecondary
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val sectionTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkPrimary
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val kpiValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkPrimary
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headerCellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkSecondary
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cellPrimaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkPrimary
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cellBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkPrimary
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val cellSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 7.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        var pageNumber = 0
        var currentPage: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = MARGIN_TOP

        fun drawFooter(c: Canvas, pageNum: Int) {
            val footerLineY = PAGE_HEIGHT - 28f
            strokePaint.color = colorBorder
            strokePaint.strokeWidth = 0.6f
            c.drawLine(MARGIN_X, footerLineY, PAGE_WIDTH - MARGIN_X, footerLineY, strokePaint)
            c.drawText(
                "Money Ledger • Monthly Budget Report (${input.monthLabel})",
                MARGIN_X,
                footerLineY + 13f,
                footerPaint
            )
            val pageText = "Page $pageNum of $totalPages"
            val tw = footerPaint.measureText(pageText)
            c.drawText(
                pageText,
                PAGE_WIDTH - MARGIN_X - tw,
                footerLineY + 13f,
                footerPaint
            )
        }

        fun startPage(isContinuation: Boolean) {
            currentPage?.let { page ->
                canvas?.let { drawFooter(it, pageNumber) }
                pdfDocument?.finishPage(page)
            }
            pageNumber += 1
            if (pdfDocument != null) {
                val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                val page = pdfDocument.startPage(info)
                currentPage = page
                canvas = page.canvas.also { c ->
                    fillPaint.color = Color.WHITE
                    c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), fillPaint)
                }
            } else {
                currentPage = null
                canvas = null
            }
            y = MARGIN_TOP

            if (isContinuation) {
                canvas?.let { c ->
                    c.drawText(
                        "Monthly Budget Report — ${input.monthLabel} (cont.)",
                        MARGIN_X,
                        y + 10f,
                        sectionTitlePaint
                    )
                    strokePaint.color = colorBorder
                    strokePaint.strokeWidth = 0.8f
                    c.drawLine(MARGIN_X, y + 16f, PAGE_WIDTH - MARGIN_X, y + 16f, strokePaint)
                }
                y += 26f
            }
        }

        fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
            if (y + neededHeight > maxY) {
                startPage(isContinuation = true)
                onNewPage?.invoke()
            }
        }

        // --- Page 1 Header ---
        startPage(isContinuation = false)

        canvas?.let { c ->
            // Accent bar
            fillPaint.color = colorCoral
            c.drawRoundRect(RectF(MARGIN_X, y, MARGIN_X + 4f, y + 36f), 2f, 2f, fillPaint)

            c.drawText("Monthly Budget & Progress Report", MARGIN_X + 12f, y + 14f, titlePaint)
            c.drawText(
                "Period: ${input.monthLabel}   •   Currency: ${input.currencyCode} ($sym)   •   Generated: $generatedAt",
                MARGIN_X + 12f,
                y + 30f,
                subtitlePaint
            )

            strokePaint.color = colorBorder
            strokePaint.strokeWidth = 1f
            c.drawLine(MARGIN_X, y + 44f, PAGE_WIDTH - MARGIN_X, y + 44f, strokePaint)
        }
        y += 56f

        // --- Overall Executive Summary Card ---
        val summaryCardHeight = 128f
        ensureSpace(summaryCardHeight)
        canvas?.let { c ->
            val cardRect = RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + summaryCardHeight)
            fillPaint.color = colorCardBg
            c.drawRoundRect(cardRect, 8f, 8f, fillPaint)
            strokePaint.color = colorBorder
            strokePaint.strokeWidth = 0.8f
            c.drawRoundRect(cardRect, 8f, 8f, strokePaint)

            val padX = MARGIN_X + 14f
            c.drawText("Overall Budget Status (${input.monthLabel})", padX, y + 19f, sectionTitlePaint)

            // Status Badge (top-right of summary card)
            val overallStatusText = if (summary.totalBudgeted > 0.0) {
                "${statusLabel(summary.overallRatio, summary.isOverBudget)} • ${summary.overallPercentInt}%"
            } else {
                "No Limits Set"
            }
            val badgeInk = if (summary.totalBudgeted > 0.0) {
                statusColor(summary.overallRatio, summary.isOverBudget)
            } else {
                colorInkMuted
            }
            val badgeBg = if (summary.totalBudgeted > 0.0) {
                statusBgColor(summary.overallRatio, summary.isOverBudget)
            } else {
                colorTableHeaderBg
            }
            badgePaint.color = badgeInk
            val badgeTextWidth = badgePaint.measureText(overallStatusText)
            val badgeRect = RectF(
                MARGIN_X + CONTENT_WIDTH - 14f - badgeTextWidth - 16f,
                y + 7f,
                MARGIN_X + CONTENT_WIDTH - 14f,
                y + 24f
            )
            fillPaint.color = badgeBg
            c.drawRoundRect(badgeRect, 6f, 6f, fillPaint)
            c.drawText(overallStatusText, badgeRect.left + 8f, y + 18.5f, badgePaint)

            // Overall progress bar
            val barLeft = padX
            val barRight = MARGIN_X + CONTENT_WIDTH - 14f
            val barTop = y + 32f
            val barRect = RectF(barLeft, barTop, barRight, barTop + 8f)
            fillPaint.color = colorTrackBg
            c.drawRoundRect(barRect, 4f, 4f, fillPaint)
            if (summary.totalBudgeted > 0.0 && summary.overallRatio > 0f) {
                val fillW = (barRight - barLeft) * summary.overallRatio.coerceIn(0f, 1f)
                fillPaint.color = badgeInk
                c.drawRoundRect(RectF(barLeft, barTop, barLeft + fillW.coerceAtLeast(3f), barTop + 8f), 4f, 4f, fillPaint)
            }

            // 4 KPI columns across row 1
            val colW = (CONTENT_WIDTH - 28f) / 4f
            val row1Y = y + 58f

            c.drawText("Total Budgeted", padX, row1Y, labelPaint)
            kpiValuePaint.color = colorInkPrimary
            c.drawText(
                LedgerFormatters.formatWholeAmount(summary.totalBudgeted, sym),
                padX,
                row1Y + 15f,
                kpiValuePaint
            )

            c.drawText("Spent (Budgeted)", padX + colW, row1Y, labelPaint)
            kpiValuePaint.color = colorInkPrimary
            c.drawText(
                LedgerFormatters.formatWholeAmount(summary.totalSpentInBudgeted, sym),
                padX + colW,
                row1Y + 15f,
                kpiValuePaint
            )

            c.drawText(
                if (summary.isOverBudget) "Over Limit By" else "Remaining",
                padX + colW * 2f,
                row1Y,
                labelPaint
            )
            kpiValuePaint.color = if (summary.isOverBudget) colorCoral else colorGreen
            c.drawText(
                LedgerFormatters.formatWholeAmount(abs(summary.remaining), sym),
                padX + colW * 2f,
                row1Y + 15f,
                kpiValuePaint
            )

            c.drawText("Month Total Spend", padX + colW * 3f, row1Y, labelPaint)
            kpiValuePaint.color = colorInkPrimary
            c.drawText(
                LedgerFormatters.formatWholeAmount(summary.totalMonthExpense, sym),
                padX + colW * 3f,
                row1Y + 15f,
                kpiValuePaint
            )

            // Secondary summary footer line inside KPI card
            strokePaint.color = colorBorder
            strokePaint.strokeWidth = 0.6f
            c.drawLine(padX, y + 92f, MARGIN_X + CONTENT_WIDTH - 14f, y + 92f, strokePaint)

            val paceSummary = buildString {
                append("Active Limits: ${summary.budgetedItems.size}")
                append("   •   Over Limit: ${summary.overBudgetCount}")
                append("   •   Near Limit (≥80%): ${summary.nearLimitCount}")
                if (input.isCurrentMonth && !summary.isOverBudget && summary.totalBudgeted > 0.0) {
                    val safePerDay = summary.remaining.coerceAtLeast(0.0) / input.remainingDaysInMonth.coerceAtLeast(1)
                    append("   •   Safe / Day (${input.remainingDaysInMonth}d): ${LedgerFormatters.formatWholeAmount(safePerDay, sym)}")
                }
            }
            c.drawText(
                ellipsize(paceSummary, subtitlePaint, CONTENT_WIDTH - 28f),
                padX,
                y + 111f,
                subtitlePaint
            )
        }
        y += summaryCardHeight + 18f

        // --- Budgeted Categories & Ledgers Table ---
        val colNameX = MARGIN_X + 8f
        val colNameW = 152f
        val colLimitRight = MARGIN_X + 234f
        val colSpentRight = MARGIN_X + 306f
        val colBalRight = MARGIN_X + 382f
        val colBarLeft = MARGIN_X + 394f
        val colBarW = 54f
        val colStatusRight = MARGIN_X + CONTENT_WIDTH - 8f

        fun drawBudgetTableHeader() {
            canvas?.let { c ->
                fillPaint.color = colorTableHeaderBg
                c.drawRoundRect(
                    RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + 22f),
                    4f,
                    4f,
                    fillPaint
                )
                val baseY = y + 14f
                c.drawText("Category / Ledger", colNameX, baseY, headerCellPaint)
                drawRightText(c, "Limit", colLimitRight, baseY, headerCellPaint)
                drawRightText(c, "Spent", colSpentRight, baseY, headerCellPaint)
                drawRightText(c, "Remaining / Over", colBalRight, baseY, headerCellPaint)
                c.drawText("Progress", colBarLeft, baseY, headerCellPaint)
                drawRightText(c, "Status", colStatusRight, baseY, headerCellPaint)
            }
            y += 24f
        }

        ensureSpace(64f)
        canvas?.let { c ->
            c.drawText(
                "Category & Ledger Spending Progress (${summary.budgetedItems.size})",
                MARGIN_X,
                y + 10f,
                sectionTitlePaint
            )
        }
        y += 18f

        if (summary.budgetedItems.isEmpty()) {
            ensureSpace(46f)
            canvas?.let { c ->
                val box = RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + 38f)
                fillPaint.color = colorCardBg
                c.drawRoundRect(box, 6f, 6f, fillPaint)
                strokePaint.color = colorBorder
                c.drawRoundRect(box, 6f, 6f, strokePaint)
                c.drawText(
                    "No monthly spending limits configured for ${input.monthLabel}. Set limits per Expense Group or Ledger in the app.",
                    MARGIN_X + 12f,
                    y + 22f,
                    subtitlePaint
                )
            }
            y += 48f
        } else {
            drawBudgetTableHeader()

            summary.budgetedItems.forEachIndexed { idx, item ->
                val rowHeight = 32f
                ensureSpace(rowHeight) {
                    drawBudgetTableHeader()
                }
                canvas?.let { c ->
                    drawBudgetRow(
                        canvas = c,
                        item = item,
                        symbol = sym,
                        topY = y,
                        rowHeight = rowHeight,
                        striped = idx % 2 == 1,
                        colNameX = colNameX,
                        colNameW = colNameW,
                        colLimitRight = colLimitRight,
                        colSpentRight = colSpentRight,
                        colBalRight = colBalRight,
                        colBarLeft = colBarLeft,
                        colBarW = colBarW,
                        colStatusRight = colStatusRight,
                        fillPaint = fillPaint,
                        strokePaint = strokePaint,
                        cellPrimaryPaint = cellPrimaryPaint,
                        cellBodyPaint = cellBodyPaint,
                        cellSubPaint = cellSubPaint,
                        badgePaint = badgePaint
                    )
                }
                y += rowHeight
            }
        }

        // --- Unbudgeted Expense Categories (Reconciliation) ---
        val unbudgetedWithSpend = summary.unbudgetedItems.filter { !it.isGroupBudgeted && it.spent > 0.0 }
        if (unbudgetedWithSpend.isNotEmpty()) {
            y += 16f
            fun drawUnbudgetedHeader() {
                canvas?.let { c ->
                    fillPaint.color = colorTableHeaderBg
                    c.drawRoundRect(
                        RectF(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + 20f),
                        4f,
                        4f,
                        fillPaint
                    )
                    val baseY = y + 13f
                    c.drawText("Expense Group (No Limit Set)", MARGIN_X + 8f, baseY, headerCellPaint)
                    drawRightText(c, "Entries", MARGIN_X + 380f, baseY, headerCellPaint)
                    drawRightText(c, "Spent", MARGIN_X + CONTENT_WIDTH - 8f, baseY, headerCellPaint)
                }
                y += 22f
            }

            ensureSpace(58f)
            canvas?.let { c ->
                c.drawText(
                    "Unbudgeted Expense Categories (${unbudgetedWithSpend.size})",
                    MARGIN_X,
                    y + 10f,
                    sectionTitlePaint
                )
            }
            y += 18f
            drawUnbudgetedHeader()

            unbudgetedWithSpend.forEachIndexed { idx, unb ->
                val rowHeight = 22f
                ensureSpace(rowHeight) {
                    drawUnbudgetedHeader()
                }
                canvas?.let { c ->
                    if (idx % 2 == 1) {
                        fillPaint.color = colorStripeBg
                        c.drawRect(MARGIN_X, y, MARGIN_X + CONTENT_WIDTH, y + rowHeight, fillPaint)
                    }
                    val baseY = y + 14.5f
                    c.drawText(
                        ellipsize(unb.category.name, cellBodyPaint, 280f),
                        MARGIN_X + 8f,
                        baseY,
                        cellBodyPaint
                    )
                    drawRightText(c, unb.entryCount.toString(), MARGIN_X + 380f, baseY, cellBodyPaint)
                    cellBodyPaint.color = colorCoral
                    drawRightText(
                        c,
                        LedgerFormatters.formatWholeAmount(unb.spent, sym),
                        MARGIN_X + CONTENT_WIDTH - 8f,
                        baseY,
                        cellBodyPaint
                    )
                    cellBodyPaint.color = colorInkPrimary

                    strokePaint.color = colorBorder
                    strokePaint.strokeWidth = 0.5f
                    c.drawLine(MARGIN_X, y + rowHeight, MARGIN_X + CONTENT_WIDTH, y + rowHeight, strokePaint)
                }
                y += rowHeight
            }
        }

        // Finish final page
        currentPage?.let { page ->
            canvas?.let { drawFooter(it, pageNumber) }
            pdfDocument?.finishPage(page)
        }

        return pageNumber
    }

    private fun drawBudgetRow(
        canvas: Canvas,
        item: CategoryBudgetProgress,
        symbol: String,
        topY: Float,
        rowHeight: Float,
        striped: Boolean,
        colNameX: Float,
        colNameW: Float,
        colLimitRight: Float,
        colSpentRight: Float,
        colBalRight: Float,
        colBarLeft: Float,
        colBarW: Float,
        colStatusRight: Float,
        fillPaint: Paint,
        strokePaint: Paint,
        cellPrimaryPaint: TextPaint,
        cellBodyPaint: TextPaint,
        cellSubPaint: TextPaint,
        badgePaint: TextPaint
    ) {
        if (striped) {
            fillPaint.color = colorStripeBg
            canvas.drawRect(MARGIN_X, topY, MARGIN_X + CONTENT_WIDTH, topY + rowHeight, fillPaint)
        }

        val primaryText = ellipsize(item.displayTitle, cellPrimaryPaint, colNameW)
        val subText = if (item.isLedgerLevel) {
            "Ledger • ${item.category.name} (${item.transactions.size})"
        } else {
            "Expense Group (${item.transactions.size} ${if (item.transactions.size == 1) "entry" else "entries"})"
        }
        canvas.drawText(primaryText, colNameX, topY + 13f, cellPrimaryPaint)
        canvas.drawText(ellipsize(subText, cellSubPaint, colNameW), colNameX, topY + 24f, cellSubPaint)

        val midY = topY + 18.5f
        cellBodyPaint.color = colorInkSecondary
        drawRightText(
            canvas,
            LedgerFormatters.formatWholeAmount(item.budget.monthlyLimit, symbol),
            colLimitRight,
            midY,
            cellBodyPaint
        )
        cellBodyPaint.color = colorInkPrimary
        drawRightText(
            canvas,
            LedgerFormatters.formatWholeAmount(item.spent, symbol),
            colSpentRight,
            midY,
            cellBodyPaint
        )

        val balText = if (item.isOverBudget) {
            "-${LedgerFormatters.formatWholeAmount(-item.remaining, symbol)}"
        } else {
            LedgerFormatters.formatWholeAmount(item.remaining, symbol)
        }
        cellBodyPaint.color = if (item.isOverBudget) colorCoral else colorGreen
        drawRightText(canvas, balText, colBalRight, midY, cellBodyPaint)
        cellBodyPaint.color = colorInkPrimary

        // Drawn progress bar + percentage
        val barColor = statusColor(item.ratio, item.isOverBudget)
        val barTop = topY + 10f
        fillPaint.color = colorTrackBg
        canvas.drawRoundRect(RectF(colBarLeft, barTop, colBarLeft + colBarW, barTop + 5f), 2.5f, 2.5f, fillPaint)
        if (item.ratio > 0f) {
            val fillW = (colBarW * item.ratio.coerceIn(0f, 1f)).coerceAtLeast(2.5f)
            fillPaint.color = barColor
            canvas.drawRoundRect(RectF(colBarLeft, barTop, colBarLeft + fillW, barTop + 5f), 2.5f, 2.5f, fillPaint)
        }
        cellSubPaint.color = barColor
        canvas.drawText("${item.percentInt}%", colBarLeft, topY + 25f, cellSubPaint)
        cellSubPaint.color = colorInkMuted

        // Status pill
        val statusText = statusLabel(item.ratio, item.isOverBudget)
        badgePaint.color = barColor
        val stW = badgePaint.measureText(statusText)
        val pillLeft = colStatusRight - stW - 10f
        fillPaint.color = statusBgColor(item.ratio, item.isOverBudget)
        canvas.drawRoundRect(RectF(pillLeft, topY + 9f, colStatusRight, topY + 23f), 4f, 4f, fillPaint)
        canvas.drawText(statusText, pillLeft + 5f, topY + 18.5f, badgePaint)

        strokePaint.color = colorBorder
        strokePaint.strokeWidth = 0.5f
        canvas.drawLine(MARGIN_X, topY + rowHeight, MARGIN_X + CONTENT_WIDTH, topY + rowHeight, strokePaint)
    }

    private fun drawRightText(canvas: Canvas, text: String, rightX: Float, y: Float, paint: TextPaint) {
        val w = paint.measureText(text)
        canvas.drawText(text, rightX - w, y, paint)
    }

    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String {
        return TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()
    }
}
