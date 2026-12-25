package com.expensetracker.app.ui.quickadd

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.data.repository.CategoryRepository
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.security.PinAttemptResult
import com.expensetracker.app.domain.security.PinHasher
import com.expensetracker.app.ui.components.InlineCategoryDialog
import com.expensetracker.app.ui.security.AppLockManager
import com.expensetracker.app.ui.security.AppLockOverlay
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickAddActivity : FragmentActivity() {
    private var initialCategoryId by mutableLongStateOf(SeedDefaults.OTHER_EXPENSE_CATEGORY_ID)
    private var launchNonce by mutableIntStateOf(0)
    private var isSaving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialCategoryId = extractCategoryId(intent)

        val container = AppContainer.getInstance(applicationContext)
        lifecycleScope.launch { container.ensureSeeded() }

        setContent {
            val loadedPrefs by container.preferencesRepository.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = null)
            val categories by container.categoryRepository.observeCategories()
                .collectAsStateWithLifecycle(initialValue = SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
            val accounts by container.accountRepository.observeActiveAccounts()
                .collectAsStateWithLifecycle(initialValue = SeedDefaults.defaultAccounts())

            val prefs = loadedPrefs ?: return@setContent
            var quickAddLocked by remember(launchNonce) {
                mutableStateOf(AppLockManager.shouldLockQuickAdd(prefs))
            }

            LaunchedEffect(prefs.hideInAppSwitcher, quickAddLocked) {
                AppLockManager.syncSecureWindowFlag(
                    activity = this@QuickAddActivity,
                    hideInAppSwitcher = prefs.hideInAppSwitcher,
                    isCurrentlyLocked = quickAddLocked,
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
                if (quickAddLocked && AppLockManager.isLockEffectivelyEnabled(prefs)) {
                    AppLockOverlay(
                        prefs = prefs,
                        title = "Unlock Quick Add",
                        subtitle = "Enter your PIN or use biometrics to log an entry",
                        onVerifyAndRecordAttempt = { candidatePin ->
                            val currentPrefs = container.preferencesRepository.current()
                            val result = withContext(Dispatchers.Default) {
                                PinHasher.evaluateAttempt(
                                    candidatePin = candidatePin,
                                    storedHashB64 = currentPrefs.pinHashB64,
                                    storedSaltB64 = currentPrefs.pinSaltB64,
                                    currentFailedAttempts = currentPrefs.pinFailedAttempts,
                                    lockoutUntilEpochMillis = currentPrefs.pinLockoutUntilEpochMillis,
                                    nowEpochMillis = System.currentTimeMillis(),
                                )
                            }
                            when (result) {
                                PinAttemptResult.Success -> {
                                    container.preferencesRepository.updatePinAttemptState(0, 0L)
                                    AppLockManager.markUnlockedForCurrentSession()
                                }
                                is PinAttemptResult.WrongPin -> {
                                    container.preferencesRepository.updatePinAttemptState(
                                        failedAttempts = result.failedAttempts,
                                        lockoutUntilEpochMillis = result.lockoutUntilEpochMillis,
                                    )
                                }
                                is PinAttemptResult.LockedOut -> Unit
                            }
                            result
                        },
                        onUnlockSuccess = {
                            AppLockManager.markUnlockedForCurrentSession()
                            quickAddLocked = false
                        },
                        onCancelIfDismissible = ::closeOverlay,
                    )
                    return@ExpenseTrackerTheme
                }

                QuickAddBottomSheet(
                    categories = categories,
                    accounts = accounts,
                    currencySymbol = prefs.currencySymbol,
                    defaultAccountId = prefs.lastUsedAccountId,
                    initialCategoryId = initialCategoryId,
                    launchKey = launchNonce,
                    isSaving = isSaving,
                    onDismiss = ::closeOverlay,
                    onCreateCategory = { name, type, parentId, icon, color, onResult ->
                        lifecycleScope.launch {
                            onResult(container.categoryRepository.createCategory(name, type, parentId, icon, color))
                        }
                    },
                    onSave = { txType, amountMinor, accountId, toAccountId, categoryId, subCategoryId, refundCatId, note ->
                        if (isSaving) return@QuickAddBottomSheet
                        isSaving = true
                        val accountsById = accounts.associateBy { it.id }
                        lifecycleScope.launch {
                            try {
                                container.transactionRepository.saveTransaction(
                                    type = txType,
                                    amountMinor = amountMinor,
                                    accountId = accountId,
                                    toAccountId = toAccountId,
                                    categoryId = if (txType == TransactionType.REFUND || txType == TransactionType.TRANSFER) null else categoryId,
                                    subCategoryId = if (txType == TransactionType.TRANSFER) null else subCategoryId,
                                    refundForCategoryId = refundCatId,
                                    payeeName = null,
                                    note = note,
                                    timestampMillis = System.currentTimeMillis(),
                                    hasTime = true,
                                    currencyCode = prefs.currencyCode,
                                    fromAccountName = accountsById[accountId]?.name,
                                    toAccountName = toAccountId?.let { accountsById[it]?.name },
                                )
                            } finally {
                                closeOverlay()
                            }
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        initialCategoryId = extractCategoryId(intent)
        launchNonce += 1
        isSaving = false
    }

    private fun closeOverlay() {
        finishAndRemoveTask()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }

    private fun extractCategoryId(intent: Intent?): Long {
        val extra = intent?.getLongExtra(EXTRA_CATEGORY_ID, -1L) ?: -1L
        if (extra > 0L) return extra
        return intent?.data?.lastPathSegment?.toLongOrNull() ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
    }

    companion object {
        const val EXTRA_CATEGORY_ID = "extra_category_id"

        fun createIntent(context: Context, categoryId: Long): Intent =
            Intent(context, QuickAddActivity::class.java).apply {
                data = Uri.parse("expensetracker://quickadd/$categoryId")
                putExtra(EXTRA_CATEGORY_ID, categoryId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickAddBottomSheet(
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    currencySymbol: String,
    defaultAccountId: Long,
    initialCategoryId: Long,
    launchKey: Int,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onCreateCategory: (String, CategoryType, Long?, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onSave: (TransactionType, Long, Long, Long?, Long?, Long?, Long?, String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 0 = Expense, 1 = Income, 2 = Transfer
    var tabIndex by remember(launchKey) { mutableIntStateOf(0) }
    val isIncome = tabIndex == 1
    val isTransfer = tabIndex == 2

    var isRefund by remember(launchKey) { mutableStateOf(false) }
    var selectedCategoryId by remember(initialCategoryId, launchKey) { mutableLongStateOf(initialCategoryId) }
    var selectedSubCategoryId by remember(launchKey) { mutableStateOf<Long?>(null) }
    var selectedAccountId by remember(defaultAccountId, launchKey) {
        mutableLongStateOf(
            accounts.firstOrNull { it.id == defaultAccountId }?.id
                ?: accounts.firstOrNull()?.id
                ?: SeedDefaults.CASH_ACCOUNT_ID,
        )
    }
    var selectedToAccountId by remember(accounts, launchKey) {
        mutableStateOf(accounts.firstOrNull { it.id != selectedAccountId }?.id)
    }
    var amountText by remember(launchKey) { mutableStateOf("") }
    var noteText by remember(launchKey) { mutableStateOf("") }
    var showAmountError by remember(launchKey) { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryError by remember { mutableStateOf<String?>(null) }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    val scope = rememberCoroutineScope()

    val effectiveType = if (isIncome && !isRefund) CategoryType.INCOME else CategoryType.EXPENSE
    val groups = remember(categories, effectiveType) {
        CategoryRepository.groupByParent(categories, effectiveType)
    }
    val activeGroup = groups.firstOrNull { it.parent.id == selectedCategoryId } ?: groups.firstOrNull()
    val effectiveParentId = activeGroup?.parent?.id ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID

    LaunchedEffect(launchKey, windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused && !showNewCategoryDialog) {
            delay(60)
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(launchKey) {
        delay(180)
        if (!showNewCategoryDialog) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    val submit: () -> Unit = {
        val minor = MoneyFormatter.parseToMinorUnits(amountText)
        if (minor == null || minor <= 0L) {
            showAmountError = true
            runCatching { focusRequester.requestFocus() }
        } else if (isTransfer && (selectedToAccountId == null || selectedToAccountId == selectedAccountId)) {
            showAmountError = true
        } else {
            keyboardController?.hide()
            val txType = when {
                isTransfer -> TransactionType.TRANSFER
                isIncome && isRefund -> TransactionType.REFUND
                isIncome -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            onSave(
                txType,
                minor,
                selectedAccountId,
                if (txType == TransactionType.TRANSFER) selectedToAccountId else null,
                if (txType == TransactionType.REFUND || txType == TransactionType.TRANSFER) null else effectiveParentId,
                if (txType == TransactionType.TRANSFER) null else selectedSubCategoryId,
                if (txType == TransactionType.REFUND) effectiveParentId else null,
                noteText.trim().ifBlank { null },
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = tabIndex == 0,
                    onClick = {
                        tabIndex = 0
                        isRefund = false
                        selectedSubCategoryId = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                ) { Text("Expense") }
                SegmentedButton(
                    selected = tabIndex == 1,
                    onClick = {
                        tabIndex = 1
                        selectedSubCategoryId = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                ) { Text("Income") }
                SegmentedButton(
                    selected = tabIndex == 2,
                    onClick = {
                        tabIndex = 2
                        isRefund = false
                        selectedSubCategoryId = null
                        if (selectedToAccountId == null || selectedToAccountId == selectedAccountId) {
                            selectedToAccountId = accounts.firstOrNull { it.id != selectedAccountId }?.id
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                ) { Text("Transfer") }
            }

            if (isIncome) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Refund (deduct from Expense)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isRefund, onCheckedChange = { isRefund = it })
                }
            }

            if (!isTransfer) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    groups.forEach { g ->
                        FilterChip(
                            selected = effectiveParentId == g.parent.id,
                            onClick = {
                                selectedCategoryId = g.parent.id
                                selectedSubCategoryId = null
                            },
                            label = { Text(g.parent.name) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(CategoryVisuals.iconResFor(g.parent.iconName)),
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                        )
                    }
                    AssistChip(
                        onClick = {
                            newCategoryError = null
                            showNewCategoryDialog = true
                        },
                        label = { Text("+ New") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                accounts.forEach { acc ->
                    FilterChip(
                        selected = selectedAccountId == acc.id,
                        onClick = {
                            selectedAccountId = acc.id
                            if (selectedToAccountId == acc.id) {
                                selectedToAccountId = accounts.firstOrNull { it.id != acc.id }?.id
                            }
                        },
                        label = { Text(if (isTransfer) "From: ${acc.name}" else acc.name) },
                    )
                }
            }

            if (isTransfer) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    accounts.filter { it.id != selectedAccountId }.forEach { acc ->
                        FilterChip(
                            selected = selectedToAccountId == acc.id,
                            onClick = { selectedToAccountId = acc.id },
                            label = { Text("To: ${acc.name}") },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = MoneyFormatter.sanitizeDecimalInput(it)
                    showAmountError = false
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                label = { Text("Amount") },
                prefix = { Text("$currencySymbol ", fontWeight = FontWeight.Bold) },
                placeholder = { Text("0") },
                singleLine = true,
                isError = showAmountError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                shape = RoundedCornerShape(14.dp),
            )

            OutlinedTextField(
                value = noteText,
                onValueChange = { if (it.length <= 500) noteText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Note (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                shape = RoundedCornerShape(14.dp),
            )

            Button(
                onClick = submit,
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (isSaving) "Saving…" else "Save", style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    if (showNewCategoryDialog) {
        InlineCategoryDialog(
            title = "New ${effectiveType.label} Category",
            categoryType = effectiveType,
            errorMessage = newCategoryError,
            onDismiss = {
                showNewCategoryDialog = false
                newCategoryError = null
            },
            onSave = { name, icon, color ->
                onCreateCategory(name, effectiveType, null, icon, color) { result ->
                    result.fold(
                        onSuccess = { created ->
                            selectedCategoryId = created.id
                            showNewCategoryDialog = false
                            newCategoryError = null
                            scope.launch {
                                delay(80)
                                runCatching { focusRequester.requestFocus() }
                                keyboardController?.show()
                            }
                        },
                        onFailure = { error -> newCategoryError = error.localizedMessage ?: "Failed" },
                    )
                }
            },
        )
    }
}
