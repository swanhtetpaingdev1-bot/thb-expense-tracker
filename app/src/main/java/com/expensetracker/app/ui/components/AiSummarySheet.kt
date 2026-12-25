package com.expensetracker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.domain.export.AiSummaryFormat
import com.expensetracker.app.domain.export.AiSummaryOptions
import com.expensetracker.app.domain.export.AiSummaryPeriod
import com.expensetracker.app.ui.security.AppLockManager
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSummarySheet(
    onBuildSummary: (AiSummaryOptions) -> String,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit,
) {
    val context = LocalContext.current

    var selectedPeriod by remember { mutableStateOf(AiSummaryPeriod.THIS_MONTH) }
    var selectedFormat by remember { mutableStateOf(AiSummaryFormat.MARKDOWN) }
    var includeStarterPrompt by remember { mutableStateOf(true) }
    var excludePayeesAndNotes by remember { mutableStateOf(false) }
    var excludeAccountsAndBalances by remember { mutableStateOf(false) }
    var percentagesOnly by remember { mutableStateOf(false) }
    var customStart by remember { mutableStateOf(LocalDate.now().minusDays(29)) }
    var customEnd by remember { mutableStateOf(LocalDate.now()) }
    var showDateRangePicker by remember { mutableStateOf(false) }

    val options = remember(
        selectedPeriod,
        selectedFormat,
        includeStarterPrompt,
        excludePayeesAndNotes,
        excludeAccountsAndBalances,
        percentagesOnly,
        customStart,
        customEnd,
    ) {
        AiSummaryOptions(
            period = selectedPeriod,
            format = selectedFormat,
            includeStarterPrompt = includeStarterPrompt,
            excludePayeesAndNotes = excludePayeesAndNotes,
            excludeAccountsAndBalances = excludeAccountsAndBalances,
            percentagesOnly = percentagesOnly,
            customStartDate = customStart,
            customEndDate = customEnd,
        )
    }

    val generatedSummary = remember(options) { onBuildSummary(options) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkles),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text("Copy AI Summary")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Generated 100% offline. Paste into Gemini, Claude, or ChatGPT for spending advice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text("Period", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AiSummaryPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = selectedPeriod == period,
                            onClick = {
                                selectedPeriod = period
                                if (period == AiSummaryPeriod.CUSTOM_RANGE) {
                                    showDateRangePicker = true
                                }
                            },
                            label = { Text(period.label) },
                        )
                    }
                }

                if (selectedPeriod == AiSummaryPeriod.CUSTOM_RANGE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$customStart → $customEnd",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        TextButton(onClick = { showDateRangePicker = true }) {
                            Text("Change Dates")
                        }
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    AiSummaryFormat.entries.forEachIndexed { idx, fmt ->
                        SegmentedButton(
                            selected = selectedFormat == fmt,
                            onClick = { selectedFormat = fmt },
                            shape = SegmentedButtonDefaults.itemShape(idx, AiSummaryFormat.entries.size),
                            label = { Text(fmt.label) },
                        )
                    }
                }

                HorizontalDivider()
                Text("Privacy & Prompt Options", style = MaterialTheme.typography.labelLarge)

                AiToggleRow(
                    title = "Include AI starter prompt",
                    subtitle = "Prepends a prompt asking for leaks & 3 concrete savings moves",
                    checked = includeStarterPrompt,
                    onCheckedChange = { includeStarterPrompt = it },
                )
                AiToggleRow(
                    title = "Exclude Payee names & Notes",
                    subtitle = "Hides store names, top payees, notes, and loan counterparties",
                    checked = excludePayeesAndNotes,
                    onCheckedChange = { excludePayeesAndNotes = it },
                )
                AiToggleRow(
                    title = "Exclude Account names & balances",
                    subtitle = "Omits individual accounts and exact Net Worth balances",
                    checked = excludeAccountsAndBalances,
                    onCheckedChange = { excludeAccountsAndBalances = it },
                )
                AiToggleRow(
                    title = "Percentages only",
                    subtitle = "Omits all currency symbols and exact amounts everywhere",
                    checked = percentagesOnly,
                    onCheckedChange = { percentagesOnly = it },
                )

                HorizontalDivider()
                Text("Preview (${generatedSummary.length} chars)", style = MaterialTheme.typography.labelLarge)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(
                        text = generatedSummary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        AppLockManager.suppressNextAutoLock()
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Personal Finance AI Summary")
                            putExtra(Intent.EXTRA_TEXT, generatedSummary)
                        }
                        context.startActivity(Intent.createChooser(send, "Share AI Summary"))
                    },
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share")
                }
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Finance AI Summary", generatedSummary))
                        onCopied("AI summary copied to clipboard (${selectedFormat.label})")
                        onDismiss()
                    },
                ) {
                    Text("Copy")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )

    if (showDateRangePicker) {
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = customStart.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            initialSelectedEndDateMillis = customEnd.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val sMillis = pickerState.selectedStartDateMillis
                        val eMillis = pickerState.selectedEndDateMillis ?: sMillis
                        if (sMillis != null && eMillis != null) {
                            customStart = Instant.ofEpochMilli(sMillis).atZone(ZoneOffset.UTC).toLocalDate()
                            customEnd = Instant.ofEpochMilli(eMillis).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        showDateRangePicker = false
                    },
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangePicker = false }) { Text("Cancel") }
            },
        ) {
            DateRangePicker(state = pickerState)
        }
    }
}

@Composable
private fun AiToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
