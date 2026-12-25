package com.expensetracker.app.ui.screens.addedit

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.data.repository.CategoryRepository
import com.expensetracker.app.data.repository.ReceiptLineDraft
import com.expensetracker.app.data.repository.SmartSuggestion
import com.expensetracker.app.data.repository.SplitDraft
import com.expensetracker.app.data.repository.TransactionRepository
import com.expensetracker.app.domain.capture.ReceiptOcrResult
import com.expensetracker.app.domain.capture.ReceiptStorageHelper
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.components.InlineCategoryDialog
import com.expensetracker.app.ui.components.ReceiptFullImageDialog
import com.expensetracker.app.ui.components.ReceiptThumbnail
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.launch
import java.io.File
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

private data class EditableReceiptLineRow(
    val id: Int,
    val itemName: String,
    val qtyText: String,
    val totalText: String,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditTransactionScreen(
    editing: TransactionWithDetails?,
    draftCapture: PendingCaptureEntity? = null,
    initialDate: LocalDate? = null,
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
    onImportAndScanReceipt: (Uri, File?, CaptureSource, Boolean, (Result<Pair<String, ReceiptOcrResult?>>) -> Unit) -> Unit = { _, _, _, _, cb ->
        cb(Result.failure(UnsupportedOperationException("Receipt OCR not wired")))
    },
    onScanExistingReceipt: (String, (Result<ReceiptOcrResult>) -> Unit) -> Unit = { _, cb ->
        cb(Result.failure(UnsupportedOperationException("Receipt OCR not wired")))
    },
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
        receiptImagePath: String?,
        receiptLineItems: List<ReceiptLineDraft>,
        approveCaptureId: Long?,
        onResult: (Result<Long>) -> Unit,
    ) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val zoneId = ZoneId.systemDefault()
    val cleanPrimaryCode = primaryCurrencyCode.trim().uppercase().ifBlank { "THB" }

    val existingTx = editing?.transaction
    val effectiveType = existingTx?.type ?: draftCapture?.detectedType ?: TransactionType.EXPENSE
    // 0 = Expense, 1 = Income (with Refund toggle), 2 = Transfer
    var selectedTabIndex by remember(editing, draftCapture) {
        mutableIntStateOf(
            when (effectiveType) {
                TransactionType.INCOME, TransactionType.REFUND -> 1
                TransactionType.TRANSFER -> 2
                else -> 0
            },
        )
    }
    val isExpenseTab = selectedTabIndex == 0
    val isIncomeTab = selectedTabIndex == 1
    val isTransferTab = selectedTabIndex == 2

    var isRefund by remember(editing, draftCapture) {
        mutableStateOf(effectiveType == TransactionType.REFUND)
    }
    var amountText by remember(editing, draftCapture) {
        val minor = existingTx?.amountMinor ?: draftCapture?.amountMinor?.takeIf { it > 0L }
        mutableStateOf(minor?.let { MoneyFormatter.minorToEditableInput(it) } ?: "")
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
    var selectedAccountId by remember(editing, draftCapture, defaultAccountId) {
        mutableLongStateOf(
            existingTx?.accountId
                ?: draftCapture?.suggestedAccountId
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

    var selectedParentId by remember(editing, draftCapture) {
        mutableLongStateOf(
            existingTx?.refundForCategoryId
                ?: existingTx?.categoryId
                ?: draftCapture?.suggestedCategoryId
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

    var payeeText by remember(editing, draftCapture) {
        mutableStateOf(existingTx?.payeeName ?: draftCapture?.merchantName.orEmpty())
    }
    var noteText by remember(editing, draftCapture) {
        mutableStateOf(
            existingTx?.note
                ?: draftCapture?.let { "Captured (${it.source.label})" }
                ?: "",
        )
    }
    val selectedTagIds = remember(editing) {
        mutableStateListOf<Long>().apply {
            editing?.tags?.forEach { add(it.id) }
        }
    }

    val initialZdt = remember(editing, draftCapture, initialDate) {
        val baseMillis = existingTx?.timestampMillis
            ?: draftCapture?.timestampMillis
            ?: initialDate?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
            ?: System.currentTimeMillis()
        Instant.ofEpochMilli(baseMillis).atZone(zoneId)
    }
    var selectedDate by remember(editing, draftCapture, initialDate) {
        mutableStateOf(
            if (existingTx == null && draftCapture == null && initialDate != null) {
                initialDate
            } else {
                initialZdt.toLocalDate()
            },
        )
    }
    var includeTime by remember(editing, draftCapture, initialDate) {
        mutableStateOf(
            existingTx?.hasTime ?: !(draftCapture == null && initialDate != null),
        )
    }
    var selectedTime by remember(editing, draftCapture) { mutableStateOf(initialZdt.toLocalTime()) }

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

    // Receipt photo & inline editable OCR line items state
    var receiptImagePath by remember(editing, draftCapture) {
        mutableStateOf(existingTx?.receiptImagePath ?: draftCapture?.receiptImagePath)
    }
    var nextLineItemId by remember { mutableIntStateOf(1) }
    val receiptLineRows = remember(editing) {
        mutableStateListOf<EditableReceiptLineRow>().apply {
            editing?.receiptLineItems?.forEach { item ->
                add(
                    EditableReceiptLineRow(
                        id = nextLineItemId++,
                        itemName = item.itemName,
                        qtyText = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString(),
                        totalText = MoneyFormatter.minorToEditableInput(item.totalMinor),
                    ),
                )
            }
        }
    }
    var isScanningReceipt by remember { mutableStateOf(false) }
    var showFullReceiptDialog by remember { mutableStateOf(false) }
    var pendingCameraTarget by remember { mutableStateOf<Pair<File, Uri>?>(null) }

    val applyOcrResult: (ReceiptOcrResult) -> Unit = { ocr ->
        if (payeeText.isBlank() && !ocr.merchantName.isNullOrBlank()) {
            payeeText = ocr.merchantName
        }
        if (amountText.isBlank() && ocr.totalMinor != null && ocr.totalMinor > 0L) {
            amountText = MoneyFormatter.minorToEditableInput(ocr.totalMinor)
        }
        if (ocr.timestampMillis != null && existingTx == null) {
            selectedDate = Instant.ofEpochMilli(ocr.timestampMillis).atZone(zoneId).toLocalDate()
        }
        if (ocr.lineItems.isNotEmpty()) {
            receiptLineRows.clear()
            ocr.lineItems.forEach { item ->
                receiptLineRows.add(
                    EditableReceiptLineRow(
                        id = nextLineItemId++,
                        itemName = item.itemName,
                        qtyText = if (item.quantity % 1.0 == 0.0) item.quantity.toInt().toString() else item.quantity.toString(),
                        totalText = MoneyFormatter.minorToEditableInput(item.totalMinor),
                    ),
                )
            }
        }
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val target = pendingCameraTarget
        pendingCameraTarget = null
        if (success && target != null) {
            isScanningReceipt = true
            onImportAndScanReceipt(target.second, target.first, CaptureSource.RECEIPT, false) { res ->
                isScanningReceipt = false
                res.fold(
                    onSuccess = { (path, ocr) ->
                        receiptImagePath = path
                        if (ocr != null) {
                            applyOcrResult(ocr)
                            scope.launch {
                                snackbarHostState.showSnackbar("Receipt saved & scanned (${ocr.lineItems.size} item(s) detected)")
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar("Receipt photo attached") }
                        }
                    },
                    onFailure = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err.message ?: "Failed to attach receipt") }
                    },
                )
            }
        } else {
            target?.first?.let { runCatching { it.delete() } }
        }
    }

    val pickReceiptLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            isScanningReceipt = true
            onImportAndScanReceipt(uri, null, CaptureSource.RECEIPT, false) { res ->
                isScanningReceipt = false
                res.fold(
                    onSuccess = { (path, ocr) ->
                        receiptImagePath = path
                        if (ocr != null) {
                            applyOcrResult(ocr)
                            scope.launch {
                                snackbarHostState.showSnackbar("Receipt attached & scanned (${ocr.lineItems.size} item(s))")
                            }
                        } else {
                            scope.launch { snackbarHostState.showSnackbar("Receipt photo attached") }
                        }
                    },
                    onFailure = { err ->
                        scope.launch { snackbarHostState.showSnackbar(err.message ?: "Failed to read image") }
                    },
                )
            }
        }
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

            val lineItemDrafts = receiptLineRows.mapNotNull { row ->
                val cleanName = row.itemName.trim()
                if (cleanName.isEmpty()) return@mapNotNull null
                val qty = row.qtyText.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
                val lineTotal = MoneyFormatter.parseToMinorUnits(row.totalText, allowZero = true) ?: 0L
                val unitMinor = BigDecimal.valueOf(lineTotal)
                    .divide(BigDecimal.valueOf(qty), 0, RoundingMode.HALF_UP)
                    .longValueExact()
                ReceiptLineDraft(
                    itemName = cleanName,
                    quantity = qty,
                    unitPriceMinor = unitMinor,
                    totalMinor = lineTotal,
                )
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
                receiptImagePath,
                lineItemDrafts,
                draftCapture?.id,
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

            // Receipt Photo & On-Device OCR Line Items (for non-transfer transactions)
            if (!isTransferTab) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_receipt),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Receipt Photo & Line Items", style = MaterialTheme.typography.titleSmall)
                            }
                            if (isScanningReceipt) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            }
                        }

                        val currentReceipt = receiptImagePath
                        if (!currentReceipt.isNullOrBlank()) {
                            ReceiptThumbnail(
                                relativePath = currentReceipt,
                                height = 130.dp,
                                onClick = { showFullReceiptDialog = true },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    enabled = !isScanningReceipt,
                                    onClick = {
                                        isScanningReceipt = true
                                        onScanExistingReceipt(currentReceipt) { res ->
                                            isScanningReceipt = false
                                            res.fold(
                                                onSuccess = { ocr ->
                                                    applyOcrResult(ocr)
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar("OCR scanned (${ocr.lineItems.size} item(s))")
                                                    }
                                                },
                                                onFailure = { err ->
                                                    scope.launch {
                                                        snackbarHostState.showSnackbar(err.message ?: "OCR scan failed")
                                                    }
                                                },
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Scan Text (OCR)", maxLines = 1)
                                }
                                TextButton(onClick = { receiptImagePath = null }) {
                                    Text("Remove", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    enabled = !isScanningReceipt,
                                    onClick = {
                                        val target = ReceiptStorageHelper.createCameraCaptureTarget(context)
                                        pendingCameraTarget = target
                                        com.expensetracker.app.ui.security.AppLockManager.suppressNextAutoLock()
                                        takePhotoLauncher.launch(target.second)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Camera", maxLines = 1)
                                }
                                OutlinedButton(
                                    enabled = !isScanningReceipt,
                                    onClick = {
                                        com.expensetracker.app.ui.security.AppLockManager.suppressNextAutoLock()
                                        pickReceiptLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(painterResource(R.drawable.ic_gallery), contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gallery", maxLines = 1)
                                }
                            }
                        }

                        if (receiptLineRows.isNotEmpty()) {
                            Text(
                                text = "Line Items (${receiptLineRows.size}) — non-Latin/Thai OCR items can be edited inline",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            receiptLineRows.forEachIndexed { idx, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = row.itemName,
                                        onValueChange = { v -> receiptLineRows[idx] = row.copy(itemName = v) },
                                        label = { Text("Item") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1.6f),
                                    )
                                    OutlinedTextField(
                                        value = row.qtyText,
                                        onValueChange = { raw ->
                                            val clean = raw.filter { it.isDigit() || it == '.' }
                                            if (clean.count { it == '.' } <= 1) {
                                                receiptLineRows[idx] = row.copy(qtyText = clean)
                                            }
                                        },
                                        label = { Text("Qty") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(0.6f),
                                    )
                                    OutlinedTextField(
                                        value = row.totalText,
                                        onValueChange = { raw ->
                                            receiptLineRows[idx] = row.copy(totalText = MoneyFormatter.sanitizeDecimalInput(raw))
                                        },
                                        label = { Text(formatConfig.currencySymbol) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(0.95f),
                                    )
                                    IconButton(onClick = { receiptLineRows.removeAt(idx) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove item", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = {
                                receiptLineRows.add(
                                    EditableReceiptLineRow(
                                        id = nextLineItemId++,
                                        itemName = "",
                                        qtyText = "1",
                                        totalText = "",
                                    ),
                                )
                            },
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Receipt Line Item")
                        }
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

    if (showFullReceiptDialog && !receiptImagePath.isNullOrBlank()) {
        ReceiptFullImageDialog(
            relativePath = receiptImagePath!!,
            onDismiss = { showFullReceiptDialog = false },
        )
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
