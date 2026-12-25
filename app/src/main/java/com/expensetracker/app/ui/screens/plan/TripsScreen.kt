package com.expensetracker.app.ui.screens.plan

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.TripSummary
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.TransactionRowCard
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val tripDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSaveTrip: (
        existingId: Long,
        name: String,
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
        budgetMinor: Long?,
        isActive: Boolean,
        note: String?,
        onResult: (Result<TripEntity>) -> Unit,
    ) -> Unit,
    onToggleTripActive: (TripEntity, Boolean) -> Unit,
    onDeleteTrip: (Long) -> Unit,
    onEditTransaction: (TransactionWithDetails) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedTripId by remember { mutableStateOf<Long?>(null) }
    var editingTrip by remember { mutableStateOf<TripEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deletingTrip by remember { mutableStateOf<TripEntity?>(null) }

    val selectedSummary = selectedTripId?.let { id ->
        uiState.tripSummaries.firstOrNull { it.trip.id == id }
    }

    val activeTrips = uiState.tripSummaries.filter { it.trip.isActive }
    val pastTrips = uiState.tripSummaries.filter { !it.trip.isActive }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selectedSummary?.trip?.name ?: "Trips & Travel",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedSummary != null) {
                                selectedTripId = null
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (selectedSummary != null) {
                        IconButton(
                            onClick = {
                                editingTrip = selectedSummary.trip
                                showEditor = true
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = "Edit trip",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            if (selectedSummary == null) {
                FloatingActionButton(
                    onClick = {
                        editingTrip = null
                        showEditor = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Create trip")
                }
            }
        },
    ) { innerPadding ->
        if (selectedSummary != null) {
            TripDetailContent(
                summary = selectedSummary,
                uiState = uiState,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                onToggleActive = { active -> onToggleTripActive(selectedSummary.trip, active) },
                onRequestDelete = { deletingTrip = selectedSummary.trip },
                onEditTransaction = onEditTransaction,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.tripSummaries.isEmpty()) {
                    item(key = "empty_trips") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_cat_travel),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text("No trips yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Create a trip to track travel spending in both local foreign currency and ${uiState.preferences.currencyCode}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    if (activeTrips.isNotEmpty()) {
                        item(key = "active_header") {
                            Text(
                                text = "Active Trips (${activeTrips.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(items = activeTrips, key = { it.trip.id }) { summary ->
                            TripSummaryCard(
                                summary = summary,
                                uiState = uiState,
                                onClick = { selectedTripId = summary.trip.id },
                                onEdit = {
                                    editingTrip = summary.trip
                                    showEditor = true
                                },
                                onDelete = { deletingTrip = summary.trip },
                            )
                        }
                    }
                    if (pastTrips.isNotEmpty()) {
                        item(key = "past_header") {
                            Text(
                                text = "Archived / Past Trips (${pastTrips.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        items(items = pastTrips, key = { it.trip.id }) { summary ->
                            TripSummaryCard(
                                summary = summary,
                                uiState = uiState,
                                onClick = { selectedTripId = summary.trip.id },
                                onEdit = {
                                    editingTrip = summary.trip
                                    showEditor = true
                                },
                                onDelete = { deletingTrip = summary.trip },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        TripEditorDialog(
            editing = editingTrip,
            primaryCurrencyCode = uiState.preferences.currencyCode,
            primaryCurrencySymbol = uiState.preferences.currencySymbol,
            onDismiss = { showEditor = false },
            onSave = { name, currency, startDay, endDay, budgetMinor, isActive, note ->
                onSaveTrip(
                    editingTrip?.id ?: 0L,
                    name,
                    currency,
                    startDay,
                    endDay,
                    budgetMinor,
                    isActive,
                    note,
                ) { res ->
                    res.fold(
                        onSuccess = {
                            showEditor = false
                            scope.launch { snackbarHostState.showSnackbar("Saved trip \"${it.name}\"") }
                        },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Failed to save trip") }
                        },
                    )
                }
            },
        )
    }

    val toDelete = deletingTrip
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingTrip = null },
            title = { Text("Delete Trip?") },
            text = {
                Text("Delete \"${toDelete.name}\"? Tagged transactions will be kept and simply untagged from this trip.")
            },
            dismissButton = { TextButton(onClick = { deletingTrip = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTrip(toDelete.id)
                        if (selectedTripId == toDelete.id) selectedTripId = null
                        deletingTrip = null
                        scope.launch { snackbarHostState.showSnackbar("Trip deleted") }
                    },
                ) { Text("Delete") }
            },
        )
    }
}

@Composable
private fun TripSummaryCard(
    summary: TripSummary,
    uiState: AppUiState,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val trip = summary.trip
    val startStr = LocalDate.ofEpochDay(trip.startEpochDay).format(tripDateFmt)
    val endStr = LocalDate.ofEpochDay(trip.endEpochDay).format(tripDateFmt)
    val showLocal = !trip.currencyCode.equals(uiState.preferences.currencyCode, ignoreCase = true)
    val localConfig = uiState.formatConfig.copy(currencySymbol = FxConverter.currencySymbolFor(trip.currencyCode))

    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(trip.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = trip.currencyCode.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "$startStr – $endStr · ${summary.transactionCount} entries",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(painterResource(R.drawable.ic_edit), contentDescription = "Edit", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = MoneyFormatter.format(summary.primaryNetSpendMinor, uiState.formatConfig),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (showLocal && summary.tripCurrencyNetSpendMinor != null) {
                        Text(
                            text = "≈ ${MoneyFormatter.format(summary.tripCurrencyNetSpendMinor, localConfig)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                val tripSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                if (trip.budgetMinor != null && trip.budgetMinor > 0L) {
                    val rem = summary.remainingBudgetMinor ?: 0L
                    Text(
                        text = if (rem >= 0L) {
                            "${MoneyFormatter.format(rem, uiState.formatConfig)} left"
                        } else {
                            "${MoneyFormatter.format(-rem, uiState.formatConfig)} over"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (rem >= 0L) tripSemantic.success else tripSemantic.expense,
                    )
                }
            }

            val ratio = summary.budgetUtilizationRatio
            if (ratio != null) {
                val barSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                LinearProgressIndicator(
                    progress = { ratio.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                    color = when {
                        ratio >= 1f -> barSemantic.expense
                        ratio >= 0.8f -> barSemantic.warning
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
            }
        }
    }
}

@Composable
private fun TripDetailContent(
    summary: TripSummary,
    uiState: AppUiState,
    modifier: Modifier = Modifier,
    onToggleActive: (Boolean) -> Unit,
    onRequestDelete: () -> Unit,
    onEditTransaction: (TransactionWithDetails) -> Unit,
) {
    val trip = summary.trip
    val startStr = LocalDate.ofEpochDay(trip.startEpochDay).format(tripDateFmt)
    val endStr = LocalDate.ofEpochDay(trip.endEpochDay).format(tripDateFmt)
    val localConfig = uiState.formatConfig.copy(currencySymbol = FxConverter.currencySymbolFor(trip.currencyCode))

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "trip_summary_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "$startStr – $endStr · ${trip.currencyCode.uppercase()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = MoneyFormatter.format(summary.primaryNetSpendMinor, uiState.formatConfig),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!trip.currencyCode.equals(uiState.preferences.currencyCode, ignoreCase = true)) {
                        Text(
                            text = summary.tripCurrencyNetSpendMinor?.let {
                                "Trip currency total: ${MoneyFormatter.format(it, localConfig)}"
                            } ?: "Trip currency total: add/refresh ${trip.currencyCode} FX rate",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (trip.budgetMinor != null && trip.budgetMinor > 0L && summary.budgetUtilizationRatio != null) {
                        val detailSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                        LinearProgressIndicator(
                            progress = { summary.budgetUtilizationRatio.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = if (summary.budgetUtilizationRatio >= 1f) detailSemantic.expense else MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Budget: ${MoneyFormatter.format(trip.budgetMinor, uiState.formatConfig)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!trip.note.isNullOrBlank()) {
                        Text(trip.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Active trip", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(8.dp))
                            Switch(checked = trip.isActive, onCheckedChange = onToggleActive)
                        }
                        TextButton(onClick = onRequestDelete) {
                            Text("Delete Trip", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item(key = "trip_tx_header") {
            Text(
                text = "Tagged Transactions (${summary.transactions.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (summary.transactions.isEmpty()) {
            item(key = "trip_tx_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                ) {
                    Text(
                        text = "No transactions tagged to this trip yet. Select this trip when adding or editing an expense.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(items = summary.transactions, key = { it.transaction.id }) { detail ->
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TripEditorDialog(
    editing: TripEntity?,
    primaryCurrencyCode: String,
    primaryCurrencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (String, String, Long, Long, Long?, Boolean, String?) -> Unit,
) {
    val today = LocalDate.now()
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var currencyCode by remember(editing) { mutableStateOf(editing?.currencyCode ?: "JPY") }
    var startDate by remember(editing) { mutableStateOf(editing?.let { LocalDate.ofEpochDay(it.startEpochDay) } ?: today) }
    var endDate by remember(editing) { mutableStateOf(editing?.let { LocalDate.ofEpochDay(it.endEpochDay) } ?: today.plusDays(5)) }
    var budgetText by remember(editing) {
        mutableStateOf(editing?.budgetMinor?.let { MoneyFormatter.minorToEditableInput(it) }.orEmpty())
    }
    var isActive by remember(editing) { mutableStateOf(editing?.isActive ?: true) }
    var note by remember(editing) { mutableStateOf(editing?.note.orEmpty()) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "New Trip" else "Edit Trip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Trip Name") },
                    placeholder = { Text("e.g., Tokyo Autumn 2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("JPY", "USD", "EUR", "SGD", "KRW", "VND", "GBP", primaryCurrencyCode.uppercase()).distinct().forEach { code ->
                        FilterChip(
                            selected = currencyCode.equals(code, ignoreCase = true),
                            onClick = { currencyCode = code },
                            label = { Text(code) },
                        )
                    }
                }
                OutlinedTextField(
                    value = currencyCode,
                    onValueChange = { currencyCode = it.uppercase().take(5) },
                    label = { Text("Trip Currency Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickingStart = true }, modifier = Modifier.weight(1f)) {
                        Text(startDate.format(tripDateFmt), maxLines = 1)
                    }
                    OutlinedButton(onClick = { pickingEnd = true }, modifier = Modifier.weight(1f)) {
                        Text(endDate.format(tripDateFmt), maxLines = 1)
                    }
                }
                OutlinedTextField(
                    value = budgetText,
                    onValueChange = { budgetText = MoneyFormatter.sanitizeDecimalInput(it) },
                    label = { Text("Optional Budget ($primaryCurrencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Active (auto-suggest on Add screen)", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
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
                    val cleanName = name.trim()
                    val cleanCur = currencyCode.trim().uppercase()
                    val budgetMinor = if (budgetText.isBlank()) null else MoneyFormatter.parseToMinorUnits(budgetText)
                    when {
                        cleanName.isEmpty() -> errorMsg = "Enter a trip name"
                        cleanCur.length !in 2..5 -> errorMsg = "Enter a valid currency code"
                        endDate.isBefore(startDate) -> errorMsg = "End date must be on or after start date"
                        else -> onSave(cleanName, cleanCur, startDate.toEpochDay(), endDate.toEpochDay(), budgetMinor, isActive, note.trim().ifBlank { null })
                    }
                },
            ) { Text("Save") }
        },
    )

    if (pickingStart || pickingEnd) {
        val current = if (pickingStart) startDate else endDate
        val state = rememberDatePickerState(
            initialSelectedDateMillis = current.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingStart = false; pickingEnd = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { ms ->
                            val picked = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                            if (pickingStart) {
                                startDate = picked
                                if (endDate.isBefore(picked)) endDate = picked
                            } else {
                                endDate = picked
                            }
                        }
                        pickingStart = false
                        pickingEnd = false
                    },
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false; pickingEnd = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}
