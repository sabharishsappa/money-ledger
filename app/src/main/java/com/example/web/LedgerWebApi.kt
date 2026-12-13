package com.example.web

import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.domain.LedgerRuleException
import com.example.domain.LedgerService
import com.example.util.LedgerFormatters
import com.example.viewmodel.LedgerDataBundle
import com.sappa.lanserver.ApiException
import com.sappa.lanserver.bool
import com.sappa.lanserver.double
import com.sappa.lanserver.long
import com.sappa.lanserver.receiveJsonObject
import com.sappa.lanserver.respondJson
import com.sappa.lanserver.string
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

/**
 * MoneyLedger's JSON API for the Wi-Fi web page. Everything goes through [LedgerService], so the
 * browser sees the same balances as the phone and its edits pass the same rules.
 *
 * Dates travel as epoch days (days since 1 Jan 1970), the same number the database stores.
 *
 * Routes (all under /api, all need the PIN session):
 * - GET    /bootstrap                       settings, account tree with balances, categories, taggings
 * - GET    /transactions?from=&to=&q=       entries in a date range (inclusive), newest first, with totals
 * - POST   /transactions                    add an entry
 * - PUT    /transactions/{id}               change an entry (fields left out keep their value)
 * - DELETE /transactions/{id}               delete an entry
 * - GET    /reports/categories?from=&to=&type=EXPENSE|INCOME   sub-group and ledger breakdown
 * - GET    /reports/monthly?year=           income and expense per month
 */
class LedgerWebApi(private val service: LedgerService) {

    // One write at a time, so two browser tabs can't interleave a read-check-write.
    private val writeLock = Mutex()

    fun install(route: Route) = with(route) {
        get("/bootstrap") { call.respondJson(bootstrap(service.snapshot())) }

        get("/transactions") {
            val bundle = service.snapshot()
            val (from, to) = call.dateRange()
            val query = call.request.queryParameters["q"]?.trim().orEmpty()
            call.respondJson(transactions(bundle, from, to, query))
        }

        post("/transactions") {
            val body = call.receiveJsonObject()
            writeLock.withLock {
                val bundle = service.snapshot()
                val tx = transactionFromJson(body, base = null)
                service.saveTransaction(null, tx, bundle).orFail()
            }
            call.respondJson(buildJsonObject { put("ok", true) }, HttpStatusCode.Created)
        }

        put("/transactions/{id}") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            writeLock.withLock {
                val bundle = service.snapshot()
                val existing = bundle.transactions.firstOrNull { it.id == id }
                    ?: throw ApiException.notFound("That entry no longer exists. It may have been deleted on the phone.")
                val tx = transactionFromJson(body, base = existing)
                service.saveTransaction(existing.id, tx, bundle).orFail()
            }
            call.respondJson(buildJsonObject { put("ok", true) })
        }

        delete("/transactions/{id}") {
            val id = call.parameters["id"].orEmpty()
            writeLock.withLock {
                val bundle = service.snapshot()
                if (bundle.transactions.none { it.id == id }) {
                    throw ApiException.notFound("That entry no longer exists")
                }
                service.deleteTransaction(id).orFail()
            }
            call.respondJson(buildJsonObject { put("ok", true) })
        }

        get("/reports/categories") {
            val bundle = service.snapshot()
            val (from, to) = call.dateRange()
            val type = when (call.request.queryParameters["type"]?.uppercase()) {
                "INCOME" -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            call.respondJson(categoryReport(bundle, from, to, type))
        }

        get("/reports/monthly") {
            val bundle = service.snapshot()
            val year = call.request.queryParameters["year"]?.toIntOrNull()
                ?: LedgerFormatters.todayYearMonth().first
            call.respondJson(monthlyReport(bundle, year))
        }
    }

    // ------------------------------------------------------------------ Reads

