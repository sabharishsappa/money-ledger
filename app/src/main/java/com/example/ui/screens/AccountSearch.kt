package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Account
import com.example.ui.components.CardSegment
import com.example.ui.components.FitText
import com.example.ui.components.ledgerCardSegment
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.LedgerFormatters
import com.example.viewmodel.AccountWithBalance
import com.example.viewmodel.LedgerDataBundle
import kotlin.math.roundToLong

/** An account found by search, with the groups it sits under. */
internal data class AccountSearchHit(val item: AccountWithBalance, val path: String)

/**
 * Accounts whose name contains every typed word. Accounts found only through the name of their
 * main group or sub group ("cards") come after those.
 */
internal fun searchAccounts(bundle: LedgerDataBundle, query: String): List<AccountSearchHit> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val byName = mutableListOf<AccountSearchHit>()
    val byGroup = mutableListOf<AccountSearchHit>()
    bundle.accountHierarchy.forEach { entry ->
        entry.subGroups.forEach { section ->
            val path = "${entry.mainGroup.name} › ${section.group.name}"
            section.accounts.forEach { item ->
                val name = item.account.name.lowercase()
                val full = "$name ${path.lowercase()}"
                when {
                    words.all { it in name } -> byName += AccountSearchHit(item, path)
                    words.all { it in full } -> byGroup += AccountSearchHit(item, path)
                }
            }
        }
    }
    return byName + byGroup
}

@Composable
internal fun AccountSearchResults(
    query: String,
    hits: List<AccountSearchHit>,
    symbol: String,
    onSelectAccount: (Account) -> Unit,
    modifier: Modifier = Modifier
) {
    if (hits.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                text = if (query.isBlank()) "Type an account name" else "No account matches \"${query.trim()}\"",
                style = MaterialTheme.typography.bodyMedium,
                color = LedgerTextSecondary
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().imePadding().testTag("account_search_results"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        itemsIndexed(hits, key = { _, hit -> hit.item.account.id }) { index, hit ->
            val segment = when {
                hits.size == 1 -> CardSegment.SINGLE
                index == 0 -> CardSegment.TOP
                index == hits.lastIndex -> CardSegment.BOTTOM
                else -> CardSegment.MIDDLE
            }
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .ledgerCardSegment(segment, LedgerSurface, LedgerDivider)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onSelectAccount(hit.item.account) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("account_search_row_${hit.item.account.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = hit.item.account.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = LedgerTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = hit.path,
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FitText(
                        text = LedgerFormatters.formatSignedWhole(hit.item.balance, symbol),
                        style = TabularAmountStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                        color = if (hit.item.balance.roundToLong() < 0L) LedgerCoral else LedgerBlue
                    )
                }
                if (index != hits.lastIndex) HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
            }
        }
    }
}
