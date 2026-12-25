package com.expensetracker.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.data.repository.CaptureIngestResult
import com.expensetracker.app.ui.AppViewModel
import com.expensetracker.app.ui.navigation.OverlayBackStack
import com.expensetracker.app.ui.navigation.OverlayRoute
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
import com.expensetracker.app.ui.screens.settings.SecuritySettingsScreen
import com.expensetracker.app.ui.screens.settings.SettingsScreen
import com.expensetracker.app.ui.screens.transactions.TransactionsScreen
import com.expensetracker.app.ui.security.AppLockManager
import com.expensetracker.app.ui.security.AppLockOverlay
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import java.time.LocalDate

private enum class MainTab(val label: String) {
    HOME("Home"),
    TRANSACTIONS("History"),
    PLAN("Plan"),
    REPORTS("Reports"),
    SETTINGS("Settings"),
}

private val OverlayStackSaver = listSaver<List<OverlayRoute>, String>(
    save = { OverlayBackStack.encode(it) },
    restore = { OverlayBackStack.decode(it) },
)

private data class IncomingSharePayload(
    val id: Long,
    val sharedText: String? = null,
    val sharedImageUri: Uri? = null,
)

class MainActivity : FragmentActivity() {
    private val pendingShareState = mutableStateOf<IncomingSharePayload?>(null)
    private var shareSequence = 0L
    private var latestPreferences: UserPreferences = UserPreferences()
    private var hasLoadedPreferences: Boolean = false

    override fun onStart() {
        super.onStart()
        if (hasLoadedPreferences) {
            AppLockManager.onMainActivityStarted(latestPreferences)
        }
    }

    override fun onStop() {
        if (hasLoadedPreferences) {
            AppLockManager.onMainActivityStopped(
                isChangingConfigurations = isChangingConfigurations,
                prefs = latestPreferences,
            )
        }
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val viewModel: AppViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val prefs = uiState.preferences
            val isMainLocked by AppLockManager.isMainLocked.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.isPreferencesLoaded, prefs) {
                if (uiState.isPreferencesLoaded) {
                    latestPreferences = prefs
                    hasLoadedPreferences = true
                    AppLockManager.syncWithPreferences(prefs)
                }
            }

            val showLockOverlay = uiState.isPreferencesLoaded &&
                isMainLocked &&
                AppLockManager.isLockEffectivelyEnabled(prefs)

            LaunchedEffect(prefs.hideInAppSwitcher, showLockOverlay) {
                AppLockManager.syncSecureWindowFlag(
                    activity = this@MainActivity,
                    hideInAppSwitcher = prefs.hideInAppSwitcher,
                    isCurrentlyLocked = showLockOverlay,
                )
            }

            val resolvedTheme = com.expensetracker.app.ui.theme.rememberResolvedAppTheme(prefs)

