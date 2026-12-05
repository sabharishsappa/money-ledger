package com.example.util

import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.viewmodel.LedgerDataBundle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/**
 * One-file backup in Excel format ("mass export / import").
 *
 * The workbook has two sheets:
 *  1. "Entries"  – every transaction (same columns as the old transactions export)
 *  2. "Accounts" – the whole 4-level chart in one sheet, for every category:
 *       Category (Assets / Liabilities / Expenses / Income) → Main Group → Sub Group → Ledger,
 *       plus Opening Balance and Include in Net Worth for Assets / Liabilities ledgers.
 *
 * Older 3-sheet files ("Transactions", "Ledgers", "Income & Expense") can still be imported.
 */
object LedgerWorkbookUtil {

    const val SHEET_ENTRIES = "Entries"
    const val SHEET_ACCOUNTS = "Accounts"

    val ACCOUNTS_HEADERS = listOf("Category", "Main Group", "Sub Group", "Ledger", "Opening Balance", "Include in Net Worth")

    /** Level 1 of the hierarchy, as written in the Category column of the Accounts sheet. */
    enum class LedgerCategory(val label: String) {
        ASSETS("Assets"), LIABILITIES("Liabilities"), EXPENSES("Expenses"), INCOME("Income");

        val isAccount: Boolean get() = this == ASSETS || this == LIABILITIES

        companion object {
            fun parse(raw: String): LedgerCategory? = when (raw.trim().lowercase(Locale.US).replace(Regex("[^a-z]"), "")) {
                "asset", "assets" -> ASSETS
                "liability", "liabilities" -> LIABILITIES
                "expense", "expenses" -> EXPENSES
                "income", "incomes" -> INCOME
                else -> null
            }
        }
    }

