package com.example.data

import com.example.util.LedgerFormatters
import java.util.Calendar

object DefaultLedgerSeed {

    data class MainGroupTemplate(
        val id: String,
        val name: String,
        val nature: AccountNature,
        val sortOrder: Long
    )

    data class GroupTemplate(
        val id: String,
        val mainGroupId: String,
        val name: String,
        val nature: AccountNature,
        val sortOrder: Long
    )

    data class AccountTemplate(
        val id: String,
        val groupId: String,
        val name: String,
        val nature: AccountNature,
        val sortOrder: Long,
        val initialBalance: Double = 0.0,
        val note: String? = null
    )

    data class CategoryTemplate(
        val id: String,
        val name: String,
        val type: CategoryType,
        val colorHex: String,
        val subcategories: List<String>,
        val sortOrder: Long
    )

    data class SampleTransactionTemplate(
        val id: String,
        val type: TransactionType,
        val amount: Double,
        val feeAmount: Double = 0.0,
        val epochDay: Long,
        val timestampMillis: Long,
        val accountId: String,
        val toAccountId: String? = null,
        val categoryId: String? = null,
        val subcategory: String? = null,
        val note: String,
        val note2: String = "",
        val tagging: String? = null,
        val toTagging: String? = null,
        val description: String? = null,
        val favorite: Boolean = false,
        val repeatFrequency: String = RepeatFrequency.NONE.name
    )

    val defaultMainGroups = listOf(
        MainGroupTemplate(MainAccountGroup.DEFAULT_ASSETS_ID, "Assets", AccountNature.ASSET, 0),
        MainGroupTemplate(MainAccountGroup.DEFAULT_LIABILITIES_ID, "Liabilities", AccountNature.LIABILITY, 1)
    )

    val defaultGroups = listOf(
        GroupTemplate("grp_cash", MainAccountGroup.DEFAULT_ASSETS_ID, "Cash", AccountNature.ASSET, 0),
        GroupTemplate("grp_bank", MainAccountGroup.DEFAULT_ASSETS_ID, "Bank Accounts", AccountNature.ASSET, 1),
        GroupTemplate("grp_cards", MainAccountGroup.DEFAULT_LIABILITIES_ID, "Credit Cards", AccountNature.LIABILITY, 2),
        GroupTemplate("grp_investments", MainAccountGroup.DEFAULT_ASSETS_ID, "Investments", AccountNature.ASSET, 3),
        GroupTemplate("grp_loans", MainAccountGroup.DEFAULT_LIABILITIES_ID, "Loans", AccountNature.LIABILITY, 4),
        GroupTemplate("grp_others", MainAccountGroup.DEFAULT_ASSETS_ID, "Others", AccountNature.ASSET, 5)
    )

    // 3 sample ledgers covering Cash, Bank, and Credit Card
    val defaultAccounts = listOf(
        AccountTemplate("acc_cash_main", "grp_cash", "Wallet Cash", AccountNature.ASSET, 0, 5000.0, "Daily spending cash"),
        AccountTemplate("acc_bank_main", "grp_bank", "HDFC Savings", AccountNature.ASSET, 1, 145000.0, "Primary household account"),
        AccountTemplate("acc_card_main", "grp_cards", "HDFC Regalia Card", AccountNature.LIABILITY, 2, -14200.0, "Primary rewards card")
    )

    // Previously seeded sample account IDs removed when trimming test data to 3 ledgers
    val legacyRemovedAccountIds = listOf(
        "acc_cash_home", "acc_cash_travel",
        "acc_bank_sbi", "acc_bank_icici", "acc_bank_axis", "acc_bank_kotak", "acc_bank_upi",
        "acc_invest_flexi", "acc_invest_ppf", "acc_invest_fd", "acc_invest_gold", "acc_invest_stocks",
        "acc_other_rent_dep", "acc_other_fastag", "acc_other_receivable",
        "acc_card_amazon", "acc_card_sbi", "acc_card_axis",
        "acc_loan_home", "acc_loan_car", "acc_loan_edu"
    )

