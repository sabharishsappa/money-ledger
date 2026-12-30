package com.example

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import com.example.data.CategoryType
import androidx.compose.ui.test.hasContentDescription
import android.graphics.Bitmap
import android.os.Looper
import android.graphics.Canvas
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import org.robolectric.Shadows.shadowOf
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AccountNature
import com.example.data.LedgerTransaction
import com.example.data.LocalLedgerDatabase
import com.example.data.LocalRoomLedgerRepository
import com.example.data.TransactionType
import com.example.ui.screens.AppNavigation
import com.example.ui.screens.LOCAL_TESTING_USER_ID
import com.example.ui.theme.MoneyLedgerTheme
import com.example.util.AppThemeMode
import com.example.util.AppearanceManager
import com.example.util.LedgerViewPrefs
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the main screens with realistic demo data and writes PNGs to app/build/screenshots so the
 * UI can be reviewed (CI uploads them as an artifact). Capture failures are logged, never fatal.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h860dp-xhdpi")
class ScreenshotTour {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File(System.getProperty("user.dir") ?: ".", "build/screenshots").apply { mkdirs() }
    private val log = StringBuilder()

    @Test
    fun tour() {
        val context = rule.activity.applicationContext
        AppearanceManager.init(context)
        LedgerViewPrefs.init(context)
        AppearanceManager.setThemeMode(context, AppThemeMode.DARK)
        seed(context)

        rule.mainClock.autoAdvance = false
        rule.setContent {
            val appearance by AppearanceManager.state.collectAsStateWithLifecycle()
            MoneyLedgerTheme(appearance = appearance) { AppNavigation() }
        }
        waitForText("Blue Tokai")
        settle()

        step("dark_01_transactions") {}
        step("dark_01b_empty_month") { clickText("Mar") }
        // Not clickText("Dec"): scrolling to a pill the strip has already moved past never returns.
        clickTag("month_strip_today")
        settle()
        step("dark_02_add_entry") { clickText("New entry") }
        step("dark_02b_negative_amount") {
            clickTag("tx_amount_sign")
            typeInto("tx_amount_input", "-125000")
        }
        step("dark_03_add_entry_transfer") { clickTag("tx_type_transfer") }
        back()
        step("dark_04_accounts") { clickTag("bottom_tab_accounts") }
        step("dark_04a_account_search") {
            clickTag("accounts_search_button")
            settle()
            typeInto("tx_search_input", "ca")
        }
        back()
        step("dark_04b_accounts_ledgers") { clickText("Bank Accounts") }
        step("dark_05_account_detail") { clickText("HDFC Bank") }
        back()
        step("dark_06_reports") { clickTag("bottom_tab_reports") }
        val reports = listOf(
            "insights", "stats", "net_worth", "income_analytics", "expense_analytics", "transactions_details"
        )
        reports.forEachIndexed { i, key ->
            step("dark_${"%02d".format(7 + i)}_report_$key") {
                clickTag("reports_list_item_$key")
                if (key == "transactions_details") {
                    settle()
                    runCatching { clickText("Dec ${java.time.LocalDate.now().year}") }
                }
            }
            if (key == "transactions_details") {
                step("dark_12b_report_details_month_note") {
                    clickTag("tx_details_grouping_chip")
                    settle()
                    clickTag("detail_group_level_date")
                    clickTag("detail_group_level_note_1")
                    clickTag("detail_group_apply")
                    settle()
                    runCatching { clickText("Dec ${java.time.LocalDate.now().year}") }
                }
            }
            back()
        }
        step("dark_13_settings") { clickTag("bottom_tab_more") }
        step("dark_13b_settings_search") { typeInto("settings_search_input", "backup") }
        back()
        step("dark_14_classification") {
            clickText("Configuration")
            settle()
            clickText("Classification Configuration")
        }
        step("dark_15_ie_master") { clickTag("classification_tab_1") }
        back()
        back()
        step("dark_16_theme_colour") { clickText("Theme & Display") }
        step("dark_17_theme_teal") { clickTag("theme_accent_teal") }
        back()

        AppearanceManager.setThemeMode(context, AppThemeMode.LIGHT)
        settle()
        step("light_01_settings") {}
        step("light_02_transactions") { clickTag("bottom_tab_transactions") }
        step("light_03_accounts") { clickTag("bottom_tab_accounts") }
        step("light_04_reports") { clickTag("bottom_tab_reports") }
        step("light_05_report_stats") { clickTag("reports_list_item_stats") }
        back()
        step("light_06_add_entry") {
            clickTag("bottom_tab_transactions")
            settle()
            clickText("New entry")
        }

        File(outDir, "log.txt").writeText(log.toString())
    }

