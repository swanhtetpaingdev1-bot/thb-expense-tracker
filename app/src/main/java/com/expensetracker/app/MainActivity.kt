package com.expensetracker.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.repository.CaptureIngestResult
import com.expensetracker.app.ui.AppViewModel
import com.expensetracker.app.ui.screens.addedit.AddEditTransactionScreen
import com.expensetracker.app.ui.screens.capture.AutoLogSettingsScreen
import com.expensetracker.app.ui.screens.capture.CaptureScreen
import com.expensetracker.app.ui.screens.home.CatchUpWeekScreen
import com.expensetracker.app.ui.screens.home.HomeScreen
import com.expensetracker.app.ui.screens.home.PowerScoreScreen
import com.expensetracker.app.ui.screens.plan.BudgetsScreen
import com.expensetracker.app.ui.screens.plan.FiNetWorthScreen
import com.expensetracker.app.ui.screens.plan.GroupsScreen
import com.expensetracker.app.ui.screens.plan.LoansScreen
import com.expensetracker.app.ui.screens.plan.PlanningHubScreen
import com.expensetracker.app.ui.screens.plan.RecurringScreen
import com.expensetracker.app.ui.screens.plan.SavingsGoalsScreen
import com.expensetracker.app.ui.screens.plan.TripsScreen
import com.expensetracker.app.ui.screens.reports.ReportsScreen
import com.expensetracker.app.ui.screens.settings.FxRatesScreen
import com.expensetracker.app.ui.screens.settings.ManageAccountsScreen
import com.expensetracker.app.ui.screens.settings.ManageCategoriesScreen
import com.expensetracker.app.ui.screens.settings.ManagePayeesScreen
import com.expensetracker.app.ui.screens.settings.SettingsScreen
import com.expensetracker.app.ui.screens.transactions.TransactionsScreen
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import java.time.LocalDate

private enum class MainTab(val label: String) {
    HOME("Home"),
    TRANSACTIONS("History"),
    PLAN("Plan"),
    REPORTS("Reports"),
    SETTINGS("Settings"),
}

private enum class OverlayRoute {
    NONE,
    ADD_EDIT,
    CAPTURE,
    AUTO_LOG_SETTINGS,
    CATCH_UP_WEEK,
    POWER_SCORE,
    MANAGE_CATEGORIES,
    MANAGE_ACCOUNTS,
    MANAGE_PAYEES,
    FX_RATES,
    BUDGETS,
    RECURRING,
    SAVINGS_GOALS,
    LOANS,
    TRIPS,
    GROUPS,
    FI_NET_WORTH,
}

private data class IncomingSharePayload(
    val id: Long,
    val sharedText: String? = null,
    val sharedImageUri: Uri? = null,
)

class MainActivity : ComponentActivity() {
    private val pendingShareState = mutableStateOf<IncomingSharePayload?>(null)
    private var shareSequence = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val viewModel: AppViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val prefs = uiState.preferences

