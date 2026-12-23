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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.lifecycleScope
import com.expensetracker.app.data.ExpenseCategory
import com.expensetracker.app.data.ExpenseRepository
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import com.expensetracker.app.util.CurrencyFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class QuickAddActivity : ComponentActivity() {
    private var initialCategory by mutableStateOf(ExpenseCategory.OTHER)
    private var launchNonce by mutableStateOf(0)
    private var isSaving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initialCategory = extractCategory(intent)

        val repository = ExpenseRepository.getInstance(applicationContext)

        setContent {
            ExpenseTrackerTheme {
                QuickAddBottomSheet(
                    initialCategory = initialCategory,
                    launchKey = launchNonce,
                    isSaving = isSaving,
                    onDismiss = ::closeOverlay,
                    onSave = { category, amountSatang, note ->
                        if (isSaving) return@QuickAddBottomSheet
                        isSaving = true
                        lifecycleScope.launch {
                            try {
                                repository.addExpense(
                                    amountSatang = amountSatang,
                                    category = category,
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
        initialCategory = extractCategory(intent)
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

    private fun extractCategory(intent: Intent?): ExpenseCategory =
        ExpenseCategory.fromNameOrDefault(
            intent?.getStringExtra(EXTRA_CATEGORY) ?: intent?.data?.lastPathSegment,
        )

    companion object {
        const val EXTRA_CATEGORY = "extra_category"

        fun createIntent(
            context: Context,
            category: ExpenseCategory,
        ): Intent = Intent(context, QuickAddActivity::class.java).apply {
            data = Uri.parse("expensetracker://quickadd/${category.name}")
            putExtra(EXTRA_CATEGORY, category.name)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickAddBottomSheet(
    initialCategory: ExpenseCategory,
    launchKey: Int,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (ExpenseCategory, Long, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember(initialCategory, launchKey) { mutableStateOf(initialCategory) }
    var amountText by remember(launchKey) { mutableStateOf("") }
    var noteText by remember(launchKey) { mutableStateOf("") }
    var showAmountError by remember(launchKey) { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current

    LaunchedEffect(launchKey, windowInfo.isWindowFocused) {
        if (windowInfo.isWindowFocused) {
            delay(60)
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    LaunchedEffect(launchKey) {
        delay(180)
        runCatching { focusRequester.requestFocus() }
        keyboardController?.show()
    }

    val submit: () -> Unit = {
        val satang = CurrencyFormatter.parseThbToSatang(amountText)
        if (satang == null) {
            showAmountError = true
            runCatching { focusRequester.requestFocus() }
        } else {
            keyboardController?.hide()
            onSave(selectedCategory, satang, noteText)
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
                ExpenseCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category.displayName) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(category.iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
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
}