            ExpenseTrackerTheme(
                palette = prefs.themePalette,
                useDynamicColor = prefs.useDynamicColor,
                textSizeScale = prefs.textSizeScale,
                darkTheme = resolvedTheme.isDark,
                amoledDark = resolvedTheme.isAmoled,
            ) {
                if (!uiState.isPreferencesLoaded) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) {}
                    return@ExpenseTrackerTheme
                }
                if (showLockOverlay) {
                    AppLockOverlay(
                        prefs = prefs,
                        onVerifyAndRecordAttempt = viewModel::verifyAndRecordPinAttempt,
                        onUnlockSuccess = { AppLockManager.markUnlockedForCurrentSession() },
                    )
                    return@ExpenseTrackerTheme
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
                var overlayStack by rememberSaveable(stateSaver = OverlayStackSaver) {
                    mutableStateOf(emptyList())
                }
                var editingTxId by rememberSaveable { mutableStateOf<Long?>(null) }
                var editingCaptureId by rememberSaveable { mutableStateOf<Long?>(null) }
                var initialAddDateEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
                var captureStatusBanner by rememberSaveable { mutableStateOf<String?>(null) }

                val pushOverlay: (OverlayRoute) -> Unit = { route ->
                    overlayStack = OverlayBackStack.push(overlayStack, route)
                }
                val popOverlay: () -> Unit = {
                    val popped = OverlayBackStack.current(overlayStack)
                    overlayStack = OverlayBackStack.pop(overlayStack)
                    when (popped) {
                        OverlayRoute.ADD_EDIT -> {
                            editingTxId = null
                            editingCaptureId = null
                            initialAddDateEpochDay = null
                        }
                        OverlayRoute.CAPTURE -> {
                            captureStatusBanner = null
                        }
                        else -> Unit
                    }
                }
                val selectTab: (MainTab) -> Unit = { tab ->
                    overlayStack = OverlayBackStack.clear()
                    editingTxId = null
                    editingCaptureId = null
                    initialAddDateEpochDay = null
                    captureStatusBanner = null
                    currentTab = tab
                }

                val incomingShare by pendingShareState
                LaunchedEffect(incomingShare?.id) {
                    val payload = incomingShare ?: return@LaunchedEffect
                    pendingShareState.value = null
                    when {
                        payload.sharedImageUri != null -> {
                            captureStatusBanner = "Scanning shared receipt image on-device…"
                            overlayStack = OverlayBackStack.replaceRoot(OverlayRoute.CAPTURE)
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
                            overlayStack = OverlayBackStack.replaceRoot(OverlayRoute.CAPTURE)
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

                BackHandler(enabled = overlayStack.isNotEmpty() || currentTab != MainTab.HOME) {
                    if (overlayStack.isNotEmpty()) {
                        popOverlay()
                    } else if (currentTab != MainTab.HOME) {
                        selectTab(MainTab.HOME)
                    }
                }

                when (OverlayBackStack.current(overlayStack)) {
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
                            onBack = popOverlay,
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
                                    popOverlay()
                                }
                            },
                        )
                    }

                    OverlayRoute.CAPTURE -> CaptureScreen(
                        uiState = uiState,
                        initialStatusBanner = captureStatusBanner,
                        onBack = popOverlay,
                        onOpenAutoLogSettings = { pushOverlay(OverlayRoute.AUTO_LOG_SETTINGS) },
                        onAskLocalFinance = viewModel::askLocalFinance,
                        onIngestPastedText = viewModel::ingestPastedOrSharedText,
                        onImportAndScanReceipt = viewModel::importAndScanReceiptUri,
                        onApproveCapture = viewModel::approvePendingCapture,
                        onEditCapture = { cap ->
                            editingTxId = null
                            editingCaptureId = cap.id
                            initialAddDateEpochDay = null
                            pushOverlay(OverlayRoute.ADD_EDIT)
                        },
                        onMergeDuplicate = viewModel::mergePendingCaptureAsDuplicate,
                        onIgnoreCapture = viewModel::ignorePendingCapture,
                        onNeverAutoLogMerchant = viewModel::neverAutoLogMerchant,
                    )

                    OverlayRoute.AUTO_LOG_SETTINGS -> AutoLogSettingsScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSetDuplicateWindowMinutes = viewModel::setDuplicateWindowMinutes,
                        onSaveRule = viewModel::saveAutoLogRule,
                        onToggleRuleEnabled = viewModel::toggleAutoLogRuleEnabled,
                        onDeleteRule = viewModel::deleteAutoLogRule,
                    )

                    OverlayRoute.MANAGE_CATEGORIES -> ManageCategoriesScreen(
                        categories = uiState.categories,
                        onBack = popOverlay,
                        onCreateCategory = viewModel::createCategory,
                        onUpdateCategory = viewModel::updateCategory,
                        onMoveCategory = viewModel::moveCategory,
                        onToggleWidgetPin = viewModel::toggleWidgetPin,
                        onDeleteCategory = viewModel::deleteCategory,
                    )

                    OverlayRoute.MANAGE_ACCOUNTS -> ManageAccountsScreen(
                        accountsWithBalances = uiState.accountsWithBalances,
                        formatConfig = uiState.formatConfig,
                        onBack = popOverlay,
                        onCreateAccount = viewModel::createAccount,
                        onUpdateAccount = viewModel::updateAccount,
                        onArchiveAccount = viewModel::archiveAccount,
                    )

                    OverlayRoute.MANAGE_PAYEES -> ManagePayeesScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onRenamePayee = viewModel::renamePayee,
                        onMergePayees = viewModel::mergePayees,
                        onEditTransaction = { detail ->
                            editingTxId = detail.transaction.id
                            editingCaptureId = null
                            initialAddDateEpochDay = null
                            pushOverlay(OverlayRoute.ADD_EDIT)
                        },
                    )

                    OverlayRoute.FX_RATES -> FxRatesScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSetSecondaryCurrency = viewModel::setSecondaryCurrencyCode,
                        onRefreshRates = viewModel::refreshFxRates,
                        onSaveManualRate = viewModel::saveManualFxRate,
                        onDeleteManualOverride = viewModel::deleteManualFxOverride,
                    )

                    OverlayRoute.BUDGETS -> BudgetsScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSaveBudget = viewModel::saveBudget,
                        onDeleteBudget = viewModel::deleteBudget,
                        onSetMoneyPlanSplit = viewModel::setMoneyPlanSplit,
                        onSetCategoryBucket = viewModel::setCategoryBucket,
                        onSetSafeToSpendEnabled = viewModel::setSafeToSpendEnabled,
                    )

                    OverlayRoute.RECURRING -> RecurringScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSaveRule = viewModel::saveRecurringRule,
                        onTogglePaused = viewModel::toggleRecurringPaused,
                        onBackfillRule = viewModel::backfillRecurringRule,
                        onDeleteRule = viewModel::deleteRecurringRule,
                    )

                    OverlayRoute.SAVINGS_GOALS -> SavingsGoalsScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSaveGoal = viewModel::saveSavingsGoal,
                        onAddContribution = viewModel::addGoalContribution,
                        onMoveGoal = viewModel::moveSavingsGoal,
                        onDeleteGoal = viewModel::deleteSavingsGoal,
                    )

                    OverlayRoute.LOANS -> LoansScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSaveLoan = viewModel::saveLoan,
                        onRecordPayment = viewModel::recordLoanPayment,
                        onToggleClosed = viewModel::toggleLoanClosed,
                        onDeleteLoan = viewModel::deleteLoan,
                    )

                    OverlayRoute.TRIPS -> TripsScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSaveTrip = viewModel::saveTrip,
                        onToggleTripActive = viewModel::toggleTripActive,
                        onDeleteTrip = viewModel::deleteTrip,
                        onEditTransaction = { detail ->
                            editingTxId = detail.transaction.id
                            editingCaptureId = null
                            initialAddDateEpochDay = null
                            pushOverlay(OverlayRoute.ADD_EDIT)
                        },
                    )

                    OverlayRoute.CATCH_UP_WEEK -> CatchUpWeekScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onAddForDate = { date ->
                            editingTxId = null
                            editingCaptureId = null
                            initialAddDateEpochDay = date.toEpochDay()
                            pushOverlay(OverlayRoute.ADD_EDIT)
                        },
                        onToggleNothingSpent = viewModel::toggleNothingSpentForDate,
                    )

                    OverlayRoute.POWER_SCORE -> PowerScoreScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onOpenCatchUpWeek = { pushOverlay(OverlayRoute.CATCH_UP_WEEK) },
                    )

                    OverlayRoute.GROUPS -> GroupsScreen(
                        uiState = uiState,
                        onBack = popOverlay,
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
                        onBack = popOverlay,
                        onOpenFxRates = { pushOverlay(OverlayRoute.FX_RATES) },
                        onSetIncludeLoans = viewModel::setFiIncludeLoansInNetWorth,
                        onSaveFiAssumptions = viewModel::setFiAssumptions,
                        onSaveHolding = viewModel::saveInvestmentHolding,
                        onDeleteHolding = viewModel::deleteInvestmentHolding,
                    )

                    OverlayRoute.SECURITY_SETTINGS -> SecuritySettingsScreen(
                        uiState = uiState,
                        onBack = popOverlay,
                        onSetNewPin = viewModel::setNewAppPin,
                        onChangePin = viewModel::changeAppPin,
                        onDisablePin = viewModel::disableAppPin,
                        onSetBiometricUnlock = viewModel::setBiometricUnlockEnabled,
                        onSetAutoLockTimeout = viewModel::setAutoLockTimeout,
                        onSetRequireLockForQuickAdd = viewModel::setRequireLockForQuickAdd,
                        onSetHideInAppSwitcher = viewModel::setHideInAppSwitcher,
                    )

                    null -> Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = currentTab == MainTab.HOME,
                                    onClick = { selectTab(MainTab.HOME) },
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
                                    onClick = { selectTab(MainTab.TRANSACTIONS) },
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
                                    onClick = { selectTab(MainTab.PLAN) },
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
                                    onClick = { selectTab(MainTab.REPORTS) },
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
                                    onClick = { selectTab(MainTab.SETTINGS) },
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
                                    onOpenSettings = { selectTab(MainTab.SETTINGS) },
                                    onOpenAccounts = { pushOverlay(OverlayRoute.MANAGE_ACCOUNTS) },
                                    onOpenFiNetWorth = { pushOverlay(OverlayRoute.FI_NET_WORTH) },
                                    onOpenBudgets = { pushOverlay(OverlayRoute.BUDGETS) },
                                    onOpenCapture = { pushOverlay(OverlayRoute.CAPTURE) },
                                    onOpenPowerScore = { pushOverlay(OverlayRoute.POWER_SCORE) },
                                    onOpenCatchUpWeek = { pushOverlay(OverlayRoute.CATCH_UP_WEEK) },
                                    onAddTransaction = {
                                        editingTxId = null
                                        editingCaptureId = null
                                        initialAddDateEpochDay = null
                                        pushOverlay(OverlayRoute.ADD_EDIT)
                                    },
                                    onEditTransaction = { detail ->
                                        editingTxId = detail.transaction.id
                                        editingCaptureId = null
                                        initialAddDateEpochDay = null
                                        pushOverlay(OverlayRoute.ADD_EDIT)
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
                                        pushOverlay(OverlayRoute.ADD_EDIT)
                                    },
                                    onOpenCatchUpWeek = { pushOverlay(OverlayRoute.CATCH_UP_WEEK) },
                                    onEditTransaction = { detail ->
                                        editingTxId = detail.transaction.id
                                        editingCaptureId = null
                                        initialAddDateEpochDay = null
                                        pushOverlay(OverlayRoute.ADD_EDIT)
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
                                    onOpenBudgets = { pushOverlay(OverlayRoute.BUDGETS) },
                                    onOpenRecurring = { pushOverlay(OverlayRoute.RECURRING) },
                                    onOpenSavingsGoals = { pushOverlay(OverlayRoute.SAVINGS_GOALS) },
                                    onOpenLoans = { pushOverlay(OverlayRoute.LOANS) },
                                    onOpenAccountsAndPots = { pushOverlay(OverlayRoute.MANAGE_ACCOUNTS) },
                                    onOpenTrips = { pushOverlay(OverlayRoute.TRIPS) },
                                    onOpenGroups = { pushOverlay(OverlayRoute.GROUPS) },
                                    onOpenFiNetWorth = { pushOverlay(OverlayRoute.FI_NET_WORTH) },
                                    onOpenCatchUpWeek = { pushOverlay(OverlayRoute.CATCH_UP_WEEK) },
                                )

                                MainTab.REPORTS -> ReportsScreen(
                                    uiState = uiState,
                                    onSelectPeriodMode = viewModel::setReportPeriodMode,
                                    onPreviousPeriod = { viewModel.shiftReportPeriod(-1) },
                                    onNextPeriod = { viewModel.shiftReportPeriod(1) },
                                    onCustomRangeSelected = viewModel::setReportCustomRange,
                                    onOpenManagePayees = { pushOverlay(OverlayRoute.MANAGE_PAYEES) },
                                    onCreateRuleFromRepeatCharge = viewModel::createRuleFromRepeatCharge,
                                    onExportPdfReport = { uri, onResult ->
                                        viewModel.exportPdfReportToUri(uri, useCurrentReportPeriod = true, onResult = onResult)
                                    },
                                    onAskLocalFinance = viewModel::askLocalFinance,
                                    onOpenFiNetWorth = { pushOverlay(OverlayRoute.FI_NET_WORTH) },
                                    onBuildAiSummary = viewModel::buildAiSummary,
                                )

                                MainTab.SETTINGS -> SettingsScreen(
                                    uiState = uiState,
                                    resolvedIsDark = resolvedTheme.isDark,
                                    resolvedNightScheduleActive = resolvedTheme.triggeredBySchedule,
                                    onOpenSecuritySettings = { pushOverlay(OverlayRoute.SECURITY_SETTINGS) },
                                    onOpenManageCategories = { pushOverlay(OverlayRoute.MANAGE_CATEGORIES) },
                                    onOpenManageAccounts = { pushOverlay(OverlayRoute.MANAGE_ACCOUNTS) },
                                    onOpenManagePayees = { pushOverlay(OverlayRoute.MANAGE_PAYEES) },
                                    onOpenFxRates = { pushOverlay(OverlayRoute.FX_RATES) },
                                    onOpenCapture = { pushOverlay(OverlayRoute.CAPTURE) },
                                    onOpenAutoLogSettings = { pushOverlay(OverlayRoute.AUTO_LOG_SETTINGS) },
                                    onSetHomeLayoutMode = viewModel::setHomeLayoutMode,
                                    onSetCarryOverBalance = viewModel::setCarryOverBalance,
                                    onSetCurrency = viewModel::setCurrency,
                                    onSetDecimalMode = viewModel::setDecimalMode,
                                    onSetTextSizeScale = viewModel::setTextSizeScale,
                                    onSetThemeMode = viewModel::setThemeMode,
                                    onSetAmoledDarkEnabled = viewModel::setAmoledDarkEnabled,
                                    onSetNightScheduleEnabled = viewModel::setNightScheduleEnabled,
                                    onSetNightScheduleWindow = viewModel::setNightScheduleWindow,
                                    onSetThemePalette = viewModel::setThemePalette,
                                    onSetUseDynamicColor = viewModel::setUseDynamicColor,
                                    onSetShowTransactionTime = viewModel::setShowTransactionTime,
                                    onUpdateDailyReminder = viewModel::updateDailyReminder,
                                    onExportBackupJson = viewModel::exportBackupJsonToUri,
                                    onExportEncryptedBackupJson = viewModel::exportEncryptedBackupJsonToUri,
                                    onInspectBackupUri = viewModel::inspectBackupUri,
                                    onRestorePlainBackupJsonText = viewModel::restorePlainBackupJsonText,
                                    onRestoreEncryptedBackupJsonText = viewModel::restoreEncryptedBackupJsonText,
                                    onBuildAiSummary = viewModel::buildAiSummary,
                                    onExportCsv = { uri, onResult -> viewModel.exportCsvToUri(uri, null, onResult) },
                                    onShareCsv = { onResult -> viewModel.shareCsv(null, onResult) },
                                    onLoadCsvImportSource = viewModel::loadCsvImportSourceFromUri,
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