            ExpenseTrackerTheme(
                palette = prefs.themePalette,
                useDynamicColor = prefs.useDynamicColor,
                textSizeScale = prefs.textSizeScale,
            ) {
                val lifecycleOwner = LocalLifecycleOwner.current
                var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
                var overlayRoute by rememberSaveable { mutableStateOf(OverlayRoute.NONE) }
                var editingTxId by rememberSaveable { mutableStateOf<Long?>(null) }
                var editingCaptureId by rememberSaveable { mutableStateOf<Long?>(null) }
                var initialAddDateEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
                var addEditReturnRoute by rememberSaveable { mutableStateOf(OverlayRoute.NONE) }
                var captureStatusBanner by rememberSaveable { mutableStateOf<String?>(null) }

                val incomingShare by pendingShareState
                LaunchedEffect(incomingShare?.id) {
                    val payload = incomingShare ?: return@LaunchedEffect
                    pendingShareState.value = null
                    when {
                        payload.sharedImageUri != null -> {
                            captureStatusBanner = "Scanning shared receipt image on-device…"
                            overlayRoute = OverlayRoute.CAPTURE
                            viewModel.importAndScanReceiptUri(
                                sourceUri = payload.sharedImageUri,
                                tempCameraFile = null,
                                source = CaptureSource.SHARE,
                                queueCapture = true,
                            ) { res ->
                                captureStatusBanner = res.fold(
                                    onSuccess = { (_, ocr) ->
                                        if (ocr?.totalMinor != null) {
                                            "Shared receipt scanned & added to Review Queue."
                                        } else {
                                            "Shared receipt saved to Review Queue — tap Edit to enter amount."
                                        }
                                    },
                                    onFailure = { err -> "Could not read shared image: ${err.message}" },
                                )
                            }
                        }
                        !payload.sharedText.isNullOrBlank() -> {
                            overlayRoute = OverlayRoute.CAPTURE
                            viewModel.ingestPastedOrSharedText(
                                rawText = payload.sharedText,
                                source = CaptureSource.SHARE,
                            ) { res ->
                                captureStatusBanner = when (res) {
                                    CaptureIngestResult.IgnoredUnparseable -> "Shared text had no recognizable amount — edit or paste below."
                                    CaptureIngestResult.IgnoredDuplicateNotification -> "Shared alert was already captured recently."
                                    is CaptureIngestResult.SkippedByRule -> "Skipped by \"Don't auto-log\" rule (${res.pattern})."
                                    is CaptureIngestResult.AutoLogged -> "Auto-logged shared transaction."
                                    is CaptureIngestResult.Queued -> if (res.isPossibleDuplicate) {
                                        "Shared alert queued (possible duplicate flagged)."
                                    } else {
                                        "Shared alert parsed & added to Review Queue."
                                    }
                                }
                            }
                        }
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshToday()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                BackHandler(enabled = overlayRoute != OverlayRoute.NONE || currentTab != MainTab.HOME) {
                    when {
                        overlayRoute == OverlayRoute.AUTO_LOG_SETTINGS -> overlayRoute = OverlayRoute.CAPTURE
                        overlayRoute == OverlayRoute.ADD_EDIT && editingCaptureId != null -> {
                            editingCaptureId = null
                            overlayRoute = OverlayRoute.CAPTURE
                        }
                        overlayRoute == OverlayRoute.ADD_EDIT && addEditReturnRoute != OverlayRoute.NONE -> {
                            val target = addEditReturnRoute
                            editingTxId = null
                            initialAddDateEpochDay = null
                            addEditReturnRoute = OverlayRoute.NONE
                            overlayRoute = target
                        }
                        overlayRoute != OverlayRoute.NONE -> {
                            overlayRoute = OverlayRoute.NONE
                            editingTxId = null
                            editingCaptureId = null
                            initialAddDateEpochDay = null
                            addEditReturnRoute = OverlayRoute.NONE
                            captureStatusBanner = null
                        }
                        currentTab != MainTab.HOME -> currentTab = MainTab.HOME
                    }
                }

                when (overlayRoute) {
                    OverlayRoute.ADD_EDIT -> {
                        val editingDetail = editingTxId?.let { id ->
                            uiState.allTransactions.firstOrNull { it.transaction.id == id }
                        }
                        val draftCapture = editingCaptureId?.let { cid ->
                            uiState.pendingCaptures.firstOrNull { it.id == cid }
                        }
                        AddEditTransactionScreen(
                            editing = editingDetail,
                            draftCapture = draftCapture,
                            initialDate = initialAddDateEpochDay?.let { LocalDate.ofEpochDay(it) },
                            accounts = uiState.accountsWithBalances.map { it.account },
                            defaultAccountId = prefs.lastUsedAccountId,
                            categories = uiState.categories,
                            tags = uiState.tags,
                            payeeSuggestions = uiState.payeeSuggestions,
                            expenseSmartSuggestions = uiState.expenseSmartSuggestions,
                            incomeSmartSuggestions = uiState.incomeSmartSuggestions,
                            formatConfig = uiState.formatConfig,
                            primaryCurrencyCode = prefs.currencyCode,
                            trips = uiState.tripSummaries.map { it.trip },
                            fxRatesByPairKey = uiState.fxRatesByPairKey,
                            onBack = {
                                val cameFromCapture = editingCaptureId != null
                                val returnTarget = addEditReturnRoute
                                editingTxId = null
                                editingCaptureId = null
                                initialAddDateEpochDay = null
                                addEditReturnRoute = OverlayRoute.NONE
                                overlayRoute = when {
                                    cameFromCapture -> OverlayRoute.CAPTURE
                                    returnTarget != OverlayRoute.NONE -> returnTarget
                                    else -> OverlayRoute.NONE
                                }
                            },
                            onCreateCategory = viewModel::createCategory,
                            onCreateTag = viewModel::createTag,
                            onImportAndScanReceipt = viewModel::importAndScanReceiptUri,
                            onScanExistingReceipt = viewModel::scanExistingReceipt,
                            onSave = { existingId, prevTs, type, amountMinor, accountId, toAccountId, categoryId, subCategoryId, refundForCatId, payee, note, ts, hasTime, isSplit, splits, tagIds, transferFeeMinor, origCur, origAmt, fxRate, tripId, receiptPath, receiptLines, approveCapId, onResult ->
                                viewModel.saveTransaction(
                                    existingId = existingId,
                                    previousTimestampMillis = prevTs,
                                    type = type,
                                    amountMinor = amountMinor,
                                    accountId = accountId,
                                    toAccountId = toAccountId,
                                    categoryId = categoryId,
                                    subCategoryId = subCategoryId,
                                    refundForCategoryId = refundForCatId,
                                    payeeName = payee,
                                    note = note,
                                    timestampMillis = ts,
                                    hasTime = hasTime,
                                    isSplit = isSplit,
                                    splits = splits,
                                    tagIds = tagIds,
                                    transferFeeMinor = transferFeeMinor,
                                    originalCurrencyCode = origCur,
                                    originalAmountMinor = origAmt,
                                    exchangeRate = fxRate,
                                    tripId = tripId,
                                    receiptImagePath = receiptPath,
                                    receiptLineItems = receiptLines,
                                    approveCaptureId = approveCapId,
                                    onResult = onResult,
                                )
                            },
                            onDelete = editingDetail?.let { detail ->
                                {
                                    viewModel.deleteTransaction(detail, deleteReceiptFile = true)
                                    overlayRoute = OverlayRoute.NONE
                                    editingTxId = null
                                }
                            },
                        )
                    }

                    OverlayRoute.CAPTURE -> CaptureScreen(
                        uiState = uiState,
                        initialStatusBanner = captureStatusBanner,
                        onBack = {
                            captureStatusBanner = null
                            overlayRoute = OverlayRoute.NONE
                        },
                        onOpenAutoLogSettings = { overlayRoute = OverlayRoute.AUTO_LOG_SETTINGS },
                        onAskLocalFinance = viewModel::askLocalFinance,
                        onIngestPastedText = viewModel::ingestPastedOrSharedText,
                        onImportAndScanReceipt = viewModel::importAndScanReceiptUri,
                        onApproveCapture = viewModel::approvePendingCapture,
                        onEditCapture = { cap ->
                            editingTxId = null
                            editingCaptureId = cap.id
                            overlayRoute = OverlayRoute.ADD_EDIT
                        },
                        onMergeDuplicate = viewModel::mergePendingCaptureAsDuplicate,
                        onIgnoreCapture = viewModel::ignorePendingCapture,
                        onNeverAutoLogMerchant = viewModel::neverAutoLogMerchant,
                    )

                    OverlayRoute.AUTO_LOG_SETTINGS -> AutoLogSettingsScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.CAPTURE },
                        onSetDuplicateWindowMinutes = viewModel::setDuplicateWindowMinutes,
                        onSaveRule = viewModel::saveAutoLogRule,
                        onToggleRuleEnabled = viewModel::toggleAutoLogRuleEnabled,
                        onDeleteRule = viewModel::deleteAutoLogRule,
                    )

                    OverlayRoute.MANAGE_CATEGORIES -> ManageCategoriesScreen(
                        categories = uiState.categories,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onCreateCategory = viewModel::createCategory,
                        onUpdateCategory = viewModel::updateCategory,
                        onMoveCategory = viewModel::moveCategory,
                        onToggleWidgetPin = viewModel::toggleWidgetPin,
                        onDeleteCategory = viewModel::deleteCategory,
                    )

                    OverlayRoute.MANAGE_ACCOUNTS -> ManageAccountsScreen(
                        accountsWithBalances = uiState.accountsWithBalances,
                        formatConfig = uiState.formatConfig,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onCreateAccount = viewModel::createAccount,
                        onUpdateAccount = viewModel::updateAccount,
                        onArchiveAccount = viewModel::archiveAccount,
                    )

                    OverlayRoute.MANAGE_PAYEES -> ManagePayeesScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onRenamePayee = viewModel::renamePayee,
                        onMergePayees = viewModel::mergePayees,
                        onEditTransaction = { detail ->
                            editingTxId = detail.transaction.id
                            editingCaptureId = null
                            overlayRoute = OverlayRoute.ADD_EDIT
                        },
                    )

                    OverlayRoute.FX_RATES -> FxRatesScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onSetSecondaryCurrency = viewModel::setSecondaryCurrencyCode,
                        onRefreshRates = viewModel::refreshFxRates,
                        onSaveManualRate = viewModel::saveManualFxRate,
                        onDeleteManualOverride = viewModel::deleteManualFxOverride,
                    )

