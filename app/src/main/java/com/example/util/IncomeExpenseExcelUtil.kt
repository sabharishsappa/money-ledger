package com.example.util

import com.example.data.CategoryType
import com.example.viewmodel.LedgerDataBundle
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ParsedIncomeExpenseRow(
    val excelRowNumber: Int,
    val type: CategoryType,
    val categoryName: String,
    val existingCategoryId: String?,
    val ledgerName: String? // null means creating parent category only
)

data class IncomeExpenseUploadPreview(
    val fileName: String,
    val items: List<ParsedIncomeExpenseRow>,
    val newExpenseCategoryNames: List<String>,
    val newIncomeCategoryNames: List<String>,
    val duplicateNames: List<String>,
    val warnings: List<String>
) {
    val newCategoryCount: Int get() = newExpenseCategoryNames.size + newIncomeCategoryNames.size
    val expenseLedgerCount: Int get() = items.count { it.type == CategoryType.EXPENSE && it.ledgerName != null }
    val incomeLedgerCount: Int get() = items.count { it.type == CategoryType.INCOME && it.ledgerName != null }
    val totalLedgerCount: Int get() = expenseLedgerCount + incomeLedgerCount
    val totalActionCount: Int get() = newCategoryCount + totalLedgerCount
}

object IncomeExpenseExcelUtil {

    fun templateFileName(): String = "MoneyLedger_Income_Expense_Template.xlsx"

