package com.example.web

import com.example.data.AccountNature
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.domain.LedgerRuleException
import com.example.domain.LedgerService
import com.example.util.LedgerFormatters
import com.example.viewmodel.ClassLevel
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.ReclassSource
import com.example.viewmodel.ReclassTarget
import com.sappa.lanserver.ApiException
import com.sappa.lanserver.bool
import com.sappa.lanserver.double
import com.sappa.lanserver.long
import com.sappa.lanserver.receiveJsonObject
import com.sappa.lanserver.respondJson
import com.sappa.lanserver.string
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondText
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
 * - GET    /reports/networth?mode=monthly|yearly   assets, liabilities and net worth at each period end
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

        // ---------------- Account structure: main groups, sub-groups, ledgers
        post("/structure/main-groups") {
            val body = call.receiveJsonObject()
            write { b -> service.saveMainGroupNamed(b, null, body.string("name").orEmpty(), body.nature()) }
            call.ok(HttpStatusCode.Created)
        }
        put("/structure/main-groups/{id}") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            write { b ->
                body.bool("archived")?.let { service.setMainGroupArchived(b, id, it) }
                    ?: service.saveMainGroupNamed(b, id, body.string("name").orEmpty(), body.nature())
            }
            call.ok()
        }
        delete("/structure/main-groups/{id}") {
            val id = call.parameters["id"].orEmpty()
            write { b -> service.deleteMainGroup(b, id) }
            call.ok()
        }
        post("/structure/sub-groups") {
            val body = call.receiveJsonObject()
            write { b -> service.saveAccountSubGroup(b, null, body.string("name").orEmpty(), body.string("mainGroupId").orEmpty()) }
            call.ok(HttpStatusCode.Created)
        }
        put("/structure/sub-groups/{id}") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            write { b ->
                body.bool("archived")?.let { service.setAccountSubGroupArchived(b, id, it) } ?: run {
                    val current = b.accountGroups.firstOrNull { it.id == id }
                        ?: throw ApiException.notFound("That sub-group no longer exists")
                    service.saveAccountSubGroup(
                        b, id, body.string("name") ?: current.name,
                        body.string("mainGroupId") ?: current.resolvedMainGroupId()
                    )
                }
            }
            call.ok()
        }
        delete("/structure/sub-groups/{id}") {
            val id = call.parameters["id"].orEmpty()
            write { b -> service.deleteAccountSubGroup(b, id) }
            call.ok()
        }
        post("/structure/ledgers") {
            val body = call.receiveJsonObject()
            write { b ->
                service.saveAccountLedger(
                    b, null, body.string("groupId").orEmpty(), body.string("name").orEmpty(),
                    body.double("openingBalance") ?: 0.0, body.string("note"), body.bool("includeInNetWorth") ?: true
                )
            }
            call.ok(HttpStatusCode.Created)
        }
        put("/structure/ledgers/{id}") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            write { b ->
                body.bool("archived")?.let { service.setAccountLedgerArchived(id, it) } ?: run {
                    val acc = b.accounts.firstOrNull { it.id == id } ?: throw ApiException.notFound("That ledger no longer exists")
                    service.saveAccountLedger(
                        b, id, body.string("groupId") ?: acc.groupId, body.string("name") ?: acc.name,
                        if (body.containsKey("openingBalance")) body.double("openingBalance") ?: 0.0 else acc.initialBalance,
                        if (body.containsKey("note")) body.string("note") else acc.note,
                        body.bool("includeInNetWorth") ?: acc.includeInNetWorth
                    )
                }
            }
            call.ok()
        }
        delete("/structure/ledgers/{id}") {
            val id = call.parameters["id"].orEmpty()
            write { b -> service.deleteAccountLedger(b, id) }
            call.ok()
        }

        // ---------------- Order and moves across Accounts and Income & Expenses
        put("/structure/order") {
            val body = call.receiveJsonObject()
            val kind = when (body.string("kind")) {
                "main" -> LedgerService.OrderKind.MAIN_GROUP
                "sub" -> LedgerService.OrderKind.ACCOUNT_SUB_GROUP
                "ledger" -> LedgerService.OrderKind.ACCOUNT_LEDGER
                "category" -> LedgerService.OrderKind.CATEGORY
                else -> throw ApiException.badRequest("Unknown item to move")
            }
            val up = when (body.string("direction")) {
                "up" -> true
                "down" -> false
                else -> throw ApiException.badRequest("Direction must be up or down")
            }
            write { b -> service.move(b, kind, body.string("id").orEmpty(), up) }
            call.ok()
        }
        post("/structure/reclassify") {
            val body = call.receiveJsonObject()
            var summary = ""
            writeLock.withLock {
                val b = service.snapshot()
                val item = reclassSource(b, body)
                val level = when (body.string("level")?.uppercase()) {
                    "MAIN_GROUP" -> ClassLevel.MAIN_GROUP
                    "SUB_GROUP" -> ClassLevel.SUB_GROUP
                    else -> ClassLevel.LEDGER
                }
                val target = ReclassTarget(
                    level = level,
                    mainGroup = body.string("mainGroup").orEmpty(),
                    name = body.string("name").orEmpty(),
                    subGroup = body.string("subGroup").orEmpty(),
                    nature = body.nature(),
                    openingBalance = body.double("openingBalance"),
                    includeInNetWorth = body.bool("includeInNetWorth")
                )
                summary = service.reclassify(b, item, target)
                    .getOrElse { err -> throw ApiException.badRequest(err.message ?: "Couldn't move it") }
            }
            call.respondJson(buildJsonObject { put("ok", true); put("summary", summary) })
        }

        // ---------------- Income & expense sub-groups and their ledgers
        post("/categories") {
            val body = call.receiveJsonObject()
            write { b ->
                service.saveCategorySubGroup(b, null, body.string("name").orEmpty(), body.categoryType(), body.string("color"), body.string("mainGroup"))
            }
            call.ok(HttpStatusCode.Created)
        }
        put("/categories/{id}") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            write { b ->
                val cat = b.categories.firstOrNull { it.id == id } ?: throw ApiException.notFound("That sub-group no longer exists")
                service.saveCategorySubGroup(
                    b, id, body.string("name") ?: cat.name,
                    if (body.containsKey("type")) body.categoryType() else cat.categoryType(),
                    body.string("color"), body.string("mainGroup")
                )
            }
            call.ok()
        }
        delete("/categories/{id}") {
            val id = call.parameters["id"].orEmpty()
            write { b -> service.deleteCategorySubGroup(b, id) }
            call.ok()
        }
        post("/categories/{id}/ledgers") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            write { b -> service.addCategoryLedger(b, id, body.string("name").orEmpty()) }
            call.ok(HttpStatusCode.Created)
        }
        put("/categories/{id}/ledgers") {
            val id = call.parameters["id"].orEmpty()
            val body = call.receiveJsonObject()
            write { b -> service.renameCategoryLedger(b, id, body.string("oldName").orEmpty(), body.string("newName").orEmpty()) }
            call.ok()
        }
        delete("/categories/{id}/ledgers") {
            val id = call.parameters["id"].orEmpty()
            val name = call.request.queryParameters["name"].orEmpty()
            write { b -> service.deleteCategoryLedger(b, id, name) }
            call.ok()
        }

        // ---------------- Budgets, taggings
        get("/budgets") {
            val bundle = service.snapshot()
            val (from, to) = call.dateRange()
            call.respondJson(budgetReport(bundle, from, to))
        }
        put("/budgets") {
            val body = call.receiveJsonObject()
            write { b ->
                service.setBudget(b, body.string("categoryId").orEmpty(), body.string("ledger"), body.double("limit") ?: throw ApiException.badRequest("Limit must be a number"))
            }
            call.ok()
        }
        put("/taggings") {
            val body = call.receiveJsonObject()
            var changed = 0
            writeLock.withLock {
                changed = service.renameTagging(body.string("oldName").orEmpty(), body.string("newName").orEmpty())
                    .getOrElse { throw ApiException.badRequest(it.message ?: "Could not rename") }
            }
            call.respondJson(buildJsonObject { put("ok", true); put("changed", changed) })
        }

        // ---------------- Statements and exports
        get("/accounts/{id}/statement") {
            val bundle = service.snapshot()
            val (from, to) = call.dateRange()
            call.respondJson(statement(bundle, call.parameters["id"].orEmpty(), from, to))
        }
        get("/export/transactions.csv") {
            val bundle = service.snapshot()
            val (from, to) = call.dateRange()
            call.response.headers.append(HttpHeaders.ContentDisposition, "attachment; filename=\"moneyledger-$from-$to.csv\"")
            call.respondText(csv(bundle, from, to), ContentType.Text.CSV.withParameter("charset", "utf-8"))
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

        get("/reports/networth") {
            val bundle = service.snapshot()
            val yearly = call.request.queryParameters["mode"].equals("yearly", ignoreCase = true)
            call.respondJson(netWorthReport(bundle, yearly))
        }
    }

    // ------------------------------------------------------------------ Reads

    internal fun bootstrap(bundle: LedgerDataBundle): JsonObject = buildJsonObject {
        val entryCounts = HashMap<String, Int>()
        bundle.transactions.forEach { tx ->
            entryCounts.merge(tx.accountId, 1, Int::plus)
            tx.toAccountId?.let { entryCounts.merge(it, 1, Int::plus) }
        }
        putJsonObject("settings") {
            put("currencySymbol", bundle.settings.mainCurrencySymbol)
            put("currencyCode", bundle.settings.mainCurrencyCode)
            put("subcategoryEnabled", bundle.settings.subcategoryEnabled)
        }
        put("today", LedgerFormatters.todayEpochDay())
        put("transactionCount", bundle.transactions.size)
        // Changes whenever anything in the ledger changes, so an open page can skip redrawing.
        put("revision", bundle.hashCode())
        putJsonObject("accounts") {
            put("totalAssets", bundle.totalAssets.money())
            put("totalLiabilities", bundle.totalLiabilities.money())
            put("netWorth", bundle.netTotal.money())
            // The three figures at the top of Accounts: the "Assets" and "Liabilities" main groups only.
            // Other main groups keep their own totals and are not folded into either figure.
            putJsonObject("headline") {
                val totals = bundle.accountHierarchy.map { it.mainGroup to it.subGroups.sumOf { s -> s.subtotal } }
                val assetMains = totals.filter { headlineRole(it.first.name) == AccountNature.ASSET }
                val liabilityMains = totals.filter { headlineRole(it.first.name) == AccountNature.LIABILITY }
                val byName = assetMains.isNotEmpty() || liabilityMains.isNotEmpty()
                val assets = if (byName) assetMains.sumOf { it.second } else bundle.totalAssets
                val liabilities = if (byName) -liabilityMains.sumOf { it.second } else bundle.totalLiabilities
                put("assets", assets.money())
                put("liabilities", liabilities.money())
                put("netWorth", (assets - liabilities).money())
                putJsonArray("others") {
                    if (byName) totals.filter { headlineRole(it.first.name) == null }.forEach { (mg, total) ->
                        addJsonObject { put("id", mg.id); put("name", mg.name); put("total", total.money()) }
                    }
                }
            }
            putJsonObject("tagTotals") { bundle.grandTagTotals.forEach { (k, v) -> put(k, v.money()) } }
            put("untaggedTotal", bundle.grandUntaggedTotal.money())
            putJsonArray("mainGroups") {
                bundle.accountHierarchy.forEach { main ->
                    val nature = main.mainGroup.accountNature()
                    addJsonObject {
                        put("id", main.mainGroup.id)
                        put("name", main.mainGroup.name)
                        put("nature", nature.name)
                        put("total", main.subGroups.sumOf { it.subtotal }.money())
                        putJsonObject("tagTotals") {
                            bundle.allTaggings.forEach { tag -> put(tag, main.subGroups.sumOf { it.tagSubtotals[tag] ?: 0.0 }.money()) }
                        }
                        put("untaggedTotal", main.subGroups.sumOf { it.untaggedSubtotal }.money())
                        putJsonArray("subGroups") {
                            main.subGroups.forEach { section ->
                                addJsonObject {
                                    put("id", section.group.id)
                                    put("name", section.group.name)
                                    put("total", section.subtotal.money())
                                    putJsonObject("tagTotals") { section.tagSubtotals.forEach { (k, v) -> put(k, v.money()) } }
                                    put("untaggedTotal", section.untaggedSubtotal.money())
                                    putJsonArray("ledgers") {
                                        section.accounts.forEach { item ->
                                            addJsonObject {
                                                put("id", item.account.id)
                                                put("name", item.account.name)
                                                put("balance", item.balance.money())
                                                // Tag-wise view: the balance split by tagging, the rest untagged.
                                                putJsonObject("tagBalances") { item.tagBalances.forEach { (k, v) -> put(k, v.money()) } }
                                                put("untaggedBalance", item.untaggedBalance.money())
                                                put("nature", bundle.natureOf(item.account).name)
                                                put("openingBalance", item.account.initialBalance.money())
                                                put("note", item.account.note)
                                                put("includeInNetWorth", item.account.includeInNetWorth)
                                                put("entryCount", entryCounts[item.account.id] ?: 0)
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
        putJsonObject("archived") {
            putJsonArray("mainGroups") {
                bundle.mainGroups.filter { it.archived }.forEach { addJsonObject { put("id", it.id); put("name", it.name) } }
            }
            putJsonArray("subGroups") {
                bundle.accountGroups.filter { it.archived }.forEach { addJsonObject { put("id", it.id); put("name", it.name) } }
            }
            putJsonArray("ledgers") {
                bundle.accounts.filter { it.archived }.forEach { acc ->
                    addJsonObject {
                        put("id", acc.id)
                        put("name", acc.name)
                        put("balance", (bundle.accountBalances[acc.id] ?: acc.initialBalance).money())
                    }
                }
            }
        }
        putJsonArray("budgets") {
            bundle.budgets.forEach { b ->
                addJsonObject {
                    put("id", b.id)
                    put("categoryId", b.categoryId)
                    put("ledger", b.normalizedSubcategory())
                    put("limit", b.monthlyLimit.money())
                }
            }
        }
    }

    private fun categoryTree(bundle: LedgerDataBundle): JsonObject = buildJsonObject {
        // Count once for all categories instead of scanning every entry for each of them.
        val entryCounts = HashMap<String, Int>()
        val ledgerCounts = HashMap<String, HashMap<String, Int>>()
        bundle.transactions.forEach { tx ->
            val catId = tx.categoryId ?: return@forEach
            entryCounts.merge(catId, 1, Int::plus)
            tx.subcategory?.trim()?.lowercase()?.let { ledger ->
                ledgerCounts.getOrPut(catId) { HashMap() }.merge(ledger, 1, Int::plus)
            }
        }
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
                                        put("mainGroup", cat.mainGroupName())
                                        put("entryCount", entryCounts[cat.id] ?: 0)
                                        putJsonArray("ledgers") { cat.subcategories.forEach { add(it) } }
                                        putJsonObject("ledgerCounts") {
                                            val counts = ledgerCounts[cat.id].orEmpty()
                                            cat.subcategories.forEach { put(it, counts[it.trim().lowercase()] ?: 0) }
                                        }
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
                    (if (tx.amount < 0) "-" else "") + LedgerFormatters.formatAmount(tx.amount, includeSymbol = false)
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
        val shareBase = rows.sumOf { it.third.coerceAtLeast(0.0) }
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
                        put("share", if (amount > 0) (amount / shareBase * 1000).let { kotlin.math.round(it) / 10.0 } else 0.0)
                        put("count", txs.size)
                        putJsonArray("ledgers") {
                            txs.groupBy { it.subcategory?.trim()?.takeIf { s -> s.isNotEmpty() } ?: "(no ledger)" }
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

    // ------------------------------------------------------------------ Structure helpers

    private suspend fun write(block: suspend (LedgerDataBundle) -> Result<Unit>) {
        writeLock.withLock { block(service.snapshot()).orFail() }
    }

    private suspend fun ApplicationCall.ok(status: HttpStatusCode = HttpStatusCode.OK) =
        respondJson(buildJsonObject { put("ok", true) }, status)

    private fun reclassSource(b: LedgerDataBundle, body: JsonObject): ReclassSource {
        val id = body.string("id").orEmpty()
        return when (body.string("kind")) {
            "main" -> ReclassSource.AccountMainGroup(
                b.effectiveMainGroups.firstOrNull { it.id == id } ?: throw ApiException.notFound("That main group no longer exists")
            )
            "sub" -> ReclassSource.AccountSubGroup(
                b.accountGroups.firstOrNull { it.id == id } ?: throw ApiException.notFound("That sub-group no longer exists")
            )
            "ledger" -> ReclassSource.AccountLedger(
                b.accounts.firstOrNull { it.id == id } ?: throw ApiException.notFound("That ledger no longer exists")
            )
            "category" -> ReclassSource.IncomeExpenseSubGroup(
                b.categories.firstOrNull { it.id == id } ?: throw ApiException.notFound("That sub-group no longer exists")
            )
            "category-ledger" -> {
                val cat = b.categories.firstOrNull { it.id == id } ?: throw ApiException.notFound("That sub-group no longer exists")
                val ledger = body.string("ledger").orEmpty()
                ReclassSource.IncomeExpenseLedger(cat.id, ledger)
            }
            else -> throw ApiException.badRequest("Unknown item to move")
        }
    }

    private fun JsonObject.nature(): AccountNature? = when (string("nature")?.uppercase()) {
        "ASSET" -> AccountNature.ASSET
        "LIABILITY" -> AccountNature.LIABILITY
        else -> null
    }

    private fun JsonObject.categoryType(): CategoryType = when (string("type")?.uppercase()) {
        "INCOME" -> CategoryType.INCOME
        "EXPENSE" -> CategoryType.EXPENSE
        else -> throw ApiException.badRequest("Type must be Income or Expense")
    }

    internal fun budgetReport(bundle: LedgerDataBundle, from: Long, to: Long): JsonObject {
        val expenses = bundle.transactions.filter { it.epochDay in from..to && it.txType() == TransactionType.EXPENSE }
        val spentByCategory = expenses.groupBy { it.categoryId.orEmpty() }
        return buildJsonObject {
            put("from", from)
            put("to", to)
            var totalLimit = 0.0
            var totalSpent = 0.0
            putJsonArray("items") {
                bundle.categories.filter { it.categoryType() == CategoryType.EXPENSE }
                    .sortedWith(compareBy({ it.mainGroupName().lowercase() }, { it.sortOrder }))
                    .forEach { cat ->
                        val txs = spentByCategory[cat.id].orEmpty()
                        val spent = txs.sumOf { it.amount }
                        val catBudget = bundle.budgets.firstOrNull { it.categoryId == cat.id && it.normalizedSubcategory() == null }
                        totalSpent += spent
                        totalLimit += catBudget?.monthlyLimit ?: 0.0
                        addJsonObject {
                            put("categoryId", cat.id)
                            put("name", cat.name)
                            put("mainGroup", cat.mainGroupName())
                            put("color", cat.colorHex)
                            put("spent", spent.money())
                            put("limit", catBudget?.monthlyLimit?.money())
                            putJsonArray("ledgers") {
                                cat.subcategories.forEach { ledger ->
                                    val ledgerSpent = txs.filter { it.subcategory?.trim().equals(ledger.trim(), true) }.sumOf { it.amount }
                                    val b = bundle.budgets.firstOrNull { it.categoryId == cat.id && it.normalizedSubcategory()?.equals(ledger.trim(), true) == true }
                                    addJsonObject {
                                        put("name", ledger)
                                        put("spent", ledgerSpent.money())
                                        put("limit", b?.monthlyLimit?.money())
                                    }
                                }
                            }
                        }
                    }
            }
            put("totalLimit", totalLimit.money())
            put("totalSpent", totalSpent.money())
        }
    }

    /**
     * Net worth at the end of each month (or year), the same way the phone's Net Worth report works:
     * only accounts included in net worth, liabilities shown as positive amounts owed.
     * Each point also carries the balance per sub-group so the page can show what moved.
     */
    internal fun netWorthReport(bundle: LedgerDataBundle, yearly: Boolean): JsonObject {
        val included = bundle.netWorthIncludedAccounts
        val includedIds = included.map { it.id }.toSet()
        val running = included.associate { it.id to it.initialBalance }.toMutableMap()
        val sorted = bundle.transactionsSortedChronological
        val today = LedgerFormatters.todayEpochDay()
        val lastDay = maxOf(today, sorted.lastOrNull()?.epochDay ?: today)
        val endYear = LedgerFormatters.epochDayYear(lastDay)
        val endMonth = LedgerFormatters.epochDayMonth(lastDay)
        val firstDay = sorted.firstOrNull()?.epochDay
        // (label, cutoff epoch day)
        val periods: List<Pair<String, Long>> = if (yearly) {
            val start = minOf(endYear - 5, firstDay?.let { LedgerFormatters.epochDayYear(it) } ?: endYear).coerceAtLeast(endYear - 25)
            (start..endYear).map { y -> "$y" to LedgerFormatters.calendarToEpochDay(y, 11, 31) }
        } else {
            val endIdx = endYear * 12 + endMonth
            val firstIdx = firstDay?.let { LedgerFormatters.epochDayYear(it) * 12 + LedgerFormatters.epochDayMonth(it) } ?: endIdx
            val start = minOf(endIdx - 11, firstIdx).coerceAtLeast(endIdx - 240)
            (start..endIdx).map { idx ->
                val y = idx / 12
                val m = idx % 12
                "$y-${(m + 1).toString().padStart(2, '0')}" to LedgerFormatters.calendarToEpochDay(y, m, LedgerFormatters.daysInMonth(y, m))
            }
        }
        val groupOf = bundle.accountGroups.associateBy { it.id }
        var i = 0
        return buildJsonObject {
            put("mode", if (yearly) "yearly" else "monthly")
            putJsonArray("points") {
                periods.forEach { (label, cutoff) ->
                    while (i < sorted.size && sorted[i].epochDay <= cutoff) {
                        val tx = sorted[i]
                        when (tx.txType()) {
                            TransactionType.INCOME -> if (tx.accountId in includedIds) running.merge(tx.accountId, tx.amount, Double::plus)
                            TransactionType.EXPENSE -> if (tx.accountId in includedIds) running.merge(tx.accountId, -tx.amount, Double::plus)
                            TransactionType.TRANSFER -> {
                                if (tx.accountId in includedIds) running.merge(tx.accountId, -(tx.amount + tx.feeAmount), Double::plus)
                                tx.toAccountId?.let { if (it in includedIds) running.merge(it, tx.amount, Double::plus) }
                            }
                        }
                        i++
                    }
                    var assets = 0.0
                    var liabilities = 0.0
                    val bySubGroup = LinkedHashMap<String, Double>()
                    included.forEach { acc ->
                        val bal = running[acc.id] ?: acc.initialBalance
                        if (bundle.natureOf(acc) == AccountNature.ASSET) assets += bal else liabilities -= bal
                        val groupName = groupOf[acc.groupId]?.name ?: "Other"
                        bySubGroup.merge(groupName, bal, Double::plus)
                    }
                    addJsonObject {
                        put("period", label)
                        put("cutoff", cutoff)
                        put("assets", assets.money())
                        put("liabilities", liabilities.money())
                        put("net", (assets - liabilities).money())
                        putJsonArray("groups") {
                            bySubGroup.forEach { (name, bal) ->
                                addJsonObject {
                                    put("name", name)
                                    put("balance", bal.money())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    internal fun statement(bundle: LedgerDataBundle, accountId: String, from: Long, to: Long): JsonObject {
        val account = bundle.accounts.firstOrNull { it.id == accountId } ?: throw ApiException.notFound("That account no longer exists")
        fun delta(tx: LedgerTransaction): Double = when (tx.txType()) {
            TransactionType.INCOME -> if (tx.accountId == accountId) tx.amount else 0.0
            TransactionType.EXPENSE -> if (tx.accountId == accountId) -tx.amount else 0.0
            TransactionType.TRANSFER -> (if (tx.accountId == accountId) -(tx.amount + tx.feeAmount) else 0.0) +
                (if (tx.toAccountId == accountId) tx.amount else 0.0)
        }
        val touching = bundle.transactionsSortedChronological.filter { it.accountId == accountId || it.toAccountId == accountId }
        val opening = account.initialBalance + touching.filter { it.epochDay < from }.sumOf { delta(it) }
        var running = opening
        var moneyIn = 0.0
        var moneyOut = 0.0
        val rows = touching.filter { it.epochDay in from..to }.map { tx ->
            val d = delta(tx)
            running += d
            if (d >= 0) moneyIn += d else moneyOut -= d
            Triple(tx, d, running)
        }
        val list = transactions(bundle, from, to, "")["items"]!!.let { it as kotlinx.serialization.json.JsonArray }
            .associateBy { (it as JsonObject).string("id") }
        return buildJsonObject {
            put("accountId", account.id)
            put("name", account.name)
            put("from", from)
            put("to", to)
            put("opening", opening.money())
            put("closing", running.money())
            put("in", moneyIn.money())
            put("out", moneyOut.money())
            putJsonArray("items") {
                rows.asReversed().forEach { (tx, d, bal) ->
                    val base = list[tx.id] as? JsonObject ?: return@forEach
                    add(JsonObject(base + mapOf("delta" to kotlinx.serialization.json.JsonPrimitive(d.money()), "balance" to kotlinx.serialization.json.JsonPrimitive(bal.money()))))
                }
            }
        }
    }

    internal fun csv(bundle: LedgerDataBundle, from: Long, to: Long): String {
        val accounts = bundle.accounts.associateBy { it.id }
        val categories = bundle.categories.associateBy { it.id }
        fun cell(v: Any?): String {
            val text = v?.toString().orEmpty()
            // Leading = + - @ would run as a formula in Excel; quote them as text.
            val safe = if (text.isNotEmpty() && text[0] in "=+-@" && text.toDoubleOrNull() == null) "'$text" else text
            return "\"" + safe.replace("\"", "\"\"") + "\""
        }
        val isoDate = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val sb = StringBuilder("\uFEFF")
        sb.append(listOf("Date", "Type", "Amount", "Fee", "Account", "To account", "Sub-group", "Ledger", "Note 1", "Note 2", "Tagging", "To tagging", "Description", "Favourite").joinToString(",") { cell(it) }).append("\r\n")
        bundle.transactionsSortedChronological.filter { it.epochDay in from..to }.forEach { tx ->
            sb.append(listOf(
                isoDate.format(java.util.Date(tx.epochDay * 86_400_000L)), tx.txType().name.lowercase().replaceFirstChar { it.uppercase() },
                "%.2f".format(java.util.Locale.US, tx.amount), if (tx.feeAmount > 0) "%.2f".format(java.util.Locale.US, tx.feeAmount) else "",
                accounts[tx.accountId]?.name, tx.toAccountId?.let { accounts[it]?.name }, categories[tx.categoryId]?.name, tx.subcategory,
                tx.note, tx.note2, tx.effectiveTagging(), tx.effectiveToTagging(), tx.description, if (tx.favorite) "Yes" else ""
            ).joinToString(",") { cell(it) }).append("\r\n")
        }
        return sb.toString()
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

    /** Main groups called Assets or Liabilities make the headline figures; null for any other name. */
    private fun headlineRole(name: String): AccountNature? = when (name.trim().lowercase()) {
        "assets", "asset" -> AccountNature.ASSET
        "liabilities", "liability" -> AccountNature.LIABILITY
        else -> null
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
