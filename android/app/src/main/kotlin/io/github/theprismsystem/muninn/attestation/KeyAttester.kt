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

/** Creates a hardware-backed key and returns its attestation chain. */
interface KeyAttester {
    fun attest(
        challenge: ByteArray,
        includeDeviceProperties: Boolean,
    ): AttestationResult
}
