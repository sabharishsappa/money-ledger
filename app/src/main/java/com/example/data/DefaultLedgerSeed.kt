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

    // 25 sample ledgers spanning all account groups (Assets & Liabilities)
    val defaultAccounts = listOf(
        // Cash (3)
        AccountTemplate("acc_cash_main", "grp_cash", "Wallet Cash", AccountNature.ASSET, 0, 4500.0, "Daily spending cash"),
        AccountTemplate("acc_cash_home", "grp_cash", "Home Petty Cash", AccountNature.ASSET, 1, 8000.0, "Household reserve"),
        AccountTemplate("acc_cash_travel", "grp_cash", "Travel Cash", AccountNature.ASSET, 2, 3000.0, "Trip envelope"),

        // Bank Accounts (6)
        AccountTemplate("acc_bank_main", "grp_bank", "HDFC Savings", AccountNature.ASSET, 3, 145000.0, "Primary household account"),
        AccountTemplate("acc_bank_sbi", "grp_bank", "SBI Salary Account", AccountNature.ASSET, 4, 92000.0, "Monthly salary credit"),
        AccountTemplate("acc_bank_icici", "grp_bank", "ICICI Joint Account", AccountNature.ASSET, 5, 68500.0, "Family expenses"),
        AccountTemplate("acc_bank_axis", "grp_bank", "Axis Emergency Fund", AccountNature.ASSET, 6, 120000.0, "6-month reserve"),
        AccountTemplate("acc_bank_kotak", "grp_bank", "Kotak 811 Wallet", AccountNature.ASSET, 7, 18500.0, "UPI daily spends"),
        AccountTemplate("acc_bank_upi", "grp_bank", "UPI Lite Reserve", AccountNature.ASSET, 8, 2500.0, "Quick small payments"),

        // Investments (6)
        AccountTemplate("acc_invest_main", "grp_investments", "Nifty 50 Index Fund", AccountNature.ASSET, 9, 240000.0, "Long-term core SIP"),
        AccountTemplate("acc_invest_flexi", "grp_investments", "Flexi Cap Mutual Fund", AccountNature.ASSET, 10, 185000.0, "Equity growth fund"),
        AccountTemplate("acc_invest_ppf", "grp_investments", "PPF Account", AccountNature.ASSET, 11, 310000.0, "Section 80C tax saver"),
        AccountTemplate("acc_invest_fd", "grp_investments", "HDFC Fixed Deposit", AccountNature.ASSET, 12, 150000.0, "7.2% 2-year FD"),
        AccountTemplate("acc_invest_gold", "grp_investments", "Sovereign Gold Bond", AccountNature.ASSET, 13, 95000.0, "Gold allocation"),
        AccountTemplate("acc_invest_stocks", "grp_investments", "Equity Demat Holdings", AccountNature.ASSET, 14, 135000.0, "Direct stocks portfolio"),

        // Others - Assets (3)
        AccountTemplate("acc_other_rent_dep", "grp_others", "House Rent Deposit", AccountNature.ASSET, 15, 60000.0, "Refundable security deposit"),
        AccountTemplate("acc_other_fastag", "grp_others", "FASTag Balance", AccountNature.ASSET, 16, 1800.0, "Highway toll wallet"),
        AccountTemplate("acc_other_receivable", "grp_others", "Friend Receivable", AccountNature.ASSET, 17, 12000.0, "Shared trip settlement"),

        // Credit Cards - Liabilities (4)
        AccountTemplate("acc_card_main", "grp_cards", "HDFC Regalia Card", AccountNature.LIABILITY, 18, -14200.0, "Primary rewards card"),
        AccountTemplate("acc_card_amazon", "grp_cards", "Amazon Pay ICICI Card", AccountNature.LIABILITY, 19, -6800.0, "Online shopping card"),
        AccountTemplate("acc_card_sbi", "grp_cards", "SBI Cashback Card", AccountNature.LIABILITY, 20, -4500.0, "5% cashback card"),
        AccountTemplate("acc_card_axis", "grp_cards", "Axis Ace Card", AccountNature.LIABILITY, 21, -3100.0, "Utility bill card"),

        // Loans - Liabilities (3)
        AccountTemplate("acc_loan_home", "grp_loans", "SBI Home Loan", AccountNature.LIABILITY, 22, -420000.0, "Housing loan principal"),
        AccountTemplate("acc_loan_car", "grp_loans", "HDFC Car Loan", AccountNature.LIABILITY, 23, -145000.0, "Auto loan balance"),
        AccountTemplate("acc_loan_edu", "grp_loans", "Education Loan", AccountNature.LIABILITY, 24, -62000.0, "Postgrad loan")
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

    private fun shiftMonthDay(todayEpochDay: Long, monthsOffset: Int, preferredDay: Int): Long {
        val cal = LedgerFormatters.epochDayToCalendar(todayEpochDay)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.add(Calendar.MONTH, monthsOffset)
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val safeDay = preferredDay.coerceIn(1, maxDay)
        return LedgerFormatters.calendarToEpochDay(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            safeDay
        )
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
     * Builds 25 sample transactions touching all expense & income categories, transfers,
     * multiple ledgers, 2-letter tags, repeat rules, and multiple periods (current week,
     * current month, last month, 2-9 months ago, and previous year).
     */
    fun buildSampleTransactions(
        todayEpochDay: Long = LedgerFormatters.todayEpochDay()
    ): List<SampleTransactionTemplate> {
        val d0 = todayEpochDay
        val d1 = todayEpochDay - 1L
        val d2 = todayEpochDay - 2L
        val d3 = todayEpochDay - 3L
        val d4 = todayEpochDay - 4L
        val d5 = todayEpochDay - 5L
        val d6 = todayEpochDay - 6L
        val d8 = todayEpochDay - 8L

        val m1a = shiftMonthDay(todayEpochDay, -1, 1)
        val m1b = shiftMonthDay(todayEpochDay, -1, 6)
        val m1c = shiftMonthDay(todayEpochDay, -1, 11)
        val m1d = shiftMonthDay(todayEpochDay, -1, 16)
        val m1e = shiftMonthDay(todayEpochDay, -1, 21)
        val m1f = shiftMonthDay(todayEpochDay, -1, 26)

        val m2a = shiftMonthDay(todayEpochDay, -2, 4)
        val m2b = shiftMonthDay(todayEpochDay, -2, 14)
        val m2c = shiftMonthDay(todayEpochDay, -2, 23)

        val m3a = shiftMonthDay(todayEpochDay, -3, 9)
        val m3b = shiftMonthDay(todayEpochDay, -3, 22)

        val m4 = shiftMonthDay(todayEpochDay, -4, 7)
        val m5 = shiftMonthDay(todayEpochDay, -5, 15)
        val m6 = shiftMonthDay(todayEpochDay, -6, 19)
        val m7 = shiftMonthDay(todayEpochDay, -7, 12)
        val m9 = shiftMonthDay(todayEpochDay, -9, 18)
        val y1 = shiftMonthDay(todayEpochDay, -13, 25)

        return listOf(
            // --- Current Week & Current Month (8 entries) ---
            SampleTransactionTemplate(
                id = "tx_sample_01",
                type = TransactionType.EXPENSE,
                amount = 2450.0,
                epochDay = d0,
                timestampMillis = dayMillis(d0, 10),
                accountId = "acc_bank_main",
                categoryId = "cat_exp_food",
                subcategory = "Groceries",
                note = "Fresh produce & pantry",
                note2 = "Supermart",
                tagging = "HM",
                favorite = true
            ),
            SampleTransactionTemplate(
                id = "tx_sample_02",
                type = TransactionType.EXPENSE,
                amount = 1850.0,
                epochDay = d1,
                timestampMillis = dayMillis(d1, 18),
                accountId = "acc_card_main",
                categoryId = "cat_exp_vehicle",
                subcategory = "Fuel / Petrol",
                note = "Full tank petrol",
                note2 = "HP Station",
                tagging = "PR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_03",
                type = TransactionType.EXPENSE,
                amount = 420.0,
                epochDay = d2,
                timestampMillis = dayMillis(d2, 16),
                accountId = "acc_cash_main",
                categoryId = "cat_exp_food",
                subcategory = "Coffee",
                note = "Team coffee & snacks",
                note2 = "Third Wave Cafe",
                tagging = "OF"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_04",
                type = TransactionType.INCOME,
                amount = 115000.0,
                epochDay = d3,
                timestampMillis = dayMillis(d3, 9),
                accountId = "acc_bank_sbi",
                categoryId = "cat_inc_salary",
                subcategory = "Monthly Pay",
                note = "Monthly Salary Credit",
                note2 = "Acme Technologies",
                tagging = "OF",
                favorite = true,
                repeatFrequency = RepeatFrequency.encode(RepeatFrequency.SPECIFIC_DATE_OF_MONTH, dayOfMonth = 1)
            ),
            SampleTransactionTemplate(
                id = "tx_sample_05",
                type = TransactionType.EXPENSE,
                amount = 24000.0,
                epochDay = d4,
                timestampMillis = dayMillis(d4, 11),
                accountId = "acc_bank_main",
                categoryId = "cat_exp_home",
                subcategory = "Rent",
                note = "Apartment Rent",
                note2 = "Owner NEFT",
                tagging = "HM",
                repeatFrequency = RepeatFrequency.encode(RepeatFrequency.SPECIFIC_DATE_OF_MONTH, dayOfMonth = 5)
            ),
            SampleTransactionTemplate(
                id = "tx_sample_06",
                type = TransactionType.EXPENSE,
                amount = 3180.0,
                epochDay = d5,
                timestampMillis = dayMillis(d5, 13),
                accountId = "acc_bank_icici",
                categoryId = "cat_exp_home",
                subcategory = "Electricity",
                note = "Monthly Electricity Bill",
                note2 = "Auto-debit",
                tagging = "HM"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_07",
                type = TransactionType.TRANSFER,
                amount = 15000.0,
                epochDay = d6,
                timestampMillis = dayMillis(d6, 9),
                accountId = "acc_bank_sbi",
                toAccountId = "acc_invest_main",
                note = "Monthly Nifty 50 SIP",
                note2 = "Auto SIP",
                tagging = "IN",
                toTagging = "IN",
                repeatFrequency = RepeatFrequency.encode(RepeatFrequency.SPECIFIC_DATE_OF_MONTH, dayOfMonth = 10)
            ),
            SampleTransactionTemplate(
                id = "tx_sample_08",
                type = TransactionType.EXPENSE,
                amount = 1260.0,
                epochDay = d8,
                timestampMillis = dayMillis(d8, 19),
                accountId = "acc_card_amazon",
                categoryId = "cat_exp_health",
                subcategory = "Pharmacy",
                note = "Vitamins & prescription",
                note2 = "Apollo Pharmacy",
                tagging = "HM"
            ),

            // --- Last Month (6 entries) ---
            SampleTransactionTemplate(
                id = "tx_sample_09",
                type = TransactionType.INCOME,
                amount = 115000.0,
                epochDay = m1a,
                timestampMillis = dayMillis(m1a, 9),
                accountId = "acc_bank_sbi",
                categoryId = "cat_inc_salary",
                subcategory = "Monthly Pay",
                note = "Previous Month Salary",
                note2 = "Acme Technologies",
                tagging = "OF"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_10",
                type = TransactionType.EXPENSE,
                amount = 1179.0,
                epochDay = m1b,
                timestampMillis = dayMillis(m1b, 12),
                accountId = "acc_card_axis",
                categoryId = "cat_exp_home",
                subcategory = "Internet",
                note = "Fiber Broadband 300Mbps",
                note2 = "ACT Fibernet",
                tagging = "HM"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_11",
                type = TransactionType.EXPENSE,
                amount = 3650.0,
                epochDay = m1c,
                timestampMillis = dayMillis(m1c, 20),
                accountId = "acc_card_main",
                categoryId = "cat_exp_food",
                subcategory = "Dining Out",
                note = "Family weekend dinner",
                note2 = "Copper Chimney",
                tagging = "PR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_12",
                type = TransactionType.EXPENSE,
                amount = 12499.0,
                epochDay = m1d,
                timestampMillis = dayMillis(m1d, 15),
                accountId = "acc_card_amazon",
                categoryId = "cat_exp_shopping",
                subcategory = "Electronics",
                note = "Noise cancelling earbuds",
                note2 = "Amazon Sale",
                tagging = "PR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_13",
                type = TransactionType.TRANSFER,
                amount = 18500.0,
                epochDay = m1e,
                timestampMillis = dayMillis(m1e, 14),
                accountId = "acc_bank_main",
                toAccountId = "acc_card_main",
                note = "Regalia Card Bill Payment",
                note2 = "Full statement",
                tagging = "HM",
                toTagging = "HM"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_14",
                type = TransactionType.EXPENSE,
                amount = 1499.0,
                epochDay = m1f,
                timestampMillis = dayMillis(m1f, 11),
                accountId = "acc_card_sbi",
                categoryId = "cat_exp_personal",
                subcategory = "Subscriptions",
                note = "Cloud storage & streaming",
                note2 = "Quarterly bundle",
                tagging = "PR",
                repeatFrequency = RepeatFrequency.encode(
                    RepeatFrequency.CUSTOM,
                    customCount = 3,
                    customUnit = CustomRepeatUnit.MONTHS
                )
            ),

            // --- 2-3 Months Ago (5 entries) ---
            SampleTransactionTemplate(
                id = "tx_sample_15",
                type = TransactionType.INCOME,
                amount = 38000.0,
                epochDay = m2a,
                timestampMillis = dayMillis(m2a, 17),
                accountId = "acc_bank_main",
                categoryId = "cat_inc_business",
                subcategory = "Consulting",
                note = "Architecture Advisory Fee",
                note2 = "Client Invoice #104",
                tagging = "OF"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_16",
                type = TransactionType.EXPENSE,
                amount = 6800.0,
                epochDay = m2b,
                timestampMillis = dayMillis(m2b, 16),
                accountId = "acc_bank_icici",
                categoryId = "cat_exp_vehicle",
                subcategory = "Service",
                note = "Periodic car servicing",
                note2 = "Oil & brake pads",
                tagging = "PR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_17",
                type = TransactionType.EXPENSE,
                amount = 18400.0,
                epochDay = m2c,
                timestampMillis = dayMillis(m2c, 10),
                accountId = "acc_bank_axis",
                categoryId = "cat_exp_health",
                subcategory = "Health Policy",
                note = "Family floater renewal",
                note2 = "Annual health cover",
                tagging = "HM",
                repeatFrequency = RepeatFrequency.YEARLY.name
            ),
            SampleTransactionTemplate(
                id = "tx_sample_18",
                type = TransactionType.EXPENSE,
                amount = 14200.0,
                epochDay = m3a,
                timestampMillis = dayMillis(m3a, 18),
                accountId = "acc_card_main",
                categoryId = "cat_exp_personal",
                subcategory = "Travel / Food",
                note = "Coorg weekend getaway",
                note2 = "Homestay & meals",
                tagging = "TR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_19",
                type = TransactionType.INCOME,
                amount = 7650.0,
                epochDay = m3b,
                timestampMillis = dayMillis(m3b, 12),
                accountId = "acc_bank_main",
                categoryId = "cat_inc_invest",
                subcategory = "Dividends",
                note = "Quarterly equity dividends",
                note2 = "Demat payout",
                tagging = "IN"
            ),

            // --- 4-9 Months Ago & Prior Year (6 entries) ---
            SampleTransactionTemplate(
                id = "tx_sample_20",
                type = TransactionType.EXPENSE,
                amount = 9400.0,
                epochDay = m4,
                timestampMillis = dayMillis(m4, 9),
                accountId = "acc_loan_home",
                categoryId = "cat_exp_finance",
                subcategory = "Loan Interest",
                note = "Home loan interest tranche",
                note2 = "SBI EMI interest",
                tagging = "HM"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_21",
                type = TransactionType.TRANSFER,
                amount = 25000.0,
                epochDay = m5,
                timestampMillis = dayMillis(m5, 11),
                accountId = "acc_bank_sbi",
                toAccountId = "acc_invest_ppf",
                note = "PPF Tax Saver Deposit",
                note2 = "Section 80C",
                tagging = "IN",
                toTagging = "IN"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_22",
                type = TransactionType.EXPENSE,
                amount = 5500.0,
                epochDay = m6,
                timestampMillis = dayMillis(m6, 19),
                accountId = "acc_card_sbi",
                categoryId = "cat_exp_shopping",
                subcategory = "Gifts",
                note = "Anniversary gift voucher",
                note2 = "Family celebration",
                tagging = "PR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_23",
                type = TransactionType.INCOME,
                amount = 2350.0,
                epochDay = m7,
                timestampMillis = dayMillis(m7, 13),
                accountId = "acc_card_amazon",
                categoryId = "cat_inc_other",
                subcategory = "Cashback",
                note = "Credit card reward cashback",
                note2 = "Statement credit",
                tagging = "PR"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_24",
                type = TransactionType.EXPENSE,
                amount = 10000.0,
                epochDay = m9,
                timestampMillis = dayMillis(m9, 15),
                accountId = "acc_bank_icici",
                categoryId = "cat_exp_other",
                subcategory = "Relatives",
                note = "Festival family support",
                note2 = "IMPS transfer",
                tagging = "HM"
            ),
            SampleTransactionTemplate(
                id = "tx_sample_25",
                type = TransactionType.INCOME,
                amount = 65000.0,
                epochDay = y1,
                timestampMillis = dayMillis(y1, 10),
                accountId = "acc_bank_sbi",
                categoryId = "cat_inc_salary",
                subcategory = "Bonus",
                note = "Annual Performance Bonus",
                note2 = "Prior FY appraisal",
                tagging = "OF"
            )
        )
    }
}
