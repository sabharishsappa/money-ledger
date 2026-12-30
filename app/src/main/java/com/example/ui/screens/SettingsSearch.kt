package com.example.ui.screens

import java.util.Locale

/** Where a settings search result leads. */
internal sealed interface SettingsTarget {
    data class Page(val route: ConfigRoute) : SettingsTarget
    data object LocalData : SettingsTarget
    data object QuickGuide : SettingsTarget
}

/**
 * One setting that search can find.
 *
 * @param title the name shown on its page
 * @param location the page it is on, shown under the title
 * @param keywords other words people may type for it
 */
internal data class SettingsSearchItem(
    val title: String,
    val location: String,
    val target: SettingsTarget,
    val keywords: String = ""
)

/** Every setting by name, including the ones inside the Settings sub-pages. */
internal object SettingsSearchIndex {
    private const val CONFIG = "Configuration"
    private const val BACKUP = "Backup & Restore"
    private const val AUTO = "Backup & Restore › Automatic Backups"
    private const val DISPLAY = "Theme & Display"

    private fun page(title: String, location: String, route: ConfigRoute, keywords: String = "") =
        SettingsSearchItem(title, location, SettingsTarget.Page(route), keywords)

    val items: List<SettingsSearchItem> = listOf(
        page("Configuration", "Settings", ConfigRoute.ROOT, "manage setup options"),
        page("Classification Configuration", CONFIG, ConfigRoute.CLASSIFICATION, "main group sub group ledger master move order"),
        page("Account Settings", CONFIG, ConfigRoute.ACCOUNTS_SETTING, "bank cash card ledger add edit"),
        page("Deleted accounts", CONFIG, ConfigRoute.DELETED_ACCOUNTS, "archived restore removed"),
        page("Create Expense / Income Ledger", CONFIG, ConfigRoute.ROOT, "new add category"),
        page("Income Category Setting", CONFIG, ConfigRoute.INCOME_CATEGORIES, "ledger salary categories"),
        page("Expenses Category Setting", CONFIG, ConfigRoute.EXPENSE_CATEGORIES, "ledger spending categories"),
        page("Subcategory", CONFIG, ConfigRoute.ROOT, "sub category on off"),
        page("Budget Setting", CONFIG, ConfigRoute.BUDGET_SETTING, "monthly limit budgets"),
        page("Tag Settings", CONFIG, ConfigRoute.TAG_SETTING, "tagging tags label rename"),
        page("Repeat Setting", CONFIG, ConfigRoute.REPEAT_SETTING, "recurring schedule repeating"),
        page("Main Currency Setting", CONFIG, ConfigRoute.ROOT, "rupee dollar inr usd money"),
        page("Monthly Start Date", CONFIG, ConfigRoute.ROOT, "month begin day cycle"),
        page("Weekly Start Day", CONFIG, ConfigRoute.ROOT, "week sunday monday"),

        page("App Lock", "Settings", ConfigRoute.APP_LOCK, "pin password security fingerprint privacy"),
        page("Backup & Restore", "Settings", ConfigRoute.BACKUP_RESTORE, "save copy data"),
        page("Automatic Backups & Exports", BACKUP, ConfigRoute.BACKUP_RESTORE, "auto backup schedule daily weekly"),
        page("Full backup (.json)", AUTO, ConfigRoute.BACKUP_RESTORE, "auto schedule"),
        page("Excel export (.xlsx)", AUTO, ConfigRoute.BACKUP_RESTORE, "auto schedule spreadsheet"),
        page("Run at", AUTO, ConfigRoute.BACKUP_RESTORE, "backup time schedule"),
        page("Run on time", AUTO, ConfigRoute.BACKUP_RESTORE, "battery saving late backup"),
        page("Save to", AUTO, ConfigRoute.BACKUP_RESTORE, "backup folder location"),
        page("Upload to Google Drive", AUTO, ConfigRoute.BACKUP_RESTORE, "backup cloud"),
        page("Save Backup to Device", BACKUP, ConfigRoute.BACKUP_RESTORE, "export json download"),
        page("Share Backup File", BACKUP, ConfigRoute.BACKUP_RESTORE, "send email whatsapp"),
        page("Quick Local Snapshot", BACKUP, ConfigRoute.BACKUP_RESTORE, "backup rollback"),
        page("Restore from Backup File", BACKUP, ConfigRoute.BACKUP_RESTORE, "import json recover"),
        page("Mass Export (.xlsx)", BACKUP, ConfigRoute.BACKUP_RESTORE, "excel spreadsheet download"),
        page("Mass Import (.xlsx)", BACKUP, ConfigRoute.BACKUP_RESTORE, "excel spreadsheet upload"),
        page("Wi-Fi Manager", "Settings", ConfigRoute.WIFI_ACCESS, "wifi web browser computer pc laptop"),
        SettingsSearchItem("Local Data", "Settings", SettingsTarget.LocalData, "storage device entries"),

        page("Theme & Display", "Settings", ConfigRoute.APPEARANCE, "appearance look style"),
        page("Theme", DISPLAY, ConfigRoute.APPEARANCE, "dark light mode night"),
        page("Theme Colour", DISPLAY, ConfigRoute.APPEARANCE, "color accent"),
        page("Display Scale", DISPLAY, ConfigRoute.APPEARANCE, "zoom size bigger smaller"),
        page("Text Size", DISPLAY, ConfigRoute.APPEARANCE, "font bigger smaller"),
        page("Text Format", DISPLAY, ConfigRoute.APPEARANCE, "font typeface"),
        SettingsSearchItem("Quick Guide", "Settings", SettingsTarget.QuickGuide, "help how to")
    )

    /**
     * Settings where every typed word appears in the name, the page or the keywords. Matches in
     * the name come first, and names that start with the text before those.
     */
    fun search(query: String): List<SettingsSearchItem> {
        val text = query.trim().lowercase(Locale.US)
        if (text.isEmpty()) return emptyList()
        val words = text.split(Regex("\\s+"))
        return items.mapNotNull { item ->
            val title = item.title.lowercase(Locale.US)
            val all = "$title ${item.location} ${item.keywords}".lowercase(Locale.US)
            when {
                title.startsWith(text) -> 0 to item
                words.all { it in title } -> 1 to item
                words.all { it in all } -> 2 to item
                else -> null
            }
        }.sortedBy { it.first }.map { it.second }
    }
}
