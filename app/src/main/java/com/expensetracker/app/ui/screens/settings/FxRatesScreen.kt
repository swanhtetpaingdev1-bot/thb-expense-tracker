package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FxRatesScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSetSecondaryCurrency: (String?) -> Unit,
    onRefreshRates: ((Result<Int>) -> Unit) -> Unit,
    onSaveManualRate: (String, BigDecimal, (Result<FxRateCacheEntity>) -> Unit) -> Unit,
    onDeleteManualOverride: (String, (Result<Unit>) -> Unit) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = uiState.preferences
    val primaryCode = prefs.currencyCode.trim().uppercase().ifBlank { "THB" }
    val primarySymbol = prefs.currencySymbol

    var isRefreshing by remember { mutableStateOf(false) }
    var editingQuoteCode by remember { mutableStateOf<String?>(null) }
    var editingInitialRate by remember { mutableStateOf("") }
    var showManualDialog by remember { mutableStateOf(false) }

    val primaryRates = remember(uiState.fxRates, primaryCode) {
        uiState.fxRates
            .filter { it.baseCurrency.equals(primaryCode, ignoreCase = true) }
            .sortedWith(
                compareByDescending<FxRateCacheEntity> { it.isManualOverride }
                    .thenBy { it.quoteCurrency },
            )
    }
    val latestLiveDate = primaryRates.filter { !it.isManualOverride }.maxByOrNull { it.updatedAtMillis }?.asOfDate

    val triggerRefresh: () -> Unit = {
        if (!isRefreshing) {
            isRefreshing = true
            onRefreshRates { result ->
                isRefreshing = false
                scope.launch {
                    val msg = result.fold(
                        onSuccess = { count -> "Updated $count live FX rates for $primaryCode" },
                        onFailure = { err -> "Offline or FX service unavailable: ${err.message ?: "check connection"}" },
                    )
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Secondary Currency & FX", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 16.dp).size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        TextButton(onClick = triggerRefresh) {
                            Text("Refresh")
                        }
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
            item(key = "secondary_picker") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Secondary Display Currency", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Optionally show subtle equivalents next to $primaryCode on Home and transaction rows (respects Hide Balance).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val choices = remember(primaryCode) {
                            FxConverter.commonForeignCurrencies.filterNot { it.equals(primaryCode, ignoreCase = true) }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = prefs.secondaryCurrencyCode.isNullOrBlank(),
                                onClick = { onSetSecondaryCurrency(null) },
                                label = { Text("Off") },
                            )
                            choices.forEach { code ->
                                FilterChip(
                                    selected = prefs.secondaryCurrencyCode.equals(code, ignoreCase = true),
                                    onClick = { onSetSecondaryCurrency(code) },
                                    label = { Text("$code (${FxConverter.currencySymbolFor(code).trim()})") },
                                )
                            }
                        }

                        val sec = prefs.secondaryCurrencyCode
                        if (!sec.isNullOrBlank()) {
                            val secRate = uiState.secondaryCurrencyRate
                            if (secRate != null) {
                                val perOne = FxConverter.storedRateToPrimaryPerForeign(secRate)
                                    ?.setScale(4, RoundingMode.HALF_UP)
                                    ?.stripTrailingZeros()
                                    ?.toPlainString()
                                Text(
                                    text = "Active rate: 1 $sec ≈ ${perOne ?: "?"} $primaryCode",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "No cached rate for $sec yet. Refresh online or add a manual rate.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = {
                                                editingQuoteCode = sec
                                                editingInitialRate = ""
                                                showManualDialog = true
                                            },
                                        ) { Text("Set Rate") }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "actions_bar") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Offline Rate Cache", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (latestLiveDate != null) {
                                        "Last live update: $latestLiveDate · Frankfurter ECB feed"
                                    } else {
                                        "No live rates fetched yet · Works offline with manual rates"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = triggerRefresh,
                                enabled = !isRefreshing,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_repeat),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isRefreshing) "Refreshing…" else "Refresh Live")
                            }
                            OutlinedButton(
                                onClick = {
                                    editingQuoteCode = null
                                    editingInitialRate = ""
                                    showManualDialog = true
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Manual Rate")
                            }
                        }
                    }
                }
            }

            item(key = "cached_header") {
                Text(
                    text = "Cached Rates (${primaryRates.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (primaryRates.isEmpty()) {
                item(key = "empty_rates") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "Tap \"Refresh Live\" to download daily rates from Frankfurter, or add a \"Manual Rate\" for currencies like MMK, VND, or LAK.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(items = primaryRates, key = { it.pairKey }) { entry ->
                    val primaryPerForeign = FxConverter.storedRateToPrimaryPerForeign(entry.rate)
                    val friendly = primaryPerForeign
                        ?.setScale(4, RoundingMode.HALF_UP)
                        ?.stripTrailingZeros()
                        ?.toPlainString() ?: "—"
                    val storedStr = BigDecimal.valueOf(entry.rate)
                        .setScale(6, RoundingMode.HALF_UP)
                        .stripTrailingZeros()
                        .toPlainString()

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${entry.quoteCurrency} (${FxConverter.currencySymbolFor(entry.quoteCurrency).trim()})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (entry.isManualOverride) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "Manual",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "1 ${entry.quoteCurrency} = $friendly $primaryCode",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "1 $primaryCode = $storedStr ${entry.quoteCurrency} · ${entry.asOfDate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingQuoteCode = entry.quoteCurrency
                                    editingInitialRate = primaryPerForeign
                                        ?.setScale(4, RoundingMode.HALF_UP)
                                        ?.stripTrailingZeros()
                                        ?.toPlainString()
                                        .orEmpty()
                                    showManualDialog = true
                                },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_edit),
                                    contentDescription = "Edit manual rate",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (entry.isManualOverride) {
                                IconButton(
                                    onClick = {
                                        onDeleteManualOverride(entry.pairKey) { res ->
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    res.fold(
                                                        onSuccess = { "Removed manual override for ${entry.quoteCurrency}" },
                                                        onFailure = { it.message ?: "Delete failed" },
                                                    ),
                                                )
                                            }
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Remove manual override",
                                        tint = MaterialTheme.colorScheme.error,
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

    if (showManualDialog) {
        ManualFxRateDialog(
            primaryCode = primaryCode,
            primarySymbol = primarySymbol,
            initialQuoteCode = editingQuoteCode,
            initialPrimaryPerForeign = editingInitialRate,
            onDismiss = { showManualDialog = false },
            onSave = { quoteCode, rateBd ->
                onSaveManualRate(quoteCode, rateBd) { res ->
                    res.fold(
                        onSuccess = {
                            showManualDialog = false
                            scope.launch {
                                snackbarHostState.showSnackbar("Saved manual rate for ${it.quoteCurrency}")
                            }
                        },
                        onFailure = { err ->
                            scope.launch {
                                snackbarHostState.showSnackbar(err.message ?: "Invalid exchange rate")
                            }
                        },
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualFxRateDialog(
    primaryCode: String,
    primarySymbol: String,
    initialQuoteCode: String?,
    initialPrimaryPerForeign: String,
    onDismiss: () -> Unit,
    onSave: (String, BigDecimal) -> Unit,
) {
    var quoteCode by remember(initialQuoteCode) { mutableStateOf(initialQuoteCode.orEmpty()) }
    var rateInput by remember(initialPrimaryPerForeign) { mutableStateOf(initialPrimaryPerForeign) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedRate = remember(rateInput) {
        rateInput.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
    }
    val cleanCode = quoteCode.trim().uppercase()

    // Live preview so rate direction is unmistakable (100 USD ≈ ฿3,500.00 or 100,000 MMK ≈ ฿900.00)
    val previewText = remember(parsedRate, cleanCode, primarySymbol) {
        if (parsedRate == null || cleanCode.length < 2) {
            null
        } else {
            val sampleForeignUnits = if (parsedRate < BigDecimal("0.1")) 10_000L else 100L
            val sampleMinor = FxConverter.convertForeignToPrimaryUsingDirectMultiplier(
                foreignAmountMinor = sampleForeignUnits * 100L,
                primaryPerOneForeign = parsedRate,
            )
            val primaryFormatted = MoneyFormatter.format(
                amountMinor = sampleMinor,
                config = MoneyFormatConfig(currencySymbol = primarySymbol),
                forceVisible = true,
            )
            "Preview: $sampleForeignUnits $cleanCode ≈ $primaryFormatted"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manual Exchange Rate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Manual rates are preserved when refreshing live rates. Ideal for MMK, VND, LAK, or custom card rates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("USD", "EUR", "JPY", "MMK", "VND", "LAK", "SGD", "GBP")
                        .filterNot { it.equals(primaryCode, ignoreCase = true) }
                        .forEach { preset ->
                            FilterChip(
                                selected = cleanCode == preset,
                                onClick = { quoteCode = preset; errorMsg = null },
                                label = { Text(preset) },
                            )
                        }
                }
                OutlinedTextField(
                    value = quoteCode,
                    onValueChange = { quoteCode = it.uppercase().take(5); errorMsg = null },
                    label = { Text("Foreign Currency Code") },
                    placeholder = { Text("e.g., USD, MMK") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rateInput,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isDigit() || it == '.' }
                        if (filtered.count { it == '.' } <= 1) {
                            rateInput = filtered
                            errorMsg = null
                        }
                    },
                    label = { Text("1 ${cleanCode.ifBlank { "Foreign" }} = ? $primaryCode") },
                    placeholder = { Text("e.g., 35.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (previewText != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                        )
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = {
                    val rate = parsedRate
                    when {
                        cleanCode.length !in 2..5 -> errorMsg = "Enter a 2–5 letter currency code"
                        cleanCode == primaryCode -> errorMsg = "Currency must differ from $primaryCode"
                        rate == null -> errorMsg = "Enter a positive rate"
                        else -> onSave(cleanCode, rate)
                    }
                },
            ) {
                Text("Save Rate")
            }
        },
    )
}
