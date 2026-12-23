package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvPreview

@Composable
fun CsvImportSheet(
    preview: CsvPreview,
    onDismiss: () -> Unit,
    onImport: (CsvColumnMapping, (Result<Int>) -> Unit) -> Unit,
) {
    val headers = preview.headers
    var dateIndex by remember(headers) {
        mutableStateOf(guessColumnIndex(headers, listOf("date", "timestamp", "time", "day")) ?: 0)
    }
    var amountIndex by remember(headers) {
        mutableStateOf(
            guessColumnIndex(headers, listOf("amount", "total", "value", "price", "cost"))
                ?: (if (headers.size > 1) 1 else 0),
        )
    }
    var typeIndex by remember(headers) {
        mutableStateOf(guessColumnIndex(headers, listOf("type", "direction", "kind")))
    }
    var categoryIndex by remember(headers) {
        mutableStateOf(guessColumnIndex(headers, listOf("category", "cat", "group")))
    }
    var accountIndex by remember(headers) {
        mutableStateOf(guessColumnIndex(headers, listOf("account", "wallet", "bank", "source")))
    }
    var payeeIndex by remember(headers) {
        mutableStateOf(guessColumnIndex(headers, listOf("payee", "merchant", "store", "shop", "vendor")))
    }
    var noteIndex by remember(headers) {
        mutableStateOf(guessColumnIndex(headers, listOf("note", "memo", "description", "detail", "comment")))
    }
    var isImporting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = { Text("Import CSV") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${preview.rows.size} row(s) detected. Map columns below before importing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (headers.isEmpty() || preview.rows.isEmpty()) {
                    Text(
                        text = "The selected CSV file does not contain a header row and data rows.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    PreviewSampleBox(headers = headers, sampleRows = preview.rows.take(3))

                    Spacer(Modifier.height(2.dp))
                    RequiredColumnPicker(
                        label = "Date *",
                        headers = headers,
                        selectedIndex = dateIndex.coerceIn(0, headers.lastIndex),
                        onSelect = { dateIndex = it },
                    )
                    RequiredColumnPicker(
                        label = "Amount *",
                        headers = headers,
                        selectedIndex = amountIndex.coerceIn(0, headers.lastIndex),
                        onSelect = { amountIndex = it },
                    )
                    OptionalColumnPicker(
                        label = "Type",
                        headers = headers,
                        selectedIndex = typeIndex,
                        onSelect = { typeIndex = it },
                    )
                    OptionalColumnPicker(
                        label = "Category",
                        headers = headers,
                        selectedIndex = categoryIndex,
                        onSelect = { categoryIndex = it },
                    )
                    OptionalColumnPicker(
                        label = "Account",
                        headers = headers,
                        selectedIndex = accountIndex,
                        onSelect = { accountIndex = it },
                    )
                    OptionalColumnPicker(
                        label = "Payee",
                        headers = headers,
                        selectedIndex = payeeIndex,
                        onSelect = { payeeIndex = it },
                    )
                    OptionalColumnPicker(
                        label = "Note",
                        headers = headers,
                        selectedIndex = noteIndex,
                        onSelect = { noteIndex = it },
                    )
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = headers.isNotEmpty() && preview.rows.isNotEmpty() && !isImporting,
                onClick = {
                    isImporting = true
                    errorMessage = null
                    val mapping = CsvColumnMapping(
                        dateIndex = dateIndex.coerceIn(0, headers.lastIndex),
                        amountIndex = amountIndex.coerceIn(0, headers.lastIndex),
                        typeIndex = typeIndex,
                        categoryIndex = categoryIndex,
                        accountIndex = accountIndex,
                        payeeIndex = payeeIndex,
                        noteIndex = noteIndex,
                    )
                    onImport(mapping) { result ->
                        isImporting = false
                        result.onSuccess {
                            onDismiss()
                        }.onFailure { err ->
                            errorMessage = err.message ?: "CSV import failed"
                        }
                    }
                },
            ) {
                Text(if (isImporting) "Importing..." else "Import")
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isImporting,
                onClick = onDismiss,
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun PreviewSampleBox(
    headers: List<String>,
    sampleRows: List<List<String>>,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .horizontalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "Preview (first ${sampleRows.size})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            headers.forEachIndexed { idx, header ->
                Text(
                    text = header.ifBlank { "Col ${idx + 1}" },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(88.dp),
                )
            }
        }
        sampleRows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                headers.indices.forEach { idx ->
                    Text(
                        text = row.getOrNull(idx).orEmpty().ifBlank { "—" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(88.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RequiredColumnPicker(
    label: String,
    headers: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = headers.getOrNull(selectedIndex)?.ifBlank { "Column ${selectedIndex + 1}" }
        ?: "Column ${selectedIndex + 1}"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                headers.forEachIndexed { idx, header ->
                    DropdownMenuItem(
                        text = { Text(header.ifBlank { "Column ${idx + 1}" }) },
                        onClick = {
                            onSelect(idx)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun OptionalColumnPicker(
    label: String,
    headers: List<String>,
    selectedIndex: Int?,
    onSelect: (Int?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = selectedIndex?.let { idx ->
        headers.getOrNull(idx)?.ifBlank { "Column ${idx + 1}" }
    } ?: "None"

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text("None") },
                    onClick = {
                        onSelect(null)
                        expanded = false
                    },
                )
                headers.forEachIndexed { idx, header ->
                    DropdownMenuItem(
                        text = { Text(header.ifBlank { "Column ${idx + 1}" }) },
                        onClick = {
                            onSelect(idx)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

private fun guessColumnIndex(headers: List<String>, keywords: List<String>): Int? {
    val normalized = headers.map { it.trim().lowercase() }
    for (kw in keywords) {
        val exact = normalized.indexOfFirst { it == kw }
        if (exact >= 0) return exact
    }
    for (kw in keywords) {
        val partial = normalized.indexOfFirst { it.contains(kw) }
        if (partial >= 0) return partial
    }
    return null
}
