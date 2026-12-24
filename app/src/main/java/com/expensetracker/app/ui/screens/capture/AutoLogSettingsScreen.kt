package com.expensetracker.app.ui.screens.capture

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.domain.capture.AutoLogDecision
import com.expensetracker.app.domain.capture.DuplicateDetector
import com.expensetracker.app.domain.capture.PaymentMessageParser
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch

private data class WatchableApp(
    val packageName: String,
    val label: String,
    val isInstalled: Boolean,
)

private val knownFinanceApps = listOf(
    "com.kasikorn.retail.mbanking.wap" to "K PLUS (KBank)",
    "com.scb.phone" to "SCB EASY",
    "ktbcs.netbank" to "Krungthai NEXT",
    "com.bbl.mobilebanking" to "Bangkok Bank",
    "com.krungsri.kma" to "KMA krungsri",
    "com.TMBTOUCH.PRODUCTION" to "ttb touch",
    "com.gsb.mymo" to "MyMo by GSB",
    "th.co.truemoney.wallet" to "TrueMoney Wallet",
    "com.google.android.apps.walletnfcrel" to "Google Wallet",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AutoLogSettingsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSetAutoLogEnabled: (Boolean) -> Unit,
    onToggleWatchedPackage: (String) -> Unit,
    onSetDuplicateWindowMinutes: (Int) -> Unit,
    onSaveRule: (
        existingId: Long,
        packageName: String?,
        merchantPattern: String,
        action: AutoLogAction,
        defaultCategoryId: Long?,
        defaultSubCategoryId: Long?,
        defaultAccountId: Long?,
        isEnabled: Boolean,
        onResult: (Result<AutoLogRuleEntity>) -> Unit,
    ) -> Unit,
    onToggleRuleEnabled: (AutoLogRuleEntity, Boolean) -> Unit,
    onDeleteRule: (Long) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val prefs = uiState.preferences

    var hasListenerAccess by remember {
        mutableStateOf(
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasListenerAccess = NotificationManagerCompat
                    .getEnabledListenerPackages(context)
                    .contains(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // List installed launcher apps (using AndroidManifest <queries> without QUERY_ALL_PACKAGES) + known Thai bank presets
    val watchableApps = remember(context, prefs.watchedPackages) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val installedByPkg = runCatching {
            pm.queryIntentActivities(mainIntent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString()?.trim().takeIf { !it.isNullOrBlank() } ?: pkg
                    pkg to label
                }
                .toMap()
        }.getOrDefault(emptyMap())

        val result = linkedMapOf<String, WatchableApp>()
        for ((pkg, presetLabel) in knownFinanceApps) {
            val installedLabel = installedByPkg[pkg]
            result[pkg] = WatchableApp(
                packageName = pkg,
                label = installedLabel ?: presetLabel,
                isInstalled = installedLabel != null,
            )
        }
        for (pkg in prefs.watchedPackages) {
            if (pkg !in result) {
                val installedLabel = installedByPkg[pkg]
                result[pkg] = WatchableApp(pkg, installedLabel ?: pkg, installedLabel != null)
            }
        }
        // Also surface other installed apps matching bank/wallet/pay keywords
        val financeHints = listOf("bank", "pay", "wallet", "money", "finance", "card", "credit", "kplus", "scb", "ktb", "bbl", "ttb", "kma", "grab", "line", "shopee")
        installedByPkg.forEach { (pkg, label) ->
            if (pkg !in result && financeHints.any { h -> pkg.lowercase().contains(h) || label.lowercase().contains(h) }) {
                result[pkg] = WatchableApp(pkg, label, true)
            }
        }
        result.values.sortedWith(compareByDescending<WatchableApp> { it.isInstalled }.thenBy { it.label.lowercase() })
    }

    var testInput by remember { mutableStateOf("เงินออก 185.00 บาท บัญชี xxx-1234 โอน/ชำระไปยัง 7-Eleven คงเหลือ 5,200.00 บาท") }
    var customPkgInput by remember { mutableStateOf("") }
    var showRuleDialog by remember { mutableStateOf(false) }

    val parsedPreview = remember(testInput, prefs.currencyCode) {
        PaymentMessageParser.parse(testInput, defaultCurrencyCode = prefs.currencyCode)
    }
    val rulePreview = remember(parsedPreview, testInput, uiState.autoLogRules) {
        parsedPreview?.let {
            DuplicateDetector.evaluateAutoLogRule(it, testInput, null, uiState.autoLogRules, null)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Notification Auto-Log", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Master Opt-In & Notification Access status
            item(key = "master_toggle") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Notification Auto-Log", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "100% on-device. Reads alerts only from watched payment apps below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = prefs.notificationAutoLogEnabled,
                                onCheckedChange = onSetAutoLogEnabled,
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hasListenerAccess) "Notification Access: Granted" else "Notification Access: Not Granted",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasListenerAccess) Color(0xFF16A34A) else Color(0xFFD97706),
                                )
                                Text(
                                    text = "Required by Android so the local listener can see bank alerts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                    }
                                },
                            ) { Text("Open Access") }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Android 13+ & HyperOS / MIUI Setup Tip",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "• Sideloaded APK greyed out? Open Android Settings → Apps → THB Finance → ⋮ (top right) → Allow restricted settings, then enable Notification Access.\n• Xiaomi / HyperOS: Enable Autostart and set Battery Saver to \"No restrictions\" so background listening isn't killed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Watched Payment Apps + Duplicate Window
            item(key = "watched_apps") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Watched Payment Apps (${prefs.watchedPackages.size})", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            watchableApps.forEach { app ->
                                val selected = app.packageName in prefs.watchedPackages
                                FilterChip(
                                    selected = selected,
                                    onClick = { onToggleWatchedPackage(app.packageName) },
                                    label = {
                                        Text(if (app.isInstalled) "${app.label} ✓" else app.label)
                                    },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = customPkgInput,
                                onValueChange = { customPkgInput = it },
                                label = { Text("Add custom package ID") },
                                placeholder = { Text("com.example.bank") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = {
                                    val clean = customPkgInput.trim()
                                    if (clean.contains(".")) {
                                        if (clean !in prefs.watchedPackages) onToggleWatchedPackage(clean)
                                        customPkgInput = ""
                                    }
                                },
                            ) { Text("Add") }
                        }

                        HorizontalDivider()
                        Text("Duplicate Detection Window", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(5, 10, 30, 60).forEach { mins ->
                                FilterChip(
                                    selected = prefs.duplicateWindowMinutes == mins,
                                    onClick = { onSetDuplicateWindowMinutes(mins) },
                                    label = { Text("±$mins min") },
                                )
                            }
                        }
                    }
                }
            }

            // 3. Auto-Log Rules
            item(key = "rules_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-Log & Skip Rules (${uiState.autoLogRules.size})", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { showRuleDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Rule")
                    }
                }
            }

            if (uiState.autoLogRules.isEmpty()) {
                item(key = "rules_empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Text(
                            text = "Without rules, all alerts go safely to your Capture Review Queue. Add an Auto-Log rule (e.g., pattern \"7-Eleven\" or \"*\") to log confident alerts automatically, or a \"Don't auto-log\" rule to ignore noisy alerts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            } else {
                items(items = uiState.autoLogRules, key = { it.id }) { rule ->
                    val catName = rule.defaultCategoryId?.let { uiState.categoriesById[it]?.name }
                    val accName = rule.defaultAccountId?.let { uiState.accountsById[it]?.name }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${rule.action.label}: \"${rule.merchantPattern}\"",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = listOfNotNull(
                                        rule.packageName ?: "Any watched app",
                                        catName,
                                        accName,
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { onToggleRuleEnabled(rule, it) },
                            )
                            IconButton(onClick = { onDeleteRule(rule.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete rule", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 4. Live Test Parser
            item(key = "test_parser") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Live Test Parser", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Paste a sample bank notification to preview extraction & rule matching without saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = testInput,
                            onValueChange = { testInput = it },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (parsedPreview == null) {
                                    Text("No payment amount detected.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                } else {
                                    Text(
                                        text = "${parsedPreview.detectedType.label} · ${MoneyFormatter.format(parsedPreview.amountMinor, uiState.formatConfig, forceVisible = true)} (${parsedPreview.currencyCode})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Merchant: ${parsedPreview.merchantName ?: "—"} · Confidence: ${parsedPreview.confidence.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    val decisionLabel = when (val d = rulePreview) {
                                        is AutoLogDecision.Skip -> "Decision: SKIP (\"${d.rule.merchantPattern}\")"
                                        is AutoLogDecision.AutoLogNow -> "Decision: AUTO-LOG immediately (\"${d.rule.merchantPattern}\")"
                                        is AutoLogDecision.QueueForReview -> "Decision: Queue for review (${d.reason})"
                                        null -> ""
                                    }
                                    Text(
                                        text = decisionLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRuleDialog) {
        AutoLogRuleEditorDialog(
            uiState = uiState,
            onDismiss = { showRuleDialog = false },
            onSave = { pkg, pattern, action, catId, accId ->
                onSaveRule(0L, pkg, pattern, action, catId, null, accId, true) { res ->
                    res.fold(
                        onSuccess = {
                            showRuleDialog = false
                            scope.launch { snackbarHostState.showSnackbar("Saved rule for \"${it.merchantPattern}\"") }
                        },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.message ?: "Invalid rule") }
                        },
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoLogRuleEditorDialog(
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onSave: (String?, String, AutoLogAction, Long?, Long?) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var packageName by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(AutoLogAction.AUTO_LOG) }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parentCategories = remember(uiState.categories) {
        uiState.categories.filter { !it.isArchived && it.parentCategoryId == null }
    }
    val activeAccounts = remember(uiState.accountsWithBalances) {
        uiState.accountsWithBalances.map { it.account }.filter { !it.isArchived }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Auto-Log Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it; errorMsg = null },
                    label = { Text("Merchant Keyword (or * for all)") },
                    placeholder = { Text("e.g., 7-Eleven, Grab, OTP") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("App Package (blank = any watched app)") },
                    placeholder = { Text("com.kasikorn.retail.mbanking.wap") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Action", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AutoLogAction.entries.forEach { a ->
                        FilterChip(
                            selected = action == a,
                            onClick = { action = a },
                            label = { Text(a.label) },
                        )
                    }
                }
                if (action != AutoLogAction.SKIP) {
                    Text("Default Category (optional)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        parentCategories.take(8).forEach { cat ->
                            FilterChip(
                                selected = selectedCategoryId == cat.id,
                                onClick = { selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id },
                                label = { Text(cat.name) },
                            )
                        }
                    }
                    Text("Default Account (optional)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = selectedAccountId == acc.id,
                                onClick = { selectedAccountId = if (selectedAccountId == acc.id) null else acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    if (pattern.trim().isEmpty()) {
                        errorMsg = "Enter a merchant keyword or *"
                    } else {
                        onSave(
                            packageName.trim().ifBlank { null },
                            pattern.trim(),
                            action,
                            if (action == AutoLogAction.SKIP) null else selectedCategoryId,
                            if (action == AutoLogAction.SKIP) null else selectedAccountId,
                        )
                    }
                },
            ) { Text("Save Rule") }
        },
    )
}
