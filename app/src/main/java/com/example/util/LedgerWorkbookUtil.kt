package com.example.util

import com.example.data.AccountNature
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
 * One-file backup in Excel format ("Mass Export / Mass Import").
 *
 * The workbook has three sheets. The two masters are kept separate, never combined:
 *  1. "Entries Data"             – every transaction
 *  2. "Accounts Master"          – Main Group (Assets, Liabilities, Others…) | Sub-Group | Ledger Name
 *  3. "Income & Expenses Master" – Main Group (Income or Expenses) | Sub-Group | Ledger Name
 *
 * The Accounts Master gets a 4th "Opening Balance" column only when some ledger has one, so balances
 * survive a restore. Older exports (Transactions / Ledgers / Income & Expense sheets) still import.
 */
object LedgerWorkbookUtil {

    const val SHEET_ENTRIES = "Entries Data"
    const val SHEET_ACCOUNTS_MASTER = "Accounts Master"
    const val SHEET_INCOME_EXPENSE_MASTER = "Income & Expenses Master"

    val MASTER_HEADERS = listOf("Main Group", "Sub-Group", "Ledger Name")
    const val OPENING_BALANCE_HEADER = "Opening Balance"

    /** One row of the Accounts Master. [ledger] is blank for a sub-group with no ledgers yet. */
    data class AccountMasterRow(
        val rowNumber: Int,
        val mainGroup: String,
        val subGroup: String,
        val ledger: String,
        /** Null when the sheet has no Opening Balance column or the cell is blank. */
        val openingBalance: Double? = null
    )

    /** One row of the Income & Expenses Master. [ledger] is blank for a sub-group with no ledgers yet. */
    data class IncomeExpenseMasterRow(
        val rowNumber: Int,
        val type: CategoryType,
        val subGroup: String,
        val ledger: String
    )

