package com.example.ui.screens

import com.example.ui.theme.LedgerAccent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.MainAccountGroup
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.viewmodel.LedgerDataBundle

/**
 * Chooser dialog shown when tapping the `+` button in Accounts or Account Settings.
 * Lets the user choose between creating a Ledger, a Sub Group, or a Group.
 */
@Composable
fun AccountStructureAddChooserDialog(
    onDismiss: () -> Unit,
    onSelectLedger: () -> Unit,
    onSelectSubGroup: () -> Unit,
    onSelectGroup: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = "Add to Accounts",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choose what you would like to create:",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary
                )
                AccountHierarchyCreateOptionRow(
                    icon = Icons.Filled.AccountBalanceWallet,
                    iconTint = LedgerCoral,
                    title = "Ledger",
                    subtitle = "Individual account under a Sub Group",
                    testTag = "add_choice_ledger",
                    onClick = onSelectLedger
                )
                AccountHierarchyCreateOptionRow(
                    icon = Icons.Filled.Folder,
                    iconTint = LedgerAmber,
                    title = "Sub Group",
                    subtitle = "Category under a Group (e.g. Cash, Bank)",
                    testTag = "add_choice_sub_group",
                    onClick = onSelectSubGroup
                )
                AccountHierarchyCreateOptionRow(
                    icon = Icons.Filled.AccountBalance,
                    iconTint = LedgerBlue,
                    title = "Group",
                    subtitle = "Top-level group (e.g. Assets, Liabilities)",
                    testTag = "add_choice_main_group",
                    onClick = onSelectGroup
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("add_choice_cancel_button")
            ) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )
}

/**
 * Dialog for creating or editing a top-level Group (MainAccountGroup).
 */
@Composable
fun MainGroupEditorDialog(
    existing: MainAccountGroup?,
    onDismiss: () -> Unit,
    onSave: (name: String, nature: AccountNature?) -> Unit
) {
    var groupName by remember(existing) {
        mutableStateOf(existing?.name.orEmpty())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = if (existing == null) "New Group" else "Edit Group",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            OutlinedTextField(
                value = groupName,
                onValueChange = { groupName = it.take(60) },
                label = { Text("Group Name") },
                placeholder = { Text("e.g. Assets, Liabilities, Capital") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("main_group_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (groupName.isNotBlank()) {
                        onSave(groupName, existing?.accountNature())
                    }
                },
                enabled = groupName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = LedgerAccent),
                modifier = Modifier.testTag("main_group_save_button")
            ) {
                Text("Save", fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )
}

/**
 * Dialog for creating or editing a Sub Group (AccountGroup) under a parent Group.
 */
@Composable
fun SubGroupEditorDialog(
    bundle: LedgerDataBundle,
    existing: AccountGroup?,
    onDismiss: () -> Unit,
    onSave: (name: String, parentGroup: MainAccountGroup) -> Unit
) {
    val activeMainGroups = bundle.activeMainGroups
    var subGroupName by remember(existing) {
        mutableStateOf(existing?.name.orEmpty())
    }
    var selectedMainGroupId by remember(existing, activeMainGroups) {
        mutableStateOf(
            existing?.resolvedMainGroupId()
                ?: activeMainGroups.firstOrNull()?.id
                ?: MainAccountGroup.DEFAULT_ASSETS_ID
        )
    }
    var mainGroupMenuExpanded by remember { mutableStateOf(false) }
    val selectedMainGroup = activeMainGroups.firstOrNull { it.id == selectedMainGroupId }
        ?: activeMainGroups.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = if (existing == null) "New Sub Group" else "Edit Sub Group",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = subGroupName,
                    onValueChange = { subGroupName = it.take(60) },
                    label = { Text("Sub Group Name") },
                    placeholder = { Text("e.g. Cash, Bank Accounts, Credit Cards") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sub_group_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Group",
                        style = MaterialTheme.typography.labelMedium,
                        color = LedgerTextSecondary
                    )
                    Box {
                        OutlinedButton(
                            onClick = { mainGroupMenuExpanded = true },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, LedgerBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("sub_group_main_group_selector")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedMainGroup?.name ?: "Select Group",
                                    color = LedgerTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = "Choose Group",
                                    tint = LedgerTextSecondary
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = mainGroupMenuExpanded,
                            onDismissRequest = { mainGroupMenuExpanded = false },
                            containerColor = LedgerSurfaceElevated
                        ) {
                            activeMainGroups.forEach { mg ->
                                val isChosen = mg.id == selectedMainGroup?.id
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = mg.name,
                                            color = if (isChosen) LedgerCoral else LedgerTextPrimary,
                                            fontWeight = if (isChosen) FontWeight.Medium else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        selectedMainGroupId = mg.id
                                        mainGroupMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = selectedMainGroup
                    if (subGroupName.isNotBlank() && chosen != null) {
                        onSave(subGroupName, chosen)
                    }
                },
                enabled = subGroupName.isNotBlank() && selectedMainGroup != null,
                colors = ButtonDefaults.buttonColors(containerColor = LedgerAccent),
                modifier = Modifier.testTag("sub_group_save_button")
            ) {
                Text("Save", fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )
}

@Composable
private fun AccountHierarchyCreateOptionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = LedgerTextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