    /** One row of the Accounts sheet. [ledger] is blank for a sub group that has no ledgers yet. */
    data class AccountsSheetRow(
        val category: LedgerCategory,
        val mainGroup: String,
        val subGroup: String,
        val ledger: String,
        val openingBalance: Double,
        val includeInNetWorth: Boolean
    )

    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "MoneyLedger_Full_Export_$stamp.xlsx"
    }

    private data class Cell(val text: String, val number: Double? = null)

    private data class Sheet(val name: String, val headers: List<String>, val widths: List<Int>, val rows: List<List<Cell>>)

    fun writeWorkbook(bundle: LedgerDataBundle, outputStream: OutputStream) {
        val sheets = listOf(entriesSheet(bundle), accountsSheet(bundle))
        ZipOutputStream(outputStream).use { zip ->
            zip.entry("[Content_Types].xml", contentTypes(sheets.size))
            zip.entry("_rels/.rels", ROOT_RELS)
            zip.entry("xl/workbook.xml", workbookXml(sheets.map { it.name }))
            zip.entry("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            zip.entry("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, sheet -> zip.entry("xl/worksheets/sheet${i + 1}.xml", sheetXml(sheet, i == 0)) }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Sheets
    // ---------------------------------------------------------------------------------------------

    private fun entriesSheet(bundle: LedgerDataBundle): Sheet {
        val rows = LedgerExcelExporter.buildExportRows(bundle).map { r ->
            listOf(
                Cell(r.dateOfTransaction),
                Cell(
                    when (r.txType) {
                        TransactionType.EXPENSE -> "Expense"
                        TransactionType.INCOME -> "Income"
                        TransactionType.TRANSFER -> "Transfer"
                    }
                ),
                Cell(r.fromAccount),
                Cell(r.fromTag),
                Cell(r.toAccount),
                Cell(r.toTag),
                Cell(r.note),
                Cell(r.note2),
                Cell(r.description),
                Cell(plain(r.amount), r.amount),
                if (r.feeAmount > 0.0) Cell(plain(r.feeAmount), r.feeAmount) else Cell(""),
                Cell(r.repeat),
                Cell(if (r.favorite) "Yes" else "")
            )
        }
        return Sheet(
            name = SHEET_ENTRIES,
            headers = LedgerExcelExporter.EXPORT_HEADERS,
            widths = listOf(18, 11, 26, 12, 26, 12, 26, 22, 28, 14, 10, 18, 10),
            rows = rows
        )
    }

    private fun accountsSheet(bundle: LedgerDataBundle): Sheet {
        val rows = mutableListOf<List<Cell>>()
        val accountsByGroup = bundle.activeAccounts.groupBy { it.groupId }
        val mainGroupOrder = bundle.effectiveMainGroups.associate { it.id to it.sortOrder }
        // Assets first, then Liabilities; inside each: main group → sub group → ledger, in app order.
        val groups = bundle.activeGroups.sortedWith(
            compareBy(
                { if (it.nature() == com.example.data.AccountNature.LIABILITY) 1 else 0 },
                { mainGroupOrder[it.resolvedMainGroupId()] ?: Long.MAX_VALUE },
                { it.sortOrder },
                { it.name.lowercase(Locale.US) }
            )
        )
        groups.forEach { grp ->
            val categoryLabel = if (grp.nature() == com.example.data.AccountNature.LIABILITY) {
                LedgerCategory.LIABILITIES.label
            } else LedgerCategory.ASSETS.label
            val mainName = bundle.mainGroupNameFor(grp)
            val ledgers = accountsByGroup[grp.id].orEmpty().sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase(Locale.US) }))
            if (ledgers.isEmpty()) {
                rows += listOf(Cell(categoryLabel), Cell(mainName), Cell(grp.name), Cell(""), Cell(""), Cell(""))
            } else {
                ledgers.forEach { acc ->
                    rows += listOf(
                        Cell(categoryLabel),
                        Cell(mainName),
                        Cell(grp.name),
                        Cell(acc.name),
                        Cell(plain(acc.initialBalance), acc.initialBalance),
                        Cell(if (acc.includeInNetWorth) "Yes" else "No")
                    )
                }
            }
        }
        listOf(CategoryType.EXPENSE to LedgerCategory.EXPENSES.label, CategoryType.INCOME to LedgerCategory.INCOME.label).forEach { (type, label) ->
            bundle.categories
                .filter { it.categoryType() == type }
                .sortedWith(compareBy({ it.mainGroupName().lowercase(Locale.US) }, { it.sortOrder }))
                .forEach { cat ->
                    if (cat.subcategories.isEmpty()) {
                        rows += listOf(Cell(label), Cell(cat.mainGroupName()), Cell(cat.name), Cell(""), Cell(""), Cell(""))
                    } else {
                        cat.subcategories.forEach { sub ->
                            rows += listOf(Cell(label), Cell(cat.mainGroupName()), Cell(cat.name), Cell(sub), Cell(""), Cell(""))
                        }
                    }
                }
        }
        return Sheet(
            name = SHEET_ACCOUNTS,
            headers = ACCOUNTS_HEADERS,
            widths = listOf(14, 22, 26, 30, 16, 20),
            rows = rows
        )
    }

    /**
     * Reads an Accounts sheet (as a single-sheet .xlsx or CSV). Rows with an unknown Category or no
     * Sub Group are skipped and counted in the second value.
     */
    fun parseAccountsSheet(bytes: ByteArray): Pair<List<AccountsSheetRow>, Int> {
        val grid = LedgerExcelImporter.readSpreadsheetGrid(bytes)
        if (grid.isEmpty()) return emptyList<AccountsSheetRow>() to 0
        val headerRowIdx = grid.indexOfFirst { (_, cells) ->
            cells.values.any { normHeader(it) == "category" || normHeader(it) == "type" } &&
                cells.values.any { normHeader(it) == "subgroup" }
        }
        if (headerRowIdx < 0) error("The Accounts sheet needs the columns: ${ACCOUNTS_HEADERS.joinToString()}")
        val header = grid[headerRowIdx].second
        fun col(vararg names: String): Int? = header.entries.firstOrNull { (_, v) -> normHeader(v) in names }?.key
        val cCategory = col("category", "type") ?: error("Missing the Category column in the Accounts sheet.")
        val cMain = col("maingroup")
        val cSub = col("subgroup") ?: error("Missing the Sub Group column in the Accounts sheet.")
        val cLedger = col("ledger", "ledgername")
        val cOpening = col("openingbalance", "opening")
        val cNetWorth = col("includeinnetworth", "networth")

        val rows = mutableListOf<AccountsSheetRow>()
        var skipped = 0
        grid.drop(headerRowIdx + 1).forEach { (_, cells) ->
            fun cell(c: Int?): String = c?.let { cells[it] }?.trim().orEmpty()
            if (cells.values.all { it.isBlank() }) return@forEach
            val category = LedgerCategory.parse(cell(cCategory))
            val sub = cell(cSub).take(60)
            if (category == null || sub.isEmpty()) {
                skipped++
                return@forEach
            }
            val opening = cell(cOpening).replace(",", "").replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull() ?: 0.0
            val netWorthRaw = cell(cNetWorth).lowercase(Locale.US)
            rows += AccountsSheetRow(
                category = category,
                mainGroup = cell(cMain).take(60),
                subGroup = sub,
                ledger = cell(cLedger).take(60),
                openingBalance = if (category.isAccount) opening else 0.0,
                includeInNetWorth = netWorthRaw !in setOf("no", "n", "false", "0")
            )
        }
        return rows to skipped
    }

    private fun normHeader(v: String): String = v.trim().lowercase(Locale.US).replace(Regex("[^a-z]"), "")

    private fun plain(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

    // ---------------------------------------------------------------------------------------------
    // Import: split a multi-sheet workbook into single-sheet files the existing parsers understand
    // ---------------------------------------------------------------------------------------------

    data class SplitWorkbook(
        val transactions: ByteArray?,
        val accounts: ByteArray?,
        /** Older 3-sheet exports only. */
        val ledgers: ByteArray? = null,
        /** Older 3-sheet exports only. */
        val incomeExpense: ByteArray? = null
    ) {
        val isEmpty: Boolean get() = transactions == null && accounts == null && ledgers == null && incomeExpense == null
    }

    /**
     * Finds the Entries and Accounts sheets (or the older Transactions, Ledgers and Income & Expense sheets) by name and returns each one as its
     * own .xlsx (the chosen sheet becomes the first sheet; shared strings are kept).
     */
    fun splitWorkbook(bytes: ByteArray): SplitWorkbook {
        require(bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            "Please choose the Excel (.xlsx) file made by Mass Export."
        }
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                if (!e.isDirectory) entries[e.name.replace('\\', '/').trimStart('/')] = zis.readBytes()
                zis.closeEntry()
            }
        }
        val lowerKeyed = entries.keys.associateBy { it.lowercase(Locale.US) }
        fun entry(path: String): ByteArray? = lowerKeyed[path.lowercase(Locale.US)]?.let { entries[it] }

        val workbook = entry("xl/workbook.xml")?.toString(Charsets.UTF_8) ?: error("Not a valid Excel workbook.")
        val rels = entry("xl/_rels/workbook.xml.rels")?.toString(Charsets.UTF_8).orEmpty()

        val relTargets = Regex("<Relationship\\b[^>]*>").findAll(rels).mapNotNull { m ->
            val tag = m.value
            val id = Regex("Id=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@mapNotNull null
            val target = Regex("Target=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@mapNotNull null
            id to target
        }.toMap()

        val sheetPathByName = Regex("<sheet\\b[^>]*/?>").findAll(workbook).mapNotNull { m ->
            val tag = m.value
            val name = Regex("name=\"([^\"]+)\"").find(tag)?.groupValues?.get(1) ?: return@mapNotNull null
            val rid = Regex("r:id=\"([^\"]+)\"").find(tag)?.groupValues?.get(1)
                ?: Regex("\\bid=\"([^\"]+)\"").find(tag)?.groupValues?.get(1)
                ?: return@mapNotNull null
            val target = relTargets[rid] ?: return@mapNotNull null
            val path = when {
                target.startsWith("/") -> target.trimStart('/')
                target.startsWith("xl/") -> target
                else -> "xl/" + target
            }
            unescape(name).trim().lowercase(Locale.US) to path
        }.toMap()

        fun pick(vararg names: String): ByteArray? {
            val path = names.firstNotNullOfOrNull { sheetPathByName[it] } ?: return null
            val sheetBytes = entry(path) ?: return null
            return singleSheetCopy(entries, lowerKeyed, sheetBytes)
        }

        return SplitWorkbook(
            transactions = pick("entries", "entry", "transactions", "transaction"),
            accounts = pick("accounts", "account"),
            ledgers = pick("ledgers", "ledger"),
            incomeExpense = pick("income & expense", "income & expenses", "income and expense", "income/expense", "categories")
        )
    }

    private fun singleSheetCopy(
        entries: Map<String, ByteArray>,
        lowerKeyed: Map<String, String>,
        sheetBytes: ByteArray
    ): ByteArray {
        val target = lowerKeyed["xl/worksheets/sheet1.xml"] ?: "xl/worksheets/sheet1.xml"
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            var wroteSheet = false
            entries.forEach { (name, data) ->
                val payload = if (name == target) {
                    wroteSheet = true
                    sheetBytes
                } else data
                zip.putNextEntry(ZipEntry(name))
                zip.write(payload)
                zip.closeEntry()
            }
            if (!wroteSheet) {
                zip.putNextEntry(ZipEntry(target))
                zip.write(sheetBytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    /** True when [tx] already exists in [existing] (same day, type, amount, accounts and note). */
    fun isLikelyDuplicate(
        type: TransactionType,
        epochDay: Long,
        amount: Double,
        accountId: String?,
        toAccountId: String?,
        note: String,
        existing: Map<Long, List<LedgerTransaction>>
    ): Boolean {
        val sameDay = existing[epochDay] ?: return false
        return sameDay.any { tx ->
            tx.txType() == type &&
                abs(tx.amount - amount) < 0.005 &&
                (accountId == null || tx.accountId == accountId) &&
                (type != TransactionType.TRANSFER || toAccountId == null || tx.toAccountId == toAccountId) &&
                tx.note.trim().equals(note.trim(), ignoreCase = true)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // XML helpers
    // ---------------------------------------------------------------------------------------------

    private fun ZipOutputStream.entry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun colName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append('A' + rem)
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun sheetXml(sheet: Sheet, selected: Boolean): String {
        val lastCol = colName(sheet.headers.size - 1)
        val totalRows = sheet.rows.size + 1
        val sb = StringBuilder(sheet.rows.size * 300 + 1200)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<dimension ref="A1:$lastCol$totalRows"/>""")
        sb.append(
            """<sheetViews><sheetView ${if (selected) "tabSelected=\"1\" " else ""}workbookViewId="0">""" +
                """<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>"""
        )
        sb.append("""<sheetFormatPr defaultRowHeight="20"/><cols>""")
        sheet.widths.forEachIndexed { i, w -> sb.append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }
        sb.append("""</cols><sheetData>""")
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        sheet.headers.forEachIndexed { i, h -> str(sb, "${colName(i)}1", 1, h) }
        sb.append("</row>")
        sheet.rows.forEachIndexed { ri, row ->
            val r = ri + 2
            sb.append("""<row r="$r">""")
            row.forEachIndexed { ci, cell ->
                val ref = "${colName(ci)}$r"
                if (cell.number != null) {
                    sb.append("""<c r="$ref" s="2"><v>${plain(cell.number)}</v></c>""")
                } else {
                    str(sb, ref, 0, cell.text)
                }
            }
            sb.append("</row>")
        }
        sb.append("""</sheetData><autoFilter ref="A1:$lastCol$totalRows"/></worksheet>""")
        return sb.toString()
    }

    private fun str(sb: StringBuilder, ref: String, style: Int, value: String) {
        sb.append("""<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">""")
        value.forEach { ch ->
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(ch)
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        sb.append("</t></is></c>")
    }

    private fun xmlAttr(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun unescape(value: String): String =
        value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    private fun contentTypes(count: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..count) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun workbookXml(names: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        names.forEachIndexed { i, n -> append("""<sheet name="${xmlAttr(n)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""") }
        append("</sheets></workbook>")
    }

    private fun workbookRels(count: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..count) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${count + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private const val ROOT_RELS =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private const val STYLES =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.00"/></numFmts>""" +
            """<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts>""" +
            """<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF2F3A4A"/><bgColor indexed="64"/></patternFill></fill></fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="3">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """</cellXfs>""" +
            """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
            """</styleSheet>"""
}
