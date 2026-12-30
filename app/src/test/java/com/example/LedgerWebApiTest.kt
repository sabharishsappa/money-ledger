package com.example

import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Budget
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.FinanceNote
import com.example.data.LedgerDataSource
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.TransactionType
import com.example.data.UserSettings
import com.example.domain.LedgerService
import com.example.util.LedgerBackupSnapshot
import com.example.util.LedgerFormatters
import com.example.web.LedgerWebApi
import com.sappa.lanserver.LAN_REQUEST_HEADER
import com.sappa.lanserver.LanServerConfig
import com.sappa.lanserver.PinSessions
import com.sappa.lanserver.lanServerModule
import com.sappa.lanserver.WebAssets
import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Wi-Fi web API and the shared ledger rules, against an in-memory data source. */
class LedgerWebApiTest {

    private val day = LedgerFormatters.calendarToEpochDay(2026, 11, 9)

    private fun newSource() = FakeLedgerSource().apply {
        mainGroups.value = listOf(
            MainAccountGroup(id = "mg_assets", name = "Assets", nature = AccountNature.ASSET.name, sortOrder = 0),
            MainAccountGroup(id = "mg_liabilities", name = "Liabilities", nature = AccountNature.LIABILITY.name, sortOrder = 1)
        )
        groups.value = listOf(AccountGroup(id = "g_bank", mainGroupId = "mg_assets", name = "Bank Accounts"))
        accounts.value = listOf(
            Account(id = "a_bank", groupId = "g_bank", name = "HDFC Bank", initialBalance = 1000.0),
            Account(id = "a_cash", groupId = "g_bank", name = "Cash Wallet"),
            Account(id = "a_old", groupId = "g_bank", name = "Old Account", archived = true)
        )
        categories.value = listOf(
            Category(id = "c_food", name = "Food", type = CategoryType.EXPENSE.name, subcategories = listOf("Groceries", "Restaurants"), mainGroup = "Lifestyle"),
            Category(id = "c_salary", name = "Salary", type = CategoryType.INCOME.name, subcategories = listOf("Acme"))
        )
        transactions.value = listOf(
            LedgerTransaction(
                id = "tx_rent", type = TransactionType.EXPENSE.name, amount = 250.0, epochDay = day,
                accountId = "a_bank", categoryId = "c_food", subcategory = "Groceries", note = "Big Basket",
                repeatFrequency = "MONTHLY"
            )
        )
    }

    private fun expense(amount: Double = 10.0, account: String = "a_bank", category: String? = "c_food", ledger: String? = null) =
        LedgerTransaction(type = TransactionType.EXPENSE.name, amount = amount, epochDay = day, accountId = account, categoryId = category, subcategory = ledger)

    // ------------------------------------------------------------ LedgerService rules

    @Test
    fun serviceChecksEntriesAgainstTheLedger() = runBlocking {
        val service = LedgerService(newSource(), "u")
        val bundle = service.snapshot()
        assertNull(service.validateTransaction(expense(ledger = "Groceries"), bundle))
        assertEquals("Amount can't be zero", service.validateTransaction(expense(amount = 0.0), bundle))
        assertNull("a refund can be entered as a negative expense", service.validateTransaction(expense(amount = -50.0), bundle))
        assertEquals("Amount is too large", service.validateTransaction(expense(amount = -2e12), bundle))
        assertEquals("That account no longer exists", service.validateTransaction(expense(account = "nope"), bundle))
        assertEquals("\"Old Account\" is archived", service.validateTransaction(expense(account = "a_old"), bundle))
        assertEquals("\"Salary\" is an income sub-group", service.validateTransaction(expense(category = "c_salary"), bundle))
        assertEquals("\"Pizza\" is not a ledger of \"Food\"", service.validateTransaction(expense(ledger = "Pizza"), bundle))
        val selfTransfer = LedgerTransaction(type = TransactionType.TRANSFER.name, amount = 5.0, epochDay = day, accountId = "a_bank", toAccountId = "a_bank")
        assertEquals(LedgerService.SAME_ACCOUNT_MESSAGE, service.validateTransaction(selfTransfer))
        // Within one account: allowed only between two different taggings.
        assertEquals(LedgerService.SAME_ACCOUNT_MESSAGE, service.validateTransaction(selfTransfer.copy(tagging = "Home")))
        assertEquals(LedgerService.SAME_ACCOUNT_MESSAGE, service.validateTransaction(selfTransfer.copy(tagging = "Home", toTagging = "home")))
        assertNull(service.validateTransaction(selfTransfer.copy(tagging = "Home", toTagging = "Office")))
        assertNull(service.validateTransaction(selfTransfer.copy(tagging = "Home", toTagging = "Office"), bundle))
    }

