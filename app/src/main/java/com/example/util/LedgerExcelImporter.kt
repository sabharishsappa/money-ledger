package com.example.util

import android.util.Xml
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.CustomRepeatUnit
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.viewmodel.LedgerDataBundle
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.roundToInt

data class RawImportRow(
    val excelRowNumber: Int,
    val dateRaw: String,
    val typeRaw: String = "",
    val fromAccountRaw: String,
    val toAccountRaw: String,
    val note: String,
    val note2: String = "",
    val tag: String,
    val hasExplicitFromTagHeader: Boolean = false,
    val hasExplicitToTagCol: Boolean = false,
    val toTag: String = "",
    val description: String,
    val amountRaw: String,
    val feeRaw: String = "",
    val repeatRaw: String = "",
    val favoriteRaw: String = ""
)

data class ParsedImportTransaction(
    val type: TransactionType,
    val epochDay: Long,
    val amount: Double,
    val feeAmount: Double = 0.0,
    val accountName: String,
    val existingAccountId: String?,
    val toAccountName: String? = null,
    val existingToAccountId: String? = null,
    val categoryName: String? = null,
    val existingCategoryId: String? = null,
    val subcategory: String? = null,
    val note: String,
    val note2: String = "",
    val tagging: String?,
    val toTagging: String? = null,
    val description: String?,
    val repeatFrequency: String = RepeatFrequency.NONE.name,
    val favorite: Boolean = false
)

data class LedgerImportPreview(
    val fileName: String,
    val transactions: List<ParsedImportTransaction>,
    val newAccountNames: List<String>,
    val newExpenseCategoryNames: List<String>,
    val newIncomeCategoryNames: List<String>,
    val warnings: List<String>
) {
    val expenseCount: Int get() = transactions.count { it.type == TransactionType.EXPENSE }
    val incomeCount: Int get() = transactions.count { it.type == TransactionType.INCOME }
    val transferCount: Int get() = transactions.count { it.type == TransactionType.TRANSFER }
}

object LedgerExcelImporter {

    private const val EXPECTED_COLUMNS_MSG =
        "Date of Transaction, Type, From Account, From Tag, To Account, To Tag, Note 1, Note 2, Description, Amount, Fee, Repeat, Favorite"

    fun parseStream(
        inputStream: InputStream,
        fileName: String,
        bundle: LedgerDataBundle
    ): Result<LedgerImportPreview> = runCatching {
        val bytes = inputStream.readBytes()
        if (bytes.isEmpty()) {
            error("The selected file is empty.")
        }

        val grid = readSpreadsheetGrid(bytes)
        val rawRows = mapGridToRawRows(grid)

        if (rawRows.isEmpty()) {
            error("No transaction rows found. Expected columns: $EXPECTED_COLUMNS_MSG.")
        }

        buildPreview(fileName = fileName, rawRows = rawRows, bundle = bundle)
    }

    internal fun readSpreadsheetGrid(bytes: ByteArray): List<Pair<Int, Map<Int, String>>> {
        return if (isZipHeader(bytes)) {
            readXlsxGrid(bytes)
        } else {
            readCsvGrid(bytes)
        }
    }

