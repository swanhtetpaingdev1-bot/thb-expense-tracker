package com.expensetracker.app.ui.quickadd

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.CategoryEntity
import com.expensetracker.app.data.CategoryRepository
import com.expensetracker.app.data.ExpenseRepository
import com.expensetracker.app.ui.categories.CategoryFormDialog
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import com.expensetracker.app.util.CurrencyFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class QuickAddActivity : ComponentActivity() {
    private var initialCategoryId by mutableLongStateOf(CategoryDefaults.OTHER_ID)
    private var launchNonce by mutableIntStateOf(0)
    private var isSaving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialCategoryId = extractCategoryId(intent)

        val expenseRepository = ExpenseRepository.getInstance(applicationContext)
        val categoryRepository = CategoryRepository.getInstance(applicationContext)

        lifecycleScope.launch {
            categoryRepository.ensureSeeded()
        }

        setContent {
            val categories by categoryRepository.observeCategories()
                .collectAsStateWithLifecycle(initialValue = CategoryDefaults.defaultCategories())

            ExpenseTrackerTheme {
                QuickAddBottomSheet(
                    categories = categories,
                    initialCategoryId = initialCategoryId,
                    launchKey = launchNonce,
                    isSaving = isSaving,
                    onDismiss = ::closeOverlay,
                    onCreateCategory = { name, iconKey, colorHex, onResult ->
                        lifecycleScope.launch {
                            onResult(categoryRepository.createCategory(name, iconKey, colorHex))
                        }
                    },
                    onSave = { categoryId, amountSatang, note ->
                        if (isSaving) return@QuickAddBottomSheet
                        isSaving = true
                        lifecycleScope.launch {
                            try {
                                expenseRepository.addExpense(
                                    amountSatang = amountSatang,
                                    categoryId = categoryId,
                                    note = note,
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
        return intent?.data?.lastPathSegment?.toLongOrNull() ?: CategoryDefaults.OTHER_ID
    }

    companion object {
        const val EXTRA_CATEGORY_ID = "extra_category_id"

        fun createIntent(
            context: Context,
            categoryId: Long,
        ): Intent = Intent(context, QuickAddActivity::class.java).apply {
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
    initialCategoryId: Long,
    launchKey: Int,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onCreateCategory: (String, String, String, (Result<CategoryEntity>) -> Unit) -> Unit,
    onSave: (Long, Long, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategoryId by remember(initialCategoryId, launchKey) {
        mutableLongStateOf(initialCategoryId)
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

    LaunchedEffect(categories, launchKey) {
        if (categories.isNotEmpty() && categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = categories.first().id
        }
    }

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
        val satang = CurrencyFormatter.parseThbToSatang(amountText)
        if (satang == null) {
            showAmountError = true
            runCatching { focusRequester.requestFocus() }
        } else {
            keyboardController?.hide()
            onSave(selectedCategoryId, satang, noteText)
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
        ) {
            Text(
                text = "Quick Add Expense",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                categories.forEach { category ->
                    FilterChip(
                        selected = selectedCategoryId == category.id,
                        onClick = { selectedCategoryId = category.id },
                        label = { Text(category.name) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(CategoryVisuals.iconResFor(category.iconKey)),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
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
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add category",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = amountText,
                onValueChange = { raw ->
                    amountText = CurrencyFormatter.sanitizeAmountInput(raw)
                    showAmountError = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                label = { Text("Amount (THB)") },
                prefix = {
                    Text(
                        text = "${CurrencyFormatter.CURRENCY_SYMBOL} ",
                        fontWeight = FontWeight.Bold,
                    )
                },
                placeholder = { Text("0") },
                singleLine = true,
                isError = showAmountError,
                supportingText = if (showAmountError) {
                    { Text("Enter an amount greater than ฿0") }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
                shape = RoundedCornerShape(14.dp),
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Note (optional)") },
                placeholder = { Text("e.g. Pad Kra Pao, BTS") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                shape = RoundedCornerShape(14.dp),
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = submit,
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    text = if (isSaving) "Saving…" else "Save",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }

    if (showNewCategoryDialog) {
        CategoryFormDialog(
            editingCategory = null,
            errorMessage = newCategoryError,
            onDismiss = {
                showNewCategoryDialog = false
                newCategoryError = null
            },
            onSave = { name, iconKey, colorHex ->
                onCreateCategory(name, iconKey, colorHex) { result ->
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
                        onFailure = { error ->
                            newCategoryError = error.localizedMessage ?: "Could not create category"
                        },
                    )
                }
            },
        )
    }
}
