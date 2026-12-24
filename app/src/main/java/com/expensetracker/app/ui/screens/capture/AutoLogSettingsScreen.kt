package com.expensetracker.app.ui.screens.capture

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.domain.capture.AutoLogDecision
import com.expensetracker.app.domain.capture.DuplicateDetector
import com.expensetracker.app.domain.capture.PaymentMessageParser
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutoLogSettingsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSetDuplicateWindowMinutes: (Int) -> Unit,
    onSaveRule: (
        existingId: Long,
        packageName: String?,
        merchantPattern: String,
        action: AutoLogAction,
        defaultCategoryId: Long?,
        defaultSubCategoryId: Long?,
        defaultAccountId: Long?,
        isEnabled: Boolean,
        onResult: (Result<AutoLogRuleEntity>) -> Unit,
    ) -> Unit,
    onToggleRuleEnabled: (AutoLogRuleEntity, Boolean) -> Unit,
    onDeleteRule: (Long) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = uiState.preferences

    var testInput by remember { mutableStateOf("เงินออก 185.00 บาท บัญชี xxx-1234 โอน/ชำระไปยัง 7-Eleven คงเหลือ 5,200.00 บาท") }
    var showRuleDialog by remember { mutableStateOf(false) }

    val parsedPreview = remember(testInput, prefs.currencyCode) {
        PaymentMessageParser.parse(testInput, defaultCurrencyCode = prefs.currencyCode)
    }
    val rulePreview = remember(parsedPreview, testInput, uiState.autoLogRules) {
        parsedPreview?.let {
            DuplicateDetector.evaluateAutoLogRule(it, testInput, null, uiState.autoLogRules, null)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Capture Rules & Parser", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Duplicate Detection Window
            item(key = "duplicate_window") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Duplicate Detection Window", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Pasted or shared payment alerts matching an existing transaction's amount within this window are flagged for duplicate merge.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 30, 60).forEach { mins ->
                                FilterChip(
                                    selected = prefs.duplicateWindowMinutes == mins,
                                    onClick = { onSetDuplicateWindowMinutes(mins) },
                                    label = { Text("±$mins min") },
                                )
                            }
                        }
                    }
                }
            }

            // 2. Merchant Capture Rules
            item(key = "rules_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Merchant Rules (${uiState.autoLogRules.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { showRuleDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Rule")
                    }
                }
            }

            if (uiState.autoLogRules.isEmpty()) {
                item(key = "rules_empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "Without rules, pasted and shared payment alerts go safely to your Capture Review Queue. Add a merchant rule to auto-fill a default category/account, auto-log confident matches, or skip unwanted text.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            } else {
                items(items = uiState.autoLogRules, key = { it.id }) { rule ->
                    val catName = rule.defaultCategoryId?.let { uiState.categoriesById[it]?.name }
                    val accName = rule.defaultAccountId?.let { uiState.accountsById[it]?.name }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${rule.action.label}: \"${rule.merchantPattern}\"",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = listOfNotNull(
                                        catName,
                                        accName,
                                    ).ifEmpty { listOf("Applies to pasted & shared alerts") }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { onToggleRuleEnabled(rule, it) },
                            )
                            IconButton(onClick = { onDeleteRule(rule.id) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete rule",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 3. Live Test Parser
            item(key = "test_parser") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Live Test Parser", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Paste a sample bank SMS or PromptPay alert to preview extraction & rule matching without saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = testInput,
                            onValueChange = { testInput = it },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (parsedPreview == null) {
                                    Text("No payment amount detected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                } else {
                                    Text(
                                        text = "${parsedPreview.detectedType.label} · ${MoneyFormatter.format(parsedPreview.amountMinor, uiState.formatConfig, forceVisible = true)} (${parsedPreview.currencyCode})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Merchant: ${parsedPreview.merchantName ?: "—"} · Confidence: ${parsedPreview.confidence.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    val decisionLabel = when (val d = rulePreview) {
                                        is AutoLogDecision.Skip -> "Decision: SKIP (\"${d.rule.merchantPattern}\")"
                                        is AutoLogDecision.AutoLogNow -> "Decision: AUTO-LOG immediately (\"${d.rule.merchantPattern}\")"
                                        is AutoLogDecision.QueueForReview -> "Decision: Queue for review (${d.reason})"
                                        null -> ""
                                    }
                                    Text(
                                        text = decisionLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRuleDialog) {
        CaptureRuleEditorDialog(
            uiState = uiState,
            onDismiss = { showRuleDialog = false },
            onSave = { pattern, action, catId, accId ->
                onSaveRule(0L, null, pattern, action, catId, null, accId, true) { res ->
                    res.fold(
                        onSuccess = {
                            showRuleDialog = false
                            scope.launch { snackbarHostState.showSnackbar("Saved rule for \"${it.merchantPattern}\"") }
                        },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Invalid rule") }
                        },
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaptureRuleEditorDialog(
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onSave: (String, AutoLogAction, Long?, Long?) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(AutoLogAction.QUEUE_DRAFT) }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parentCategories = remember(uiState.categories) {
        uiState.categories.filter { !it.isArchived && it.parentCategoryId == null }
    }
    val activeAccounts = remember(uiState.accountsWithBalances) {
        uiState.accountsWithBalances.map { it.account }.filter { !it.isArchived }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Merchant Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it; errorMsg = null },
                    label = { Text("Merchant Keyword (or * for all)") },
                    placeholder = { Text("e.g., 7-Eleven, Grab, OTP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Action", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AutoLogAction.entries.forEach { a ->
                        FilterChip(
                            selected = action == a,
                            onClick = { action = a },
                            label = { Text(a.label) },
                        )
                    }
                }
                if (action != AutoLogAction.SKIP) {
                    Text("Default Category (optional)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        parentCategories.take(8).forEach { cat ->
                            FilterChip(
                                selected = selectedCategoryId == cat.id,
                                onClick = { selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id },
                                label = { Text(cat.name) },
                            )
                        }
                    }
                    Text("Default Account (optional)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = selectedAccountId == acc.id,
                                onClick = { selectedAccountId = if (selectedAccountId == acc.id) null else acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    if (pattern.trim().isEmpty()) {
                        errorMsg = "Enter a merchant keyword or *"
                    } else {
                        onSave(
                            pattern.trim(),
                            action,
                            if (action == AutoLogAction.SKIP) null else selectedCategoryId,
                            if (action == AutoLogAction.SKIP) null else selectedAccountId,
                        )
                    }
                },
            ) { Text("Save Rule") }
        },
    )
}
