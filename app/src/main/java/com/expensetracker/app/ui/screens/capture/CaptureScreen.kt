package com.expensetracker.app.ui.screens.capture

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import com.expensetracker.app.data.repository.CaptureIngestResult
import com.expensetracker.app.domain.capture.LocalAskAnswer
import com.expensetracker.app.domain.capture.ReceiptOcrResult
import com.expensetracker.app.domain.capture.ReceiptStorageHelper
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.LocalAskCard
import com.expensetracker.app.ui.components.ReceiptFullImageDialog
import com.expensetracker.app.ui.components.ReceiptThumbnail
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaptureScreen(
    uiState: AppUiState,
    initialStatusBanner: String? = null,
    onBack: () -> Unit,
    onOpenAutoLogSettings: () -> Unit,
    onAskLocalFinance: (String) -> LocalAskAnswer,
    onIngestPastedText: (String, CaptureSource, (CaptureIngestResult) -> Unit) -> Unit,
    onImportAndScanReceipt: (Uri, File?, CaptureSource, Boolean, (Result<Pair<String, ReceiptOcrResult?>>) -> Unit) -> Unit,
    onApproveCapture: (PendingCaptureEntity, (Result<Long>) -> Unit) -> Unit,
    onEditCapture: (PendingCaptureEntity) -> Unit,
    onMergeDuplicate: (PendingCaptureEntity, (Result<Unit>) -> Unit) -> Unit,
    onIgnoreCapture: (PendingCaptureEntity) -> Unit,
    onNeverAutoLogMerchant: (PendingCaptureEntity, (Result<AutoLogRuleEntity>) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var pasteInput by remember { mutableStateOf("") }
    var isScanningReceipt by remember { mutableStateOf(false) }
    var pendingCameraTarget by remember { mutableStateOf<Pair<File, Uri>?>(null) }
    var previewReceiptPath by remember { mutableStateOf<String?>(null) }

    val showMsg: (String) -> Unit = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val target = pendingCameraTarget
        pendingCameraTarget = null
        if (success && target != null) {
            isScanningReceipt = true
            onImportAndScanReceipt(target.second, target.first, CaptureSource.RECEIPT, true) { res ->
                isScanningReceipt = false
                res.fold(
                    onSuccess = { (_, ocr) ->
                        val msg = if (ocr?.totalMinor != null) {
                            "Scanned receipt (${MoneyFormatter.format(ocr.totalMinor, uiState.formatConfig, forceVisible = true)}) — added to review queue"
                        } else {
                            "Receipt saved to review queue — tap Edit to enter amount/items"
                        }
                        showMsg(msg)
                    },
                    onFailure = { showMsg(it.message ?: "Failed to process receipt photo") },
                )
            }
        } else {
            target?.first?.let { runCatching { it.delete() } }
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            isScanningReceipt = true
            onImportAndScanReceipt(uri, null, CaptureSource.RECEIPT, true) { res ->
                isScanningReceipt = false
                res.fold(
                    onSuccess = { (_, ocr) ->
                        val msg = if (ocr?.totalMinor != null) {
                            "Scanned receipt (${MoneyFormatter.format(ocr.totalMinor, uiState.formatConfig, forceVisible = true)}) — added to review queue"
                        } else {
                            "Receipt saved to review queue — tap Edit to review"
                        }
                        showMsg(msg)
                    },
                    onFailure = { showMsg(it.message ?: "Failed to read selected image") },
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (uiState.pendingCaptures.isNotEmpty()) {
                            "Capture (${uiState.pendingCaptures.size})"
                        } else {
                            "Capture & Scan"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenAutoLogSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Capture Rules & Parser")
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
            if (!initialStatusBanner.isNullOrBlank()) {
                item(key = "share_banner") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = initialStatusBanner,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            // 1. Offline Local Ask
            item(key = "local_ask") {
                LocalAskCard(onAsk = onAskLocalFinance)
            }

            // 2. Manual Paste & Receipt Scanner Card
            item(key = "capture_tools") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Paste Alert or Scan Receipt", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onOpenAutoLogSettings) {
                                Text("Rules (${uiState.autoLogRules.size})")
                            }
                        }

                        OutlinedTextField(
                            value = pasteInput,
                            onValueChange = { pasteInput = it },
                            label = { Text("Paste Thai / English bank SMS or PromptPay alert") },
                            placeholder = { Text("e.g., เงินออก 185.00 บาท โอน/ชำระไปยัง 7-Eleven") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Button(
                            onClick = {
                                val text = pasteInput.trim()
                                if (text.isEmpty()) {
                                    showMsg("Paste a bank alert or payment message first")
                                } else {
                                    onIngestPastedText(text, CaptureSource.PASTE) { res ->
                                        when (res) {
                                            CaptureIngestResult.IgnoredUnparseable -> showMsg("Could not detect an amount in pasted text")
                                            CaptureIngestResult.IgnoredDuplicateNotification -> showMsg("Already captured recently")
                                            is CaptureIngestResult.SkippedByRule -> showMsg("Skipped by \"Don't auto-log\" rule (${res.pattern})")
                                            is CaptureIngestResult.AutoLogged -> {
                                                pasteInput = ""
                                                showMsg("Auto-logged transaction")
                                            }
                                            is CaptureIngestResult.Queued -> {
                                                pasteInput = ""
                                                showMsg(
                                                    if (res.isPossibleDuplicate) "Added to queue (possible duplicate flagged)"
                                                    else "Parsed & added to review queue",
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(painterResource(R.drawable.ic_paste), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Parse & Add to Review Queue")
                        }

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
                                    takePictureLauncher.launch(target.second)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Receipt Photo", maxLines = 1)
                            }
                            OutlinedButton(
                                enabled = !isScanningReceipt,
                                onClick = {
                                    com.expensetracker.app.ui.security.AppLockManager.suppressNextAutoLock()
                                    pickImageLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(painterResource(R.drawable.ic_gallery), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Image", maxLines = 1)
                            }
                        }

                        if (isScanningReceipt) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Compressing photo & running on-device ML Kit OCR…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            Text(
                                text = "Tip: Share any bank alert text or receipt photo directly to THB Finance from another app. Non-Latin/Thai OCR line items can be edited inline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 3. Review Queue
            item(key = "queue_header") {
                Text(
                    text = "Review Queue (${uiState.pendingCaptures.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (uiState.pendingCaptures.isEmpty()) {
                item(key = "queue_empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_capture),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text("Review queue is clear", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Queued bank notifications, shared alerts, and scanned receipts appear here for one-tap approval.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(items = uiState.pendingCaptures, key = { it.id }) { capture ->
                    PendingCaptureCard(
                        capture = capture,
                        uiState = uiState,
                        onPreviewReceipt = { previewReceiptPath = it },
                        onApprove = {
                            onApproveCapture(capture) { res ->
                                res.fold(
                                    onSuccess = { showMsg("Approved and saved transaction") },
                                    onFailure = { err -> showMsg(err.message ?: "Tap Edit to complete this entry") },
                                )
                            }
                        },
                        onEdit = { onEditCapture(capture) },
                        onMergeDuplicate = {
                            onMergeDuplicate(capture) { res ->
                                res.fold(
                                    onSuccess = { showMsg("Merged into existing transaction") },
                                    onFailure = { showMsg(it.message ?: "Merge failed") },
                                )
                            }
                        },
                        onSkip = {
                            onIgnoreCapture(capture)
                            showMsg("Skipped pending item")
                        },
                        onNeverAutoLog = {
                            onNeverAutoLogMerchant(capture) { res ->
                                res.fold(
                                    onSuccess = { rule -> showMsg("Added \"Don't auto-log\" rule for ${rule.merchantPattern}") },
                                    onFailure = { showMsg(it.message ?: "Could not create skip rule") },
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    val previewPath = previewReceiptPath
    if (previewPath != null) {
        ReceiptFullImageDialog(
            relativePath = previewPath,
            onDismiss = { previewReceiptPath = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingCaptureCard(
    capture: PendingCaptureEntity,
    uiState: AppUiState,
    onPreviewReceipt: (String) -> Unit,
    onApprove: () -> Unit,
    onEdit: () -> Unit,
    onMergeDuplicate: () -> Unit,
    onSkip: () -> Unit,
    onNeverAutoLog: () -> Unit,
) {
    val categoryName = capture.suggestedCategoryId?.let { uiState.categoriesById[it]?.name } ?: "Uncategorized"
    val accountName = capture.suggestedAccountId?.let { uiState.accountsById[it]?.name } ?: "Default Account"
    val timeText = PeriodWindowCalculator.formatTransactionTimestamp(
        timestampMillis = capture.timestampMillis,
        hasTime = true,
        showTimePreference = true,
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "${capture.source.label} · ${capture.detectedType.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                Text(
                    text = if (capture.amountMinor > 0L) {
                        MoneyFormatter.format(capture.amountMinor, uiState.formatConfig, forceVisible = true)
                    } else {
                        "Needs amount"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (capture.amountMinor > 0L) MaterialTheme.colorScheme.onSurface else semantic.warning,
                )
            }

            Text(
                text = capture.merchantName?.takeIf { it.isNotBlank() } ?: "Unknown merchant",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "$categoryName · $accountName · $timeText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (capture.rawText.isNotBlank()) {
                Text(
                    text = capture.rawText.replace("\n", " "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!capture.receiptImagePath.isNullOrBlank()) {
                ReceiptThumbnail(
                    relativePath = capture.receiptImagePath,
                    height = 110.dp,
                    onClick = { onPreviewReceipt(capture.receiptImagePath) },
                )
            }

            if (capture.duplicateOfTransactionId != null) {
                val dupSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = dupSemantic.warningContainer,
                ) {
                    Text(
                        text = "Possible duplicate of existing transaction #${capture.duplicateOfTransactionId}. You can merge instead of logging twice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = dupSemantic.onWarningContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (capture.amountMinor > 0L) {
                    Button(onClick = onApprove) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Approve")
                    }
                }
                OutlinedButton(onClick = onEdit) {
                    Text("Edit & Save")
                }
                if (capture.duplicateOfTransactionId != null) {
                    AssistChip(
                        onClick = onMergeDuplicate,
                        label = { Text("Merge Duplicate") },
                    )
                }
                AssistChip(
                    onClick = onSkip,
                    label = { Text("Skip") },
                )
                if (!capture.merchantName.isNullOrBlank()) {
                    AssistChip(
                        onClick = onNeverAutoLog,
                        label = { Text("Don't Auto-Log") },
                    )
                }
            }
        }
    }
}