    private fun isZipHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && // 'P'
            bytes[1] == 0x4B.toByte()    // 'K'
    }

    // -------------------------------------------------------------------------
    // 1. OOXML (.xlsx) Reader (handles inlineStr, sharedStrings, formulas, dates)
    // -------------------------------------------------------------------------

    private fun readXlsxGrid(bytes: ByteArray): List<Pair<Int, Map<Int, String>>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (!entry.isDirectory) {
                    val normalized = entry.name.replace('\\', '/').trimStart('/')
                    entries[normalized.lowercase(Locale.US)] = zis.readBytes()
                }
                zis.closeEntry()
            }
        }

        val sharedStrings = entries["xl/sharedstrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheetBytes = resolveFirstWorksheetBytes(entries)
            ?: error("Could not locate a worksheet inside the Excel (.xlsx) file.")

        return parseWorksheetRows(sheetBytes, sharedStrings)
    }

    private fun resolveFirstWorksheetBytes(entries: Map<String, ByteArray>): ByteArray? {
        entries["xl/worksheets/sheet1.xml"]?.let { return it }

        val workbookBytes = entries["xl/workbook.xml"]
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
        if (workbookBytes != null && relsBytes != null) {
            val firstRelId = parseFirstSheetRelId(workbookBytes)
            if (firstRelId != null) {
                val target = parseRelTarget(relsBytes, firstRelId)
                if (target != null) {
                    val clean = target.trimStart('/')
                    val resolved = if (clean.startsWith("xl/", ignoreCase = true)) {
                        clean.lowercase(Locale.US)
                    } else {
                        "xl/${clean.lowercase(Locale.US)}"
                    }
                    entries[resolved]?.let { return it }
                }
            }
        }

        return entries.entries
            .sortedBy { it.key }
            .firstOrNull { it.key.startsWith("xl/worksheets/") && it.key.endsWith(".xml") }
            ?.value
    }

    private fun parseFirstSheetRelId(xmlBytes: ByteArray): String? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(parser.name) == "sheet") {
                for (i in 0 until parser.attributeCount) {
                    val attrName = parser.getAttributeName(i)
                    if (attrName == "r:id" || localName(attrName) == "id") {
                        return parser.getAttributeValue(i)
                    }
                }
            }
            event = parser.next()
        }
        return null
    }

    private fun parseRelTarget(xmlBytes: ByteArray, relId: String): String? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(parser.name) == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                if (id == relId) {
                    return parser.getAttributeValue(null, "Target")
                }
            }
            event = parser.next()
        }
        return null
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = ArrayList<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inT = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "si" -> {
                            inSi = true
                            current.setLength(0)
                        }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) {
                        current.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "t" -> inT = false
                        "si" -> {
                            if (inSi) {
                                result.add(current.toString())
                                inSi = false
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorksheetRows(
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): List<Pair<Int, Map<Int, String>>> {
        val rows = ArrayList<Pair<Int, Map<Int, String>>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inRow = false
        var currentRowNumber = 0
        var currentRowCells = mutableMapOf<Int, String>()
        var nextSequentialCol = 0

        var inCell = false
        var cellCol = 0
        var cellType = ""
        var inV = false
        var inIs = false
        var inT = false
        val valueBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "row" -> {
                            inRow = true
                            val rAttr = parser.getAttributeValue(null, "r")?.toIntOrNull()
                            currentRowNumber = rAttr ?: (rows.size + 1)
                            currentRowCells = mutableMapOf()
                            nextSequentialCol = 0
                        }
                        "c" -> if (inRow) {
                            inCell = true
                            val ref = parser.getAttributeValue(null, "r")
                            cellCol = parseColumnIndex(ref) ?: nextSequentialCol
                            nextSequentialCol = cellCol + 1
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            valueBuf.setLength(0)
                            inV = false
                            inIs = false
                            inT = false
                        }
                        "v" -> if (inCell) inV = true
                        "is" -> if (inCell) inIs = true
                        "t" -> if (inCell && inIs) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && (inV || (inIs && inT))) {
                        valueBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "v" -> inV = false
                        "t" -> inT = false
                        "is" -> inIs = false
                        "c" -> if (inCell) {
                            val rawText = valueBuf.toString()
                            val resolved = when (cellType) {
                                "s" -> {
                                    val idx = rawText.trim().toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                                }
                                "b" -> if (rawText.trim() == "1") "TRUE" else "FALSE"
                                else -> rawText
                            }
                            if (resolved.isNotEmpty()) {
                                currentRowCells[cellCol] = resolved
                            }
                            inCell = false
                        }
                        "row" -> if (inRow) {
                            if (currentRowCells.values.any { it.isNotBlank() }) {
                                rows.add(currentRowNumber to currentRowCells)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseColumnIndex(cellRef: String?): Int? {
        if (cellRef.isNullOrBlank()) return null
        var col = 0
        var hasLetters = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                hasLetters = true
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                hasLetters = true
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return if (hasLetters) col - 1 else null
    }

    private fun localName(tag: String?): String {
        if (tag == null) return ""
        val idx = tag.indexOf(':')
        return if (idx >= 0) tag.substring(idx + 1) else tag
    }

    // -------------------------------------------------------------------------
    // 2. CSV Fallback Reader (matches LedgerExcelExporter.buildCsv)
    // -------------------------------------------------------------------------

    private fun readCsvGrid(bytes: ByteArray): List<Pair<Int, Map<Int, String>>> {
        var text = bytes.toString(Charsets.UTF_8)
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1)
        }
        val records = parseCsvRecords(text)
        val grid = ArrayList<Pair<Int, Map<Int, String>>>(records.size)
        records.forEachIndexed { idx, fields ->
            if (fields.any { it.isNotBlank() }) {
                val map = fields.mapIndexed { colIdx, value -> colIdx to value }.toMap()
                grid.add((idx + 1) to map)
            }
        }
        return grid
    }

    private fun parseCsvRecords(content: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val n = content.length

        while (i < n) {
            val ch = content[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < n && content[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                        if (i + 1 < n && content[i + 1] == '\n') i++
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }

    // -------------------------------------------------------------------------
    // 3. Column Mapping & Header Detection (Supports 13-col full template,
    //    legacy 9-col & 7-col templates, and arbitrary column orders)
    // -------------------------------------------------------------------------

    private fun mapGridToRawRows(grid: List<Pair<Int, Map<Int, String>>>): List<RawImportRow> {
        if (grid.isEmpty()) return emptyList()

        // Default positional mapping matches legacy 7-col when no header row is present
        var dateCol = 0
        var typeCol = -1
        var fromCol = 1
        var toCol = 2
        var noteCol = 3
        var note2Col = -1
        var tagCol = 4
        var toTagCol = -1
        var descCol = 5
        var amountCol = 6
        var feeCol = -1
        var repeatCol = -1
        var favoriteCol = -1
        var hasExplicitFromTagHeader = false
        var startIdx = 0

        val firstCells = grid.first().second
        val normalizedHeader = firstCells.mapValues { it.value.trim().lowercase(Locale.US) }
        val looksLikeHeader = normalizedHeader.values.any { v ->
            v.contains("date") ||
                v.contains("from") ||
                v.contains("to account") ||
                v == "to" ||
                v == "amount" ||
                v.contains("description") ||
                v.contains("remark")
        }

        if (looksLikeHeader) {
            // Reset defaults when header is detected so missing optional cols don't collide
            dateCol = -1
            typeCol = -1
            fromCol = -1
            toCol = -1
            noteCol = -1
            note2Col = -1
            tagCol = -1
            toTagCol = -1
            descCol = -1
            amountCol = -1
            feeCol = -1
            repeatCol = -1
            favoriteCol = -1

            normalizedHeader.forEach { (col, name) ->
                when {
                    name.contains("date") -> dateCol = col
                    name == "type" || name == "tx type" || name == "transaction type" || name == "entry type" -> typeCol = col
                    name == "to tag" || name == "to tag 1" || name == "to tag1" || name == "to tagging" ||
                        name == "to tagging 1" || name == "destination tag" || name == "category tag" ||
                        name == "expense tag" || name == "income tag" -> toTagCol = col
                    name == "from tag" || name == "from tag 1" || name == "from tag1" || name == "from tagging" ||
                        name == "source tag" -> {
                        tagCol = col
                        hasExplicitFromTagHeader = true
                    }
                    name == "tag" || name == "tag 1" || name == "tag1" || name == "tagging" ||
                        name == "tagging 1" || name == "tags" || name == "account tag" -> tagCol = col
                    name.contains("from") || name.contains("credit") || name == "cr" -> fromCol = col
                    name.startsWith("to ") || name == "to" || name.contains("to account") ||
                        name.contains("debit") || name == "dr" -> toCol = col
                    name == "note 2" || name == "note2" || name == "second note" ||
                        name == "memo 2" || name == "narration 2" -> note2Col = col
                    name == "note 1" || name == "note1" || name == "note" ||
                        name == "memo" || name == "narration" -> noteCol = col
                    name.contains("description") || name.contains("remark") -> descCol = col
                    name == "fee" || name == "fees" || name == "transfer fee" || name == "charges" -> feeCol = col
                    name == "repeat" || name == "repeat frequency" || name == "recurring" || name == "frequency" -> repeatCol = col
                    name == "favorite" || name == "favourite" || name == "starred" || name == "bookmark" -> favoriteCol = col
                    name == "amount" || name.startsWith("amount") -> amountCol = col
                }
            }
            startIdx = 1
        }

        val hasExplicitToTag = toTagCol >= 0
        val out = ArrayList<RawImportRow>((grid.size - startIdx).coerceAtLeast(0))
        for (idx in startIdx until grid.size) {
            val (rowNum, cells) = grid[idx]
            val dateVal = if (dateCol >= 0) cells[dateCol].orEmpty().trim() else ""
            val typeVal = if (typeCol >= 0) cells[typeCol].orEmpty().trim() else ""
            val fromVal = if (fromCol >= 0) cells[fromCol].orEmpty().trim() else ""
            val toVal = if (toCol >= 0) cells[toCol].orEmpty().trim() else ""
            val noteVal = if (noteCol >= 0) cells[noteCol].orEmpty().trim() else ""
            val note2Val = if (note2Col >= 0) cells[note2Col].orEmpty().trim() else ""
            val tagVal = if (tagCol >= 0) cells[tagCol].orEmpty().trim() else ""
            val toTagVal = if (toTagCol >= 0) cells[toTagCol].orEmpty().trim() else ""
            val descVal = if (descCol >= 0) cells[descCol].orEmpty().trim() else ""
            val amtVal = if (amountCol >= 0) cells[amountCol].orEmpty().trim() else ""
            val feeVal = if (feeCol >= 0) cells[feeCol].orEmpty().trim() else ""
            val repeatVal = if (repeatCol >= 0) cells[repeatCol].orEmpty().trim() else ""
            val favVal = if (favoriteCol >= 0) cells[favoriteCol].orEmpty().trim() else ""

            if (dateVal.isEmpty() && fromVal.isEmpty() && toVal.isEmpty() && amtVal.isEmpty()) continue
            out.add(
                RawImportRow(
                    excelRowNumber = rowNum,
                    dateRaw = dateVal,
                    typeRaw = typeVal,
                    fromAccountRaw = fromVal,
                    toAccountRaw = toVal,
                    note = noteVal,
                    note2 = note2Val,
                    tag = tagVal,
                    hasExplicitFromTagHeader = hasExplicitFromTagHeader,
                    hasExplicitToTagCol = hasExplicitToTag,
                    toTag = toTagVal,
                    description = descVal,
                    amountRaw = amtVal,
                    feeRaw = feeVal,
                    repeatRaw = repeatVal,
                    favoriteRaw = favVal
                )
            )
        }
        return out
    }

    // -------------------------------------------------------------------------
    // 4. Single-Row Accounting Reconstruction
    //    From Account = Credit, To Account = Debit
    //    Expense:  From Account = Payment Account (From Tag = Account Tag), To Account = Expense Ledger (To Tag = Expense Tag)
    //    Income:   From Account = Income Ledger (From Tag = Income Tag),    To Account = Receiving Account (To Tag = Account Tag)
    //    Transfer: From Account = Source Account (From Tag = Source Tag),   To Account = Destination Account (To Tag = Dest Tag)
    // -------------------------------------------------------------------------

    private data class ResolvedCategoryRef(
        val existingCategoryId: String?,
        val categoryName: String,
        val subcategory: String?
    )

    private fun buildPreview(
        fileName: String,
        rawRows: List<RawImportRow>,
        bundle: LedgerDataBundle
    ): LedgerImportPreview {
        val warnings = mutableListOf<String>()

        // Lookup tables from existing ledger (preferring active accounts)
        val existingAccounts = mutableMapOf<String, String>()
        bundle.accounts.sortedBy { it.archived }.forEach { acc ->
            existingAccounts.putIfAbsent(acc.name.trim().lowercase(Locale.US), acc.id)
        }

        val existingExpenseCats = mutableMapOf<String, Category>()
        val existingIncomeCats = mutableMapOf<String, Category>()
        val existingExpenseLedgers = mutableMapOf<String, Pair<Category, String>>()
        val existingIncomeLedgers = mutableMapOf<String, Pair<Category, String>>()

        bundle.categories.forEach { cat ->
            val catKey = cat.name.trim().lowercase(Locale.US)
            when (cat.categoryType()) {
                CategoryType.EXPENSE -> {
                    existingExpenseCats.putIfAbsent(catKey, cat)
                    cat.subcategories.forEach { sub ->
                        val subClean = sub.trim()
                        if (subClean.isNotEmpty()) {
                            existingExpenseLedgers.putIfAbsent(subClean.lowercase(Locale.US), cat to subClean)
                        }
                    }
                }
                CategoryType.INCOME -> {
                    existingIncomeCats.putIfAbsent(catKey, cat)
                    cat.subcategories.forEach { sub ->
                        val subClean = sub.trim()
                        if (subClean.isNotEmpty()) {
                            existingIncomeLedgers.putIfAbsent(subClean.lowercase(Locale.US), cat to subClean)
                        }
                    }
                }
            }
        }

        val newAccounts = LinkedHashMap<String, String>() // lower -> display name
        val newExpenseCats = LinkedHashMap<String, String>()
        val newIncomeCats = LinkedHashMap<String, String>()
        val parsedTransactions = mutableListOf<ParsedImportTransaction>()

        fun resolveCategory(
            rawLabel: String,
            existingCats: Map<String, Category>,
            existingLedgers: Map<String, Pair<Category, String>>,
            queuedNewCats: LinkedHashMap<String, String>
        ): ResolvedCategoryRef {
            val (base, sub) = splitCategoryLabel(rawLabel)
            val baseKey = base.lowercase(Locale.US)

            if (sub != null) {
                val matchedCat = existingCats[baseKey]
                if (matchedCat != null) {
                    val canonicalSub = matchedCat.subcategories.firstOrNull {
                        it.equals(sub, ignoreCase = true)
                    } ?: sub
                    return ResolvedCategoryRef(matchedCat.id, matchedCat.name, canonicalSub)
                }
                queuedNewCats.putIfAbsent(baseKey, base)
                return ResolvedCategoryRef(null, queuedNewCats[baseKey] ?: base, sub)
            }

            existingLedgers[baseKey]?.let { (parentCat, canonicalSub) ->
                return ResolvedCategoryRef(parentCat.id, parentCat.name, canonicalSub)
            }

            existingCats[baseKey]?.let { cat ->
                return ResolvedCategoryRef(cat.id, cat.name, null)
            }

            queuedNewCats.putIfAbsent(baseKey, base)
            return ResolvedCategoryRef(null, queuedNewCats[baseKey] ?: base, null)
        }

        rawRows.forEach { raw ->
            val epochDay = parseDateToEpochDay(raw.dateRaw)
            val parsedAmt = parseAmount(raw.amountRaw)
            when {
                epochDay == null -> {
                    warnings.add("Row ${raw.excelRowNumber}: invalid date \"${raw.dateRaw}\" — skipped.")
                    return@forEach
                }
                raw.fromAccountRaw.isBlank() -> {
                    warnings.add("Row ${raw.excelRowNumber}: missing From Account — skipped.")
                    return@forEach
                }
                raw.toAccountRaw.isBlank() -> {
                    warnings.add("Row ${raw.excelRowNumber}: missing To Account — skipped.")
                    return@forEach
                }
                parsedAmt == null || abs(parsedAmt) < 0.0001 -> {
                    warnings.add("Row ${raw.excelRowNumber}: invalid or zero amount \"${raw.amountRaw}\" — skipped.")
                    return@forEach
                }
                raw.fromAccountRaw.equals(raw.toAccountRaw, ignoreCase = true) &&
                    (!raw.hasExplicitToTagCol || raw.tag.equals(raw.toTag, ignoreCase = true)) -> {
                    warnings.add("Row ${raw.excelRowNumber}: From Account and To Account are identical — skipped.")
                    return@forEach
                }
            }

            // Standard rule: From Account = Credit, To Account = Debit. With a Type column (our own export)
            // a negative amount is a negative entry and is kept as it is. Without one, the minus can only
            // mean direction, so From and To are swapped.
            val explicitType = parseExplicitType(raw.typeRaw)
            val reversed = parsedAmt < 0.0 && explicitType == null
            val creditName = if (!reversed) raw.fromAccountRaw.trim() else raw.toAccountRaw.trim()
            val debitName = if (!reversed) raw.toAccountRaw.trim() else raw.fromAccountRaw.trim()
            val txAmount = if (reversed) abs(parsedAmt) else parsedAmt
            val parsedFee = parseAmount(raw.feeRaw)?.let { abs(it) } ?: 0.0
            val txNote = raw.note.trim()
            val txNote2 = raw.note2.trim()
            val rawFromTag = raw.tag.trim().takeIf { it.isNotBlank() }
            val rawToTag = if (raw.hasExplicitToTagCol) raw.toTag.trim().takeIf { it.isNotBlank() } else null
            val creditTag = if (!reversed) rawFromTag else rawToTag
            val debitTag = if (!reversed) rawToTag else rawFromTag
            val txDesc = raw.description.trim().takeIf { it.isNotBlank() }
            val txRepeat = parseRepeatFrequency(raw.repeatRaw)
            val txFavorite = parseBooleanFlag(raw.favoriteRaw)

            // Backward compatibility: fold legacy separate Transfer Fee row exported immediately after its parent Transfer
            val lastTx = parsedTransactions.lastOrNull()
            if (lastTx != null &&
                lastTx.type == TransactionType.TRANSFER &&
                lastTx.feeAmount == 0.0 &&
                lastTx.epochDay == epochDay &&
                debitName.equals("Transfer Fee", ignoreCase = true) &&
                creditName.equals(lastTx.accountName, ignoreCase = true) &&
                (txNote == "${lastTx.note} (Fee)" || (lastTx.note.isBlank() && txNote.equals("Transfer Fee", ignoreCase = true)))
            ) {
                parsedTransactions[parsedTransactions.lastIndex] = lastTx.copy(feeAmount = abs(txAmount))
                return@forEach
            }

            val (debitBase, debitSub) = splitCategoryLabel(debitName)
            val (creditBase, creditSub) = splitCategoryLabel(creditName)
            val debitKey = debitName.lowercase(Locale.US)
            val creditKey = creditName.lowercase(Locale.US)
            val debitBaseKey = debitBase.lowercase(Locale.US)
            val creditBaseKey = creditBase.lowercase(Locale.US)

            val debitAccId = existingAccounts[debitKey]
            val creditAccId = existingAccounts[creditKey]

            val debitIsKnownAccount = debitAccId != null || newAccounts.containsKey(debitKey)
            val creditIsKnownAccount = creditAccId != null || newAccounts.containsKey(creditKey)

            val debitIsKnownExp = existingExpenseCats.containsKey(debitBaseKey) ||
                existingExpenseLedgers.containsKey(debitKey) ||
                newExpenseCats.containsKey(debitBaseKey) ||
                debitSub != null
            val creditIsKnownInc = existingIncomeCats.containsKey(creditBaseKey) ||
                existingIncomeLedgers.containsKey(creditKey) ||
                newIncomeCats.containsKey(creditBaseKey) ||
                creditSub != null

            val resolvedType = explicitType ?: when {
                debitIsKnownAccount && creditIsKnownAccount -> TransactionType.TRANSFER
                creditIsKnownAccount && !debitIsKnownAccount -> TransactionType.EXPENSE
                debitIsKnownAccount && !creditIsKnownAccount -> TransactionType.INCOME
                creditIsKnownInc && !debitIsKnownExp -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }

            val parsed = when (resolvedType) {
                TransactionType.TRANSFER -> {
                    if (creditAccId == null) newAccounts.putIfAbsent(creditKey, creditName)
                    if (debitAccId == null) newAccounts.putIfAbsent(debitKey, debitName)
                    val transferToTag = if (raw.hasExplicitToTagCol) debitTag else creditTag
                    ParsedImportTransaction(
                        type = TransactionType.TRANSFER,
                        epochDay = epochDay,
                        amount = txAmount,
                        feeAmount = parsedFee,
                        accountName = creditName,
                        existingAccountId = creditAccId,
                        toAccountName = debitName,
                        existingToAccountId = debitAccId,
                        note = txNote,
                        note2 = txNote2,
                        tagging = creditTag,
                        toTagging = transferToTag,
                        description = txDesc,
                        repeatFrequency = txRepeat,
                        favorite = txFavorite
                    )
                }

                TransactionType.INCOME -> {
                    if (debitAccId == null) newAccounts.putIfAbsent(debitKey, debitName)
                    val incRef = resolveCategory(creditName, existingIncomeCats, existingIncomeLedgers, newIncomeCats)
                    // In the 13-col accounting format (From Tag / To Tag), To Account is the receiving account
                    // so To Tag is its Account Tag and From Tag is the Income Category Tag.
                    // In legacy single-"Tag" files (without explicit "From Tag" header), Tag was the Account Tag.
                    val incomeAccountTag: String?
                    val incomeCategoryTag: String?
                    if (raw.hasExplicitFromTagHeader && raw.hasExplicitToTagCol) {
                        incomeAccountTag = debitTag
                        incomeCategoryTag = creditTag
                    } else if (raw.hasExplicitToTagCol && debitTag != null) {
                        incomeAccountTag = debitTag
                        incomeCategoryTag = creditTag
                    } else {
                        incomeAccountTag = creditTag
                        incomeCategoryTag = debitTag
                    }
                    ParsedImportTransaction(
                        type = TransactionType.INCOME,
                        epochDay = epochDay,
                        amount = txAmount,
                        feeAmount = 0.0,
                        accountName = debitName,
                        existingAccountId = debitAccId,
                        categoryName = incRef.categoryName,
                        existingCategoryId = incRef.existingCategoryId,
                        subcategory = incRef.subcategory,
                        note = txNote,
                        note2 = txNote2,
                        tagging = incomeAccountTag,
                        toTagging = incomeCategoryTag,
                        description = txDesc,
                        repeatFrequency = txRepeat,
                        favorite = txFavorite
                    )
                }

                TransactionType.EXPENSE -> {
                    if (creditAccId == null) newAccounts.putIfAbsent(creditKey, creditName)
                    val expRef = resolveCategory(debitName, existingExpenseCats, existingExpenseLedgers, newExpenseCats)
                    ParsedImportTransaction(
                        type = TransactionType.EXPENSE,
                        epochDay = epochDay,
                        amount = txAmount,
                        feeAmount = 0.0,
                        accountName = creditName,
                        existingAccountId = creditAccId,
                        categoryName = expRef.categoryName,
                        existingCategoryId = expRef.existingCategoryId,
                        subcategory = expRef.subcategory,
                        note = txNote,
                        note2 = txNote2,
                        tagging = creditTag,
                        toTagging = debitTag,
                        description = txDesc,
                        repeatFrequency = txRepeat,
                        favorite = txFavorite
                    )
                }
            }

            parsedTransactions.add(parsed)
        }

        if (parsedTransactions.isEmpty()) {
            val detail = warnings.firstOrNull()
                ?: "Expected columns: $EXPECTED_COLUMNS_MSG."
            error("No valid transactions found. $detail")
        }

        return LedgerImportPreview(
            fileName = fileName,
            transactions = parsedTransactions,
            newAccountNames = newAccounts.values.toList(),
            newExpenseCategoryNames = newExpenseCats.values.toList(),
            newIncomeCategoryNames = newIncomeCats.values.toList(),
            warnings = warnings
        )
    }

    private fun parseExplicitType(raw: String): TransactionType? {
        val clean = raw.trim().lowercase(Locale.US)
        return when {
            clean.isEmpty() -> null
            clean.startsWith("exp") -> TransactionType.EXPENSE
            clean.startsWith("inc") -> TransactionType.INCOME
            clean.startsWith("tra") || clean.startsWith("xfer") -> TransactionType.TRANSFER
            else -> null
        }
    }

    private fun parseBooleanFlag(raw: String): Boolean {
        val clean = raw.trim().lowercase(Locale.US)
        return clean in setOf("yes", "y", "true", "1", "starred", "fav", "favorite", "favourite")
    }

    private fun parseRepeatFrequency(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.equals("none", ignoreCase = true) || trimmed == "-" || trimmed == "—") {
            return RepeatFrequency.NONE.name
        }

        // 1. Direct encoded format (e.g. MONTHLY, SPECIFIC_DATE_OF_MONTH:5, CUSTOM:3:MONTHS)
        val upper = trimmed.uppercase(Locale.US)
        if (RepeatFrequency.entries.any { it.name == upper.substringBefore(':') }) {
            return RepeatFrequency.normalize(upper)
        }

        val lower = trimmed.lowercase(Locale.US)

        // 2. Specific Date of Month labels ("Every month on 5th", "Specific Date: 5", "Monthly (5th)")
        val specificRegex = Regex("""(?:every\s+month\s+on|specific\s*date\s*:?|monthly\s*\()\s*(\d{1,2})""")
        specificRegex.find(lower)?.let { match ->
            val day = match.groupValues[1].toIntOrNull()?.coerceIn(1, 31)
            if (day != null) {
                return RepeatFrequency.encode(RepeatFrequency.SPECIFIC_DATE_OF_MONTH, dayOfMonth = day)
            }
        }

        // 3. Standard labels
        when {
            lower == "daily" || lower == "every day" -> return RepeatFrequency.DAILY.name
            lower == "weekdays" || lower == "weekday" || lower.contains("mon-fri") -> return RepeatFrequency.WEEKDAYS.name
            lower == "biweekly" || lower == "bi-weekly" || lower == "fortnightly" || lower == "every 2 weeks" || lower == "2 weeks" ->
                return RepeatFrequency.BIWEEKLY.name
            lower == "weekly" || lower == "every week" -> return RepeatFrequency.WEEKLY.name
            lower == "end of month" || lower == "end of mo." || lower == "month end" -> return RepeatFrequency.END_OF_MONTH.name
            lower == "monthly" || lower == "every month" -> return RepeatFrequency.MONTHLY.name
            lower == "quarterly" -> return RepeatFrequency.QUARTERLY.name
            lower == "half-yearly" || lower == "half yearly" || lower == "semi-annual" || lower == "half-yr" ->
                return RepeatFrequency.HALF_YEARLY.name
            lower == "yearly" || lower == "annually" || lower == "annual" || lower == "every year" ->
                return RepeatFrequency.YEARLY.name
        }

        // 4. Custom interval labels ("Every 3 Months", "Every 10 Days", "3 Months", "2 Wks")
        val customRegex = Regex("""(?:every\s+)?(\d{1,3})\s*(day|days|wk|wks|week|weeks|mo|mos|month|months|yr|yrs|year|years)\b""")
        customRegex.find(lower)?.let { match ->
            val count = match.groupValues[1].toIntOrNull()?.coerceIn(1, 365) ?: return RepeatFrequency.NONE.name
            val unitToken = match.groupValues[2]
            val unit = when {
                unitToken.startsWith("day") -> CustomRepeatUnit.DAYS
                unitToken.startsWith("w") -> CustomRepeatUnit.WEEKS
                unitToken.startsWith("m") -> CustomRepeatUnit.MONTHS
                else -> CustomRepeatUnit.YEARS
            }
            return RepeatFrequency.encode(
                freq = RepeatFrequency.CUSTOM,
                customCount = count,
                customUnit = unit
            )
        }

        return RepeatFrequency.NONE.name
    }

    private fun splitCategoryLabel(raw: String): Pair<String, String?> {
        val parts = raw.split(" / ", limit = 2)
        return if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            parts[0].trim() to parts[1].trim()
        } else {
            raw.trim() to null
        }
    }

    private fun parseAmount(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val isAccountingNeg = trimmed.startsWith("(") && trimmed.endsWith(")")
        val cleaned = trimmed
            .removePrefix("(")
            .removeSuffix(")")
            .replace(",", "")
            .replace("₹", "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace(" ", "")
        val num = cleaned.toDoubleOrNull() ?: return null
        return if (isAccountingNeg && num > 0.0) -num else num
    }

    private val datePatterns = listOf(
        "dd/MM/yyyy",
        "d/M/yyyy",
        "dd-MM-yyyy",
        "d-M-yyyy",
        "yyyy-MM-dd",
        "yyyy/MM/dd",
        "dd MMM yyyy",
        "dd-MMM-yyyy",
        "d MMM yyyy",
        "dd/MM/yy",
        "dd-MM-yy",
        "MM/dd/yyyy"
    )

    private fun parseDateToEpochDay(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // Handle Excel numeric serial date (e.g., 46345 -> days since 1899-12-30)
        val numeric = trimmed.toDoubleOrNull()
        if (numeric != null && numeric in 15000.0..90000.0) {
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, 1899)
                set(Calendar.MONTH, Calendar.DECEMBER)
                set(Calendar.DAY_OF_MONTH, 30)
                set(Calendar.HOUR_OF_DAY, 12)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_MONTH, numeric.roundToInt())
            }
            return LedgerFormatters.calendarToEpochDay(
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        // Strip trailing weekday or time portion if present (e.g. "19/11/2026 (Thu)" or "2026-11-19 10:30:00")
        val cleaned = trimmed.substringBefore(" (").substringBefore("T").trim()

        for (pattern in datePatterns) {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
            val pos = ParsePosition(0)
            val parsed = sdf.parse(cleaned, pos)
            if (parsed != null && pos.index == cleaned.length) {
                val cal = Calendar.getInstance().apply { time = parsed }
                val year = cal.get(Calendar.YEAR)
                if (year in 1970..2150) {
                    return LedgerFormatters.calendarToEpochDay(
                        year,
                        cal.get(Calendar.MONTH),
                        cal.get(Calendar.DAY_OF_MONTH)
                    )
                }
            }
        }
        return null
    }
}