    @Test
    fun serviceStoresTheLedgerNameAsConfigured() = runBlocking {
        val source = newSource()
        val service = LedgerService(source, "u")
        service.saveTransaction(null, expense(ledger = "groceries"), service.snapshot()).getOrThrow()
        assertEquals("Groceries", source.transactions.value.last().subcategory)
    }

    @Test
    fun serviceBlocksDeletingLedgersInUse() = runBlocking {
        val service = LedgerService(newSource(), "u")
        val bundle = service.snapshot()
        assertTrue(service.deleteAccountLedger(bundle, "a_bank").isFailure)
        assertTrue(service.deleteAccountLedger(bundle, "a_cash").isSuccess)
        assertEquals("Move or delete its ledgers first", service.accountSubGroupDeleteBlocker(bundle, "g_bank"))
    }

    // ------------------------------------------------------------ HTTP API

    private val config = LanServerConfig(appName = "MoneyLedger", pin = "135790")

    private fun withApi(source: FakeLedgerSource, block: suspend (HttpClient) -> Unit) = testApplication {
        val api = LedgerWebApi(LedgerService(source, "u"))
        application { lanServerModule(config, PinSessions(config), WebAssets { null }) { api.install(this) } }
        val client = createClient { install(HttpCookies) }
        client.post("/api/login") {
            header(LAN_REQUEST_HEADER, "1")
            contentType(ContentType.Application.Json)
            setBody("""{"pin":"135790"}""")
        }
        block(client)
    }

    private suspend fun HttpClient.json(path: String): JsonObject =
        Json.parseToJsonElement(get(path).bodyAsText()).jsonObject

    private suspend fun HttpClient.send(method: String, path: String, body: String) = when (method) {
        "PUT" -> put(path) { header(LAN_REQUEST_HEADER, "1"); contentType(ContentType.Application.Json); setBody(body) }
        else -> post(path) { header(LAN_REQUEST_HEADER, "1"); contentType(ContentType.Application.Json); setBody(body) }
    }

