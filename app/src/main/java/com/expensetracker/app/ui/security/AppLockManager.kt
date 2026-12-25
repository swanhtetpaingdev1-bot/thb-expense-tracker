package com.expensetracker.app.ui.security

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.expensetracker.app.data.local.preferences.AutoLockTimeout
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.domain.security.PinHasher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-scoped controller for PIN / Biometric App Lock, auto-lock timeouts,
 * one-shot external-intent suppression, and `FLAG_SECURE` window synchronization.
 */
object AppLockManager {
    private const val SUPPRESSION_MAX_AGE_MS = 10L * 60_000L
    private const val ALLOWED_AUTHENTICATORS =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

    private val _isMainLocked = MutableStateFlow(false)
    val isMainLocked: StateFlow<Boolean> = _isMainLocked.asStateFlow()

    @Volatile
    private var hasInitializedProcess = false

    @Volatile
    private var backgroundedAtElapsedMs: Long? = null

    @Volatile
    private var lastUnlockedAtElapsedMs: Long? = null

    @Volatile
    private var suppressNextAutoLockAtElapsedMs: Long? = null

    fun isLockEffectivelyEnabled(prefs: UserPreferences): Boolean =
        PinHasher.isLockActive(
            appLockEnabled = prefs.appLockEnabled,
            pinHashB64 = prefs.pinHashB64,
            pinSaltB64 = prefs.pinSaltB64,
        )

    /**
     * Reconciles cold-start lock state safely whenever preferences load or change.
     * Fails open if `appLockEnabled` is true without valid hash/salt so the user is never trapped.
     */
    fun syncWithPreferences(prefs: UserPreferences) {
        if (!isLockEffectivelyEnabled(prefs)) {
            _isMainLocked.value = false
            backgroundedAtElapsedMs = null
            return
        }
        if (!hasInitializedProcess) {
            hasInitializedProcess = true
            _isMainLocked.value = true
        }
    }

    /**
     * Marks the current session unlocked (called on successful PIN/biometric auth and
     * immediately when enabling PIN lock in Settings so the user isn't locked out mid-flow).
     */
    fun markUnlockedForCurrentSession() {
        hasInitializedProcess = true
        backgroundedAtElapsedMs = null
        lastUnlockedAtElapsedMs = SystemClock.elapsedRealtime()
        _isMainLocked.value = false
    }

    /**
     * One-shot suppression flag called immediately before launching external system pickers
     * (SAF file pickers, camera, gallery, runtime permissions, or Share sheets) so returning
     * to the app does not re-lock mid-workflow. Reset immediately once consumed in [onMainActivityStarted].
     */
    fun suppressNextAutoLock() {
        suppressNextAutoLockAtElapsedMs = SystemClock.elapsedRealtime()
    }

    fun onMainActivityStopped(
        isChangingConfigurations: Boolean,
        prefs: UserPreferences,
    ) {
        if (isChangingConfigurations) return
        if (!isLockEffectivelyEnabled(prefs)) return
        val now = SystemClock.elapsedRealtime()
        backgroundedAtElapsedMs = now
        if (prefs.autoLockTimeout == AutoLockTimeout.IMMEDIATELY && suppressNextAutoLockAtElapsedMs == null) {
            _isMainLocked.value = true
        }
    }

    fun onMainActivityStarted(prefs: UserPreferences) {
        if (!isLockEffectivelyEnabled(prefs)) {
            _isMainLocked.value = false
            backgroundedAtElapsedMs = null
            suppressNextAutoLockAtElapsedMs = null
            return
        }

        val now = SystemClock.elapsedRealtime()
        val suppressedAt = suppressNextAutoLockAtElapsedMs
        if (suppressedAt != null) {
            // Reset immediately once consumed.
            suppressNextAutoLockAtElapsedMs = null
            val age = now - suppressedAt
            if (age in 0L..SUPPRESSION_MAX_AGE_MS) {
                backgroundedAtElapsedMs = null
                return
            }
        }

        if (!hasInitializedProcess) {
            hasInitializedProcess = true
            _isMainLocked.value = true
            return
        }

        val bgAt = backgroundedAtElapsedMs
        backgroundedAtElapsedMs = null
        if (bgAt != null) {
            val elapsed = (now - bgAt).coerceAtLeast(0L)
            if (elapsed >= prefs.autoLockTimeout.timeoutMillis) {
                _isMainLocked.value = true
            }
        }
    }

    /**
     * Determines whether `QuickAddActivity` should require unlock upon opening.
     */
    fun shouldLockQuickAdd(prefs: UserPreferences): Boolean {
        if (!prefs.requireLockForQuickAdd) return false
        if (!isLockEffectivelyEnabled(prefs)) return false
        val timeout = prefs.autoLockTimeout.timeoutMillis
        val unlockedAt = lastUnlockedAtElapsedMs ?: return true
        if (timeout == 0L) return true
        val elapsed = (SystemClock.elapsedRealtime() - unlockedAt).coerceAtLeast(0L)
        return elapsed >= timeout
    }

    fun syncSecureWindowFlag(
        activity: Activity,
        hideInAppSwitcher: Boolean,
        isCurrentlyLocked: Boolean,
    ) {
        if (hideInAppSwitcher || isCurrentlyLocked) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun canUseBiometrics(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun biometricStatusText(context: Context): String = when (
        BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS)
    ) {
        BiometricManager.BIOMETRIC_SUCCESS -> "Available on this device (fingerprint or face unlock)"
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "No fingerprint or face unlock enrolled in Android Settings"
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No biometric sensor detected on this device"
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Biometric sensor temporarily unavailable"
        else -> "Biometric authentication unavailable on this device"
    }

    fun showBiometricPrompt(
        activity: FragmentActivity,
        title: String = "Unlock THB Finance",
        subtitle: String = "Verify with biometrics or use your PIN",
        onSuccess: () -> Unit,
        onFallbackToPin: (String?) -> Unit,
    ) {
        if (!canUseBiometrics(activity)) {
            onFallbackToPin("Biometric unlock is unavailable. Enter your PIN.")
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        -> onFallbackToPin(null)
                        else -> onFallbackToPin(errString.toString().ifBlank { "Use your PIN to unlock." })
                    }
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
            .setNegativeButtonText("Use PIN")
            .build()
        runCatching {
            prompt.authenticate(promptInfo)
        }.onFailure {
            onFallbackToPin("Use your PIN to unlock.")
        }
    }
}
