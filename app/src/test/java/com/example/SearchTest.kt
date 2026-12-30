package com.example

import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.MainAccountGroup
import com.example.ui.screens.ConfigRoute
import com.example.ui.screens.SettingsSearchIndex
import com.example.ui.screens.SettingsTarget
import com.example.ui.screens.searchAccounts
import com.example.viewmodel.LedgerDataBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search on the Accounts and Settings tabs. */
class SearchTest {

    private val bundle = LedgerDataBundle(
        mainGroups = listOf(
            MainAccountGroup(id = "a", name = "Assets", nature = AccountNature.ASSET.name, sortOrder = 0),
            MainAccountGroup(id = "l", name = "Liabilities", nature = AccountNature.LIABILITY.name, sortOrder = 1)
        ),
        accountGroups = listOf(
            AccountGroup(id = "bank", mainGroupId = "a", name = "Bank Accounts"),
            AccountGroup(id = "cards", mainGroupId = "l", name = "Credit Cards", groupType = AccountNature.LIABILITY.name)
        ),
        accounts = listOf(
            Account(id = "hdfc", groupId = "bank", name = "HDFC Bank"),
            Account(id = "travel", groupId = "bank", name = "Travel Card"),
            Account(id = "amazon", groupId = "cards", name = "Amazon Pay", accountType = AccountNature.LIABILITY.name),
            Account(id = "old", groupId = "bank", name = "Old Bank", archived = true)
        )
    )

    private fun ids(query: String) = searchAccounts(bundle, query).map { it.item.account.id }

    @Test
    fun `accounts are found by name, then by group, never archived ones`() {
        assertEquals(listOf("hdfc"), ids("hdfc"))
        assertEquals(listOf("travel", "amazon"), ids(" CARD "))
        assertEquals(listOf("hdfc", "travel"), ids("bank"))
        assertEquals(listOf("hdfc"), ids("bank hd"))
        assertTrue(ids("zzz").isEmpty())
        assertTrue(ids("  ").isEmpty())
        assertEquals("Liabilities › Credit Cards", searchAccounts(bundle, "amazon").single().path)
    }

    @Test
    fun `settings are found by name first, then by other words`() {
        assertEquals("Theme & Display", SettingsSearchIndex.search("theme").first().title)
        assertEquals("Weekly Start Day", SettingsSearchIndex.search("sunday").single().title)
        assertEquals(SettingsTarget.Page(ConfigRoute.APP_LOCK), SettingsSearchIndex.search("pin").first().target)
        assertTrue(SettingsSearchIndex.search("excel").any { it.title.startsWith("Mass Export") })
        assertTrue(SettingsSearchIndex.search("zzz").isEmpty())
        assertTrue(SettingsSearchIndex.search("").isEmpty())
    }

    @Test
    fun `every settings page can be reached from search`() {
        val routes = SettingsSearchIndex.items.mapNotNull { (it.target as? SettingsTarget.Page)?.route }.toSet()
        assertEquals(ConfigRoute.entries.toSet(), routes)
    }
}
