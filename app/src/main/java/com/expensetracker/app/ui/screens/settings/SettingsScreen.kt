package com.expensetracker.app.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.expensetracker.app.R
import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.data.local.preferences.TextSizeScale
import com.expensetracker.app.data.local.preferences.ThemePalette
import com.expensetracker.app.data.repository.BackupFileInspection
import com.expensetracker.app.data.repository.BackupFileKind
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.BackupRestoreStats
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvImportSource
import com.expensetracker.app.data.repository.CsvPreview
import com.expensetracker.app.domain.export.AiSummaryOptions
import com.expensetracker.app.domain.export.PdfReportExporter
import com.expensetracker.app.domain.reminder.DailyReminderScheduler
import com.expensetracker.app.domain.reminder.NotificationHelper
import com.expensetracker.app.domain.reminder.NotificationPostResult
import com.expensetracker.app.domain.theme.ThemeMode
import com.expensetracker.app.domain.theme.ThemeScheduleResolver
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.AiSummarySheet
import com.expensetracker.app.ui.security.AppLockManager
import com.expensetracker.app.ui.theme.paletteColorScheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.util.Locale

private val currencyPresets = listOf(
    "THB" to "฿",
    "USD" to "$",
    "EUR" to "€",
    "JPY" to "¥",
    "GBP" to "£",
    "SGD" to "S$",
)

