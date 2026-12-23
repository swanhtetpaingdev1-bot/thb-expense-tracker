package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.repository.AccountRepository
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageAccountsScreen(
    accountsWithBalances: List<AccountWithBalance>,
    formatConfig: MoneyFormatConfig,
    onBack: () -> Unit,
    onCreateAccount: (String, AccountType, Long, String, String, (Result<AccountEntity>) -> Unit) -> Unit,
    onUpdateAccount: (AccountEntity, (Result<AccountEntity>) -> Unit) -> Unit,
    onArchiveAccount: (Long, Boolean, (Result<Unit>) -> Unit) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AccountEntity?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Manage Accounts") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = null; showDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add account") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items = accountsWithBalances, key = { it.account.id }) { item ->
                val acc = item.account
                val accent = CategoryVisuals.parseColorHex(acc.colorHex)
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                        editing = acc
                        showDialog = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(CategoryVisuals.iconResFor(acc.iconName)),
                                contentDescription = acc.name,
                                tint = accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = acc.name + if (acc.isArchived) " (Archived)" else "",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${acc.type.label} · Opening ${MoneyFormatter.format(acc.openingBalanceMinor, formatConfig)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = MoneyFormatter.format(item.currentBalanceMinor, formatConfig),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        val current = editing
        var nameText by remember(current) { mutableStateOf(current?.name ?: "") }
        var selectedType by remember(current) { mutableStateOf(current?.type ?: AccountType.BANK) }
        var openingText by remember(current) {
            mutableStateOf(current?.let { MoneyFormatter.minorToEditableInput(it.openingBalanceMinor) } ?: "0")
        }
        var selectedColor by remember(current) { mutableStateOf(current?.colorHex ?: "#0284C7") }
        var errorText by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (current == null) "New Account" else "Edit Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { nameText = it; errorText = null },
                        label = { Text("Account Name") },
                        singleLine = true,
                        isError = errorText != null,
                        supportingText = errorText?.let { { Text(it) } },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AccountType.entries.take(2).forEach { t ->
                            FilterChip(selected = selectedType == t, onClick = { selectedType = t }, label = { Text(t.label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AccountType.entries.drop(2).forEach { t ->
                            FilterChip(selected = selectedType == t, onClick = { selectedType = t }, label = { Text(t.label) })
                        }
                    }
                    OutlinedTextField(
                        value = openingText,
                        onValueChange = { openingText = MoneyFormatter.sanitizeDecimalInput(it, allowNegative = true) },
                        label = { Text("Opening Balance (${formatConfig.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    if (current != null) {
                        TextButton(
                            onClick = {
                                onArchiveAccount(current.id, !current.isArchived) { res ->
                                    res.fold(
                                        onSuccess = { showDialog = false },
                                        onFailure = { err ->
                                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Failed") }
                                        },
                                    )
                                }
                            },
                        ) { Text(if (current.isArchived) "Restore Account" else "Archive Account") }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    val openingMinor = MoneyFormatter.parseToMinorUnits(openingText, allowZero = true, allowNegative = true) ?: 0L
                    val icon = AccountRepository.defaultIconFor(selectedType)
                    if (current == null) {
                        onCreateAccount(nameText, selectedType, openingMinor, icon, selectedColor) { res ->
                            res.fold(
                                onSuccess = { showDialog = false },
                                onFailure = { errorText = it.localizedMessage ?: "Failed" },
                            )
                        }
                    } else {
                        onUpdateAccount(
                            current.copy(name = nameText, type = selectedType, openingBalanceMinor = openingMinor, iconName = icon),
                        ) { res ->
                            res.fold(
                                onSuccess = { showDialog = false },
                                onFailure = { errorText = it.localizedMessage ?: "Failed" },
                            )
                        }
                    }
                }) { Text("Save") }
            },
        )
    }
}