                    OverlayRoute.BUDGETS -> BudgetsScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onSaveBudget = viewModel::saveBudget,
                        onDeleteBudget = viewModel::deleteBudget,
                        onSetMoneyPlanSplit = viewModel::setMoneyPlanSplit,
                        onSetCategoryBucket = viewModel::setCategoryBucket,
                        onSetSafeToSpendEnabled = viewModel::setSafeToSpendEnabled,
                    )

                    OverlayRoute.RECURRING -> RecurringScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onSaveRule = viewModel::saveRecurringRule,
                        onTogglePaused = viewModel::toggleRecurringPaused,
                        onBackfillRule = viewModel::backfillRecurringRule,
                        onDeleteRule = viewModel::deleteRecurringRule,
                    )

                    OverlayRoute.SAVINGS_GOALS -> SavingsGoalsScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onSaveGoal = viewModel::saveSavingsGoal,
                        onAddContribution = viewModel::addGoalContribution,
                        onMoveGoal = viewModel::moveSavingsGoal,
                        onDeleteGoal = viewModel::deleteSavingsGoal,
                    )

                    OverlayRoute.LOANS -> LoansScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onSaveLoan = viewModel::saveLoan,
                        onRecordPayment = viewModel::recordLoanPayment,
                        onToggleClosed = viewModel::toggleLoanClosed,
                        onDeleteLoan = viewModel::deleteLoan,
                    )

                    OverlayRoute.TRIPS -> TripsScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onSaveTrip = viewModel::saveTrip,
                        onToggleTripActive = viewModel::toggleTripActive,
                        onDeleteTrip = viewModel::deleteTrip,
                        onEditTransaction = { detail ->
                            editingTxId = detail.transaction.id
                            editingCaptureId = null
                            overlayRoute = OverlayRoute.ADD_EDIT
                        },
                    )

                    OverlayRoute.CATCH_UP_WEEK -> CatchUpWeekScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onAddForDate = { date ->
                            editingTxId = null
                            editingCaptureId = null
                            initialAddDateEpochDay = date.toEpochDay()
                            addEditReturnRoute = OverlayRoute.CATCH_UP_WEEK
                            overlayRoute = OverlayRoute.ADD_EDIT
                        },
                        onToggleNothingSpent = viewModel::toggleNothingSpentForDate,
                    )

                    OverlayRoute.POWER_SCORE -> PowerScoreScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onOpenCatchUpWeek = { overlayRoute = OverlayRoute.CATCH_UP_WEEK },
                    )

                    OverlayRoute.GROUPS -> GroupsScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onCreateGroup = viewModel::createGroup,
                        onToggleArchiveGroup = viewModel::toggleArchiveGroup,
                        onDeleteGroup = viewModel::deleteGroup,
                        onAddMember = viewModel::addGroupMember,
                        onRenameMember = viewModel::renameGroupMember,
                        onSetSelfMember = viewModel::setGroupSelfMember,
                        onDeleteMember = viewModel::deleteGroupMember,
                        onLogSharedBill = viewModel::logSharedBill,
                        onMarkBillSettled = viewModel::markGroupBillSettled,
                        onMarkTransferSettled = viewModel::markGroupTransferSettled,
                        onDeleteBill = viewModel::deleteGroupBill,
                    )

                    OverlayRoute.FI_NET_WORTH -> FiNetWorthScreen(
                        uiState = uiState,
                        onBack = { overlayRoute = OverlayRoute.NONE },
                        onOpenFxRates = { overlayRoute = OverlayRoute.FX_RATES },
                        onSetIncludeLoans = viewModel::setFiIncludeLoansInNetWorth,
                        onSaveFiAssumptions = viewModel::setFiAssumptions,
                        onSaveHolding = viewModel::saveInvestmentHolding,
                        onDeleteHolding = viewModel::deleteInvestmentHolding,
                    )

                    OverlayRoute.NONE -> Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = currentTab == MainTab.HOME,
                                    onClick = { currentTab = MainTab.HOME },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_cat_home),
                                            contentDescription = "Home",
                                            modifier = Modifier.size(22.dp),
                                        )
                                    },
                                    label = { Text(MainTab.HOME.label) },
                                )
                                NavigationBarItem(
                                    selected = currentTab == MainTab.TRANSACTIONS,
                                    onClick = { currentTab = MainTab.TRANSACTIONS },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_list),
                                            contentDescription = "History",
                                            modifier = Modifier.size(22.dp),
                                        )
                                    },
                                    label = { Text(MainTab.TRANSACTIONS.label) },
                                )
                                NavigationBarItem(
                                    selected = currentTab == MainTab.PLAN,
                                    onClick = { currentTab = MainTab.PLAN },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_plan),
                                            contentDescription = "Plan",
                                            modifier = Modifier.size(22.dp),
                                        )
                                    },
                                    label = { Text(MainTab.PLAN.label) },
                                )
                                NavigationBarItem(
                                    selected = currentTab == MainTab.REPORTS,
                                    onClick = { currentTab = MainTab.REPORTS },
                                    icon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chart),
                                            contentDescription = "Reports",
                                            modifier = Modifier.size(22.dp),
                                        )
                                    },
                                    label = { Text(MainTab.REPORTS.label) },
                                )
                                NavigationBarItem(
                                    selected = currentTab == MainTab.SETTINGS,
                                    onClick = { currentTab = MainTab.SETTINGS },
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Default.Settings,
                                            contentDescription = "Settings",
                                        )
                                    },
                                    label = { Text(MainTab.SETTINGS.label) },
                                )
                            }
                        },
                    ) { outerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = outerPadding.calculateBottomPadding())
                                .consumeWindowInsets(outerPadding),
                        ) {
                            when (currentTab) {
                                MainTab.HOME -> HomeScreen(
                                    uiState = uiState,
                                    onSelectPeriodMode = viewModel::setHomePeriodMode,
                                    onPreviousPeriod = { viewModel.shiftHomePeriod(-1) },
                                    onNextPeriod = { viewModel.shiftHomePeriod(1) },
                                    onCustomRangeSelected = viewModel::setHomeCustomRange,
                                    onToggleHideBalances = viewModel::toggleHideBalances,
                                    onMarkNothingSpentToday = viewModel::markNothingSpentToday,
                                    onOpenSettings = { currentTab = MainTab.SETTINGS },
                                    onOpenBudgets = { overlayRoute = OverlayRoute.BUDGETS },
                                    onOpenCapture = { overlayRoute = OverlayRoute.CAPTURE },
                                    onOpenPowerScore = { overlayRoute = OverlayRoute.POWER_SCORE },
                                    onOpenCatchUpWeek = { overlayRoute = OverlayRoute.CATCH_UP_WEEK },
                                    onAddTransaction = {
                                        editingTxId = null
                                        editingCaptureId = null
                                        initialAddDateEpochDay = null
                                        addEditReturnRoute = OverlayRoute.NONE
                                        overlayRoute = OverlayRoute.ADD_EDIT
                                    },
                                    onEditTransaction = { detail ->
                                        editingTxId = detail.transaction.id
                                        editingCaptureId = null
                                        overlayRoute = OverlayRoute.ADD_EDIT
                                    },
                                    onDeleteTransaction = { detail ->
                                        // Keep receipt file on swipe-delete so Undo snackbar can restore it intact
                                        viewModel.deleteTransaction(detail, deleteReceiptFile = false)
                                    },
                                    onRestoreTransaction = viewModel::restoreTransaction,
                                )

                                MainTab.TRANSACTIONS -> TransactionsScreen(
                                    uiState = uiState,
                                    onAddTransaction = {
                                        editingTxId = null
                                        editingCaptureId = null
                                        initialAddDateEpochDay = null
                                        addEditReturnRoute = OverlayRoute.NONE
                                        overlayRoute = OverlayRoute.ADD_EDIT
                                    },
                                    onOpenCatchUpWeek = { overlayRoute = OverlayRoute.CATCH_UP_WEEK },
                                    onEditTransaction = { detail ->
                                        editingTxId = detail.transaction.id
                                        editingCaptureId = null
                                        overlayRoute = OverlayRoute.ADD_EDIT
                                    },
                                    onDeleteTransaction = { detail ->
                                        viewModel.deleteTransaction(detail, deleteReceiptFile = false)
                                    },
                                    onRestoreTransaction = viewModel::restoreTransaction,
                                    onExportFilteredCsv = { uri, filtered, onResult ->
                                        viewModel.exportCsvToUri(uri, filtered, onResult)
                                    },
                                )

                                MainTab.PLAN -> PlanningHubScreen(
                                    uiState = uiState,
                                    onOpenBudgets = { overlayRoute = OverlayRoute.BUDGETS },
                                    onOpenRecurring = { overlayRoute = OverlayRoute.RECURRING },
                                    onOpenSavingsGoals = { overlayRoute = OverlayRoute.SAVINGS_GOALS },
                                    onOpenLoans = { overlayRoute = OverlayRoute.LOANS },
                                    onOpenAccountsAndPots = { overlayRoute = OverlayRoute.MANAGE_ACCOUNTS },
                                    onOpenTrips = { overlayRoute = OverlayRoute.TRIPS },
                                    onOpenGroups = { overlayRoute = OverlayRoute.GROUPS },
                                    onOpenFiNetWorth = { overlayRoute = OverlayRoute.FI_NET_WORTH },
                                    onOpenCatchUpWeek = { overlayRoute = OverlayRoute.CATCH_UP_WEEK },
                                )

                                MainTab.REPORTS -> ReportsScreen(
                                    uiState = uiState,
                                    onSelectPeriodMode = viewModel::setReportPeriodMode,
                                    onPreviousPeriod = { viewModel.shiftReportPeriod(-1) },
                                    onNextPeriod = { viewModel.shiftReportPeriod(1) },
                                    onCustomRangeSelected = viewModel::setReportCustomRange,
                                    onOpenManagePayees = { overlayRoute = OverlayRoute.MANAGE_PAYEES },
                                    onCreateRuleFromRepeatCharge = viewModel::createRuleFromRepeatCharge,
                                    onExportPdfReport = { uri, onResult ->
                                        viewModel.exportPdfReportToUri(uri, useCurrentReportPeriod = true, onResult = onResult)
                                    },
                                    onAskLocalFinance = viewModel::askLocalFinance,
                                    onOpenFiNetWorth = { overlayRoute = OverlayRoute.FI_NET_WORTH },
                                )

                                MainTab.SETTINGS -> SettingsScreen(
                                    uiState = uiState,
                                    onOpenManageCategories = { overlayRoute = OverlayRoute.MANAGE_CATEGORIES },
                                    onOpenManageAccounts = { overlayRoute = OverlayRoute.MANAGE_ACCOUNTS },
                                    onOpenManagePayees = { overlayRoute = OverlayRoute.MANAGE_PAYEES },
                                    onOpenFxRates = { overlayRoute = OverlayRoute.FX_RATES },
                                    onOpenCapture = { overlayRoute = OverlayRoute.CAPTURE },
                                    onOpenAutoLogSettings = { overlayRoute = OverlayRoute.AUTO_LOG_SETTINGS },
                                    onSetHomeLayoutMode = viewModel::setHomeLayoutMode,
                                    onSetCarryOverBalance = viewModel::setCarryOverBalance,
                                    onSetCurrency = viewModel::setCurrency,
                                    onSetDecimalMode = viewModel::setDecimalMode,
                                    onSetTextSizeScale = viewModel::setTextSizeScale,
                                    onSetThemePalette = viewModel::setThemePalette,
                                    onSetUseDynamicColor = viewModel::setUseDynamicColor,
                                    onSetShowTransactionTime = viewModel::setShowTransactionTime,
                                    onUpdateDailyReminder = viewModel::updateDailyReminder,
                                    onExportBackupJson = viewModel::exportBackupJsonToUri,
                                    onRestoreBackupJson = viewModel::restoreBackupJsonFromUri,
                                    onExportCsv = { uri, onResult -> viewModel.exportCsvToUri(uri, null, onResult) },
                                    onShareCsv = { onResult -> viewModel.shareCsv(null, onResult) },
                                    onLoadCsvPreview = viewModel::loadCsvPreviewFromUri,
                                    onImportMappedCsv = viewModel::importMappedCsv,
                                    onExportPdfReport = { uri, onResult ->
                                        viewModel.exportPdfReportToUri(uri, useCurrentReportPeriod = false, onResult = onResult)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val mime = intent.type.orEmpty()
        when {
            mime.startsWith("image/") -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (uri != null) {
                    shareSequence += 1L
                    pendingShareState.value = IncomingSharePayload(id = shareSequence, sharedImageUri = uri)
                }
            }
            mime.startsWith("text/") -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                if (!text.isNullOrEmpty()) {
                    shareSequence += 1L
                    pendingShareState.value = IncomingSharePayload(id = shareSequence, sharedText = text)
                }
            }
        }
    }
}