    /**
     * Generates a 2-sheet Excel (.xlsx) template:
     * - Sheet 1 ("Income & Expense"): 3-column upload template ("Type", "Category", "Ledger / Subcategory")
     * - Sheet 2 ("Existing Categories"): Read-only reference listing existing Income & Expense categories and their ledgers
     */
    fun writeTemplateXlsx(bundle: LedgerDataBundle, outputStream: OutputStream) {
        val existingRows = buildList {
            bundle.categories
                .filter { it.categoryType() == CategoryType.EXPENSE }
                .sortedBy { it.sortOrder }
                .forEach { cat ->
                    if (cat.subcategories.isEmpty()) {
                        add(Triple("Expense", cat.name, ""))
                    } else {
                        cat.subcategories.forEach { sub ->
                            add(Triple("Expense", cat.name, sub))
                        }
                    }
                }
            bundle.categories
                .filter { it.categoryType() == CategoryType.INCOME }
                .sortedBy { it.sortOrder }
                .forEach { cat ->
                    if (cat.subcategories.isEmpty()) {
                        add(Triple("Income", cat.name, ""))
                    } else {
                        cat.subcategories.forEach { sub ->
                            add(Triple("Income", cat.name, sub))
                        }
                    }
                }
        }

        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "xl/workbook.xml", WORKBOOK_XML)
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            writeZipEntry(zip, "xl/styles.xml", STYLES_XML)
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", buildTemplateSheetXml())
            writeZipEntry(zip, "xl/worksheets/sheet2.xml", buildExistingCategoriesSheetXml(existingRows))
        }
    }

    fun parseStream(
        inputStream: InputStream,
        fileName: String,
        bundle: LedgerDataBundle
    ): Result<IncomeExpenseUploadPreview> = runCatching {
        val bytes = inputStream.readBytes()
        if (bytes.isEmpty()) {
            error("The selected file is empty.")
        }

        val grid = LedgerExcelImporter.readSpreadsheetGrid(bytes)
        if (grid.isEmpty()) {
            error("No rows found. Expected columns: Type, Category, Ledger / Subcategory.")
        }

        var typeCol = 0
        var categoryCol = 1
        var ledgerCol: Int? = 2
        var startIdx = 0

        val firstCells = grid.first().second
        val normalizedHeader = firstCells.mapValues { it.value.trim().lowercase(Locale.US) }
        val looksLikeHeader = normalizedHeader.values.any { v ->
            v == "type" || v.contains("category") || v.contains("ledger") ||
                v.contains("income") || v.contains("expense") || v == "group" || v == "sub group"
        }

        if (looksLikeHeader) {
            ledgerCol = null
            normalizedHeader.forEach { (col, text) ->
                when {
                    text == "type" || text == "category type" || text == "income/expense" ||
                        text == "income / expense" || text == "nature" || text == "main group" || text == "kind" -> {
                        typeCol = col
                    }
                    text == "category" || text == "category name" || text == "parent category" ||
                        text == "group" || text == "sub group" || text == "sub-group" || text == "head" -> {
                        categoryCol = col
                    }
                    text == "ledger / subcategory" || text == "ledger/subcategory" ||
                        text == "subcategory" || text == "sub category" || text == "sub-category" ||
                        text == "ledger" || text == "ledger name" || text == "item" || text == "name" -> {
                        ledgerCol = col
                    }
                }
            }
            startIdx = 1
        }

        val existingExpenseByLower = bundle.categories
            .filter { it.categoryType() == CategoryType.EXPENSE }
            .associateBy { it.name.trim().lowercase(Locale.US) }
        val existingIncomeByLower = bundle.categories
            .filter { it.categoryType() == CategoryType.INCOME }
            .associateBy { it.name.trim().lowercase(Locale.US) }

        val knownExpenseCatNames = LinkedHashMap<String, String>()
        existingExpenseByLower.forEach { (k, c) -> knownExpenseCatNames[k] = c.name }
        val knownIncomeCatNames = LinkedHashMap<String, String>()
        existingIncomeByLower.forEach { (k, c) -> knownIncomeCatNames[k] = c.name }

        val existingExpenseSubKeys = bundle.categories
            .filter { it.categoryType() == CategoryType.EXPENSE }
            .flatMap { c ->
                val catKey = c.name.trim().lowercase(Locale.US)
                c.subcategories.map { sub -> "$catKey:${sub.trim().lowercase(Locale.US)}" }
            }
            .toMutableSet()
        val existingIncomeSubKeys = bundle.categories
            .filter { it.categoryType() == CategoryType.INCOME }
            .flatMap { c ->
                val catKey = c.name.trim().lowercase(Locale.US)
                c.subcategories.map { sub -> "$catKey:${sub.trim().lowercase(Locale.US)}" }
            }
            .toMutableSet()

        val items = mutableListOf<ParsedIncomeExpenseRow>()
        val newExpenseCategories = LinkedHashMap<String, String>()
        val newIncomeCategories = LinkedHashMap<String, String>()
        val duplicates = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        for (idx in startIdx until grid.size) {
            val (rowNum, cells) = grid[idx]
            val rawType = cells[typeCol].orEmpty().trim()
            val rawCategoryCell = cells[categoryCol].orEmpty().trim()
            val rawLedgerCell = ledgerCol?.let { cells[it].orEmpty().trim() }.orEmpty()

            if (rawType.isEmpty() && rawCategoryCell.isEmpty() && rawLedgerCell.isEmpty()) continue

            val resolvedType = parseCategoryType(rawType)
            if (resolvedType == null) {
                warnings.add("Row $rowNum: invalid Type \"$rawType\" (use Income or Expense) — skipped.")
                continue
            }

            // Support optional "Category / Subcategory" shorthand in the Category column
            val cleanCategory: String
            val cleanLedger: String?
            if (rawLedgerCell.isEmpty() && rawCategoryCell.contains(" / ")) {
                cleanCategory = rawCategoryCell.substringBefore(" / ").trim().take(60)
                cleanLedger = rawCategoryCell.substringAfter(" / ").trim().take(60).takeIf { it.isNotEmpty() }
            } else {
                cleanCategory = rawCategoryCell.take(60)
                cleanLedger = rawLedgerCell.take(60).takeIf { it.isNotEmpty() }
            }

            if (cleanCategory.isEmpty()) {
                warnings.add("Row $rowNum: missing Category name — skipped.")
                continue
            }

            val catKey = cleanCategory.lowercase(Locale.US)
            val existingMap = if (resolvedType == CategoryType.INCOME) existingIncomeByLower else existingExpenseByLower
            val knownCatMap = if (resolvedType == CategoryType.INCOME) knownIncomeCatNames else knownExpenseCatNames
            val newCatMap = if (resolvedType == CategoryType.INCOME) newIncomeCategories else newExpenseCategories
            val subKeySet = if (resolvedType == CategoryType.INCOME) existingIncomeSubKeys else existingExpenseSubKeys
            val typeLabel = if (resolvedType == CategoryType.INCOME) "Income" else "Expense"

            val existingCat = existingMap[catKey]
            val canonicalCatName = knownCatMap[catKey] ?: cleanCategory
            val isBrandNewCategory = !knownCatMap.containsKey(catKey)

            if (cleanLedger == null) {
                if (!isBrandNewCategory) {
                    duplicates.add("$canonicalCatName ($typeLabel)")
                } else {
                    knownCatMap[catKey] = canonicalCatName
                    newCatMap[catKey] = canonicalCatName
                    items.add(
                        ParsedIncomeExpenseRow(
                            excelRowNumber = rowNum,
                            type = resolvedType,
                            categoryName = canonicalCatName,
                            existingCategoryId = null,
                            ledgerName = null
                        )
                    )
                }
            } else {
                val subKey = "$catKey:${cleanLedger.lowercase(Locale.US)}"
                if (subKeySet.contains(subKey)) {
                    duplicates.add("$canonicalCatName / $cleanLedger ($typeLabel)")
                } else {
                    if (isBrandNewCategory) {
                        knownCatMap[catKey] = canonicalCatName
                        newCatMap[catKey] = canonicalCatName
                    }
                    subKeySet.add(subKey)
                    items.add(
                        ParsedIncomeExpenseRow(
                            excelRowNumber = rowNum,
                            type = resolvedType,
                            categoryName = canonicalCatName,
                            existingCategoryId = existingCat?.id,
                            ledgerName = cleanLedger
                        )
                    )
                }
            }
        }

        if (items.isEmpty()) {
            val reason = when {
                duplicates.isNotEmpty() -> "All ${duplicates.size} item(s) in this file already exist."
                warnings.isNotEmpty() -> warnings.first()
                else -> "Ensure the sheet has Type (Income/Expense) and Category columns with at least one row."
            }
            error("No new income/expense items to upload. $reason")
        }

        IncomeExpenseUploadPreview(
            fileName = fileName,
            items = items,
            newExpenseCategoryNames = newExpenseCategories.values.toList(),
            newIncomeCategoryNames = newIncomeCategories.values.toList(),
            duplicateNames = duplicates,
            warnings = warnings
        )
    }

    private fun parseCategoryType(raw: String): CategoryType? {
        val clean = raw.trim().lowercase(Locale.US)
        return when {
            clean == "income" || clean == "incomes" || clean == "inc" ||
                clean == "direct income" || clean == "indirect income" ||
                clean == "income category" || clean == "income categories" -> CategoryType.INCOME
            clean == "expense" || clean == "expenses" || clean == "exp" ||
                clean == "direct expense" || clean == "indirect expense" ||
                clean == "direct expenses" || clean == "indirect expenses" ||
                clean == "expense category" || clean == "expense categories" -> CategoryType.EXPENSE
            else -> null
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildTemplateSheetXml(): String {
        val sb = StringBuilder(1400)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<dimension ref="A1:C1"/>""")
        sb.append(
            """<sheetViews><sheetView tabSelected="1" workbookViewId="0">""" +
                """<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""" +
                """</sheetView></sheetViews>"""
        )
        sb.append("""<sheetFormatPr defaultRowHeight="20"/>""")
        sb.append(
            """<cols>""" +
                """<col min="1" max="1" width="18" customWidth="1"/>""" + // Type
                """<col min="2" max="2" width="28" customWidth="1"/>""" + // Category
                """<col min="3" max="3" width="30" customWidth="1"/>""" + // Ledger / Subcategory
                """</cols>"""
        )
        sb.append("""<sheetData>""")
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        appendInlineStrCell(sb, "A1", 1, "Type")
        appendInlineStrCell(sb, "B1", 1, "Category")
        appendInlineStrCell(sb, "C1", 1, "Ledger / Subcategory")
        sb.append("""</row>""")
        sb.append("""</sheetData>""")
        sb.append("""<autoFilter ref="A1:C1"/>""")
        sb.append("""</worksheet>""")
        return sb.toString()
    }

    private fun buildExistingCategoriesSheetXml(rows: List<Triple<String, String, String>>): String {
        val totalRows = rows.size + 1
        val sb = StringBuilder(rows.size * 220 + 1024)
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
                """<col min="1" max="1" width="16" customWidth="1"/>""" +
                """<col min="2" max="2" width="28" customWidth="1"/>""" +
                """<col min="3" max="3" width="30" customWidth="1"/>""" +
                """</cols>"""
        )
        sb.append("""<sheetData>""")
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        appendInlineStrCell(sb, "A1", 1, "Type")
        appendInlineStrCell(sb, "B1", 1, "Category")
        appendInlineStrCell(sb, "C1", 1, "Existing Ledger / Subcategory")
        sb.append("""</row>""")
        rows.forEachIndexed { idx, (type, category, ledger) ->
            val r = idx + 2
            sb.append("""<row r="$r">""")
            appendInlineStrCell(sb, "A$r", 0, type)
            appendInlineStrCell(sb, "B$r", 0, category)
            appendInlineStrCell(sb, "C$r", 0, ledger)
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
            """<sheets>""" +
            """<sheet name="Income &amp; Expense" sheetId="1" r:id="rId1"/>""" +
            """<sheet name="Existing Categories" sheetId="2" r:id="rId2"/>""" +
            """</sheets>""" +
            """</workbook>"""

    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<fonts count="2">""" +
            """<font><sz val="11"/><color rgb="FF111827"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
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
            """<cellXfs count="2">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"><alignment vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>""" +
            """</cellXfs>""" +
            """</styleSheet>"""
}
