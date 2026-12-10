package io.github.theprismsystem.muninn.attestation

import java.util.Base64

data class ProbeReport(
    val securityLevel: SecurityLevel?,
    val devicePropertiesIncluded: Boolean,
    val chain: List<ByteArray>,
    val failure: String?,
)

/**
 * Finds out what key attestation a device gives: with the device's brand and model
 * included if it allows that, and without them if it refuses.
 */
class AttestationProbe(
    private val attester: KeyAttester,
) {
    fun run(challenge: ByteArray): ProbeReport {
        val withProperties = attester.attest(challenge, includeDeviceProperties = true)
        if (withProperties is AttestationResult.Success) {
            return ProbeReport(withProperties.securityLevel, true, withProperties.chain, null)
        }
        return when (val withoutProperties = attester.attest(challenge, includeDeviceProperties = false)) {
            is AttestationResult.Success ->
                ProbeReport(withoutProperties.securityLevel, false, withoutProperties.chain, null)
            is AttestationResult.Failure ->
                ProbeReport(null, false, emptyList(), withoutProperties.reason)
        }
    }
}

private const val PEM_LINE_LENGTH = 64

private val pemEncoder = Base64.getMimeEncoder(PEM_LINE_LENGTH, "\n".toByteArray())

/** A plain-text report: the findings, then each certificate as PEM, leaf first. */
fun ProbeReport.toText(): String =
    buildString {
        appendLine("Security level: ${securityLevel ?: "none"}")
        appendLine("Device properties: ${if (devicePropertiesIncluded) "included" else "not included"}")
        appendLine("Certificates: ${chain.size}")
        failure?.let { appendLine("Failed: $it") }
        chain.forEach { der ->
            appendLine()
            appendLine("-----BEGIN CERTIFICATE-----")
            appendLine(pemEncoder.encodeToString(der))
            appendLine("-----END CERTIFICATE-----")
        }
    }
