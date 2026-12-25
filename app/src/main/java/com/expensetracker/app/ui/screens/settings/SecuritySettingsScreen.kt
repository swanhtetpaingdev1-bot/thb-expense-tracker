package com.expensetracker.app.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.preferences.AutoLockTimeout
import com.expensetracker.app.domain.security.PinHasher
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.security.AppLockManager
import kotlinx.coroutines.launch

private enum class PinDialogMode {
    SET_NEW,
    CHANGE,
    DISABLE,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSetNewPin: (newPin: String, onResult: (Result<Unit>) -> Unit) -> Unit,
    onChangePin: (currentPin: String, newPin: String, onResult: (Result<Unit>) -> Unit) -> Unit,
    onDisablePin: (currentPin: String, onResult: (Result<Unit>) -> Unit) -> Unit,
    onSetBiometricUnlock: (Boolean) -> Unit,
    onSetAutoLockTimeout: (AutoLockTimeout) -> Unit,
    onSetRequireLockForQuickAdd: (Boolean) -> Unit,
    onSetHideInAppSwitcher: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val prefs = uiState.preferences
    val lockActive = AppLockManager.isLockEffectivelyEnabled(prefs)
    val biometricAvailable = remember(context) { AppLockManager.canUseBiometrics(context) }
    val biometricStatus = remember(context) { AppLockManager.biometricStatusText(context) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pinDialogMode by remember { mutableStateOf<PinDialogMode?>(null) }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Security & Privacy", style = MaterialTheme.typography.titleLarge) },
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
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "pin_lock") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lock),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "App PIN & Biometric Lock",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Enable App PIN Lock", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = if (lockActive) {
                                        "Active (${prefs.pinLength}-digit salted PBKDF2 PIN · 5 misses triggers 30s cooldown)"
                                    } else {
                                        "Off by default. Require a 4–6 digit PIN to open THB Finance."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = lockActive,
                                onCheckedChange = { enable ->
                                    pinDialogMode = if (enable) PinDialogMode.SET_NEW else PinDialogMode.DISABLE
                                },
                            )
                        }

                        if (lockActive) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { pinDialogMode = PinDialogMode.CHANGE },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Change PIN")
                                }
                                OutlinedButton(
                                    onClick = { pinDialogMode = PinDialogMode.DISABLE },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Remove PIN")
                                }
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text("Biometric Unlock", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = biometricStatus,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = prefs.biometricUnlockEnabled && biometricAvailable,
                                    enabled = biometricAvailable,
                                    onCheckedChange = onSetBiometricUnlock,
                                )
                            }

                            HorizontalDivider()

                            Text("Auto-lock after leaving app", style = MaterialTheme.typography.labelLarge)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                AutoLockTimeout.entries.forEachIndexed { idx, timeout ->
                                    SegmentedButton(
                                        selected = prefs.autoLockTimeout == timeout,
                                        onClick = { onSetAutoLockTimeout(timeout) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, AutoLockTimeout.entries.size),
                                        label = { Text(timeout.label) },
                                    )
                                }
                            }

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text("Require lock for Quick Add widget", style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        text = "Off keeps 1-tap widget logging instant. Turn on for stricter privacy.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = prefs.requireLockForQuickAdd,
                                    onCheckedChange = onSetRequireLockForQuickAdd,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "screen_privacy") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Screen Privacy",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Hide in App Switcher", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "Blanks financial screens in Android Recents (FLAG_SECURE). Note: screenshots and screen recording are also blocked while enabled.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = prefs.hideInAppSwitcher,
                                onCheckedChange = onSetHideInAppSwitcher,
                            )
                        }
                    }
                }
            }

            item(key = "privacy_note") {
                Text(
                    text = "Your PIN is stored locally only as a salted PBKDF2-HMAC-SHA256 hash—never in plain text and never uploaded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    val activeDialog = pinDialogMode
    if (activeDialog != null) {
        PinSetupDialog(
            mode = activeDialog,
            onDismiss = { pinDialogMode = null },
            onSubmit = { currentPin, newPin, onDone ->
                when (activeDialog) {
                    PinDialogMode.SET_NEW -> onSetNewPin(newPin) { res ->
                        onDone(res)
                        if (res.isSuccess) {
                            pinDialogMode = null
                            showMessage("App PIN lock enabled")
                        }
                    }
                    PinDialogMode.CHANGE -> onChangePin(currentPin, newPin) { res ->
                        onDone(res)
                        if (res.isSuccess) {
                            pinDialogMode = null
                            showMessage("App PIN updated")
                        }
                    }
                    PinDialogMode.DISABLE -> onDisablePin(currentPin) { res ->
                        onDone(res)
                        if (res.isSuccess) {
                            pinDialogMode = null
                            showMessage("App PIN lock disabled")
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun PinSetupDialog(
    mode: PinDialogMode,
    onDismiss: () -> Unit,
    onSubmit: (currentPin: String, newPin: String, onDone: (Result<Unit>) -> Unit) -> Unit,
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    val title = when (mode) {
        PinDialogMode.SET_NEW -> "Set App PIN"
        PinDialogMode.CHANGE -> "Change App PIN"
        PinDialogMode.DISABLE -> "Disable App PIN"
    }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (mode == PinDialogMode.CHANGE || mode == PinDialogMode.DISABLE) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { raw ->
                            currentPin = raw.filter { it.isDigit() }.take(PinHasher.MAX_PIN_LENGTH)
                            errorMessage = null
                        },
                        label = { Text("Current PIN") },
                        singleLine = true,
                        enabled = !isWorking,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (mode == PinDialogMode.SET_NEW || mode == PinDialogMode.CHANGE) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { raw ->
                            newPin = raw.filter { it.isDigit() }.take(PinHasher.MAX_PIN_LENGTH)
                            errorMessage = null
                        },
                        label = { Text("New PIN (4–6 digits)") },
                        singleLine = true,
                        enabled = !isWorking,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { raw ->
                            confirmPin = raw.filter { it.isDigit() }.take(PinHasher.MAX_PIN_LENGTH)
                            errorMessage = null
                        },
                        label = { Text("Confirm New PIN") },
                        singleLine = true,
                        enabled = !isWorking,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (isWorking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Securing PIN…", style = MaterialTheme.typography.bodySmall)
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
                    when (mode) {
                        PinDialogMode.SET_NEW -> {
                            if (!PinHasher.isValidPinFormat(newPin)) {
                                errorMessage = "PIN must be 4 to 6 digits."
                                return@Button
                            }
                            if (newPin != confirmPin) {
                                errorMessage = "PIN entries do not match."
                                return@Button
                            }
                        }
                        PinDialogMode.CHANGE -> {
                            if (!PinHasher.isValidPinFormat(currentPin)) {
                                errorMessage = "Enter your current 4–6 digit PIN."
                                return@Button
                            }
                            if (!PinHasher.isValidPinFormat(newPin)) {
                                errorMessage = "New PIN must be 4 to 6 digits."
                                return@Button
                            }
                            if (newPin != confirmPin) {
                                errorMessage = "New PIN entries do not match."
                                return@Button
                            }
                        }
                        PinDialogMode.DISABLE -> {
                            if (!PinHasher.isValidPinFormat(currentPin)) {
                                errorMessage = "Enter your current 4–6 digit PIN."
                                return@Button
                            }
                        }
                    }
                    isWorking = true
                    errorMessage = null
                    onSubmit(currentPin, newPin) { res ->
                        isWorking = false
                        res.onFailure { err ->
                            errorMessage = err.message ?: "PIN verification failed"
                        }
                    }
                },
            ) {
                Text(
                    when (mode) {
                        PinDialogMode.SET_NEW -> "Enable PIN"
                        PinDialogMode.CHANGE -> "Update PIN"
                        PinDialogMode.DISABLE -> "Disable"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isWorking, onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
