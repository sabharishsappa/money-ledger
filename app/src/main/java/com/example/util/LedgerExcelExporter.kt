package com.example.util

import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.viewmodel.LedgerDataBundle
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

data class TransactionExportRow(
    val dateOfTransaction: String,
    val txType: TransactionType = TransactionType.EXPENSE,
    val fromAccount: String,
    val fromTag: String = "",
    val toAccount: String,
    val toTag: String = "",
    val note: String,
    val note2: String = "",
    val description: String = "",
    val amount: Double,
    val feeAmount: Double = 0.0,
    val repeat: String = "",
    val favorite: Boolean = false
)

object LedgerExcelExporter {

    const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    val EXPORT_HEADERS = listOf(
        "Date of Transaction",
        "Type",
        "From Account",
        "From Tag",
        "To Account",
        "To Tag",
        "Note 1",
        "Note 2",
        "Description",
        "Amount",
        "Fee",
        "Repeat",
        "Favorite"
    )

    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "MoneyLedger_$stamp.xlsx"
    }

    /**
     * Converts every ledger transaction into single-row accounting format covering all transaction fields:
     * Columns (A-M):
     * Date of Transaction | Type | From Account | From Tag | To Account | To Tag |
     * Note 1 | Note 2 | Description | Amount | Fee | Repeat | Favorite
     *
     * Rules:
     * - Expense:  From Account = Payment Account (From Tag = Account Tag), To Account = Expense Ledger (To Tag = Expense Tag)
     * - Income:   From Account = Income Ledger (From Tag = Income Tag),    To Account = Receiving Account (To Tag = Account Tag)
     * - Transfer: From Account = Source Account (From Tag = Source Tag),   To Account = Destination Account (To Tag = Dest Tag)
     *
     * Income / Expense ledgers are written by ledger name only (e.g. "Salary (A)", not "Salary Income / Salary (A)").
     * When no ledger was picked, the sub group name is used as the ledger name.
     */
    fun buildExportRows(bundle: LedgerDataBundle): List<TransactionExportRow> {
        val ledgerOwners = buildLedgerOwners(bundle)
        val sortedTx = bundle.transactions.sortedWith(
            compareBy<LedgerTransaction> { it.epochDay }.thenBy { it.timestampMillis }
        )

        val rows = ArrayList<TransactionExportRow>(sortedTx.size)
        sortedTx.forEach { tx ->
            val dateStr = formatExportDate(tx.epochDay)
            val noteStr = tx.note.trim()
            val note2Str = tx.note2.trim()
            val accountTagStr = tx.effectiveTagging().orEmpty()
            val secondaryTagStr = tx.effectiveToTagging().orEmpty()
            val descStr = tx.description.orEmpty().trim()
            val amt = tx.amount
            val fee = if (tx.txType() == TransactionType.TRANSFER) abs(tx.feeAmount) else 0.0
            val repeatStr = if (RepeatFrequency.safeValueOf(tx.repeatFrequency) == RepeatFrequency.NONE) "" else tx.repeatLabel()
            val fav = tx.favorite

            fun categoryLabel(fallback: String): String {
                val cat = bundle.categoryById(tx.categoryId)
                val catName = cat?.name?.trim()?.takeIf { it.isNotBlank() } ?: fallback
                val sub = tx.subcategory?.trim().orEmpty()
                return ledgerExportLabel(cat?.id, catName, sub.takeIf { bundle.settings.subcategoryEnabled }, cat?.type, ledgerOwners)
            }

            when (tx.txType()) {
                TransactionType.EXPENSE -> {
                    val expenseLedger = categoryLabel("Expense")
                    val accountName = bundle.accountName(tx.accountId)
                    rows.add(
                        TransactionExportRow(
                            dateOfTransaction = dateStr,
                            txType = TransactionType.EXPENSE,
                            fromAccount = accountName,
                            fromTag = accountTagStr,
                            toAccount = expenseLedger,
                            toTag = secondaryTagStr,
                            note = noteStr,
                            note2 = note2Str,
                            description = descStr,
                            amount = amt,
                            feeAmount = 0.0,
                            repeat = repeatStr,
                            favorite = fav
                        )
                    )
                }

                TransactionType.INCOME -> {
                    val accountName = bundle.accountName(tx.accountId)
                    val incomeLedger = categoryLabel("Income")
                    rows.add(
                        TransactionExportRow(
                            dateOfTransaction = dateStr,
                            txType = TransactionType.INCOME,
                            fromAccount = incomeLedger,
                            fromTag = secondaryTagStr,
                            toAccount = accountName,
                            toTag = accountTagStr,
                            note = noteStr,
                            note2 = note2Str,
                            description = descStr,
                            amount = amt,
                            feeAmount = 0.0,
                            repeat = repeatStr,
                            favorite = fav
                        )
                    )
                }

                TransactionType.TRANSFER -> {
                    val fromAccount = bundle.accountName(tx.accountId)
                    val toAccount = tx.toAccountId?.let { bundle.accountName(it) } ?: "To Account"
                    rows.add(
                        TransactionExportRow(
                            dateOfTransaction = dateStr,
                            txType = TransactionType.TRANSFER,
                            fromAccount = fromAccount,
                            fromTag = accountTagStr,
                            toAccount = toAccount,
                            toTag = secondaryTagStr,
                            note = noteStr,
                            note2 = note2Str,
                            description = descStr,
                            amount = amt,
                            feeAmount = fee,
                            repeat = repeatStr,
                            favorite = fav
                        )
                    )
                }
            }
        }
        return rows
    }

    /**
     * Maps (type, lower-case name) to the ids of the sub groups that own a ledger or sub group by that name.
     * Used to spot names that would be ambiguous on re-import.
     */
    internal fun buildLedgerOwners(bundle: LedgerDataBundle): Map<Pair<String, String>, Set<String>> {
        val owners = HashMap<Pair<String, String>, MutableSet<String>>()
        bundle.categories.forEach { cat ->
            val type = cat.categoryType().name
            val names = buildList {
                cat.name.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                cat.subcategories.forEach { sub -> sub.trim().takeIf { it.isNotEmpty() }?.let { add(it) } }
            }
            names.forEach { n -> owners.getOrPut(type to n.lowercase(Locale.US)) { HashSet() }.add(cat.id) }
        }
        return owners
    }

    /**
     * Ledger-only label for the From/To Account column. Falls back to "Sub Group / Ledger" only when the ledger
     * name alone would not lead a re-import back to this sub group: the same name exists under another sub group
     * of that type, or the ledger is no longer in this sub group's list.
     */
    internal fun ledgerExportLabel(
        subGroupId: String?,
        subGroupName: String,
        ledger: String?,
        type: String?,
        ledgerOwners: Map<Pair<String, String>, Set<String>>
    ): String {
        val cleanLedger = ledger?.trim().orEmpty()
        if (cleanLedger.isEmpty() || cleanLedger.equals(subGroupName, ignoreCase = true)) return subGroupName
        val key = CategoryType.safeValueOf(type ?: "").name to cleanLedger.lowercase(Locale.US)
        val ambiguous = subGroupId != null && ledgerOwners[key] != setOf(subGroupId)
        return if (ambiguous) "$subGroupName / $cleanLedger" else cleanLedger
    }

    fun buildCsv(bundle: LedgerDataBundle): String {
        val rows = buildExportRows(bundle)
        val sb = StringBuilder()
        sb.appendLine(EXPORT_HEADERS.joinToString(","))
        fun esc(s: String) = "\"${s.replace("\"", "\"\"")}\""
        rows.forEach { row ->
            sb.appendLine(
                listOf(
                    esc(row.dateOfTransaction),
                    esc(formatTypeLabel(row.txType)),
                    esc(row.fromAccount),
                    esc(row.fromTag),
                    esc(row.toAccount),
                    esc(row.toTag),
                    esc(row.note),
                    esc(row.note2),
                    esc(row.description),
                    formatPlainNumeric(row.amount),
                    if (row.feeAmount > 0.0) formatPlainNumeric(row.feeAmount) else "",
                    esc(row.repeat),
                    if (row.favorite) "Yes" else ""
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun templateFileName(): String = "MoneyLedger_Import_Template.xlsx"

    fun generateXlsxBytes(bundle: LedgerDataBundle): ByteArray {
        val baos = ByteArrayOutputStream()
        writeXlsx(bundle, baos)
        return baos.toByteArray()
    }

    fun writeXlsx(bundle: LedgerDataBundle, outputStream: OutputStream) {
        writeXlsxRows(buildExportRows(bundle), outputStream, includeFieldGuide = false)
    }

    fun writeBlankTemplateXlsx(outputStream: OutputStream) {
        writeXlsxRows(emptyList(), outputStream, includeFieldGuide = true)
    }

    private fun writeXlsxRows(
        rows: List<TransactionExportRow>,
        outputStream: OutputStream,
        includeFieldGuide: Boolean
    ) {
        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(
                zip,
                "[Content_Types].xml",
                if (includeFieldGuide) CONTENT_TYPES_TWO_SHEETS_XML else CONTENT_TYPES_XML
            )
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(
                zip,
                "xl/workbook.xml",
                if (includeFieldGuide) WORKBOOK_TWO_SHEETS_XML else WORKBOOK_XML
            )
            writeZipEntry(
                zip,
                "xl/_rels/workbook.xml.rels",
                if (includeFieldGuide) WORKBOOK_RELS_TWO_SHEETS_XML else WORKBOOK_RELS_XML
            )
            writeZipEntry(zip, "xl/styles.xml", STYLES_XML)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(rows))
            if (includeFieldGuide) {
                writeZipEntry(zip, "xl/worksheets/sheet2.xml", buildFieldGuideSheetXml())
            }
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun formatTypeLabel(type: TransactionType): String = when (type) {
        TransactionType.EXPENSE -> "Expense"
        TransactionType.INCOME -> "Income"
        TransactionType.TRANSFER -> "Transfer"
    }

    private fun formatExportDate(epochDay: Long): String {
        val cal = LedgerFormatters.epochDayToCalendar(epochDay)
        return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(cal.time)
    }

    private fun formatPlainNumeric(value: Double): String {
        return if (value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    private fun buildWorksheetXml(rows: List<TransactionExportRow>): String {
        val totalRows = rows.size + 1
        val sb = StringBuilder(rows.size * 380 + 1400)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<dimension ref="A1:M$totalRows"/>""")
        sb.append(
            """<sheetViews><sheetView tabSelected="1" workbookViewId="0">""" +
                """<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""" +
                """</sheetView></sheetViews>"""
        )
        sb.append("""<sheetFormatPr defaultRowHeight="20"/>""")
        sb.append(
            """<cols>""" +
                """<col min="1" max="1" width="20" customWidth="1"/>""" + // Date of Transaction
                """<col min="2" max="2" width="13" customWidth="1"/>""" + // Type
                """<col min="3" max="3" width="26" customWidth="1"/>""" + // From Account
                """<col min="4" max="4" width="12" customWidth="1"/>""" + // From Tag
                """<col min="5" max="5" width="26" customWidth="1"/>""" + // To Account
                """<col min="6" max="6" width="12" customWidth="1"/>""" + // To Tag
                """<col min="7" max="7" width="26" customWidth="1"/>""" + // Note 1
                """<col min="8" max="8" width="24" customWidth="1"/>""" + // Note 2
                """<col min="9" max="9" width="30" customWidth="1"/>""" + // Description
                """<col min="10" max="10" width="16" customWidth="1"/>""" + // Amount
                """<col min="11" max="11" width="12" customWidth="1"/>""" + // Fee
                """<col min="12" max="12" width="22" customWidth="1"/>""" + // Repeat
                """<col min="13" max="13" width="12" customWidth="1"/>""" + // Favorite
                """</cols>"""
        )
        sb.append("""<sheetData>""")

        // Row 1: Header
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        val cols = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M")
        EXPORT_HEADERS.forEachIndexed { idx, title ->
            appendInlineStrCell(sb, "${cols[idx]}1", 1, title)
        }
        sb.append("""</row>""")

        // Data rows
        rows.forEachIndexed { index, row ->
            val r = index + 2
            val amountStyle = when (row.txType) {
                TransactionType.INCOME -> 2
                TransactionType.EXPENSE -> 3
                TransactionType.TRANSFER -> 4
            }
            sb.append("""<row r="$r">""")
            appendInlineStrCell(sb, "A$r", 0, row.dateOfTransaction)
            appendInlineStrCell(sb, "B$r", 0, formatTypeLabel(row.txType))
            appendInlineStrCell(sb, "C$r", 0, row.fromAccount)
            appendInlineStrCell(sb, "D$r", 0, row.fromTag)
            appendInlineStrCell(sb, "E$r", 0, row.toAccount)
            appendInlineStrCell(sb, "F$r", 0, row.toTag)
            appendInlineStrCell(sb, "G$r", 0, row.note)
            appendInlineStrCell(sb, "H$r", 0, row.note2)
            appendInlineStrCell(sb, "I$r", 0, row.description)
            sb.append("""<c r="J$r" s="$amountStyle"><v>${formatPlainNumeric(row.amount)}</v></c>""")
            if (row.feeAmount > 0.0) {
                sb.append("""<c r="K$r" s="4"><v>${formatPlainNumeric(row.feeAmount)}</v></c>""")
            } else {
                appendInlineStrCell(sb, "K$r", 0, "")
            }
            appendInlineStrCell(sb, "L$r", 0, row.repeat)
            appendInlineStrCell(sb, "M$r", 0, if (row.favorite) "Yes" else "")
            sb.append("""</row>""")
        }

        sb.append("""</sheetData>""")
        sb.append("""<autoFilter ref="A1:M$totalRows"/>""")
        sb.append("""</worksheet>""")
        return sb.toString()
    }

    private fun buildFieldGuideSheetXml(): String {
        val guideRows = listOf(
            Triple("Date of Transaction", "Required", "dd/MM/yyyy or yyyy-MM-dd (e.g. 28/11/2026)"),
            Triple("Type", "Optional", "Expense, Income, or Transfer (auto-detected if left blank)"),
            Triple("From Account", "Required", "Credit side: Payment Account (Expense), Income Ledger name (Income), or Source Account (Transfer)"),
            Triple("From Tag", "Optional", "Tag for From Account (e.g. HM, OF, PR, TR, IN)"),
            Triple("To Account", "Required", "Debit side: Expense Ledger name (Expense), Receiving Account (Income), or Destination Account (Transfer)"),
            Triple("To Tag", "Optional", "Tag for To Account / Expense or Income Type (e.g. HM, OF, PR)"),
            Triple("Note 1", "Optional", "Primary short note shown in transaction lists and reports"),
            Triple("Note 2", "Optional", "Secondary note (e.g. vendor, merchant, invoice number)"),
            Triple("Description", "Optional", "Detailed remarks or memo"),
            Triple("Amount", "Required", "Transaction amount (e.g. 2450). A minus is allowed, for example -200 for a refund"),
            Triple("Fee", "Optional", "Transfer fee amount if applicable (e.g. 15)"),
            Triple("Repeat", "Optional", "Daily, Weekdays, Weekly, Every 2 Weeks, Monthly, End of Month, Specific Date: 5, Quarterly, Half-Yearly, Yearly, or Every 3 Months / 10 Days"),
            Triple("Favorite", "Optional", "Yes to mark as favorite/starred, or leave blank")
        )
        val totalRows = guideRows.size + 1
        val sb = StringBuilder(2400)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<dimension ref="A1:C$totalRows"/>""")
        sb.append(
            """<sheetViews><sheetView workbookViewId="0">""" +
                """<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""" +
                """</sheetView></sheetViews>"""
        )
        sb.append("""<sheetFormatPr defaultRowHeight="20"/>""")
        sb.append(
            """<cols>""" +
                """<col min="1" max="1" width="22" customWidth="1"/>""" +
                """<col min="2" max="2" width="12" customWidth="1"/>""" +
                """<col min="3" max="3" width="76" customWidth="1"/>""" +
                """</cols>"""
        )
        sb.append("""<sheetData>""")
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        appendInlineStrCell(sb, "A1", 1, "Column")
        appendInlineStrCell(sb, "B1", 1, "Status")
        appendInlineStrCell(sb, "C1", 1, "Format & Examples")
        sb.append("""</row>""")
        guideRows.forEachIndexed { idx, (colName, req, desc) ->
            val r = idx + 2
            sb.append("""<row r="$r">""")
            appendInlineStrCell(sb, "A$r", 0, colName)
            appendInlineStrCell(sb, "B$r", 0, req)
            appendInlineStrCell(sb, "C$r", 0, desc)
            sb.append("""</row>""")
        }
        sb.append("""</sheetData>""")
        sb.append("""</worksheet>""")
        return sb.toString()
    }

    private fun appendInlineStrCell(sb: StringBuilder, ref: String, styleIndex: Int, value: String) {
        sb.append("""<c r="$ref" s="$styleIndex" t="inlineStr"><is><t xml:space="preserve">""")
        sb.append(escapeXml(value))
        sb.append("""</t></is></c>""")
    }

    private fun escapeXml(input: String): String {
        val out = StringBuilder(input.length + 8)
        for (ch in input) {
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                '\t', '\n', '\r' -> out.append(ch)
                else -> if (ch.code >= 0x20) out.append(ch)
            }
        }
        return out.toString()
    }

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            """</Types>"""

    private const val CONTENT_TYPES_TWO_SHEETS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" +
            """<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            """</Types>"""

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private const val WORKBOOK_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets><sheet name="Ledger Transactions" sheetId="1" r:id="rId1"/></sheets>""" +
            """</workbook>"""

    private const val WORKBOOK_TWO_SHEETS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets>""" +
            """<sheet name="Ledger Transactions" sheetId="1" r:id="rId1"/>""" +
            """<sheet name="Field Guide" sheetId="2" r:id="rId2"/>""" +
            """</sheets>""" +
            """</workbook>"""

    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """</Relationships>"""

    private const val WORKBOOK_RELS_TWO_SHEETS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="1">""" +
            """<numFmt numFmtId="164" formatCode="#,##0.00;-#,##0.00;0.00"/>""" +
            """</numFmts>""" +
            """<fonts count="4">""" +
            """<font><sz val="11"/><color rgb="FF111827"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
            """<font><sz val="11"/><color rgb="FF1D4ED8"/><name val="Calibri"/></font>""" +
            """<font><sz val="11"/><color rgb="FFB91C1C"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="3">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1F2937"/><bgColor indexed="64"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="2">""" +
            """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border><left/><right/><top/><bottom style="thin"><color rgb="FFE5E7EB"/></bottom><diagonal/></border>""" +
            """</borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="5">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"><alignment vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="2" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="3" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """</cellXfs>""" +
            """</styleSheet>"""
}
