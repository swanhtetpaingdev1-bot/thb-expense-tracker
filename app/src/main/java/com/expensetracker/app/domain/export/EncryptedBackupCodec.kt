package com.expensetracker.app.domain.export

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = EncryptedBackupCodec.FORMAT_V1,
    val kdf: String = EncryptedBackupCodec.KDF_ALGORITHM,
    val cipher: String = EncryptedBackupCodec.CIPHER_ALGORITHM,
    val iterations: Int = EncryptedBackupCodec.DEFAULT_ITERATIONS,
    val saltB64: String,
    val ivB64: String,
    val cipherB64: String,
)

class InvalidBackupPasswordException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

class CorruptedBackupEnvelopeException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

/**
 * Portable password-based AES-256-GCM + PBKDF2-HMAC-SHA256 backup codec.
 *
 * - Uses JDK `java.util.Base64` for deterministic JVM/Android parity with no newline wrapping.
 * - Never trims passwords so whitespace characters are preserved verbatim.
 * - Uses `kotlinx.serialization.json` DOM inspection for envelope detection (never substring matching).
 */
object EncryptedBackupCodec {
    const val FORMAT_V1 = "thb_tracker_encrypted_v1"
    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val CIPHER_ALGORITHM = "AES/GCM/NoPadding"

    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val KEY_BITS = 256
    const val GCM_TAG_BITS = 128
    const val GCM_TAG_BYTES = GCM_TAG_BITS / 8

    const val MIN_ITERATIONS = 10_000
    const val MAX_ITERATIONS = 1_000_000
    const val DEFAULT_ITERATIONS = 150_000

    private val secureRandom = SecureRandom()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Detects whether [rawText] is a valid JSON object whose top-level `"format"` string
     * equals [FORMAT_V1]. Never uses substring matching.
     */
    fun isEncryptedEnvelope(rawText: String): Boolean {
        val stripped = rawText.removePrefix("\uFEFF").trim()
        if (!stripped.startsWith("{")) return false
        return runCatching {
            val element = json.parseToJsonElement(stripped)
            if (element !is JsonObject) return false
            val formatPrim = element["format"]?.jsonPrimitive
            formatPrim != null && formatPrim.isString && formatPrim.content == FORMAT_V1
        }.getOrDefault(false)
    }

    fun encrypt(
        plainJson: String,
        password: String,
        iterations: Int = DEFAULT_ITERATIONS,
    ): String {
        require(password.isNotEmpty()) { "Password cannot be empty" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "Iterations must be between $MIN_ITERATIONS and $MAX_ITERATIONS"
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val passwordChars = password.toCharArray()
        var keyBytes: ByteArray? = null

        return try {
            keyBytes = deriveKey(passwordChars, salt, iterations)
            val cipher = Cipher.getInstance(CIPHER_ALGORITHM)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            val cipherBytes = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

            val encoder = Base64.getEncoder()
            val envelope = EncryptedBackupEnvelope(
                format = FORMAT_V1,
                kdf = KDF_ALGORITHM,
                cipher = CIPHER_ALGORITHM,
                iterations = iterations,
                saltB64 = encoder.encodeToString(salt),
                ivB64 = encoder.encodeToString(iv),
                cipherB64 = encoder.encodeToString(cipherBytes),
            )
            json.encodeToString(envelope)
        } finally {
            passwordChars.fill('\u0000')
            keyBytes?.fill(0)
        }
    }

    fun decrypt(
        envelopeJson: String,
        password: String,
    ): String {
        if (password.isEmpty()) {
            throw InvalidBackupPasswordException("Please enter your backup password.")
        }

        val stripped = envelopeJson.removePrefix("\uFEFF").trim()
        val envelope = try {
            json.decodeFromString<EncryptedBackupEnvelope>(stripped)
        } catch (e: Exception) {
            throw CorruptedBackupEnvelopeException("Corrupted or unreadable encrypted backup file.", e)
        }

        if (envelope.format != FORMAT_V1) {
            throw CorruptedBackupEnvelopeException("Unsupported encrypted backup format: ${envelope.format}")
        }
        if (envelope.kdf != KDF_ALGORITHM) {
            throw CorruptedBackupEnvelopeException("Unsupported KDF algorithm: ${envelope.kdf}")
        }
        if (envelope.cipher != CIPHER_ALGORITHM) {
            throw CorruptedBackupEnvelopeException("Unsupported cipher algorithm: ${envelope.cipher}")
        }
        if (envelope.iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw CorruptedBackupEnvelopeException("Invalid PBKDF2 iteration count: ${envelope.iterations}")
        }

        val decoder = Base64.getDecoder()
        val salt = try {
            decoder.decode(envelope.saltB64)
        } catch (e: Exception) {
            throw CorruptedBackupEnvelopeException("Corrupted salt encoding in encrypted backup.", e)
        }
        val iv = try {
            decoder.decode(envelope.ivB64)
        } catch (e: Exception) {
            throw CorruptedBackupEnvelopeException("Corrupted IV encoding in encrypted backup.", e)
        }
        val cipherBytes = try {
            decoder.decode(envelope.cipherB64)
        } catch (e: Exception) {
            throw CorruptedBackupEnvelopeException("Corrupted ciphertext encoding in encrypted backup.", e)
        }

        if (salt.size != SALT_BYTES) {
            throw CorruptedBackupEnvelopeException("Invalid salt length (${salt.size} bytes).")
        }
        if (iv.size != IV_BYTES) {
            throw CorruptedBackupEnvelopeException("Invalid IV length (${iv.size} bytes).")
        }
        if (cipherBytes.size <= GCM_TAG_BYTES) {
            throw CorruptedBackupEnvelopeException("Encrypted payload is truncated or corrupted.")
        }

        val passwordChars = password.toCharArray()
        var keyBytes: ByteArray? = null

        return try {
            keyBytes = deriveKey(passwordChars, salt, envelope.iterations)
            val cipher = Cipher.getInstance(CIPHER_ALGORITHM)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            val plainBytes = try {
                cipher.doFinal(cipherBytes)
            } catch (e: AEADBadTagException) {
                throw InvalidBackupPasswordException("Incorrect password or modified backup file.", e)
            } catch (e: Exception) {
                throw CorruptedBackupEnvelopeException("Failed to decrypt backup file.", e)
            }

            try {
                val utf8Decoder = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                utf8Decoder.decode(ByteBuffer.wrap(plainBytes)).toString()
            } catch (e: Exception) {
                throw CorruptedBackupEnvelopeException("Decrypted backup is not valid UTF-8 JSON.", e)
            }
        } finally {
            passwordChars.fill('\u0000')
            keyBytes?.fill(0)
        }
    }

    private fun deriveKey(passwordChars: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passwordChars, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