private enum class PendingNotificationAction {
    ENABLE_DAILY_REMINDER,
    SEND_TEST_NOTIFICATION,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: AppUiState,
    resolvedIsDark: Boolean,
    resolvedNightScheduleActive: Boolean,
    onOpenSecuritySettings: () -> Unit,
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
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAmoledDarkEnabled: (Boolean) -> Unit,
    onSetNightScheduleEnabled: (Boolean) -> Unit,
    onSetNightScheduleWindow: (Int, Int) -> Unit,
    onSetThemePalette: (ThemePalette) -> Unit,
    onSetUseDynamicColor: (Boolean) -> Unit,
    onSetShowTransactionTime: (Boolean) -> Unit,
    onUpdateDailyReminder: (Boolean, Int, Int) -> Unit,
    onExportBackupJson: (Uri, (Result<Unit>) -> Unit) -> Unit,
    onExportEncryptedBackupJson: (Uri, String, (Result<Unit>) -> Unit) -> Unit,
    onInspectBackupUri: (Uri, (Result<BackupFileInspection>) -> Unit) -> Unit,
    onRestorePlainBackupJsonText: (String, (Result<BackupRestoreStats>) -> Unit) -> Unit,
    onRestoreEncryptedBackupJsonText: (String, String, (Result<BackupRestoreStats>) -> Unit) -> Unit,
    onBuildAiSummary: (AiSummaryOptions) -> String,
    onExportCsv: (Uri, (Result<Int>) -> Unit) -> Unit,
    onShareCsv: ((Result<Intent>) -> Unit) -> Unit,
    onLoadCsvImportSource: (Uri, (Result<CsvImportSource>) -> Unit) -> Unit,
    onImportMappedCsv: (CsvPreview, CsvColumnMapping, Boolean, (Result<Int>) -> Unit) -> Unit,
    onExportPdfReport: (Uri, (Result<Int>) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = uiState.preferences

    var showCurrencyDialog by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showNightStartPicker by remember { mutableStateOf(false) }
    var showNightEndPicker by remember { mutableStateOf(false) }
    var showAiSummarySheet by remember { mutableStateOf(false) }
    var pendingEncryptedExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreInspection by remember { mutableStateOf<BackupFileInspection?>(null) }
    var csvImportSource by remember { mutableStateOf<CsvImportSource?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<PendingNotificationAction?>(null) }
    var notificationHealth by remember { mutableStateOf(NotificationHelper.getHealthStatus(context)) }
    var canScheduleExactAlarms by remember { mutableStateOf(DailyReminderScheduler.canScheduleExactAlarms(context)) }
    var nowForReminderLabel by remember { mutableStateOf(ZonedDateTime.now()) }

    DisposableEffect(lifecycleOwner, prefs.dailyReminderEnabled, prefs.dailyReminderHour, prefs.dailyReminderMinute) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationHealth = NotificationHelper.getHealthStatus(context)
                val exactNow = DailyReminderScheduler.canScheduleExactAlarms(context)
                if (exactNow && !canScheduleExactAlarms && prefs.dailyReminderEnabled) {
                    DailyReminderScheduler.scheduleNext(context, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                }
                canScheduleExactAlarms = exactNow
                nowForReminderLabel = ZonedDateTime.now()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(prefs.dailyReminderEnabled, prefs.dailyReminderHour, prefs.dailyReminderMinute) {
        nowForReminderLabel = ZonedDateTime.now()
        while (prefs.dailyReminderEnabled) {
            delay(30_000L)
            nowForReminderLabel = ZonedDateTime.now()
        }
    }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val sendTestAndReport: () -> Unit = {
        notificationHealth = NotificationHelper.getHealthStatus(context)
        when (val result = NotificationHelper.sendTestNotification(context)) {
            NotificationPostResult.Posted ->
                showMessage("Test notification sent — check your notification shade.")
            NotificationPostResult.PermissionDenied ->
                showMessage("Blocked: notification permission denied. Open Notification Settings to allow.")
            NotificationPostResult.NotificationsDisabled ->
                showMessage("Blocked: notifications are disabled for Money Flow in system settings.")
            is NotificationPostResult.ChannelBlocked ->
                showMessage("Blocked: '${result.channelName}' notifications are muted in system settings.")
            is NotificationPostResult.Failed ->
                showMessage("Failed to post notification: ${result.reason}")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationHealth = NotificationHelper.getHealthStatus(context)
        val action = pendingNotificationAction
        pendingNotificationAction = null
        when (action) {
            PendingNotificationAction.SEND_TEST_NOTIFICATION -> {
                if (granted) {
                    sendTestAndReport()
                } else {
                    showMessage("Blocked: notification permission denied. Open Notification Settings to allow.")
                }
            }
            PendingNotificationAction.ENABLE_DAILY_REMINDER, null -> {
                if (granted) {
                    onUpdateDailyReminder(true, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                    if (!notificationHealth.isReady) {
                        showMessage("Reminder saved, but ${notificationHealth.summaryMessage()}")
                    } else {
                        showMessage("Daily reminder enabled for ${formatTime(prefs.dailyReminderHour, prefs.dailyReminderMinute)}")
                    }
                } else {
                    onUpdateDailyReminder(false, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                    showMessage("Notification permission denied. Tap Open Notification Settings to allow.")
                }
            }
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

    val exportEncryptedJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            pendingEncryptedExportUri = uri
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onInspectBackupUri(uri) { result ->
                result.onSuccess { inspection ->
                    pendingRestoreInspection = inspection
                }.onFailure { err ->
                    showMessage(err.message ?: "Unrecognized backup file")
                }
            }
        }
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
            onLoadCsvImportSource(uri) { result ->
                result.onSuccess { source -> csvImportSource = source }
                    .onFailure { showMessage(it.message ?: "Failed to read CSV / YNAB file") }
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
    val lockActive = AppLockManager.isLockEffectivelyEnabled(prefs)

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
            // Security & Privacy section
            item(key = "security") {
                SettingsSectionCard(title = "Security & Privacy") {
                    SettingsActionRow(
                        iconRes = R.drawable.ic_lock,
                        title = "App Lock & Screen Privacy",
                        subtitle = buildString {
                            append(if (lockActive) "PIN active" else "PIN off")
                            if (lockActive && prefs.biometricUnlockEnabled) append(" · Biometrics on")
                            if (prefs.hideInAppSwitcher) append(" · App Switcher hidden")
                        },
                        onClick = onOpenSecuritySettings,
                    )
                }
            }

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
                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = prefs.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                                label = { Text(mode.label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    SettingsSwitchRow(
                        title = "AMOLED True Black",
                        subtitle = "Pure #000000 background & subtle dark cards whenever dark mode is active",
                        checked = prefs.amoledDarkEnabled,
                        onCheckedChange = onSetAmoledDarkEnabled,
                    )

                    Spacer(Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = "Auto Night Mode schedule",
                        subtitle = buildString {
                            append("Automatically switch to dark")
                            if (prefs.amoledDarkEnabled) append(" (AMOLED)")
                            append(" from ${ThemeScheduleResolver.formatMinuteOfDay(prefs.nightStartMinuteOfDay)} to ${ThemeScheduleResolver.formatMinuteOfDay(prefs.nightEndMinuteOfDay)}")
                            if (resolvedNightScheduleActive) append(" · Active now")
                        },
                        checked = prefs.nightScheduleEnabled,
                        onCheckedChange = onSetNightScheduleEnabled,
                    )

                    if (prefs.nightScheduleEnabled) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = { showNightStartPicker = true },
                            ) {
                                Text("Start: ${ThemeScheduleResolver.formatMinuteOfDay(prefs.nightStartMinuteOfDay)}")
                            }
                            OutlinedButton(
                                modifier = Modifier.weight(1f),
                                onClick = { showNightEndPicker = true },
                            ) {
                                Text("End: ${ThemeScheduleResolver.formatMinuteOfDay(prefs.nightEndMinuteOfDay)}")
                            }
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
                            val swatch = paletteColorScheme(palette, resolvedIsDark, prefs.amoledDarkEnabled).primary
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

            // Reminders & Notifications section
            item(key = "reminder") {
                SettingsSectionCard(title = "Reminders & Notifications") {
                    SettingsSwitchRow(
                        title = "Daily reminder",
                        subtitle = "Always reminds you at your chosen time, even if you already logged today",
                        checked = prefs.dailyReminderEnabled,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                onUpdateDailyReminder(false, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                            } else {
                                val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !NotificationHelper.hasNotificationPermission(context)
                                if (needsPermission) {
                                    pendingNotificationAction = PendingNotificationAction.ENABLE_DAILY_REMINDER
                                    AppLockManager.suppressNextAutoLock()
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val now = ZonedDateTime.now()
                                    nowForReminderLabel = now
                                    onUpdateDailyReminder(true, prefs.dailyReminderHour, prefs.dailyReminderMinute)
                                    notificationHealth = NotificationHelper.getHealthStatus(context)
                                    canScheduleExactAlarms = DailyReminderScheduler.canScheduleExactAlarms(context)
                                    if (!notificationHealth.isReady) {
                                        showMessage("Reminder saved, but ${notificationHealth.summaryMessage()}")
                                    } else {
                                        val nextLabel = DailyReminderScheduler.formatNextReminderLabel(
                                            now,
                                            prefs.dailyReminderHour,
                                            prefs.dailyReminderMinute,
                                        )
                                        showMessage("Daily reminder on · $nextLabel")
                                    }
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_notification),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Reminder time: ${formatTime(prefs.dailyReminderHour, prefs.dailyReminderMinute)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = if (prefs.dailyReminderEnabled) {
                                        DailyReminderScheduler.formatNextReminderLabel(
                                            nowForReminderLabel,
                                            prefs.dailyReminderHour,
                                            prefs.dailyReminderMinute,
                                        )
                                    } else {
                                        "Reminder is off"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (prefs.dailyReminderEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                        TextButton(onClick = { showTimePicker = true }) {
                            Text("Set Time")
                        }
                    }

                    if (prefs.dailyReminderEnabled && !canScheduleExactAlarms) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Exact alarms are off — Android may delay reminders slightly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        AppLockManager.suppressNextAutoLock()
                                        DailyReminderScheduler.openExactAlarmSettings(context)
                                    },
                                ) {
                                    Text("Allow")
                                }
                            }
                        }
                    }

                    if (!notificationHealth.isReady) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = notificationHealth.summaryMessage(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                TextButton(
                                    onClick = {
                                        AppLockManager.suppressNextAutoLock()
                                        NotificationHelper.openAppNotificationSettings(context)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = "Open Notification Settings",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !NotificationHelper.hasNotificationPermission(context)
                                if (needsPermission) {
                                    pendingNotificationAction = PendingNotificationAction.SEND_TEST_NOTIFICATION
                                    AppLockManager.suppressNextAutoLock()
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    sendTestAndReport()
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_notification),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Send test notification")
                        }
                        TextButton(
                            onClick = {
                                AppLockManager.suppressNextAutoLock()
                                NotificationHelper.openAppNotificationSettings(context)
                            },
                        ) {
                            Text("System")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tip for Xiaomi / HyperOS: if scheduled reminders are delayed, allow Alarms & reminders and set Battery saver to No restrictions in App Info.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            AppLockManager.suppressNextAutoLock()
                            exportEncryptedJsonLauncher.launch(BackupRepository.defaultEncryptedJsonFileName())
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lock),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Encrypted Backup (.enc.json)")
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                AppLockManager.suppressNextAutoLock()
                                exportJsonLauncher.launch(BackupRepository.defaultJsonFileName())
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_backup),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Plain JSON")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                AppLockManager.suppressNextAutoLock()
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                        ) {
                            Text("Restore Backup")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showAiSummarySheet = true },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkles),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Copy AI Summary (Offline)")
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                AppLockManager.suppressNextAutoLock()
                                exportCsvLauncher.launch(BackupRepository.defaultCsvFileName())
                            },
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
                                    result.onSuccess { intent ->
                                        AppLockManager.suppressNextAutoLock()
                                        context.startActivity(intent)
                                    }.onFailure { showMessage(it.message ?: "Failed to share CSV") }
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
                                AppLockManager.suppressNextAutoLock()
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
                                AppLockManager.suppressNextAutoLock()
                                importCsvLauncher.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "text/csv",
                                        "text/comma-separated-values",
                                        "text/plain",
                                        "*/*",
                                    ),
                                )
                            },
                        ) {
                            Text("Import CSV / YNAB .zip")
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
                        val now = ZonedDateTime.now()
                        nowForReminderLabel = now
                        onUpdateDailyReminder(prefs.dailyReminderEnabled, timeState.hour, timeState.minute)
                        showTimePicker = false
                        val msg = if (prefs.dailyReminderEnabled) {
                            "Reminder updated · ${DailyReminderScheduler.formatNextReminderLabel(now, timeState.hour, timeState.minute)}"
                        } else {
                            "Reminder time set to ${formatTime(timeState.hour, timeState.minute)}"
                        }
                        showMessage(msg)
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

    if (showNightStartPicker) {
        val timeState = rememberTimePickerState(
            initialHour = ThemeScheduleResolver.hourOf(prefs.nightStartMinuteOfDay),
            initialMinute = ThemeScheduleResolver.minutePartOf(prefs.nightStartMinuteOfDay),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showNightStartPicker = false },
            title = { Text("Night Mode Start Time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                Button(
                    onClick = {
                        val startMin = ThemeScheduleResolver.minuteOfDay(timeState.hour, timeState.minute)
                        onSetNightScheduleWindow(startMin, prefs.nightEndMinuteOfDay)
                        showNightStartPicker = false
                        showMessage("Night Mode starts at ${ThemeScheduleResolver.formatMinuteOfDay(startMin)}")
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNightStartPicker = false }) { Text("Cancel") }
            },
        )
    }

    if (showNightEndPicker) {
        val timeState = rememberTimePickerState(
            initialHour = ThemeScheduleResolver.hourOf(prefs.nightEndMinuteOfDay),
            initialMinute = ThemeScheduleResolver.minutePartOf(prefs.nightEndMinuteOfDay),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showNightEndPicker = false },
            title = { Text("Night Mode End Time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                Button(
                    onClick = {
                        val endMin = ThemeScheduleResolver.minuteOfDay(timeState.hour, timeState.minute)
                        onSetNightScheduleWindow(prefs.nightStartMinuteOfDay, endMin)
                        showNightEndPicker = false
                        showMessage("Night Mode ends at ${ThemeScheduleResolver.formatMinuteOfDay(endMin)}")
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNightEndPicker = false }) { Text("Cancel") }
            },
        )
    }

    val encExportUri = pendingEncryptedExportUri
    if (encExportUri != null) {
        EncryptedBackupExportPasswordDialog(
            onDismiss = { pendingEncryptedExportUri = null },
            onConfirmPassword = { password, onDone ->
                onExportEncryptedBackupJson(encExportUri, password) { result ->
                    onDone(result)
                    result.onSuccess {
                        pendingEncryptedExportUri = null
                        showMessage("Encrypted backup (.enc.json) saved")
                    }
                }
            },
        )
    }

    val restoreInspection = pendingRestoreInspection
    if (restoreInspection != null) {
        when (restoreInspection.kind) {
            BackupFileKind.PLAIN_JSON -> {
                AlertDialog(
                    onDismissRequest = { pendingRestoreInspection = null },
                    title = { Text("Restore Full Backup?") },
                    text = {
                        Text(
                            "Restoring this JSON backup will replace all current local accounts, categories, tags, transactions, and streaks. This cannot be undone.",
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val raw = restoreInspection.rawText
                                pendingRestoreInspection = null
                                onRestorePlainBackupJsonText(raw) { result ->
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
                        TextButton(onClick = { pendingRestoreInspection = null }) { Text("Cancel") }
                    },
                )
            }

            BackupFileKind.ENCRYPTED_V1 -> {
                EncryptedBackupRestorePasswordDialog(
                    onDismiss = { pendingRestoreInspection = null },
                    onDecryptAndRestore = { password, onDone ->
                        onRestoreEncryptedBackupJsonText(restoreInspection.rawText, password) { result ->
                            onDone(result)
                            result.onSuccess { stats ->
                                pendingRestoreInspection = null
                                showMessage(
                                    "Decrypted & restored ${stats.transactionsRestored} transactions, ${stats.categoriesRestored} categories, ${stats.accountsRestored} accounts",
                                )
                            }
                        }
                    },
                )
            }
        }
    }

    if (showAiSummarySheet) {
        AiSummarySheet(
            onBuildSummary = onBuildAiSummary,
            onDismiss = { showAiSummarySheet = false },
            onCopied = { msg -> showMessage(msg) },
        )
    }

    val activeImportSource = csvImportSource
    if (activeImportSource != null) {
        CsvImportSheet(
            importSource = activeImportSource,
            existingTransactions = uiState.allTransactions,
            primaryCurrencyCode = prefs.currencyCode,
            onDismiss = { csvImportSource = null },
            onImport = { preview, mapping, skipDuplicates, onResult ->
                onImportMappedCsv(preview, mapping, skipDuplicates) { result ->
                    result.onSuccess { count ->
                        showMessage("Imported $count transactions")
                    }
                    onResult(result)
                }
            },
        )
    }
}

@Composable
private fun EncryptedBackupExportPasswordDialog(
    onDismiss: () -> Unit,
    onConfirmPassword: (password: String, onDone: (Result<Unit>) -> Unit) -> Unit,
) {
    // Note: Passwords are never trimmed so whitespace characters are preserved verbatim.
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Encrypt Backup (.enc.json)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Protected with PBKDF2-HMAC-SHA256 + AES-256-GCM so it can be restored on any device. Keep this password safe — forgotten passwords cannot be recovered (there is no reset server).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = null
                    },
                    label = { Text("Backup password (min 6 chars)") },
                    singleLine = true,
                    enabled = !isWorking,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        errorMessage = null
                    },
                    label = { Text("Confirm password") },
                    singleLine = true,
                    enabled = !isWorking,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Show password", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = showPassword, enabled = !isWorking, onCheckedChange = { showPassword = it })
                }
                if (isWorking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Encrypting backup…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isWorking,
                onClick = {
                    if (password.length < 6) {
                        errorMessage = "Please choose a password with at least 6 characters."
                        return@Button
                    }
                    if (password != confirmPassword) {
                        errorMessage = "Passwords do not match."
                        return@Button
                    }
                    isWorking = true
                    errorMessage = null
                    onConfirmPassword(password) { res ->
                        isWorking = false
                        res.onFailure { err ->
                            errorMessage = err.message ?: "Encrypted backup failed"
                        }
                    }
                },
            ) {
                Text(if (isWorking) "Encrypting…" else "Encrypt & Save")
            }
        },
        dismissButton = {
            TextButton(enabled = !isWorking, onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EncryptedBackupRestorePasswordDialog(
    onDismiss: () -> Unit,
    onDecryptAndRestore: (password: String, onDone: (Result<BackupRestoreStats>) -> Unit) -> Unit,
) {
    // Note: Password is never trimmed so leading/trailing spaces match encryption verbatim.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Decrypt & Restore Backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Encrypted backup detected (.enc.json). Your current data will only be replaced after the password and backup integrity verify cleanly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = null
                    },
                    label = { Text("Backup password") },
                    singleLine = true,
                    enabled = !isWorking,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Show password", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = showPassword, enabled = !isWorking, onCheckedChange = { showPassword = it })
                }
                if (isWorking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Decrypting & verifying backup…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isWorking && password.isNotEmpty(),
                onClick = {
                    isWorking = true
                    errorMessage = null
                    onDecryptAndRestore(password) { res ->
                        isWorking = false
                        res.onFailure { err ->
                            errorMessage = err.message ?: "Incorrect password or corrupted backup"
                        }
                    }
                },
            ) {
                Text(if (isWorking) "Decrypting…" else "Decrypt & Restore")
            }
        },
        dismissButton = {
            TextButton(enabled = !isWorking, onClick = onDismiss) { Text("Cancel") }
        },
    )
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
