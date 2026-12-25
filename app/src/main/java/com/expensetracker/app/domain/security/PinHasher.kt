package com.expensetracker.app.domain.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PinHashRecord(
    val hashB64: String,
    val saltB64: String,
    val pinLength: Int,
)

sealed interface PinAttemptResult {
    data object Success : PinAttemptResult
    data class WrongPin(
        val failedAttempts: Int,
        val attemptsRemainingBeforeLockout: Int,
        val lockoutUntilEpochMillis: Long,
        val lockoutRemainingMillis: Long,
    ) : PinAttemptResult
    data class LockedOut(
        val lockoutRemainingMillis: Long,
    ) : PinAttemptResult
}

/**
 * Pure-Kotlin/JDK salted PBKDF2-HMAC-SHA256 PIN hasher and retry-cooldown policy.
 *
 * - Never stores raw PIN digits.
 * - Uses `java.util.Base64` and constant-time `MessageDigest.isEqual`.
 * - Caps remaining lockout duration to `<= LOCKOUT_DURATION_MS` (30s) so wall-clock jumps
 *   can never trap the user in an extended cooldown.
 */
object PinHasher {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 6
    const val SALT_BYTES = 16
    const val KEY_BITS = 256
    const val PBKDF2_ITERATIONS = 120_000
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 30_000L

    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private val secureRandom = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    /**
     * Fails safely if `appLockEnabled` is true without a valid stored hash and salt,
     * preventing permanent lockout from corrupted/cleared preferences.
     */
    fun isLockActive(
        appLockEnabled: Boolean,
        pinHashB64: String?,
        pinSaltB64: String?,
    ): Boolean = appLockEnabled && !pinHashB64.isNullOrBlank() && !pinSaltB64.isNullOrBlank()

    fun hashPin(pin: String, iterations: Int = PBKDF2_ITERATIONS): PinHashRecord {
        require(isValidPinFormat(pin)) { "PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits" }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val chars = pin.toCharArray()
        var derived: ByteArray? = null
        return try {
            derived = derive(chars, salt, iterations)
            val encoder = Base64.getEncoder()
            PinHashRecord(
                hashB64 = encoder.encodeToString(derived),
                saltB64 = encoder.encodeToString(salt),
                pinLength = pin.length,
            )
        } finally {
            chars.fill('\u0000')
            derived?.fill(0)
        }
    }

    fun verifyPin(
        candidatePin: String,
        storedHashB64: String?,
        storedSaltB64: String?,
        iterations: Int = PBKDF2_ITERATIONS,
    ): Boolean {
        if (!isValidPinFormat(candidatePin)) return false
        if (storedHashB64.isNullOrBlank() || storedSaltB64.isNullOrBlank()) return false

        val decoder = Base64.getDecoder()
        val expectedHash = runCatching { decoder.decode(storedHashB64) }.getOrNull() ?: return false
        val salt = runCatching { decoder.decode(storedSaltB64) }.getOrNull() ?: return false
        if (salt.size != SALT_BYTES || expectedHash.isEmpty()) return false

        val chars = candidatePin.toCharArray()
        var candidateHash: ByteArray? = null
        return try {
            candidateHash = derive(chars, salt, iterations)
            MessageDigest.isEqual(candidateHash, expectedHash)
        } finally {
            chars.fill('\u0000')
            candidateHash?.fill(0)
        }
    }

    /**
     * Returns remaining lockout duration in milliseconds, strictly capped at [LOCKOUT_DURATION_MS]
     * so backwards wall-clock changes can never stretch the 30-second cooldown.
     */
    fun remainingLockoutMillis(
        lockoutUntilEpochMillis: Long,
        nowEpochMillis: Long,
    ): Long {
        if (lockoutUntilEpochMillis <= nowEpochMillis) return 0L
        return (lockoutUntilEpochMillis - nowEpochMillis).coerceAtMost(LOCKOUT_DURATION_MS)
    }

    fun evaluateAttempt(
        candidatePin: String,
        storedHashB64: String?,
        storedSaltB64: String?,
        currentFailedAttempts: Int,
        lockoutUntilEpochMillis: Long,
        nowEpochMillis: Long,
        iterations: Int = PBKDF2_ITERATIONS,
    ): PinAttemptResult {
        val activeLockout = remainingLockoutMillis(lockoutUntilEpochMillis, nowEpochMillis)
        if (activeLockout > 0L) {
            return PinAttemptResult.LockedOut(lockoutRemainingMillis = activeLockout)
        }

        if (verifyPin(candidatePin, storedHashB64, storedSaltB64, iterations)) {
            return PinAttemptResult.Success
        }

        val nextFails = currentFailedAttempts.coerceAtLeast(0) + 1
        return if (nextFails >= MAX_FAILED_ATTEMPTS) {
            PinAttemptResult.WrongPin(
                failedAttempts = 0,
                attemptsRemainingBeforeLockout = 0,
                lockoutUntilEpochMillis = nowEpochMillis + LOCKOUT_DURATION_MS,
                lockoutRemainingMillis = LOCKOUT_DURATION_MS,
            )
        } else {
            PinAttemptResult.WrongPin(
                failedAttempts = nextFails,
                attemptsRemainingBeforeLockout = MAX_FAILED_ATTEMPTS - nextFails,
                lockoutUntilEpochMillis = 0L,
                lockoutRemainingMillis = 0L,
            )
        }
    }

    private fun derive(chars: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
