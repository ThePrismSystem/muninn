package io.github.theprismsystem.muninn.attestation

import android.security.keystore.KeyProperties

/** Where the device keeps an attested key. */
enum class SecurityLevel { SOFTWARE, TRUSTED_ENVIRONMENT, STRONGBOX, UNKNOWN }

/** Maps a `KeyProperties.SECURITY_LEVEL_*` value from `KeyInfo`. */
fun securityLevelOf(keyStoreLevel: Int): SecurityLevel =
    when (keyStoreLevel) {
        KeyProperties.SECURITY_LEVEL_SOFTWARE -> SecurityLevel.SOFTWARE
        KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> SecurityLevel.TRUSTED_ENVIRONMENT
        KeyProperties.SECURITY_LEVEL_STRONGBOX -> SecurityLevel.STRONGBOX
        else -> SecurityLevel.UNKNOWN
    }

sealed interface AttestationResult {
    /** The certificate chain, leaf first, as DER. */
    data class Success(
        val chain: List<ByteArray>,
        val securityLevel: SecurityLevel,
    ) : AttestationResult

    data class Failure(
        val reason: String,
    ) : AttestationResult
}

/**
 * Creates a hardware-backed key and returns its attestation chain. A null challenge
 * creates a plain key with no attestation, which shows whether the keystore works at all.
 * With [strongBox], the key lives in the device's separate security chip.
 */
interface KeyAttester {
    fun attest(
        challenge: ByteArray?,
        includeDeviceProperties: Boolean,
        strongBox: Boolean = false,
    ): AttestationResult
}

private const val MAX_CAUSES = 8

/**
 * Names each exception in the cause chain with its message. The keystore's real reason,
 * often with its internal error code, sits in a cause under a generic top-level message.
 */
fun describeFailure(error: Throwable): String =
    generateSequence(error) { it.cause }
        .take(MAX_CAUSES)
        .joinToString(" <- ") { cause ->
            val name = cause.javaClass.simpleName
            cause.message?.let { "$name: $it" } ?: name
        }