    internal fun bootstrap(bundle: LedgerDataBundle): JsonObject = buildJsonObject {
        putJsonObject("settings") {
            put("currencySymbol", bundle.settings.mainCurrencySymbol)
            put("currencyCode", bundle.settings.mainCurrencyCode)
            put("subcategoryEnabled", bundle.settings.subcategoryEnabled)
        }
        put("today", LedgerFormatters.todayEpochDay())
        put("transactionCount", bundle.transactions.size)
        putJsonObject("accounts") {
            put("totalAssets", bundle.totalAssets.money())
            put("totalLiabilities", bundle.totalLiabilities.money())
            put("netWorth", bundle.netTotal.money())
            putJsonArray("mainGroups") {
                bundle.accountHierarchy.forEach { main ->
                    val nature = main.mainGroup.accountNature()
                    addJsonObject {
                        put("id", main.mainGroup.id)
                        put("name", main.mainGroup.name)
                        put("nature", nature.name)
                        put("total", main.subGroups.sumOf { it.subtotal }.money())
                        putJsonArray("subGroups") {
                            main.subGroups.forEach { section ->
                                addJsonObject {
                                    put("id", section.group.id)
                                    put("name", section.group.name)
                                    put("total", section.subtotal.money())
                                    putJsonArray("ledgers") {
                                        section.accounts.forEach { item ->
                                            addJsonObject {
                                                put("id", item.account.id)
                                                put("name", item.account.name)
                                                put("balance", item.balance.money())
                                                put("nature", bundle.natureOf(item.account).name)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        put("categories", categoryTree(bundle))
        putJsonArray("taggings") { bundle.allTaggings.forEach { add(it) } }
    }

    private fun categoryTree(bundle: LedgerDataBundle): JsonObject = buildJsonObject {
        CategoryType.entries.forEach { type ->
            putJsonArray(type.name.lowercase()) {
                bundle.categories
                    .filter { it.categoryType() == type }
                    .sortedWith(compareBy({ it.mainGroupName().lowercase() }, { it.sortOrder }, { it.name.lowercase() }))
                    .groupBy { it.mainGroupName() }
                    .forEach { (mainGroup, subGroups) ->
                        addJsonObject {
                            put("name", mainGroup)
                            putJsonArray("subGroups") {
                                subGroups.forEach { cat ->
                                    addJsonObject {
                                        put("id", cat.id)
                                        put("name", cat.name)
                                        put("color", cat.colorHex)
                                        putJsonArray("ledgers") { cat.subcategories.forEach { add(it) } }
                                    }
                                }
                            }
                        }
                    }
            }
        }
    }

    internal fun transactions(bundle: LedgerDataBundle, from: Long, to: Long, query: String): JsonObject {
        val accounts = bundle.accounts.associateBy { it.id }
        val categories = bundle.categories.associateBy { it.id }
        val needle = query.lowercase()
        val inRange = bundle.transactions.asSequence()
            .filter { it.epochDay in from..to }
            .filter { tx ->
                needle.isEmpty() || listOfNotNull(
                    tx.note, tx.note2, tx.description, tx.subcategory, tx.effectiveTagging(), tx.effectiveToTagging(),
                    accounts[tx.accountId]?.name, accounts[tx.toAccountId]?.name, categories[tx.categoryId]?.name,
                    LedgerFormatters.formatAmount(tx.amount, includeSymbol = false)
                ).any { it.lowercase().contains(needle) }
            }
            .sortedWith(compareByDescending<LedgerTransaction> { it.epochDay }.thenByDescending { it.timestampMillis }.thenBy { it.id })
            .toList()
        var income = 0.0
        var expense = 0.0
        inRange.forEach {
            when (it.txType()) {
                TransactionType.INCOME -> income += it.amount
                TransactionType.EXPENSE -> expense += it.amount
                TransactionType.TRANSFER -> Unit
            }
        }
        return buildJsonObject {
            put("from", from)
            put("to", to)
            put("income", income.money())
            put("expense", expense.money())
            put("net", (income - expense).money())
            put("count", inRange.size)
            putJsonArray("items") {
                inRange.forEach { tx ->
                    val category = categories[tx.categoryId]
                    addJsonObject {
                        put("id", tx.id)
                        put("type", tx.txType().name)
                        put("amount", tx.amount.money())
                        put("fee", tx.feeAmount.money())
                        put("epochDay", tx.epochDay)
                        put("accountId", tx.accountId)
                        put("accountName", accounts[tx.accountId]?.name ?: "Account")
                        put("toAccountId", tx.toAccountId)
                        put("toAccountName", tx.toAccountId?.let { accounts[it]?.name ?: "Account" })
                        put("categoryId", tx.categoryId)
                        put("categoryName", category?.name)
                        put("categoryColor", category?.colorHex)
                        put("subcategory", tx.subcategory)
                        put("note", tx.note)
                        put("note2", tx.note2)
                        put("tagging", tx.effectiveTagging())
                        put("toTagging", tx.effectiveToTagging())
                        put("description", tx.description)
                        put("favorite", tx.favorite)
                        put("repeat", if (tx.repeat() == RepeatFrequency.NONE) null else tx.repeatLabel())
                    }
                }
            }
        }
    }

    internal fun categoryReport(bundle: LedgerDataBundle, from: Long, to: Long, type: TransactionType): JsonObject {
        val categories = bundle.categories.associateBy { it.id }
        val rows = bundle.transactions
            .filter { it.epochDay in from..to && it.txType() == type }
            .groupBy { it.categoryId.orEmpty() }
            .map { (categoryId, txs) -> Triple(categoryId, txs, txs.sumOf { it.amount }) }
            .sortedByDescending { it.third }
        val total = rows.sumOf { it.third }
        return buildJsonObject {
            put("type", type.name)
            put("from", from)
            put("to", to)
            put("total", total.money())
            putJsonArray("items") {
                rows.forEach { (categoryId, txs, amount) ->
                    val category = categories[categoryId]
                    addJsonObject {
                        put("categoryId", categoryId)
                        put("name", category?.name ?: "Uncategorised")
                        put("mainGroup", category?.mainGroupName())
                        put("color", category?.colorHex ?: "#8C7BFF")
                        put("amount", amount.money())
                        put("share", if (total > 0) (amount / total * 1000).let { kotlin.math.round(it) / 10.0 } else 0.0)
                        put("count", txs.size)
                        putJsonArray("ledgers") {
                            txs.groupBy { it.subcategory?.trim()?.takeIf { s -> s.isNotEmpty() } ?: "General" }
                                .map { (name, list) -> name to list.sumOf { it.amount } }
                                .sortedByDescending { it.second }
                                .forEach { (name, value) ->
                                    addJsonObject {
                                        put("name", name)
                                        put("amount", value.money())
                                    }
                                }
                        }
                    }
                }
            }
        }
    }

    internal fun monthlyReport(bundle: LedgerDataBundle, year: Int): JsonObject {
        val income = DoubleArray(12)
        val expense = DoubleArray(12)
        val (yearStart, _) = LedgerFormatters.monthEpochBounds(year, 0)
        val (_, yearEnd) = LedgerFormatters.monthEpochBounds(year, 11)
        val monthStarts = (0 until 12).map { LedgerFormatters.monthEpochBounds(year, it).first }
        bundle.transactions.forEach { tx ->
            if (tx.epochDay !in yearStart..yearEnd) return@forEach
            val month = monthStarts.indexOfLast { tx.epochDay >= it }.coerceIn(0, 11)
            when (tx.txType()) {
                TransactionType.INCOME -> income[month] += tx.amount
                TransactionType.EXPENSE -> expense[month] += tx.amount
                TransactionType.TRANSFER -> Unit
            }
        }
        return buildJsonObject {
            put("year", year)
            putJsonArray("months") {
                for (m in 0 until 12) {
                    addJsonObject {
                        put("month", m)
                        put("from", monthStarts[m])
                        put("income", income[m].money())
                        put("expense", expense[m].money())
                        put("net", (income[m] - expense[m]).money())
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ Writes

    /**
     * Builds an entry from the browser's JSON. On an edit ([base] set) fields the browser left
     * out keep their saved value, so repeat rules and other phone-only fields survive.
     */
    internal fun transactionFromJson(body: JsonObject, base: LedgerTransaction?): LedgerTransaction {
        val start = base ?: LedgerTransaction(timestampMillis = System.currentTimeMillis())
        fun has(key: String) = body.containsKey(key)
        fun text(key: String, current: String?, max: Int): String? =
            if (has(key)) body.string(key)?.trim()?.take(max)?.takeIf { it.isNotEmpty() } else current

        val type = if (has("type")) {
            when (body.string("type")?.uppercase()) {
                "INCOME" -> TransactionType.INCOME
                "EXPENSE" -> TransactionType.EXPENSE
                "TRANSFER" -> TransactionType.TRANSFER
                else -> throw ApiException.badRequest("Type must be Income, Expense or Transfer")
            }
        } else {
            if (base == null) throw ApiException.badRequest("Missing \"type\"")
            base.txType()
        }
        val amount = if (has("amount")) {
            body.double("amount") ?: throw ApiException.badRequest("Amount must be a number")
        } else {
            base?.amount ?: throw ApiException.badRequest("Missing \"amount\"")
        }
        val epochDay = if (has("epochDay")) {
            body.long("epochDay") ?: throw ApiException.badRequest("Date is not valid")
        } else {
            base?.epochDay ?: LedgerFormatters.todayEpochDay()
        }
        val isTransfer = type == TransactionType.TRANSFER
        return start.copy(
            type = type.name,
            amount = roundMoney(amount),
            feeAmount = if (isTransfer) roundMoney(if (has("fee")) body.double("fee") ?: 0.0 else start.feeAmount) else 0.0,
            epochDay = epochDay,
            accountId = text("accountId", start.accountId, 80).orEmpty(),
            toAccountId = if (isTransfer) text("toAccountId", start.toAccountId, 80) else null,
            categoryId = if (isTransfer) null else text("categoryId", start.categoryId, 80),
            subcategory = if (isTransfer) null else text("subcategory", start.subcategory, 60),
            note = text("note", start.note, 140).orEmpty(),
            note2 = text("note2", start.note2, 140).orEmpty(),
            tagging = text("tagging", start.tagging, 60),
            toTagging = if (isTransfer) text("toTagging", start.toTagging, 60) else null,
            description = text("description", start.description, 500),
            favorite = if (has("favorite")) body.bool("favorite") ?: false else start.favorite,
            tags = if (has("tagging")) emptyList() else start.tags
        )
    }

    // ------------------------------------------------------------------ Helpers

    private fun ApplicationCall.dateRange(): Pair<Long, Long> {
        val (year, month) = LedgerFormatters.todayYearMonth()
        val (monthStart, monthEnd) = LedgerFormatters.monthEpochBounds(year, month)
        val from = request.queryParameters["from"]?.toLongOrNull() ?: monthStart
        val to = request.queryParameters["to"]?.toLongOrNull() ?: monthEnd
        if (to < from) throw ApiException.badRequest("The end date is before the start date")
        if (to - from > 366L * 50) throw ApiException.badRequest("Pick a shorter date range")
        return from to to
    }

    private fun Result<Unit>.orFail() {
        exceptionOrNull()?.let { err ->
            throw when (err) {
                is LedgerRuleException, is IllegalArgumentException ->
                    ApiException.badRequest(err.message ?: "That entry can't be saved")
                else -> err
            }
        }
    }

    private fun Double.money(): Double = roundMoney(this).let { if (abs(it) < 0.005) 0.0 else it }

    private fun roundMoney(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0
}