    private fun step(name: String, action: () -> Unit) {
        try {
            action()
            settle()
            capture(name)
            log.appendLine("OK   $name")
        } catch (t: Throwable) {
            log.appendLine("FAIL $name: ${t::class.simpleName}: ${t.message?.lineSequence()?.firstOrNull()}")
            runCatching { capture("${name}_FAILED") }
        }
    }

    private fun capture(name: String) {
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File(outDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun clickTag(tag: String) {
        val node = rule.onAllNodesWithTag(tag)[0]
        runCatching { node.performScrollTo() }
        node.performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun typeInto(tag: String, text: String) {
        rule.onNodeWithTag(tag).performTextReplacement(text)
    }

    private fun clickText(text: String) {
        val node = rule.onAllNodes(hasText(text) and hasClickAction())[0]
        runCatching { node.performScrollTo() }
        node.performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun clickDesc(desc: String) {
        runCatching {
            rule.onNodeWithTag("classification_list").performScrollToNode(hasContentDescription(desc))
            settle()
        }
        val node = rule.onAllNodes(hasContentDescription(desc) and hasClickAction())[0]
        runCatching { node.performScrollTo() }
        node.performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun settle() {
        repeat(20) {
            Thread.sleep(40)
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(100)
        }
    }

    private fun waitForText(text: String) {
        repeat(150) {
            settle()
            if (runCatching { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)) return
        }
        log.appendLine("WARN never saw '$text'")
    }

    private fun seed(context: android.content.Context) = runBlocking {
        val repo = LocalRoomLedgerRepository(LocalLedgerDatabase.getInstance(context).ledgerDao())
        val user = LOCAL_TESTING_USER_ID
        repo.ensureInitialized(user)
        com.example.data.DefaultLedgerSeed.defaultGroups.forEach { g ->
            repo.saveAccountGroup(user, g.id, g.name, g.nature, g.sortOrder, g.mainGroupId)
        }
        com.example.data.DefaultLedgerSeed.defaultCategories.forEach { c ->
            repo.saveCategory(user, c.id, c.name, c.type, c.colorHex, c.subcategories, c.sortOrder)
        }
        repo.saveAccount(user, "acc_cash", "grp_cash", "Cash Wallet", 4_500.0, AccountNature.ASSET, null, 0)
        repo.saveAccount(user, "acc_hdfc", "grp_bank", "HDFC Bank", 1_85_000.0, AccountNature.ASSET, null, 1)
        repo.saveAccount(user, "acc_sbi", "grp_bank", "SBI Savings", 62_340.5, AccountNature.ASSET, null, 2)
        repo.saveAccount(user, "acc_card", "grp_cards", "Amazon Pay Card", 0.0, AccountNature.LIABILITY, null, 3)
        repo.saveAccount(user, "acc_mf", "grp_investments", "Mutual Funds", 3_40_000.0, AccountNature.ASSET, null, 4)

        repo.saveCategory(user, "cat_exp_deposits", "Security Deposits", CategoryType.EXPENSE, "#7E8CE0", emptyList(), 99)

        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        var n = 0
        fun tx(
            daysAgo: Long, type: TransactionType, amount: Double, account: String,
            category: String? = null, sub: String? = null, note: String = "", to: String? = null,
            tag: String? = null
        ) {
            val date = today.minusDays(daysAgo)
            n += 1
            val t = LedgerTransaction(
                id = "tx_demo_$n", userId = user, type = type.name, amount = amount,
                epochDay = date.toEpochDay(),
                timestampMillis = date.atTime(9 + n % 10, (n * 7) % 60).atZone(zone).toInstant().toEpochMilli(),
                accountId = account, toAccountId = to, categoryId = category, subcategory = sub,
                note = note, tagging = tag
            )
            runBlocking { repo.saveTransaction(user, t.id, t) }
        }
        tx(0, TransactionType.EXPENSE, 248.0, "acc_cash", "cat_exp_food", "Coffee", "Blue Tokai")
        tx(0, TransactionType.EXPENSE, 1_299.0, "acc_card", "cat_exp_shopping", "Household", "Amazon order")
        tx(1, TransactionType.EXPENSE, -499.0, "acc_card", "cat_exp_shopping", "Household", "Amazon refund")
        tx(1, TransactionType.EXPENSE, 2_150.75, "acc_hdfc", "cat_exp_vehicle", "Fuel / Petrol", "Shell")
        tx(1, TransactionType.TRANSFER, 5_000.0, "acc_hdfc", to = "acc_cash", note = "ATM withdrawal")
        tx(2, TransactionType.EXPENSE, 3_480.0, "acc_hdfc", "cat_exp_food", "Groceries", "Big Basket", tag = "Home")
        tx(3, TransactionType.INCOME, 1_25_000.0, "acc_hdfc", "cat_inc_salary", "Monthly Pay", "Salary credit")
        tx(3, TransactionType.EXPENSE, 18_000.0, "acc_hdfc", "cat_exp_home", "Rent", "Flat rent", tag = "Home")
        tx(4, TransactionType.EXPENSE, 649.0, "acc_card", "cat_exp_personal", "Subscriptions", "Netflix")
        tx(5, TransactionType.EXPENSE, 1_820.0, "acc_hdfc", "cat_exp_home", "Electricity", "BESCOM bill", tag = "Home")
        tx(6, TransactionType.EXPENSE, 920.0, "acc_cash", "cat_exp_food", "Dining Out", "Dinner with team")
        tx(7, TransactionType.TRANSFER, 15_000.0, "acc_hdfc", to = "acc_mf", note = "SIP")
        tx(8, TransactionType.INCOME, 2_340.5, "acc_sbi", "cat_inc_invest", "Interest", "Savings interest")
        tx(9, TransactionType.EXPENSE, 4_200.0, "acc_card", "cat_exp_health", "Medical", "Clinic visit")
        tx(10, TransactionType.EXPENSE, 760.0, "acc_cash", "cat_exp_vehicle", "Parking", "Mall parking")
        tx(12, TransactionType.EXPENSE, 2_999.0, "acc_card", "cat_exp_shopping", "Electronics", "Headphones")
        tx(14, TransactionType.INCOME, 18_000.0, "acc_hdfc", "cat_inc_business", "Consulting", "Client invoice")
        tx(33, TransactionType.INCOME, 1_25_000.0, "acc_hdfc", "cat_inc_salary", "Monthly Pay", "Salary credit")
        tx(34, TransactionType.EXPENSE, 18_000.0, "acc_hdfc", "cat_exp_home", "Rent", "Flat rent", tag = "Home")
        tx(36, TransactionType.EXPENSE, 6_400.0, "acc_card", "cat_exp_food", "Groceries", "Monthly groceries")
        tx(40, TransactionType.EXPENSE, 12_500.0, "acc_card", "cat_exp_personal", "Travel / Food", "Goa trip")
        tx(63, TransactionType.INCOME, 1_20_000.0, "acc_hdfc", "cat_inc_salary", "Monthly Pay", "Salary credit")
        tx(64, TransactionType.EXPENSE, 18_000.0, "acc_hdfc", "cat_exp_home", "Rent", "Flat rent")
        tx(66, TransactionType.EXPENSE, 8_900.0, "acc_card", "cat_exp_shopping", "Household", "Mixer grinder")
        tx(20, TransactionType.EXPENSE, 50_000.0, "acc_hdfc", "cat_exp_deposits", null, "Flat deposit")
    }
}