    /** Rows that passed validation, plus one message per rejected row. */
    data class MasterParseResult<T>(val rows: List<T>, val errors: List<String>)

    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "MoneyLedger_Mass_Export_$stamp.xlsx"
    }

    private data class Cell(val text: String, val number: Double? = null)

    private data class Sheet(val name: String, val headers: List<String>, val widths: List<Int>, val rows: List<List<Cell>>)

    fun writeWorkbook(bundle: LedgerDataBundle, outputStream: OutputStream) {
        val sheets = listOf(entriesSheet(bundle), accountsMasterSheet(bundle), incomeExpenseMasterSheet(bundle))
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

    private fun accountsMasterSheet(bundle: LedgerDataBundle): Sheet {
        val withBalance = bundle.activeAccounts.any { abs(it.initialBalance) >= 0.005 }
        val accountsByGroup = bundle.activeAccounts.groupBy { it.groupId }
        val mainGroupOrder = bundle.effectiveMainGroups.associate { it.id to it.sortOrder }
        val rows = mutableListOf<List<Cell>>()
        val groups = bundle.activeGroups.sortedWith(
            compareBy(
                { mainGroupOrder[it.resolvedMainGroupId()] ?: Long.MAX_VALUE },
                { it.sortOrder },
                { it.name.lowercase(Locale.US) }
            )
        )
        val usedMainGroupIds = mutableSetOf<String>()
        groups.forEach { grp ->
            val mainName = bundle.mainGroupNameFor(grp)
            usedMainGroupIds += grp.resolvedMainGroupId()
            val ledgers = accountsByGroup[grp.id].orEmpty().sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase(Locale.US) }))
            if (ledgers.isEmpty()) {
                rows += listOfNotNull(Cell(mainName), Cell(grp.name), Cell(""), if (withBalance) Cell("") else null)
            } else {
                ledgers.forEach { acc ->
                    rows += listOfNotNull(
                        Cell(mainName),
                        Cell(grp.name),
                        Cell(acc.name),
                        if (withBalance) Cell(plain(acc.initialBalance), acc.initialBalance) else null
                    )
                }
            }
        }
        // Main groups without sub-groups still appear, so the whole structure round-trips.
        bundle.effectiveMainGroups.filter { !it.archived && it.id !in usedMainGroupIds }.forEach { mg ->
            rows += listOfNotNull(Cell(mg.name), Cell(""), Cell(""), if (withBalance) Cell("") else null)
        }
        return Sheet(
            name = SHEET_ACCOUNTS_MASTER,
            headers = if (withBalance) MASTER_HEADERS + OPENING_BALANCE_HEADER else MASTER_HEADERS,
            widths = if (withBalance) listOf(22, 26, 30, 16) else listOf(22, 26, 30),
            rows = rows
        )
    }

    private fun incomeExpenseMasterSheet(bundle: LedgerDataBundle): Sheet {
        val rows = mutableListOf<List<Cell>>()
        listOf(CategoryType.INCOME to "Income", CategoryType.EXPENSE to "Expenses").forEach { (type, label) ->
            bundle.categories.filter { it.categoryType() == type }.sortedBy { it.sortOrder }.forEach { cat ->
                if (cat.subcategories.isEmpty()) {
                    rows += listOf(Cell(label), Cell(cat.name), Cell(""))
                } else {
                    cat.subcategories.forEach { sub -> rows += listOf(Cell(label), Cell(cat.name), Cell(sub)) }
                }
            }
        }
        return Sheet(
            name = SHEET_INCOME_EXPENSE_MASTER,
            headers = MASTER_HEADERS,
            widths = listOf(14, 28, 30),
            rows = rows
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Master sheet parsing (header-based, so column order does not matter)
    // ---------------------------------------------------------------------------------------------

    private class HeaderMap(private val cols: Map<String, Int>) {
        fun col(vararg names: String): Int? = names.firstNotNullOfOrNull { cols[it] }
    }

    private fun findHeader(grid: List<Pair<Int, Map<Int, String>>>, required: Set<String>): Pair<Int, HeaderMap>? {
        grid.forEachIndexed { idx, (_, cells) ->
            val normalized = cells.entries.associate { (c, v) -> normHeader(v) to c }
            if (required.all { r -> r.split('|').any { it in normalized } }) return idx to HeaderMap(normalized)
        }
        return null
    }

    private fun parseAmount(raw: String): Double? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val negative = t.startsWith("-") || (t.startsWith("(") && t.endsWith(")"))
        val digits = t.replace(Regex("[^0-9.]"), "")
        val v = digits.toDoubleOrNull() ?: return null
        return if (negative) -v else v
    }

    /** Parses the Accounts Master (also reads the older "Ledgers" sheet layout). */
    fun parseAccountsMaster(bytes: ByteArray): MasterParseResult<AccountMasterRow> {
        val grid = LedgerExcelImporter.readSpreadsheetGrid(bytes)
        val (headerIdx, header) = findHeader(grid, setOf("maingroup", "subgroup|subgroups|group"))
            ?: return MasterParseResult(emptyList(), listOf("Accounts Master: header row with Main Group, Sub-Group and Ledger Name not found."))
        val cMain = header.col("maingroup")!!
        val cSub = header.col("subgroup", "subgroups", "group")!!
        val cLedger = header.col("ledgername", "ledger", "ledgers", "accountname", "account")
        val cOpening = header.col("openingbalance", "opening", "balance")
        val rows = mutableListOf<AccountMasterRow>()
        val errors = mutableListOf<String>()
        grid.drop(headerIdx + 1).forEach { (rowIndex, cells) ->
            if (cells.values.all { it.isBlank() }) return@forEach
            fun cell(c: Int?): String = c?.let { cells[it] }?.trim().orEmpty()
            val rowNo = rowIndex
            val main = cell(cMain).take(60)
            val sub = cell(cSub).take(60)
            val ledger = cell(cLedger).take(60)
            when {
                main.isEmpty() -> errors += "Accounts Master row $rowNo: Main Group is empty."
                main.equals("income", true) || main.equals("expenses", true) || main.equals("expense", true) ->
                    errors += "Accounts Master row $rowNo: \"$main\" belongs in the Income & Expenses Master."
                sub.isEmpty() && ledger.isNotEmpty() -> errors += "Accounts Master row $rowNo: Sub-Group is empty for ledger \"$ledger\"."
                else -> {
                    val rawOpening = cell(cOpening)
                    val opening = parseAmount(rawOpening)
                    if (rawOpening.isNotEmpty() && opening == null) {
                        errors += "Accounts Master row $rowNo: Opening Balance \"$rawOpening\" is not a number."
                    } else {
                        rows += AccountMasterRow(rowNo, main, sub, ledger, opening)
                    }
                }
            }
        }
        return MasterParseResult(rows, errors)
    }

    /** Parses the Income & Expenses Master (also reads the older "Income & Expense" sheet layout). */
    fun parseIncomeExpenseMaster(bytes: ByteArray): MasterParseResult<IncomeExpenseMasterRow> {
        val grid = LedgerExcelImporter.readSpreadsheetGrid(bytes)
        val (headerIdx, header) = findHeader(grid, setOf("maingroup|type", "subgroup|category"))
            ?: return MasterParseResult(emptyList(), listOf("Income & Expenses Master: header row with Main Group, Sub-Group and Ledger Name not found."))
        val cMain = header.col("maingroup", "type")!!
        val cSub = header.col("subgroup", "category")!!
        val cLedger = header.col("ledgername", "ledger", "ledgersubcategory", "subcategory")
        val rows = mutableListOf<IncomeExpenseMasterRow>()
        val errors = mutableListOf<String>()
        grid.drop(headerIdx + 1).forEach { (rowIndex, cells) ->
            if (cells.values.all { it.isBlank() }) return@forEach
            fun cell(c: Int?): String = c?.let { cells[it] }?.trim().orEmpty()
            val rowNo = rowIndex
            val mainRaw = cell(cMain)
            val type = when (normHeader(mainRaw)) {
                "income", "incomes" -> CategoryType.INCOME
                "expense", "expenses" -> CategoryType.EXPENSE
                else -> null
            }
            val sub = cell(cSub).take(60)
            val ledger = cell(cLedger).take(60)
            when {
                type == null -> errors += "Income & Expenses Master row $rowNo: Main Group must be Income or Expenses (found \"$mainRaw\")."
                sub.isEmpty() -> errors += "Income & Expenses Master row $rowNo: Sub-Group is empty."
                else -> rows += IncomeExpenseMasterRow(rowNo, type, sub, ledger)
            }
        }
        return MasterParseResult(rows, errors)
    }

    /** Nature for a new Accounts main group, from its name ("Liabilities", "Loans"… are liabilities). */
    fun natureForMainGroupName(name: String): AccountNature =
        com.example.data.MainAccountGroup.inferNatureFromName(name)

    private fun normHeader(v: String): String = v.trim().lowercase(Locale.US).replace(Regex("[^a-z]"), "")

    private fun plain(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

    // ---------------------------------------------------------------------------------------------
    // Import: split a multi-sheet workbook into single-sheet files the parsers understand
    // ---------------------------------------------------------------------------------------------

    data class SplitWorkbook(
        val entries: ByteArray?,
        val accountsMaster: ByteArray?,
        val incomeExpenseMaster: ByteArray?
    ) {
        val isEmpty: Boolean get() = entries == null && accountsMaster == null && incomeExpenseMaster == null
    }

    /**
     * Finds the Entries Data, Accounts Master and Income & Expenses Master sheets by name and returns
     * each one as its own .xlsx (the chosen sheet becomes the first sheet; shared strings are kept).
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
            entries = pick("entries data", "entries", "entry", "transactions", "transaction"),
            accountsMaster = pick("accounts master", "account master", "accounts", "ledgers", "ledger"),
            incomeExpenseMaster = pick(
                "income & expenses master", "income & expense master", "income and expenses master",
                "income & expenses", "income & expense", "income and expense", "income/expense", "categories"
            )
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
