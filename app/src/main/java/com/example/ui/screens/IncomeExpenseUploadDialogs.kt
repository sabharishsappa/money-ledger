package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CategoryType
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.util.IncomeExpenseUploadPreview

@Composable
fun UploadIncomeExpenseDialog(
    onDismiss: () -> Unit,
    onChooseFile: () -> Unit,
    onSaveTemplate: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = "Upload Income / Expense",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Upload an Excel (.xlsx) or CSV file to bulk-create Income and Expense categories and sub-ledgers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LedgerTextSecondary
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Columns: Type • Category • Ledger / Subcategory",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "• Type: Income or Expense (required)",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                        Text(
                            text = "• Category: existing or new parent category (required)",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                        Text(
                            text = "• Ledger / Subcategory: optional sub-ledger under the category",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                        Text(
                            text = "• Template Sheet 2 lists your existing categories for reference",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onChooseFile,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LedgerCoral,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("ie_upload_choose_file_button")
                ) {
                    Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Excel / CSV File", fontWeight = FontWeight.Medium)
                }
                OutlinedButton(
                    onClick = onSaveTemplate,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("ie_upload_save_template_button")
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Blank Template (.xlsx)", fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextMuted)
            }
        }
    )
}

@Composable
fun ConfirmIncomeExpenseUploadDialog(
    preview: IncomeExpenseUploadPreview,
    isUploading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isUploading) onDismiss() },
        containerColor = LedgerSurface,
        title = {
            Text(
                text = "Confirm Income / Expense Upload",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "File: ${preview.fileName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = LedgerTextMuted
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${preview.items.size} row(s) ready to upload",
                            style = MaterialTheme.typography.titleSmall,
                            color = LedgerGreen,
                            fontWeight = FontWeight.Medium
                        )
                        val summaryParts = buildList {
                            if (preview.newExpenseCategoryNames.isNotEmpty()) {
                                add("${preview.newExpenseCategoryNames.size} Expense Cat.")
                            }
                            if (preview.expenseLedgerCount > 0) {
                                add("${preview.expenseLedgerCount} Expense Ledgers")
                            }
                            if (preview.newIncomeCategoryNames.isNotEmpty()) {
                                add("${preview.newIncomeCategoryNames.size} Income Cat.")
                            }
                            if (preview.incomeLedgerCount > 0) {
                                add("${preview.incomeLedgerCount} Income Ledgers")
                            }
                        }
                        Text(
                            text = summaryParts.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = LedgerTextSecondary
                        )
                    }
                }

                if (preview.newExpenseCategoryNames.isNotEmpty() || preview.newIncomeCategoryNames.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "New categories to create:",
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerBlue,
                                fontWeight = FontWeight.Medium
                            )
                            if (preview.newExpenseCategoryNames.isNotEmpty()) {
                                Text(
                                    text = "Expense: ${preview.newExpenseCategoryNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextSecondary
                                )
                            }
                            if (preview.newIncomeCategoryNames.isNotEmpty()) {
                                Text(
                                    text = "Income: ${preview.newIncomeCategoryNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextSecondary
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Items preview:",
                            style = MaterialTheme.typography.labelMedium,
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        preview.items.take(8).forEach { row ->
                            val typeTag = if (row.type == CategoryType.INCOME) "Income" else "Expense"
                            val label = if (row.ledgerName != null) {
                                "$typeTag • ${row.categoryName} / ${row.ledgerName}"
                            } else {
                                "$typeTag • ${row.categoryName}"
                            }
                            Text(
                                text = "• $label",
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextSecondary
                            )
                        }
                        if (preview.items.size > 8) {
                            Text(
                                text = "+ ${preview.items.size - 8} more item(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted
                            )
                        }
                    }
                }

                if (preview.duplicateNames.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "${preview.duplicateNames.size} existing duplicate(s) skipped:",
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerTextSecondary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = preview.duplicateNames.take(6).joinToString(", ") +
                                    if (preview.duplicateNames.size > 6) " +${preview.duplicateNames.size - 6} more" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted
                            )
                        }
                    }
                }

                if (preview.warnings.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerAmber.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${preview.warnings.size} row warning(s) skipped:",
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerAmber,
                                fontWeight = FontWeight.Medium
                            )
                            preview.warnings.take(6).forEach { w ->
                                Text(
                                    text = "• $w",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextMuted
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isUploading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LedgerCoral,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("ie_upload_confirm_button")
            ) {
                if (isUploading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Uploading...")
                } else {
                    Text("Upload ${preview.items.size} ${if (preview.items.size == 1) "Item" else "Items"}")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (!isUploading) onDismiss() },
                enabled = !isUploading
            ) {
                Text("Cancel", color = LedgerTextMuted)
            }
        }
    )
}
