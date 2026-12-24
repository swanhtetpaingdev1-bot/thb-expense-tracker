package com.expensetracker.app.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.expensetracker.app.R
import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.data.local.preferences.TextSizeScale
import com.expensetracker.app.data.local.preferences.ThemePalette
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.BackupRestoreStats
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvPreview
import com.expensetracker.app.domain.export.PdfReportExporter
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.theme.paletteColorScheme
import kotlinx.coroutines.launch
import java.util.Locale

private val currencyPresets = listOf(
    "THB" to "฿",
    "USD" to "$",
    "EUR" to "€",
    "JPY" to "¥",
    "GBP" to "£",
    "SGD" to "S$",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: AppUiState,
    onOpenManageCategories: () -> Unit,
    onOpenManageAccounts: () -> Unit,
    onOpenManagePayees: () -> Unit,
    onOpenFxRates: () -> Unit,
    onOpenCapture: () -> Unit,
    onOpenAutoLogSettings: () -> Unit,
    onSetHomeLayoutMode: (HomeLayoutMode) -> Unit,
    onSetCarryOverBalance: (Boolean) -> Unit,
    onSetCurrency: (String, String) -> Unit,
    onSetDecimalMode: (DecimalMode) -> Unit,
    onSetTextSizeScale: (TextSizeScale) -> Unit,
    onSetThemePalette: (ThemePalette) -> Unit,
    onSetUseDynamicColor: (Boolean) -> Unit,
    onSetShowTransactionTime: (Boolean) -> Unit,
    onUpdateDailyReminder: (Boolean, Int, Int) -> Unit,
    onExportBackupJson: (Uri, (Result<Unit>) -> Unit) -> Unit,
    onRestoreBackupJson: (Uri, (Result<BackupRestoreStats>) -> Unit) -> Unit,
    onExportCsv: (Uri, (Result<Int>) -> Unit) -> Unit,
    onShareCsv: ((Result<Intent>) -> Unit) -> Unit,
    onLoadCsvPreview: (Uri, (Result<CsvPreview>) -> Unit) -> Unit,
    onImportMappedCsv: (CsvPreview, CsvColumnMapping, Boolean, (Result<Int>) -> Unit) -> Unit,
    onExportPdfReport: (Uri, (Result<Int>) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = uiState.preferences
    val darkTheme = isSystemInDarkTheme()

    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var csvPreview by remember { mutableStateOf<CsvPreview?>(null) }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onUpdateDailyReminder(true, prefs.dailyReminderHour, prefs.dailyReminderMinute)
            showMessage("Daily reminder enabled for ${formatTime(prefs.dailyReminderHour, prefs.dailyReminderMinute)}")
        } else {
            onUpdateDailyReminder(false, prefs.dailyReminderHour, prefs.dailyReminderMinute)
            showMessage("Notification permission denied. Reminder remains off.")
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            onExportBackupJson(uri) { result ->
                result.onSuccess { showMessage("Full JSON backup saved") }
                    .onFailure { showMessage(it.message ?: "Backup failed") }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            onExportCsv(uri) { result ->
                result.onSuccess { count -> showMessage("Exported $count transactions to CSV") }
                    .onFailure { showMessage(it.message ?: "CSV export failed") }
            }
        }
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) {
            onExportPdfReport(uri) { result ->
                result.onSuccess { count -> showMessage("Exported A4 PDF report ($count transactions)") }
                    .onFailure { showMessage(it.message ?: "PDF export failed") }
            }
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onLoadCsvPreview(uri) { result ->
                result.onSuccess { preview -> csvPreview = preview }
                    .onFailure { showMessage(it.message ?: "Failed to read CSV file") }
            }
        }
    }

    val parentCategoriesCount = uiState.categories.count { it.parentCategoryId == null && !it.isArchived }
    val subCategoriesCount = uiState.categories.count { it.parentCategoryId != null && !it.isArchived }
    val pinnedNames = uiState.categories
        .filter { it.isPinnedToWidget && !it.isArchived && it.parentCategoryId == null }
        .sortedBy { it.sortOrder }
        .take(4)
        .map { it.name }
    val activeAccountsCount = uiState.accountsWithBalances.count { !it.account.isArchived }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Management section
            item(key = "management") {
                SettingsSectionCard(title = "Management & Capture") {
                    SettingsActionRow(
                        iconRes = R.drawable.ic_capture,
                        title = "Capture Queue & Receipt OCR",
                        subtitle = "${uiState.pendingCaptures.size} pending review · Paste alerts, scan receipts & Local Ask",
                        onClick = onOpenCapture,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SettingsActionRow(
                        iconRes = R.drawable.ic_paste,
                        title = "Capture Rules & Parser",
                        subtitle = "${uiState.autoLogRules.size} merchant rule(s) · Duplicate window ±${prefs.duplicateWindowMinutes}m · Test parser",
                        onClick = onOpenAutoLogSettings,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SettingsActionRow(
                        iconRes = R.drawable.ic_tag,
                        title = "Manage Categories",
                        subtitle = "$parentCategoriesCount main, $subCategoriesCount sub · Widget: ${pinnedNames.joinToString(", ").ifBlank { "None" }}",
                        onClick = onOpenManageCategories,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SettingsActionRow(
                        iconRes = R.drawable.ic_wallet,
                        title = "Manage Accounts",
                        subtitle = "$activeAccountsCount active accounts · Set opening balances",
                        onClick = onOpenManageAccounts,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SettingsActionRow(
                        iconRes = R.drawable.ic_store,
                        title = "Manage Payees & Stores",
                        subtitle = "${uiState.payeeSummaries.size} store(s) · Rename, merge duplicates & price history",
                        onClick = onOpenManagePayees,
                    )
                }
            }

            // Home layout section
            item(key = "home_layout") {
                SettingsSectionCard(title = "Home Dashboard") {
                    Text("Summary Layout", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        HomeLayoutMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.homeLayoutMode == mode,
                                onClick = { onSetHomeLayoutMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, HomeLayoutMode.entries.size),
                                label = { Text(mode.label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SettingsSwitchRow(
                        title = "Carry over balance",
                        subtitle = "Include opening balances and prior period net savings on Home",
                        checked = prefs.carryOverBalance,
                        onCheckedChange = onSetCarryOverBalance,
                    )
                }
            }

            // Appearance section
            item(key = "appearance") {
                SettingsSectionCard(title = "Appearance & Currency") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCurrencyDialog = true }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Primary Currency", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${prefs.currencyCode} (${prefs.currencySymbol})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { showCurrencyDialog = true }) {
                            Text("Change")
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SettingsActionRow(
                        iconRes = R.drawable.ic_fx,
                        title = "Secondary Currency & FX Rates",
                        subtitle = "Secondary: ${prefs.secondaryCurrencyCode ?: "Off"} · ${uiState.fxRates.size} cached rate(s)",
                        onClick = onOpenFxRates,
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text("Decimal Places", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        DecimalMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.decimalMode == mode,
                                onClick = { onSetDecimalMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, DecimalMode.entries.size),
                                label = { Text(mode.label) },
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Text("Text Size", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        TextSizeScale.entries.forEachIndexed { idx, scale ->
                            SegmentedButton(
                                selected = prefs.textSizeScale == scale,
                                onClick = { onSetTextSizeScale(scale) },
                                shape = SegmentedButtonDefaults.itemShape(idx, TextSizeScale.entries.size),
                                label = { Text(scale.label) },
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Text("Color Theme", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemePalette.entries.forEach { palette ->
                            val swatch = paletteColorScheme(palette, darkTheme).primary
                            FilterChip(
                                selected = prefs.themePalette == palette && !prefs.useDynamicColor,
                                onClick = {
                                    onSetUseDynamicColor(false)
                                    onSetThemePalette(palette)
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(swatch),
                                    )
                                },
                                label = { Text(palette.label) },
                            )
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(Modifier.height(8.dp))
                        SettingsSwitchRow(
                            title = "Use system dynamic colors",
                            subtitle = "Match Android wallpaper palette (Material You)",
                            checked = prefs.useDynamicColor,
                            onCheckedChange = onSetUseDynamicColor,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    SettingsSwitchRow(
                        title = "Show transaction times",
                        subtitle = "Display logged HH:mm times alongside dates",
                        checked = prefs.showTransactionTime,
                        onCheckedChange = onSetShowTransactionTime,
                    )
                }
            }

            // Daily Reminder section
            item(key = "reminder") {
                SettingsSectionCard(title = "Daily Reminder") {
                    SettingsSwitchRow(
                        title = "Gentle daily nudge",
                        subtitle = "Only notifies if nothing was logged or marked \"Nothing spent today\"",
                        checked = prefs.dailyReminderEnabled,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                onUpdateDailyReminder(false, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                            } else {
                                val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                if (needsPermission) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onUpdateDailyReminder(true, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                                    showMessage("Reminder scheduled for ${formatTime(prefs.dailyReminderHour, prefs.dailyReminderMinute)}")
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_notification),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Reminder time: ${formatTime(prefs.dailyReminderHour, prefs.dailyReminderMinute)}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        TextButton(onClick = { showTimePicker = true }) {
                            Text("Set Time")
                        }
                    }
                }
            }

            // Backup & Data Portability section
            item(key = "backup") {
                SettingsSectionCard(title = "Backup & Data Portability") {
                    Text(
                        text = "${uiState.allTransactions.size} total transactions stored locally on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { exportJsonLauncher.launch(BackupRepository.defaultJsonFileName()) },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_backup),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Backup JSON")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                        ) {
                            Text("Restore JSON")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = { exportCsvLauncher.launch(BackupRepository.defaultCsvFileName()) },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_save_file),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Export CSV")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onShareCsv { result ->
                                    result.onSuccess { intent -> context.startActivity(intent) }
                                        .onFailure { showMessage(it.message ?: "Failed to share CSV") }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Share CSV")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                exportPdfLauncher.launch(PdfReportExporter.defaultPdfFileName())
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pdf),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Export PDF")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                importCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                            },
                        ) {
                            Text("Import CSV")
                        }
                    }
                }
            }

            item(key = "about") {
                Text(
                    text = "Local-first finance tracker · Zero cloud sync (optional daily FX rate fetch)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (showCurrencyDialog) {
        CurrencyPickerDialog(
            currentCode = prefs.currencyCode,
            currentSymbol = prefs.currencySymbol,
            onDismiss = { showCurrencyDialog = false },
            onSave = { code, symbol ->
                onSetCurrency(code, symbol)
                showCurrencyDialog = false
                showMessage("Currency updated to $code ($symbol)")
            },
        )
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = prefs.dailyReminderHour,
            initialMinute = prefs.dailyReminderMinute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Daily Reminder Time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateDailyReminder(prefs.dailyReminderEnabled, timeState.hour, timeState.minute)
                        showTimePicker = false
                        showMessage("Reminder time set to ${formatTime(timeState.hour, timeState.minute)}")
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    val restoreUri = pendingRestoreUri
    if (restoreUri != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore Full Backup?") },
            text = {
                Text(
                    "Restoring this JSON backup will replace all current local accounts, categories, tags, transactions, and streaks. This cannot be undone.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreUri = null
                        onRestoreBackupJson(restoreUri) { result ->
                            result.onSuccess { stats ->
                                showMessage(
                                    "Restored ${stats.transactionsRestored} transactions, ${stats.categoriesRestored} categories, ${stats.accountsRestored} accounts",
                                )
                            }.onFailure { err ->
                                showMessage(err.message ?: "Backup restore failed")
                            }
                        }
                    },
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) { Text("Cancel") }
            },
        )
    }

    val preview = csvPreview
    if (preview != null) {
        CsvImportSheet(
            preview = preview,
            existingTransactions = uiState.allTransactions,
            primaryCurrencyCode = prefs.currencyCode,
            onDismiss = { csvPreview = null },
            onImport = { mapping, skipDuplicates, onResult ->
                onImportMappedCsv(preview, mapping, skipDuplicates) { result ->
                    result.onSuccess { count ->
                        showMessage("Imported $count transactions from CSV")
                    }
                    onResult(result)
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingsActionRow(
    iconRes: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CurrencyPickerDialog(
    currentCode: String,
    currentSymbol: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var codeText by remember { mutableStateOf(currentCode) }
    var symbolText by remember { mutableStateOf(currentSymbol) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Primary Currency") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    currencyPresets.forEach { (code, symbol) ->
                        FilterChip(
                            selected = codeText.equals(code, ignoreCase = true) && symbolText == symbol,
                            onClick = {
                                codeText = code
                                symbolText = symbol
                            },
                            label = { Text("$symbol $code") },
                        )
                    }
                }
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { codeText = it.take(5).uppercase(Locale.US) },
                    label = { Text("Currency Code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = symbolText,
                    onValueChange = { symbolText = it.take(4) },
                    label = { Text("Currency Symbol") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanCode = codeText.trim().uppercase(Locale.US).ifBlank { "THB" }
                    val cleanSymbol = symbolText.trim().ifBlank { "฿" }
                    onSave(cleanCode, cleanSymbol)
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun formatTime(hour: Int, minute: Int): String =
    String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