    val defaultCategories = listOf(
        // Expense Categories
        CategoryTemplate("cat_exp_food", "Food", CategoryType.EXPENSE, "#F06458", listOf("Groceries", "Dining Out", "Snacks", "Coffee"), 0),
        CategoryTemplate("cat_exp_finance", "Finance Cost", CategoryType.EXPENSE, "#F5974E", listOf("Loan Interest", "Bank Charges", "Tax", "Advisory"), 1),
        CategoryTemplate("cat_exp_vehicle", "Vehicle", CategoryType.EXPENSE, "#F4CE47", listOf("Fuel / Petrol", "Insurance", "Service", "Parking"), 2),
        CategoryTemplate("cat_exp_home", "Home - Expenses", CategoryType.EXPENSE, "#A8D456", listOf("Rent", "Electricity", "Internet", "Maintenance"), 3),
        CategoryTemplate("cat_exp_personal", "Personal", CategoryType.EXPENSE, "#4CC9B0", listOf("Travel / Food", "Clothing", "Grooming", "Subscriptions"), 4),
        CategoryTemplate("cat_exp_health", "Health & Insurance", CategoryType.EXPENSE, "#5C9DF5", listOf("Medical", "Pharmacy", "Health Policy", "Fitness"), 5),
        CategoryTemplate("cat_exp_shopping", "Shopping", CategoryType.EXPENSE, "#7B8AF7", listOf("Electronics", "Household", "Gifts"), 6),
        CategoryTemplate("cat_exp_other", "Other Expenses", CategoryType.EXPENSE, "#A875F2", listOf("Relatives", "Exceptional", "Miscellaneous"), 7),

        // Income Categories
        CategoryTemplate("cat_inc_salary", "Salary", CategoryType.INCOME, "#F06458", listOf("Monthly Pay", "Bonus", "Variable Pay"), 0),
        CategoryTemplate("cat_inc_business", "Profession / Freelance", CategoryType.INCOME, "#F5974E", listOf("Consulting", "Client Receipt"), 1),
        CategoryTemplate("cat_inc_invest", "Investment Returns", CategoryType.INCOME, "#F4CE47", listOf("Dividends", "Interest", "Capital Gains"), 2),
        CategoryTemplate("cat_inc_other", "Other Income", CategoryType.INCOME, "#A8D456", listOf("Cashback", "Refund", "Gift"), 3)
    )

    private fun monthDayInYear(year: Int, calendarMonth: Int, dayOfMonth: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, calendarMonth)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val safeDay = dayOfMonth.coerceIn(1, maxDay)
        return LedgerFormatters.calendarToEpochDay(year, calendarMonth, safeDay)
    }

    private fun dayMillis(epochDay: Long, hourOfDay: Int): Long {
        val cal = LedgerFormatters.epochDayToCalendar(epochDay)
        cal.set(Calendar.HOUR_OF_DAY, hourOfDay)
        cal.set(Calendar.MINUTE, 15)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /**
     * Sample transaction entry: Bank -> Cash transfer with Tag H on the From account,
     * placed within the recent one month (today).
     */
    fun buildSampleTransactions(
        todayEpochDay: Long = LedgerFormatters.todayEpochDay()
    ): List<SampleTransactionTemplate> = listOf(
        SampleTransactionTemplate(
            id = "tx_sample_transfer_bank_to_cash_h",
            type = TransactionType.TRANSFER,
            amount = 5000.0,
            feeAmount = 0.0,
            epochDay = todayEpochDay,
            timestampMillis = dayMillis(todayEpochDay, 10),
            accountId = "acc_bank_main",
            toAccountId = "acc_cash_main",
            categoryId = null,
            subcategory = null,
            note = "Cash Withdrawal",
            note2 = "Bank to Cash",
            tagging = "H",
            toTagging = null,
            description = "Sample transfer from HDFC Savings to Wallet Cash (Tag H on From account)"
        )
    )
}
