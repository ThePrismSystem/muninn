package io.github.theprismsystem.muninn.attestation

import java.util.Base64

data class ProbeReport(
    val securityLevel: SecurityLevel?,
    val devicePropertiesIncluded: Boolean,
    val chain: List<ByteArray>,
    /** Each failed attempt, labeled, in the order tried. */
    val failures: List<String>,
    /** A plain key's result, tried only when every attestation attempt failed. */
    val keyWithoutAttestation: AttestationResult?,
)

/**
 * Finds out what key attestation a device gives: in the trusted environment with the
 * device's brand and model included if it allows that, then without them, then in
 * StrongBox. If every attempt fails, it creates a key with no attestation, to tell missing
 * attestation keys apart from a keystore that doesn't work.
 */
class AttestationProbe(
    private val attester: KeyAttester,
) {
    fun run(challenge: ByteArray): ProbeReport {
        val failures = mutableListOf<String>()
        for (attempt in ATTEMPTS) {
            when (val result = attester.attest(challenge, attempt.includeDeviceProperties, attempt.strongBox)) {
                is AttestationResult.Success ->
                    return ProbeReport(
                        result.securityLevel,
                        attempt.includeDeviceProperties,
                        result.chain,
                        failures,
                        null,
                    )
                is AttestationResult.Failure -> failures += "${attempt.label}: ${result.reason}"
            }
        }
        val plainKey = attester.attest(null, includeDeviceProperties = false)
        return ProbeReport(null, false, emptyList(), failures, plainKey)
    }

    private class Attempt(
        val label: String,
        val includeDeviceProperties: Boolean,
        val strongBox: Boolean,
    )

    private companion object {
        val ATTEMPTS =
            listOf(
                Attempt("With device properties", includeDeviceProperties = true, strongBox = false),
                Attempt("Without device properties", includeDeviceProperties = false, strongBox = false),
                Attempt("StrongBox", includeDeviceProperties = false, strongBox = true),
            )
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
        failures.forEach { appendLine("Failed: $it") }
        when (val plainKey = keyWithoutAttestation) {
            is AttestationResult.Success -> appendLine("Key without attestation: ${plainKey.securityLevel}")
            is AttestationResult.Failure -> appendLine("Key without attestation failed: ${plainKey.reason}")
            null -> Unit
        }
        chain.forEach { der ->
            appendLine()
            appendLine("-----BEGIN CERTIFICATE-----")
            appendLine(pemEncoder.encodeToString(der))
            appendLine("-----END CERTIFICATE-----")
        }
    }