    @Test
    fun bootstrapHasTheAccountTreeAndCategories() {
        withApi(newSource()) { client ->
            val boot = client.json("/api/bootstrap")
            val mainGroups = boot["accounts"]!!.jsonObject["mainGroups"]!!.jsonArray
            assertEquals("Assets", mainGroups[0].jsonObject["name"]!!.jsonPrimitive.content)
            val ledgers = mainGroups[0].jsonObject["subGroups"]!!.jsonArray[0].jsonObject["ledgers"]!!.jsonArray
            assertEquals(listOf("HDFC Bank", "Cash Wallet"), ledgers.map { it.jsonObject["name"]!!.jsonPrimitive.content })
            // 1000 opening balance minus the 250 expense.
            assertEquals(750.0, ledgers[0].jsonObject["balance"]!!.jsonPrimitive.content.toDouble(), 0.001)
            // Tag-wise view: the tagging split plus the untagged part adds up to the balance.
            val hdfc = ledgers[0].jsonObject
            val split = hdfc["tagBalances"]!!.jsonObject.values.sumOf { it.jsonPrimitive.content.toDouble() } +
                hdfc["untaggedBalance"]!!.jsonPrimitive.content.toDouble()
            assertEquals(750.0, split, 0.001)
            val expense = boot["categories"]!!.jsonObject["expense"]!!.jsonArray
            assertEquals("Lifestyle", expense[0].jsonObject["name"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun addEditAndDeleteAnEntry() {
        val source = newSource()
        withApi(source) { client ->
            val created = client.send(
                "POST", "/api/transactions",
                """{"type":"EXPENSE","amount":"1,299.50","epochDay":$day,"accountId":"a_bank","categoryId":"c_food","subcategory":"Restaurants","note":"Dinner"}"""
            )
            assertEquals(HttpStatusCode.Created, created.status)
            val list = client.json("/api/transactions?from=$day&to=$day")
            assertEquals(2, list["count"]!!.jsonPrimitive.content.toInt())
            assertEquals(1549.5, list["expense"]!!.jsonPrimitive.content.toDouble(), 0.001)

            // A partial edit keeps the fields it doesn't mention (here: the repeat rule).
            val edited = client.send("PUT", "/api/transactions/tx_rent", """{"amount":300,"note":"Big Basket weekly"}""")
            assertEquals(HttpStatusCode.OK, edited.status)
            val rent = source.transactions.value.first { it.id == "tx_rent" }
            assertEquals(300.0, rent.amount, 0.001)
            assertEquals("MONTHLY", rent.repeatFrequency)
            assertEquals("Groceries", rent.subcategory)

            assertEquals(HttpStatusCode.OK, client.delete("/api/transactions/tx_rent") { header(LAN_REQUEST_HEADER, "1") }.status)
            assertNull(source.transactions.value.firstOrNull { it.id == "tx_rent" })
        }
    }

    @Test
    fun invalidEntriesGetAReadableError() {
        withApi(newSource()) { client ->
            val res = client.send("POST", "/api/transactions", """{"type":"TRANSFER","amount":50,"epochDay":$day,"accountId":"a_bank","toAccountId":"a_bank"}""")
            assertEquals(HttpStatusCode.BadRequest, res.status)
            assertTrue(res.bodyAsText().contains("two different accounts"))
            val missing = client.send("PUT", "/api/transactions/nope", """{"amount":5}""")
            assertEquals(HttpStatusCode.NotFound, missing.status)
        }
    }

    @Test
    fun categoryReportSplitsBySubGroupAndLedger() {
        withApi(newSource()) { client ->
            val report = client.json("/api/reports/categories?from=$day&to=$day&type=EXPENSE")
            assertEquals(250.0, report["total"]!!.jsonPrimitive.content.toDouble(), 0.001)
            val item = report["items"]!!.jsonArray[0].jsonObject
            assertEquals("Food", item["name"]!!.jsonPrimitive.content)
            assertEquals("Groceries", item["ledgers"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
            val monthly = client.json("/api/reports/monthly?year=2026")
            assertEquals(12, monthly["months"]!!.jsonArray.size)
            assertNotNull(monthly["months"]!!.jsonArray[11].jsonObject["expense"])
        }
    }

    @Test
    fun netWorthReportTracksEachMonthEnd() {
        withApi(newSource()) { client ->
            val points = client.json("/api/reports/networth?mode=monthly")["points"]!!.jsonArray.map { it.jsonObject }
            fun net(period: String) = points.first { it["period"]!!.jsonPrimitive.content == period }["net"]!!.jsonPrimitive.content.toDouble()
            // Opening balance 1000 before the December expense, 750 after it.
            assertEquals(1000.0, net("2026-11"), 0.001)
            assertEquals(750.0, net("2026-12"), 0.001)
            val yearly = client.json("/api/reports/networth?mode=yearly")["points"]!!.jsonArray
            assertTrue(yearly.any { it.jsonObject["period"]!!.jsonPrimitive.content == "2026" })
        }
    }

    @Test
    fun itemsMoveUpAndDownAmongTheirSiblings() = runBlocking {
        val source = newSource()
        val service = LedgerService(source, "u")
        // HDFC Bank, then Cash Wallet: move Cash Wallet up.
        service.move(service.snapshot(), LedgerService.OrderKind.ACCOUNT_LEDGER, "a_cash", up = true).getOrThrow()
        val order = source.accounts.value.filter { it.groupId == "g_bank" && !it.archived }.sortedBy { it.sortOrder }.map { it.id }
        assertEquals(listOf("a_cash", "a_bank"), order)
        // Liabilities above Assets.
        service.move(service.snapshot(), LedgerService.OrderKind.MAIN_GROUP, "mg_liabilities", up = true).getOrThrow()
        assertEquals("mg_liabilities", source.mainGroups.value.minByOrNull { it.sortOrder }!!.id)
        // The first item can't go further up: nothing changes, no error.
        assertTrue(service.move(service.snapshot(), LedgerService.OrderKind.MAIN_GROUP, "mg_liabilities", up = true).isSuccess)
    }

    @Test
    fun ledgerMovesFromAccountsToExpensesAndBack() = runBlocking {
        val source = newSource()
        source.transactions.value = source.transactions.value + LedgerTransaction(
            id = "tx_move", type = TransactionType.TRANSFER.name, amount = 40.0, epochDay = day, accountId = "a_bank", toAccountId = "a_cash"
        )
        val service = LedgerService(source, "u")
        val bundle = service.snapshot()
        // Cash Wallet becomes an expense ledger: the transfer into it becomes an expense paid from HDFC Bank.
        service.reclassify(
            bundle,
            com.example.viewmodel.ReclassSource.AccountLedger(bundle.accounts.first { it.id == "a_cash" }),
            com.example.viewmodel.ReclassTarget(level = com.example.viewmodel.ClassLevel.LEDGER, mainGroup = "Expenses", name = "Pocket money", subGroup = "Food")
        ).getOrThrow()
        val moved = source.transactions.value.first { it.id == "tx_move" }
        assertEquals(TransactionType.EXPENSE.name, moved.type)
        assertEquals("a_bank", moved.accountId)
        assertNull(source.accounts.value.firstOrNull { it.id == "a_cash" })
    }

    @Test
    fun webMovesAndReorders() {
        val source = newSource()
        withApi(source) { client ->
            val order = client.send("PUT", "/api/structure/order", """{"kind":"ledger","id":"a_cash","direction":"up"}""")
            assertEquals(HttpStatusCode.OK, order.status)
            val move = client.send("POST", "/api/structure/reclassify", """{"kind":"category-ledger","id":"c_food","ledger":"Restaurants","level":"LEDGER","mainGroup":"Assets","subGroup":"Bank Accounts","name":"Restaurants"}""")
            assertEquals(HttpStatusCode.OK, move.status)
            assertTrue(source.accounts.value.any { it.name == "Restaurants" })
            val bad = client.send("PUT", "/api/structure/order", """{"kind":"ledger","id":"a_cash","direction":"sideways"}""")
            assertEquals(HttpStatusCode.BadRequest, bad.status)
        }
    }

    @Test
    fun headlineCountsOnlyTheAssetsAndLiabilitiesGroups() {
        val source = newSource().apply {
            mainGroups.value = mainGroups.value + MainAccountGroup(id = "mg_other", name = "Investments", nature = AccountNature.ASSET.name, sortOrder = 2)
            groups.value = groups.value + AccountGroup(id = "g_funds", mainGroupId = "mg_other", name = "Funds")
            accounts.value = accounts.value + Account(id = "a_fund", groupId = "g_funds", name = "Index fund", initialBalance = 500.0)
        }
        withApi(source) { client ->
            val head = client.json("/api/bootstrap")["accounts"]!!.jsonObject["headline"]!!.jsonObject
            // HDFC Bank 1000 - 250 rent = 750; the Investments group stays out of the Assets figure.
            assertEquals(750.0, head["assets"]!!.jsonPrimitive.content.toDouble(), 0.001)
            assertEquals(750.0, head["netWorth"]!!.jsonPrimitive.content.toDouble(), 0.001)
            assertEquals("Investments", head["others"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
        }
    }
}

/** Just enough of a data source for the web API: keeps everything in memory. */
private class FakeLedgerSource : LedgerDataSource {
    val settings = MutableStateFlow(UserSettings(id = "u", userId = "u", seeded = true))
    val mainGroups = MutableStateFlow(emptyList<MainAccountGroup>())
    val groups = MutableStateFlow(emptyList<AccountGroup>())
    val accounts = MutableStateFlow(emptyList<Account>())
    val categories = MutableStateFlow(emptyList<Category>())
    val transactions = MutableStateFlow(emptyList<LedgerTransaction>())
    private var nextId = 1

    override fun observeSettings(userId: String): Flow<UserSettings> = settings
    override fun observeMainGroups(userId: String): Flow<List<MainAccountGroup>> = mainGroups
    override fun observeAccountGroups(userId: String): Flow<List<AccountGroup>> = groups
    override fun observeAccounts(userId: String): Flow<List<Account>> = accounts
    override fun observeCategories(userId: String): Flow<List<Category>> = categories
    override fun observeTransactions(userId: String): Flow<List<LedgerTransaction>> = transactions
    override fun observeBudgets(userId: String): Flow<List<Budget>> = MutableStateFlow(emptyList())
    override fun observeNotes(userId: String): Flow<List<FinanceNote>> = MutableStateFlow(emptyList())
    override suspend fun ensureInitialized(userId: String) = Result.success(Unit)

    override suspend fun updateSettings(
        userId: String, mainCurrencyCode: String, mainCurrencySymbol: String, subcategoryEnabled: Boolean,
        startScreen: String, monthlyStartDate: Long, weeklyStartDay: String
    ) = Result.success(Unit)

    override suspend fun saveMainGroup(userId: String, existingId: String?, name: String, nature: AccountNature, sortOrder: Long): Result<Unit> {
        val id = existingId ?: "mg_${nextId++}"
        val old = mainGroups.value.firstOrNull { it.id == id }
        val next = (old ?: MainAccountGroup(id = id)).copy(name = name, nature = nature.name, sortOrder = sortOrder)
        mainGroups.value = (mainGroups.value.filterNot { it.id == id } + next).sortedBy { it.sortOrder }
        return Result.success(Unit)
    }
    override suspend fun setMainGroupArchived(userId: String, mainGroupId: String, archived: Boolean) = Result.success(Unit)
    override suspend fun deleteMainGroup(userId: String, mainGroupId: String): Result<Unit> {
        mainGroups.value = mainGroups.value.filterNot { it.id == mainGroupId }
        return Result.success(Unit)
    }
    override suspend fun saveAccountGroup(userId: String, existingId: String?, name: String, groupType: AccountNature, sortOrder: Long, mainGroupId: String): Result<Unit> {
        val id = existingId ?: "g_${nextId++}"
        val old = groups.value.firstOrNull { it.id == id }
        val next = (old ?: AccountGroup(id = id)).copy(name = name, groupType = groupType.name, sortOrder = sortOrder, mainGroupId = mainGroupId)
        groups.value = (groups.value.filterNot { it.id == id } + next).sortedBy { it.sortOrder }
        return Result.success(Unit)
    }
    override suspend fun setAccountGroupArchived(userId: String, groupId: String, archived: Boolean) = Result.success(Unit)
    override suspend fun deleteAccountGroup(userId: String, groupId: String): Result<Unit> {
        groups.value = groups.value.filterNot { it.id == groupId }
        return Result.success(Unit)
    }
    override suspend fun saveAccount(
        userId: String, existingId: String?, groupId: String, name: String, initialBalance: Double,
        accountType: AccountNature, note: String?, sortOrder: Long, includeInNetWorth: Boolean
    ): Result<Unit> {
        val id = existingId ?: "a_${nextId++}"
        val old = accounts.value.firstOrNull { it.id == id }
        val next = (old ?: Account(id = id)).copy(
            groupId = groupId, name = name, initialBalance = initialBalance, accountType = accountType.name,
            note = note, sortOrder = sortOrder, includeInNetWorth = includeInNetWorth
        )
        accounts.value = (accounts.value.filterNot { it.id == id } + next).sortedBy { it.sortOrder }
        return Result.success(Unit)
    }
    override suspend fun setAccountArchived(userId: String, accountId: String, archived: Boolean) = Result.success(Unit)
    override suspend fun deleteAccount(userId: String, accountId: String): Result<Unit> {
        accounts.value = accounts.value.filterNot { it.id == accountId }
        return Result.success(Unit)
    }
    override suspend fun saveCategory(
        userId: String, existingId: String?, name: String, type: CategoryType, colorHex: String,
        subcategories: List<String>, sortOrder: Long, mainGroup: String?
    ): Result<Unit> {
        val id = existingId ?: "c_${nextId++}"
        val old = categories.value.firstOrNull { it.id == id }
        val next = (old ?: Category(id = id)).copy(
            name = name, type = type.name, colorHex = colorHex, subcategories = subcategories,
            sortOrder = sortOrder, mainGroup = mainGroup.orEmpty()
        )
        categories.value = (categories.value.filterNot { it.id == id } + next).sortedBy { it.sortOrder }
        return Result.success(Unit)
    }
    override suspend fun deleteCategory(userId: String, categoryId: String): Result<Unit> {
        categories.value = categories.value.filterNot { it.id == categoryId }
        return Result.success(Unit)
    }

    override suspend fun saveTransaction(userId: String, existingId: String?, tx: LedgerTransaction): Result<Unit> {
        val id = existingId ?: "tx_${nextId++}"
        transactions.value = transactions.value.filterNot { it.id == id } + tx.copy(id = id)
        return Result.success(Unit)
    }

    override suspend fun deleteTransaction(userId: String, transactionId: String): Result<Unit> {
        transactions.value = transactions.value.filterNot { it.id == transactionId }
        return Result.success(Unit)
    }

    override suspend fun renameTagging(userId: String, oldTag: String, newTag: String) = Result.success(0)
    override suspend fun saveBudget(userId: String, categoryId: String, monthlyLimit: Double, subcategory: String?) = Result.success(Unit)
    override suspend fun deleteBudget(userId: String, budgetId: String) = Result.success(Unit)
    override suspend fun saveNote(userId: String, existingId: String?, title: String, content: String, pinned: Boolean) = Result.success(Unit)
    override suspend fun deleteNote(userId: String, noteId: String) = Result.success(Unit)
    override suspend fun restoreFullBackup(userId: String, snapshot: LedgerBackupSnapshot) = Result.success(Unit)
}
