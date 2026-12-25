package com.expensetracker.app.ui.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.expensetracker.app.R
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.domain.security.PinAttemptResult
import com.expensetracker.app.domain.security.PinHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AppLockOverlay(
    prefs: UserPreferences,
    title: String = "THB Finance Locked",
    subtitle: String = "Enter your PIN to continue",
    onVerifyAndRecordAttempt: suspend (candidatePin: String) -> PinAttemptResult,
    onUnlockSuccess: () -> Unit,
    onCancelIfDismissible: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()

    val expectedPinLength = prefs.pinLength.coerceIn(PinHasher.MIN_PIN_LENGTH, PinHasher.MAX_PIN_LENGTH)
    var enteredPin by remember { mutableStateOf("") }
    var isChecking by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var autoBiometricLaunched by remember { mutableStateOf(false) }

    var remainingLockoutMs by remember(prefs.pinLockoutUntilEpochMillis) {
        mutableLongStateOf(
            PinHasher.remainingLockoutMillis(
                lockoutUntilEpochMillis = prefs.pinLockoutUntilEpochMillis,
                nowEpochMillis = System.currentTimeMillis(),
            ),
        )
    }

    LaunchedEffect(prefs.pinLockoutUntilEpochMillis) {
        while (true) {
            val rem = PinHasher.remainingLockoutMillis(
                lockoutUntilEpochMillis = prefs.pinLockoutUntilEpochMillis,
                nowEpochMillis = System.currentTimeMillis(),
            )
            remainingLockoutMs = rem
            if (rem <= 0L) break
            delay(500L)
        }
    }

    val biometricReady = remember(prefs.biometricUnlockEnabled, activity) {
        prefs.biometricUnlockEnabled && activity != null && AppLockManager.canUseBiometrics(context)
    }

    val triggerBiometric: () -> Unit = {
        val hostActivity = activity
        if (hostActivity != null && biometricReady) {
            AppLockManager.showBiometricPrompt(
                activity = hostActivity,
                title = "Unlock THB Finance",
                subtitle = "Use fingerprint or face unlock, or tap Use PIN",
                onSuccess = {
                    feedbackMessage = null
                    onUnlockSuccess()
                },
                onFallbackToPin = { msg ->
                    if (!msg.isNullOrBlank()) feedbackMessage = msg
                },
            )
        }
    }

    LaunchedEffect(biometricReady) {
        if (biometricReady && !autoBiometricLaunched && remainingLockoutMs <= 0L) {
            autoBiometricLaunched = true
            delay(180L)
            triggerBiometric()
        }
    }

    // Intercept Back so locked financial content can never be bypassed
    BackHandler(enabled = true) {
        onCancelIfDismissible?.invoke()
    }

    fun submitPin(pinToCheck: String) {
        if (isChecking || remainingLockoutMs > 0L) return
        isChecking = true
        feedbackMessage = null
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                onVerifyAndRecordAttempt(pinToCheck)
            }
            isChecking = false
            when (result) {
                PinAttemptResult.Success -> {
                    enteredPin = ""
                    onUnlockSuccess()
                }
                is PinAttemptResult.LockedOut -> {
                    enteredPin = ""
                    remainingLockoutMs = result.lockoutRemainingMillis
                    val secs = ((result.lockoutRemainingMillis + 999L) / 1000L).coerceIn(1L, 30L)
                    feedbackMessage = "Too many attempts. Try again in ${secs}s."
                }
                is PinAttemptResult.WrongPin -> {
                    enteredPin = ""
                    if (result.lockoutRemainingMillis > 0L) {
                        remainingLockoutMs = result.lockoutRemainingMillis
                        val secs = ((result.lockoutRemainingMillis + 999L) / 1000L).coerceIn(1L, 30L)
                        feedbackMessage = "Too many wrong attempts. Locked for ${secs}s."
                    } else {
                        feedbackMessage = "Incorrect PIN (${result.attemptsRemainingBeforeLockout} attempt(s) left)"
                    }
                }
            }
        }
    }

    fun appendDigit(digit: Char) {
        if (isChecking || remainingLockoutMs > 0L) return
        if (enteredPin.length >= PinHasher.MAX_PIN_LENGTH) return
        feedbackMessage = null
        val updated = enteredPin + digit
        enteredPin = updated
        if (updated.length == expectedPinLength) {
            submitPin(updated)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 24.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lock),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(expectedPinLength) { idx ->
                        val filled = idx < enteredPin.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                when {
                    isChecking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Verifying PIN…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    remainingLockoutMs > 0L -> {
                        val secs = ((remainingLockoutMs + 999L) / 1000L).coerceIn(1L, 30L)
                        Text(
                            text = "Too many failed attempts. Wait ${secs}s before retrying.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    !feedbackMessage.isNullOrBlank() -> {
                        Text(
                            text = feedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> {
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val rows = listOf(
                    listOf('1', '2', '3'),
                    listOf('4', '5', '6'),
                    listOf('7', '8', '9'),
                )
                rows.forEach { rowDigits ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        rowDigits.forEach { digit ->
                            PinKeypadButton(
                                label = digit.toString(),
                                enabled = !isChecking && remainingLockoutMs <= 0L,
                                onClick = { appendDigit(digit) },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (biometricReady) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .clickable(enabled = !isChecking) { triggerBiometric() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_fingerprint),
                                contentDescription = "Unlock with biometrics",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.size(72.dp))
                    }

                    PinKeypadButton(
                        label = "0",
                        enabled = !isChecking && remainingLockoutMs <= 0L,
                        onClick = { appendDigit('0') },
                    )

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = !isChecking && enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "⌫",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (onCancelIfDismissible != null) {
                        OutlinedButton(
                            onClick = onCancelIfDismissible,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Cancel")
                        }
                    }
                    if (biometricReady) {
                        Button(
                            onClick = triggerBiometric,
                            enabled = !isChecking,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_fingerprint),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Biometrics")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinKeypadButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(
                if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            )
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
