package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvPreview
import com.expensetracker.app.domain.export.CsvImportPreset
import com.expensetracker.app.domain.export.CsvImportPresets
import com.expensetracker.app.domain.export.ParsedCsvRowPreview
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.fx.FxConverter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CsvImportSheet(
    preview: CsvPreview,
    existingTransactions: List<TransactionWithDetails> = emptyList(),
    primaryCurrencyCode: String = "THB",
    onDismiss: () -> Unit,
    onImport: (CsvColumnMapping, Boolean, (Result<Int>) -> Unit) -> Unit,
) {
    val headers = preview.headers
    var selectedPreset by remember(headers) { mutableStateOf(CsvImportPresets.detectPreset(headers)) }
    val initialMatch = remember(headers, selectedPreset) { CsvImportPresets.buildMapping(headers, selectedPreset) }

    var dateIndex by remember(headers) { mutableIntStateOf(initialMatch.mapping.dateIndex) }
    var amountIndex by remember(headers) { mutableIntStateOf(initialMatch.mapping.amountIndex) }
    var typeIndex by remember(headers) { mutableStateOf(initialMatch.mapping.typeIndex) }
    var categoryIndex by remember(headers) { mutableStateOf(initialMatch.mapping.categoryIndex) }
    var subCategoryIndex by remember(headers) { mutableStateOf(initialMatch.mapping.subCategoryIndex) }
    var accountIndex by remember(headers) { mutableStateOf(initialMatch.mapping.accountIndex) }
    var payeeIndex by remember(headers) { mutableStateOf(initialMatch.mapping.payeeIndex) }
    var noteIndex by remember(headers) { mutableStateOf(initialMatch.mapping.noteIndex) }
    var currencyIndex by remember(headers) { mutableStateOf(initialMatch.mapping.currencyIndex) }
    var tagIndex by remember(headers) { mutableStateOf(initialMatch.mapping.tagIndex) }
    var missingHints by remember(headers) { mutableStateOf(initialMatch.missingHints) }
    var skipDuplicates by remember { mutableStateOf(true) }

    var isImporting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun applyPreset(preset: CsvImportPreset) {
        selectedPreset = preset
        val match = CsvImportPresets.buildMapping(headers, preset)
        dateIndex = match.mapping.dateIndex
        amountIndex = match.mapping.amountIndex
        typeIndex = match.mapping.typeIndex
        categoryIndex = match.mapping.categoryIndex
        subCategoryIndex = match.mapping.subCategoryIndex
        accountIndex = match.mapping.accountIndex
        payeeIndex = match.mapping.payeeIndex
        noteIndex = match.mapping.noteIndex
        currencyIndex = match.mapping.currencyIndex
        tagIndex = match.mapping.tagIndex
        missingHints = match.missingHints
        errorMessage = null
    }

    val currentMapping = remember(
        headers, dateIndex, amountIndex, typeIndex, categoryIndex, subCategoryIndex,
        accountIndex, payeeIndex, noteIndex, currencyIndex, tagIndex, selectedPreset,
    ) {
        CsvColumnMapping(
            dateIndex = if (headers.isEmpty()) 0 else dateIndex.coerceIn(0, headers.lastIndex),
            amountIndex = if (headers.isEmpty()) 0 else amountIndex.coerceIn(0, headers.lastIndex),
            typeIndex = typeIndex,
            categoryIndex = categoryIndex,
            subCategoryIndex = subCategoryIndex,
            accountIndex = accountIndex,
            payeeIndex = payeeIndex,
            noteIndex = noteIndex,
            currencyIndex = currencyIndex,
            tagIndex = tagIndex,
            preset = selectedPreset,
        )
    }

    val summary = remember(preview, currentMapping, existingTransactions, primaryCurrencyCode) {
        if (headers.isEmpty() || preview.rows.isEmpty()) {
            null
        } else {
            CsvImportPresets.buildPreviewSummary(
                preview = preview,
                mapping = currentMapping,
                existingTransactions = existingTransactions,
                defaultCurrencyCode = primaryCurrencyCode,
            )
        }
    }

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
                    text = "${preview.rows.size} row(s) found. Pick an app preset or map columns manually.",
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CsvImportPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = { applyPreset(preset) },
                                label = { Text(preset.label) },
                            )
                        }
                    }

                    if (selectedPreset == CsvImportPreset.MONEY_MANAGER) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Tip: If Money Manager exported an Excel (.xlsx) file, open and Save As / Export to .csv first.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }

                    if (missingHints.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFD97706).copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Couldn't auto-match: ${missingHints.joinToString(", ")}. Adjust the dropdowns below before importing.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF92400E),
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }

                    if (summary != null) {
                        ParsedPreviewSummaryCard(
                            validCount = summary.validRowCount,
                            skippedCount = summary.skippedRowCount,
                            duplicateCount = summary.potentialDuplicateCount,
                            sampleRows = summary.sampleRows,
                        )
                        if (summary.potentialDuplicateCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = skipDuplicates,
                                    onCheckedChange = { skipDuplicates = it },
                                )
                                Text(
                                    text = "Skip ${summary.potentialDuplicateCount} matching date+amount row(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    PreviewSampleBox(headers = headers, sampleRows = preview.rows.take(3))

                    HorizontalDivider()
                    RequiredColumnPicker("Date *", headers, dateIndex.coerceIn(0, headers.lastIndex)) { dateIndex = it }
                    RequiredColumnPicker("Amount *", headers, amountIndex.coerceIn(0, headers.lastIndex)) { amountIndex = it }
                    OptionalColumnPicker("Type", headers, typeIndex) { typeIndex = it }
                    OptionalColumnPicker("Category", headers, categoryIndex) { categoryIndex = it }
                    OptionalColumnPicker("Subcategory", headers, subCategoryIndex) { subCategoryIndex = it }
                    OptionalColumnPicker("Account / Wallet", headers, accountIndex) { accountIndex = it }
                    OptionalColumnPicker("Payee", headers, payeeIndex) { payeeIndex = it }
                    OptionalColumnPicker("Note / Description", headers, noteIndex) { noteIndex = it }
                    OptionalColumnPicker("Currency", headers, currencyIndex) { currencyIndex = it }
                    OptionalColumnPicker("Tags / Labels", headers, tagIndex) { tagIndex = it }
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
                enabled = headers.isNotEmpty() && preview.rows.isNotEmpty() && (summary?.validRowCount ?: 0) > 0 && !isImporting,
                onClick = {
                    isImporting = true
                    errorMessage = null
                    onImport(currentMapping, skipDuplicates) { result ->
                        isImporting = false
                        result.onSuccess {
                            onDismiss()
                        }.onFailure { err ->
                            errorMessage = err.message ?: "CSV import failed"
                        }
                    }
                },
            ) {
                val countLabel = summary?.let { s ->
                    val effective = if (skipDuplicates) (s.validRowCount - s.potentialDuplicateCount).coerceAtLeast(0) else s.validRowCount
                    " ($effective)"
                }.orEmpty()
                Text(if (isImporting) "Importing..." else "Import$countLabel")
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
private fun ParsedPreviewSummaryCard(
    validCount: Int,
    skippedCount: Int,
    duplicateCount: Int,
    sampleRows: List<ParsedCsvRowPreview>,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Parsed preview: $validCount valid" +
                    (if (skippedCount > 0) " · $skippedCount skipped" else "") +
                    (if (duplicateCount > 0) " · $duplicateCount possible dup" else ""),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            sampleRows.forEach { r ->
                val fmt = MoneyFormatConfig(currencySymbol = FxConverter.currencySymbolFor(r.currencyCode))
                val catText = listOfNotNull(r.categoryLabel, r.subCategoryLabel).joinToString(" › ")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${r.dateLabel} · ${r.type.name.take(3)} · $catText" + if (r.isPotentialDuplicate) " (dup)" else "",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = MoneyFormatter.format(r.amountMinor, fmt, forceVisible = true),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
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
            text = "Raw columns (first ${sampleRows.size})",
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
