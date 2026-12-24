package com.expensetracker.app.ui.screens.addedit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.data.repository.CategoryRepository
import com.expensetracker.app.data.repository.SmartSuggestion
import com.expensetracker.app.data.repository.SplitDraft
import com.expensetracker.app.data.repository.TransactionRepository
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.components.InlineCategoryDialog
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class EditableSplitRow(
    val id: Int,
    var categoryId: Long,
    var subCategoryId: Long?,
    var amountText: String,
    var isRefund: Boolean,
    var note: String,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditTransactionScreen(
    editing: TransactionWithDetails?,
    accounts: List<AccountEntity>,
    defaultAccountId: Long,
    categories: List<CategoryEntity>,
    tags: List<TagEntity>,
    payeeSuggestions: List<String>,
    expenseSmartSuggestions: List<SmartSuggestion>,
    incomeSmartSuggestions: List<SmartSuggestion>,
    formatConfig: MoneyFormatConfig,
    primaryCurrencyCode: String = "THB",
    trips: List<TripEntity> = emptyList(),
    fxRatesByPairKey: Map<String, FxRateCacheEntity> = emptyMap(),
    onBack: () -> Unit,
    onCreateCategory: (String, CategoryType, Long?, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onCreateTag: (String, (Result<TagEntity>) -> Unit) -> Unit,
    onSave: (
        existingId: Long,
        previousTimestampMillis: Long?,
        type: TransactionType,
        amountMinor: Long,
        accountId: Long,
        toAccountId: Long?,
        categoryId: Long?,
        subCategoryId: Long?,
        refundForCategoryId: Long?,
        payeeName: String?,
        note: String?,
        timestampMillis: Long,
        hasTime: Boolean,
        isSplit: Boolean,
        splits: List<SplitDraft>,
        tagIds: List<Long>,
        transferFeeMinor: Long,
        originalCurrencyCode: String?,
        originalAmountMinor: Long?,
        exchangeRate: Double?,
        tripId: Long?,
        onResult: (Result<Long>) -> Unit,
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val zoneId = ZoneId.systemDefault()
    val cleanPrimaryCode = primaryCurrencyCode.trim().uppercase().ifBlank { "THB" }

    val existingTx = editing?.transaction
    // 0 = Expense, 1 = Income (with Refund toggle), 2 = Transfer
    var selectedTabIndex by remember(editing) {
        mutableIntStateOf(
            when (existingTx?.type) {
                TransactionType.INCOME, TransactionType.REFUND -> 1
                TransactionType.TRANSFER -> 2
                else -> 0
            },
        )
    }
    val isExpenseTab = selectedTabIndex == 0
    val isIncomeTab = selectedTabIndex == 1
    val isTransferTab = selectedTabIndex == 2

    var isRefund by remember(editing) {
        mutableStateOf(existingTx?.type == TransactionType.REFUND)
    }
    var amountText by remember(editing) {
        mutableStateOf(existingTx?.let { MoneyFormatter.minorToEditableInput(it.amountMinor) } ?: "")
    }
    var transferFeeText by remember(editing) { mutableStateOf("") }

    // Foreign-currency entry state
    var selectedCurrency by remember(editing, cleanPrimaryCode) {
        mutableStateOf(existingTx?.originalCurrencyCode?.uppercase() ?: cleanPrimaryCode)
    }
    var foreignAmountText by remember(editing) {
        mutableStateOf(existingTx?.originalAmountMinor?.let { MoneyFormatter.minorToEditableInput(it) }.orEmpty())
    }
    var primaryPerForeignText by remember(editing) {
        mutableStateOf(
            existingTx?.exchangeRate
                ?.let { FxConverter.storedRateToPrimaryPerForeign(it) }
                ?.setScale(4, RoundingMode.HALF_UP)
                ?.stripTrailingZeros()
                ?.toPlainString()
                .orEmpty(),
        )
    }
    val isForeignCurrency = !isTransferTab && !selectedCurrency.equals(cleanPrimaryCode, ignoreCase = true)

    val activeAccounts = accounts.filter { !it.isArchived }
    var selectedAccountId by remember(editing, defaultAccountId) {
        mutableLongStateOf(
            existingTx?.accountId
                ?: activeAccounts.firstOrNull { it.id == defaultAccountId }?.id
                ?: activeAccounts.firstOrNull()?.id
                ?: SeedDefaults.CASH_ACCOUNT_ID,
        )
    }
    var selectedToAccountId by remember(editing, activeAccounts) {
        mutableStateOf(
            existingTx?.toAccountId
                ?: activeAccounts.firstOrNull { it.id != selectedAccountId }?.id,
        )
    }

    val effectiveCategoryType = if (isIncomeTab && !isRefund) CategoryType.INCOME else CategoryType.EXPENSE
    val groups = remember(categories, effectiveCategoryType) {
        CategoryRepository.groupByParent(categories, effectiveCategoryType)
    }

    var selectedParentId by remember(editing) {
        mutableLongStateOf(
            existingTx?.refundForCategoryId
                ?: existingTx?.categoryId
                ?: SeedDefaults.FOOD_CATEGORY_ID,
        )
    }
    var selectedSubId by remember(editing) { mutableStateOf(existingTx?.subCategoryId) }

    var isSplit by remember(editing) { mutableStateOf(existingTx?.isSplit == true) }
    var nextSplitRowId by remember { mutableIntStateOf(1) }
    val splitRows = remember(editing) {
        mutableStateListOf<EditableSplitRow>().apply {
            if (editing != null && editing.splits.isNotEmpty()) {
                editing.splits.forEach { s ->
                    add(
                        EditableSplitRow(
                            id = nextSplitRowId++,
                            categoryId = s.categoryId,
                            subCategoryId = s.subCategoryId,
                            amountText = MoneyFormatter.minorToEditableInput(s.amountMinor),
                            isRefund = s.isRefund,
                            note = s.note.orEmpty(),
                        ),
                    )
                }
            }
        }
    }

    var payeeText by remember(editing) { mutableStateOf(existingTx?.payeeName.orEmpty()) }
    var noteText by remember(editing) { mutableStateOf(existingTx?.note.orEmpty()) }
    val selectedTagIds = remember(editing) {
        mutableStateListOf<Long>().apply {
            editing?.tags?.forEach { add(it.id) }
        }
    }

    val initialZdt = remember(editing) {
        Instant.ofEpochMilli(existingTx?.timestampMillis ?: System.currentTimeMillis()).atZone(zoneId)
    }
    var selectedDate by remember(editing) { mutableStateOf(initialZdt.toLocalDate()) }
    var includeTime by remember(editing) { mutableStateOf(existingTx?.hasTime ?: true) }
    var selectedTime by remember(editing) { mutableStateOf(initialZdt.toLocalTime()) }

    val selectableTrips = remember(trips, existingTx?.tripId) {
        trips.filter { it.isActive || it.id == existingTx?.tripId }
    }
    var selectedTripId by remember(editing, trips) {
        val initialDay = initialZdt.toLocalDate().toEpochDay()
        mutableStateOf(
            if (existingTx != null) {
                existingTx.tripId
            } else {
                trips.firstOrNull { it.isActive && initialDay in it.startEpochDay..it.endEpochDay }?.id
            },
        )
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf<CategoryType?>(null) }
    var newCategoryParentId by remember { mutableStateOf<Long?>(null) }
    var newCategoryError by remember { mutableStateOf<String?>(null) }
    var showNewTagDialog by remember { mutableStateOf(false) }

    val selectedGroup = groups.firstOrNull { it.parent.id == selectedParentId } ?: groups.firstOrNull()
    val effectiveParentId = selectedGroup?.parent?.id ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
    val smartSuggestions = if (isIncomeTab) incomeSmartSuggestions else expenseSmartSuggestions
    val filteredPayees = payeeSuggestions.filter {
        payeeText.isNotBlank() && it.contains(payeeText, ignoreCase = true) && !it.equals(payeeText, ignoreCase = true)
    }.take(5)

    val syncPrimaryFromForeign: (String, String) -> Unit = { foreignStr, rateStr ->
        val fMinor = MoneyFormatter.parseToMinorUnits(foreignStr)
        val rBd = rateStr.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
        if (fMinor != null && fMinor > 0L && rBd != null) {
            val converted = FxConverter.convertForeignToPrimaryUsingDirectMultiplier(fMinor, rBd)
            amountText = MoneyFormatter.minorToEditableInput(converted)
        }
    }

    val totalMinor = MoneyFormatter.parseToMinorUnits(amountText) ?: 0L
    val splitSumMinor = splitRows.sumOf { row ->
        val minor = MoneyFormatter.parseToMinorUnits(row.amountText) ?: 0L
        if (row.isRefund) -minor else minor
    }
    val splitRemainingMinor = totalMinor - splitSumMinor

    val submit: () -> Unit = {
        val foreignMinor = if (isForeignCurrency) MoneyFormatter.parseToMinorUnits(foreignAmountText) else null
        val directRateBd = if (isForeignCurrency) primaryPerForeignText.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } else null

        val parsedAmount = if (isForeignCurrency && foreignMinor != null && foreignMinor > 0L && directRateBd != null) {
            FxConverter.convertForeignToPrimaryUsingDirectMultiplier(foreignMinor, directRateBd)
        } else {
            MoneyFormatter.parseToMinorUnits(amountText)
        }
        val parsedFee = MoneyFormatter.parseToMinorUnits(transferFeeText, allowZero = true) ?: 0L

        if (isForeignCurrency && (foreignMinor == null || foreignMinor <= 0L)) {
            scope.launch { snackbarHostState.showSnackbar("Enter a valid $selectedCurrency amount greater than 0") }
        } else if (isForeignCurrency && directRateBd == null) {
            scope.launch { snackbarHostState.showSnackbar("Enter a positive exchange rate (1 $selectedCurrency = ? $cleanPrimaryCode)") }
        } else if (parsedAmount == null || parsedAmount <= 0L) {
            scope.launch { snackbarHostState.showSnackbar("Enter a valid amount greater than 0") }
        } else if (isTransferTab && (selectedToAccountId == null || selectedToAccountId == selectedAccountId)) {
            scope.launch { snackbarHostState.showSnackbar("Select a different destination account") }
        } else if (isSplit && isExpenseTab && splitRemainingMinor != 0L) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Split rows must sum to ${MoneyFormatter.format(parsedAmount, formatConfig, forceVisible = true)}",
                )
            }
        } else {
            val type = when {
                isTransferTab -> TransactionType.TRANSFER
                isIncomeTab && isRefund -> TransactionType.REFUND
                isIncomeTab -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            val splitDrafts = if (isSplit && type == TransactionType.EXPENSE) {
                splitRows.mapNotNull { row ->
                    val amt = MoneyFormatter.parseToMinorUnits(row.amountText) ?: return@mapNotNull null
                    SplitDraft(
                        categoryId = row.categoryId,
                        subCategoryId = row.subCategoryId,
                        amountMinor = amt,
                        isRefund = row.isRefund,
                        note = row.note.ifBlank { null },
                    )
                }
            } else {
                emptyList()
            }

            val ts = if (includeTime) {
                selectedDate.atTime(selectedTime).atZone(zoneId).toInstant().toEpochMilli()
            } else {
                selectedDate.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            }

            val savedOrigCur = if (isForeignCurrency) selectedCurrency.uppercase() else null
            val savedOrigAmt = if (isForeignCurrency) foreignMinor else null
            val savedRate = if (isForeignCurrency && directRateBd != null) {
                FxConverter.primaryPerForeignToStoredRate(directRateBd)
            } else {
                null
            }

            onSave(
                existingTx?.id ?: 0L,
                existingTx?.timestampMillis,
                type,
                parsedAmount,
                selectedAccountId,
                if (type == TransactionType.TRANSFER) selectedToAccountId else null,
                if (type == TransactionType.REFUND || type == TransactionType.TRANSFER) null else effectiveParentId,
                if (type == TransactionType.TRANSFER) null else selectedSubId,
                if (type == TransactionType.REFUND) effectiveParentId else null,
                if (type == TransactionType.TRANSFER) null else payeeText.trim().ifBlank { null },
                noteText.trim().ifBlank { null },
                ts,
                includeTime,
                isSplit && type == TransactionType.EXPENSE,
                splitDrafts,
                selectedTagIds.toList(),
                if (type == TransactionType.TRANSFER && existingTx == null) parsedFee else 0L,
                savedOrigCur,
                savedOrigAmt,
                savedRate,
                if (type == TransactionType.TRANSFER) null else selectedTripId,
            ) { result ->
                result.fold(
                    onSuccess = { onBack() },
                    onFailure = { error ->
                        scope.launch { snackbarHostState.showSnackbar(error.localizedMessage ?: "Save failed") }
                    },
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (existingTx == null) "Add Transaction" else "Edit Transaction") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (existingTx != null && onDelete != null) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Segmented Expense | Income | Transfer toggle
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = isExpenseTab,
                    onClick = {
                        selectedTabIndex = 0
                        isRefund = false
                        selectedSubId = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                ) { Text("Expense") }
                SegmentedButton(
                    selected = isIncomeTab,
                    onClick = {
                        selectedTabIndex = 1
                        isSplit = false
                        selectedSubId = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                ) { Text("Income") }
                SegmentedButton(
                    selected = isTransferTab,
                    onClick = {
                        selectedTabIndex = 2
                        isRefund = false
                        isSplit = false
                        selectedSubId = null
                        if (selectedToAccountId == null || selectedToAccountId == selectedAccountId) {
                            selectedToAccountId = activeAccounts.firstOrNull { it.id != selectedAccountId }?.id
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                ) { Text("Transfer") }
            }

            if (isIncomeTab) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Refund", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                "Deducts from an Expense category instead of inflating income",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = isRefund, onCheckedChange = {
                            isRefund = it
                            selectedSubId = null
                        })
                    }
                }
            }

            // Smart Suggestions Bar
            if (existingTx == null && !isTransferTab && smartSuggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Smart Suggestions", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        smartSuggestions.forEach { sug ->
                            AssistChip(
                                onClick = {
                                    amountText = MoneyFormatter.minorToEditableInput(sug.amountMinor)
                                    selectedAccountId = sug.accountId
                                    sug.categoryId?.let { selectedParentId = it }
                                    selectedSubId = sug.subCategoryId
                                    payeeText = sug.payeeName.orEmpty()
                                    noteText = sug.note.orEmpty()
                                },
                                label = {
                                    Text("${sug.label} · ${MoneyFormatter.format(sug.amountMinor, formatConfig, forceVisible = true)}")
                                },
                            )
                        }
                    }
                }
            }

            // Currency selector (Primary + Foreign currencies for non-transfer transactions)
            if (!isTransferTab) {
                val activeTripCur = selectedTripId?.let { id ->
                    selectableTrips.firstOrNull { it.id == id }?.currencyCode?.uppercase()
                }
                val currencyChips = remember(cleanPrimaryCode, activeTripCur, selectedCurrency) {
                    buildList {
                        add(cleanPrimaryCode)
                        if (!activeTripCur.isNullOrBlank()) add(activeTripCur)
                        if (selectedCurrency.isNotBlank()) add(selectedCurrency.uppercase())
                        addAll(FxConverter.commonForeignCurrencies)
                    }.distinct()
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    currencyChips.forEach { code ->
                        FilterChip(
                            selected = selectedCurrency.equals(code, ignoreCase = true),
                            onClick = {
                                selectedCurrency = code
                                if (code.equals(cleanPrimaryCode, ignoreCase = true)) {
                                    foreignAmountText = ""
                                    primaryPerForeignText = ""
                                } else {
                                    val cached = fxRatesByPairKey[FxConverter.pairKey(cleanPrimaryCode, code)]?.rate
                                    val prefilled = cached
                                        ?.let { FxConverter.storedRateToPrimaryPerForeign(it) }
                                        ?.setScale(4, RoundingMode.HALF_UP)
                                        ?.stripTrailingZeros()
                                        ?.toPlainString()
                                        .orEmpty()
                                    primaryPerForeignText = prefilled
                                    if (foreignAmountText.isNotBlank() && prefilled.isNotBlank()) {
                                        syncPrimaryFromForeign(foreignAmountText, prefilled)
                                    }
                                }
                            },
                            label = { Text(code) },
                        )
                    }
                }
            }

            if (isForeignCurrency) {
                val foreignSym = FxConverter.currencySymbolFor(selectedCurrency)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = foreignAmountText,
                            onValueChange = { raw ->
                                val cleaned = MoneyFormatter.sanitizeDecimalInput(raw)
                                foreignAmountText = cleaned
                                syncPrimaryFromForeign(cleaned, primaryPerForeignText)
                            },
                            label = { Text("Foreign Amount ($selectedCurrency)") },
                            prefix = { Text("$foreignSym ", fontWeight = FontWeight.Bold) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = primaryPerForeignText,
                            onValueChange = { raw ->
                                val filtered = raw.filter { it.isDigit() || it == '.' }
                                if (filtered.count { it == '.' } <= 1) {
                                    primaryPerForeignText = filtered
                                    syncPrimaryFromForeign(foreignAmountText, filtered)
                                }
                            },
                            label = { Text("Rate: 1 $selectedCurrency = ? $cleanPrimaryCode") },
                            placeholder = { Text("e.g., 35.00") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val fMinor = MoneyFormatter.parseToMinorUnits(foreignAmountText)
                        val rBd = primaryPerForeignText.trim().toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
                        if (fMinor != null && fMinor > 0L && rBd != null) {
                            val converted = FxConverter.convertForeignToPrimaryUsingDirectMultiplier(fMinor, rBd)
                            val fStr = MoneyFormatter.format(
                                fMinor,
                                formatConfig.copy(currencySymbol = foreignSym),
                                forceVisible = true,
                            )
                            val pStr = MoneyFormatter.format(converted, formatConfig, forceVisible = true)
                            Text(
                                text = "Converted: $fStr ≈ $pStr (stored in $cleanPrimaryCode)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Text(
                                text = "Enter $selectedCurrency amount and rate (or refresh FX rates in Settings).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                // Primary Amount
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = MoneyFormatter.sanitizeDecimalInput(it) },
                    label = { Text("Amount (${formatConfig.currencySymbol})") },
                    prefix = { Text("${formatConfig.currencySymbol} ", fontWeight = FontWeight.Bold) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Account / From Account selector
            Text(
                text = if (isTransferTab) "From Account" else "Account",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                activeAccounts.forEach { account ->
                    FilterChip(
                        selected = selectedAccountId == account.id,
                        onClick = {
                            selectedAccountId = account.id
                            if (selectedToAccountId == account.id) {
                                selectedToAccountId = activeAccounts.firstOrNull { it.id != account.id }?.id
                            }
                        },
                        label = { Text(if (account.isPot) "${account.name} (Pot)" else account.name) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(CategoryVisuals.iconResFor(account.iconName)),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }

            if (isTransferTab) {
                Text(
                    text = "To Account / Pot",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    activeAccounts.filter { it.id != selectedAccountId }.forEach { account ->
                        FilterChip(
                            selected = selectedToAccountId == account.id,
                            onClick = { selectedToAccountId = account.id },
                            label = { Text(if (account.isPot) "${account.name} (Pot)" else account.name) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(CategoryVisuals.iconResFor(account.iconName)),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
                if (existingTx == null) {
                    OutlinedTextField(
                        value = transferFeeText,
                        onValueChange = { transferFeeText = MoneyFormatter.sanitizeDecimalInput(it) },
                        label = { Text("Optional Transfer Fee (${formatConfig.currencySymbol})") },
                        supportingText = { Text("Logged as a separate Bills expense on From Account") },
                        prefix = { Text("${formatConfig.currencySymbol} ", fontWeight = FontWeight.Bold) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Split Mode switch (for Expenses)
            if (isExpenseTab) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.ic_split), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Split across categories", style = MaterialTheme.typography.bodyLarge)
                        }
                        Switch(
                            checked = isSplit,
                            onCheckedChange = { enabled ->
                                isSplit = enabled
                                if (enabled && splitRows.isEmpty()) {
                                    splitRows.add(EditableSplitRow(nextSplitRowId++, effectiveParentId, selectedSubId, amountText, false, ""))
                                }
                            },
                        )
                    }
                }
            }

            if (isSplit && isExpenseTab) {
                // Split Transaction Editor
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val remainingFormatted = MoneyFormatter.format(splitRemainingMinor, formatConfig, forceVisible = true)
                    Text(
                        text = if (splitRemainingMinor == 0L) "Splits match total" else "Remaining: $remainingFormatted",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (splitRemainingMinor == 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    splitRows.forEachIndexed { index, row ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Split #${index + 1}", style = MaterialTheme.typography.labelMedium)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        FilterChip(
                                            selected = row.isRefund,
                                            onClick = { splitRows[index] = row.copy(isRefund = !row.isRefund) },
                                            label = { Text("Refund") },
                                        )
                                        if (splitRows.size > 1) {
                                            IconButton(onClick = { splitRows.removeAt(index) }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Remove split", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    groups.forEach { g ->
                                        FilterChip(
                                            selected = row.categoryId == g.parent.id,
                                            onClick = { splitRows[index] = row.copy(categoryId = g.parent.id, subCategoryId = null) },
                                            label = { Text(g.parent.name) },
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = row.amountText,
                                    onValueChange = { raw ->
                                        splitRows[index] = row.copy(amountText = MoneyFormatter.sanitizeDecimalInput(raw))
                                    },
                                    label = { Text("Amount (${formatConfig.currencySymbol})") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            splitRows.add(
                                EditableSplitRow(
                                    id = nextSplitRowId++,
                                    categoryId = effectiveParentId,
                                    subCategoryId = null,
                                    amountText = if (splitRemainingMinor > 0L) MoneyFormatter.minorToEditableInput(splitRemainingMinor) else "",
                                    isRefund = false,
                                    note = "",
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Split Row")
                    }
                }
            } else if (!isTransferTab) {
                // Single Category + Sub-category picker with inline + New
                Text(
                    text = if (isIncomeTab && isRefund) "Deduct from Expense Category" else "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    groups.forEach { g ->
                        FilterChip(
                            selected = effectiveParentId == g.parent.id,
                            onClick = {
                                selectedParentId = g.parent.id
                                selectedSubId = null
                            },
                            label = { Text(g.parent.name) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(CategoryVisuals.iconResFor(g.parent.iconName)),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                    AssistChip(
                        onClick = {
                            newCategoryParentId = null
                            newCategoryError = null
                            showNewCategoryDialog = effectiveCategoryType
                        },
                        label = { Text("+ New") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }

                if (selectedGroup != null) {
                    Text(
                        text = "Sub-category (optional)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        selectedGroup.subCategories.forEach { sub ->
                            FilterChip(
                                selected = selectedSubId == sub.id,
                                onClick = { selectedSubId = if (selectedSubId == sub.id) null else sub.id },
                                label = { Text(sub.name) },
                            )
                        }
                        AssistChip(
                            onClick = {
                                newCategoryParentId = selectedGroup.parent.id
                                newCategoryError = null
                                showNewCategoryDialog = effectiveCategoryType
                            },
                            label = { Text("+ Sub") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        )
                    }
                }
            }

            // Payee with autocomplete chips (hidden for Transfer)
            if (!isTransferTab) {
                OutlinedTextField(
                    value = payeeText,
                    onValueChange = { payeeText = it },
                    label = { Text("Payee / Store (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filteredPayees.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        filteredPayees.forEach { p ->
                            AssistChip(onClick = { payeeText = p }, label = { Text(p) })
                        }
                    }
                }
            }

            // Note (max 500)
            OutlinedTextField(
                value = noteText,
                onValueChange = { if (it.length <= TransactionRepository.MAX_NOTE_LENGTH) noteText = it },
                label = { Text("Note (optional)") },
                supportingText = { Text("${noteText.length}/${TransactionRepository.MAX_NOTE_LENGTH}") },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Tags
            Text("Tags", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tags.forEach { tag ->
                    val chosen = tag.id in selectedTagIds
                    FilterChip(
                        selected = chosen,
                        onClick = { if (chosen) selectedTagIds.remove(tag.id) else selectedTagIds.add(tag.id) },
                        label = { Text("#${tag.name}") },
                    )
                }
                AssistChip(
                    onClick = { showNewTagDialog = true },
                    label = { Text("+ Tag") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_tag), contentDescription = null, modifier = Modifier.size(14.dp)) },
                )
            }

            // Optional Trip tagger
            if (!isTransferTab && selectableTrips.isNotEmpty()) {
                Text("Trip (optional)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedTripId == null,
                        onClick = { selectedTripId = null },
                        label = { Text("None") },
                    )
                    selectableTrips.forEach { trip ->
                        FilterChip(
                            selected = selectedTripId == trip.id,
                            onClick = { selectedTripId = if (selectedTripId == trip.id) null else trip.id },
                            label = { Text("${trip.name} (${trip.currencyCode})") },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_cat_travel),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                        )
                    }
                }
            }

            // Date & optional Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(selectedDate.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)))
                }
                if (includeTime) {
                    OutlinedButton(onClick = { showTimePicker = true }) {
                        Text(selectedTime.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US)))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Include time", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = includeTime, onCheckedChange = { includeTime = it })
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = submit,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (existingTx == null) "Save Transaction" else "Update Transaction", style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        selectedDate = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(
            initialHour = selectedTime.hour,
            initialMinute = selectedTime.minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select Time") },
            text = { TimePicker(state = state) },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    selectedTime = LocalTime.of(state.hour, state.minute)
                    showTimePicker = false
                }) { Text("OK") }
            },
        )
    }

    val dialogCatType = showNewCategoryDialog
    if (dialogCatType != null) {
        InlineCategoryDialog(
            title = if (newCategoryParentId == null) "New ${dialogCatType.label} Category" else "New Sub-category",
            categoryType = dialogCatType,
            parentCategoryName = newCategoryParentId?.let { id -> categories.firstOrNull { it.id == id }?.name },
            errorMessage = newCategoryError,
            onDismiss = {
                showNewCategoryDialog = null
                newCategoryError = null
            },
            onSave = { name, icon, color ->
                onCreateCategory(name, dialogCatType, newCategoryParentId, icon, color) { result ->
                    result.fold(
                        onSuccess = { created ->
                            if (created.parentCategoryId == null) {
                                selectedParentId = created.id
                                selectedSubId = null
                            } else {
                                selectedSubId = created.id
                            }
                            showNewCategoryDialog = null
                            newCategoryError = null
                        },
                        onFailure = { error -> newCategoryError = error.localizedMessage ?: "Failed" },
                    )
                }
            },
        )
    }

    if (showNewTagDialog) {
        var tagInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewTagDialog = false },
            title = { Text("New Tag") },
            text = {
                OutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it },
                    label = { Text("Tag name") },
                    singleLine = true,
                )
            },
            dismissButton = { TextButton(onClick = { showNewTagDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    if (tagInput.isNotBlank()) {
                        onCreateTag(tagInput) { result ->
                            result.onSuccess { tag ->
                                if (tag.id !in selectedTagIds) selectedTagIds.add(tag.id)
                                showNewTagDialog = false
                            }
                        }
                    }
                }) { Text("Add") }
            },
        )
    }
}
