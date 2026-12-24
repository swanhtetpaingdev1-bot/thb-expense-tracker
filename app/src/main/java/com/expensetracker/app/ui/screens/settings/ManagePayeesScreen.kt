package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PayeeSummary
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.TransactionRowCard
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val payeeDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManagePayeesScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onRenamePayee: (String, String, (Result<Unit>) -> Unit) -> Unit,
    onMergePayees: (List<String>, String, (Result<Int>) -> Unit) -> Unit,
    onEditTransaction: (TransactionWithDetails) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val zoneId = ZoneId.systemDefault()

    var searchQuery by remember { mutableStateOf("") }
    var selectedPayeeKey by remember { mutableStateOf<String?>(null) }
    var renamingSummary by remember { mutableStateOf<PayeeSummary?>(null) }
    var showMergeDialog by remember { mutableStateOf(false) }

    val filteredPayees = remember(uiState.payeeSummaries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            uiState.payeeSummaries
        } else {
            uiState.payeeSummaries.filter { s ->
                s.displayName.lowercase().contains(q) || s.rawVariants.any { it.lowercase().contains(q) }
            }
        }
    }
    val selectedSummary = selectedPayeeKey?.let { key ->
        uiState.payeeSummaries.firstOrNull { it.normalizedKey == key }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selectedSummary?.displayName ?: "Payees & Stores",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedSummary != null) {
                                selectedPayeeKey = null
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (selectedSummary == null && uiState.payeeSummaries.size >= 2) {
                        TextButton(onClick = { showMergeDialog = true }) {
                            Text("Merge")
                        }
                    } else if (selectedSummary != null) {
                        IconButton(onClick = { renamingSummary = selectedSummary }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = "Rename store",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        if (selectedSummary != null) {
            PayeePriceHistoryContent(
                summary = selectedSummary,
                uiState = uiState,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                onEditTransaction = onEditTransaction,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search store or payee…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (filteredPayees.isEmpty()) {
                        item(key = "empty_payees") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_store),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Text(
                                        text = if (uiState.payeeSummaries.isEmpty()) "No payees recorded yet" else "No matching payees",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "Add a Payee / Store on transactions to track total spend per store, merge duplicates, and inspect price history.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(items = filteredPayees, key = { it.normalizedKey }) { summary ->
                            val lastDate = Instant.ofEpochMilli(summary.lastVisitMillis)
                                .atZone(zoneId)
                                .toLocalDate()
                                .format(payeeDateFmt)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { selectedPayeeKey = summary.normalizedKey },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = summary.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "${summary.visitCount} visit(s) · Last $lastDate",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "Avg ${MoneyFormatter.format(summary.avgAmountMinor, uiState.formatConfig)} · Latest ${MoneyFormatter.format(summary.latestAmountMinor, uiState.formatConfig)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = MoneyFormatter.format(
                                                if (summary.totalNetExpenseMinor > 0L) summary.totalNetExpenseMinor else summary.totalIncomeMinor,
                                                uiState.formatConfig,
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        IconButton(onClick = { renamingSummary = summary }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_edit),
                                                contentDescription = "Rename",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val toRename = renamingSummary
    if (toRename != null) {
        var newName by remember(toRename) { mutableStateOf(toRename.displayName) }
        AlertDialog(
            onDismissRequest = { renamingSummary = null },
            title = { Text("Rename Store / Payee") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Updates all ${toRename.visitCount} matching transaction(s) and recurring rules.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("New Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            dismissButton = { TextButton(onClick = { renamingSummary = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = newName.trim()
                        if (clean.isNotEmpty()) {
                            if (toRename.rawVariants.size > 1) {
                                onMergePayees(toRename.rawVariants, clean) { res ->
                                    res.fold(
                                        onSuccess = {
                                            renamingSummary = null
                                            if (selectedPayeeKey == toRename.normalizedKey) {
                                                selectedPayeeKey = com.expensetracker.app.domain.finance.PayeeStatsCalculator.normalizeKey(clean)
                                            }
                                            scope.launch { snackbarHostState.showSnackbar("Renamed to \"$clean\"") }
                                        },
                                        onFailure = { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Rename failed") }
                                        },
                                    )
                                }
                            } else {
                                onRenamePayee(toRename.displayName, clean) { res ->
                                    res.fold(
                                        onSuccess = {
                                            renamingSummary = null
                                            if (selectedPayeeKey == toRename.normalizedKey) {
                                                selectedPayeeKey = com.expensetracker.app.domain.finance.PayeeStatsCalculator.normalizeKey(clean)
                                            }
                                            scope.launch { snackbarHostState.showSnackbar("Renamed to \"$clean\"") }
                                        },
                                        onFailure = { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Rename failed") }
                                        },
                                    )
                                }
                            }
                        }
                    },
                ) { Text("Save") }
            },
        )
    }

    if (showMergeDialog) {
        MergePayeesDialog(
            payees = uiState.payeeSummaries,
            onDismiss = { showMergeDialog = false },
            onConfirmMerge = { sources, target ->
                onMergePayees(sources, target) { res ->
                    res.fold(
                        onSuccess = { count ->
                            showMergeDialog = false
                            scope.launch { snackbarHostState.showSnackbar("Merged $count payee variant(s) into \"$target\"") }
                        },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Merge failed") }
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun PayeePriceHistoryContent(
    summary: PayeeSummary,
    uiState: AppUiState,
    modifier: Modifier = Modifier,
    onEditTransaction: (TransactionWithDetails) -> Unit,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "price_stats") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Price History & Spend Summary", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${summary.visitCount} visit(s) · Total Net Spend ${MoneyFormatter.format(summary.totalNetExpenseMinor, uiState.formatConfig)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PriceMetricChip("Min", MoneyFormatter.format(summary.minAmountMinor, uiState.formatConfig), Modifier.weight(1f))
                        PriceMetricChip("Avg", MoneyFormatter.format(summary.avgAmountMinor, uiState.formatConfig), Modifier.weight(1f))
                        PriceMetricChip("Latest", MoneyFormatter.format(summary.latestAmountMinor, uiState.formatConfig), Modifier.weight(1f))
                    }
                    if (summary.maxAmountMinor > summary.minAmountMinor) {
                        Text(
                            text = "Highest recorded: ${MoneyFormatter.format(summary.maxAmountMinor, uiState.formatConfig)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item(key = "history_header") {
            Text(
                text = "Transactions Over Time (${summary.priceHistory.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        items(items = summary.priceHistory, key = { it.transaction.id }) { detail ->
            TransactionRowCard(
                detail = detail,
                categoriesById = uiState.categoriesById,
                accountsById = uiState.accountsById,
                formatConfig = uiState.formatConfig,
                showTransactionTime = uiState.preferences.showTransactionTime,
                secondaryCurrencyCode = uiState.preferences.secondaryCurrencyCode,
                secondaryCurrencyRate = uiState.secondaryCurrencyRate,
                onClick = { onEditTransaction(detail) },
            )
        }
    }
}

@Composable
private fun PriceMetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun MergePayeesDialog(
    payees: List<PayeeSummary>,
    onDismiss: () -> Unit,
    onConfirmMerge: (List<String>, String) -> Unit,
) {
    val selectedKeys = remember { mutableStateListOf<String>() }
    var targetName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge Duplicate Payees") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Select 2 or more payees to combine into one canonical name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(items = payees, key = { it.normalizedKey }) { p ->
                        val chosen = p.normalizedKey in selectedKeys
                        FilterChip(
                            selected = chosen,
                            onClick = {
                                if (chosen) {
                                    selectedKeys.remove(p.normalizedKey)
                                } else {
                                    selectedKeys.add(p.normalizedKey)
                                    if (targetName.isBlank()) targetName = p.displayName
                                }
                            },
                            label = { Text("${p.displayName} (${p.visitCount})") },
                        )
                    }
                }
                OutlinedTextField(
                    value = targetName,
                    onValueChange = { targetName = it },
                    label = { Text("Merged Canonical Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                enabled = selectedKeys.size >= 2 && targetName.trim().isNotEmpty(),
                onClick = {
                    val allRawVariants = payees
                        .filter { it.normalizedKey in selectedKeys }
                        .flatMap { it.rawVariants }
                    onConfirmMerge(allRawVariants, targetName.trim())
                },
            ) {
                Text("Merge (${selectedKeys.size})")
            }
        },
    )
}
