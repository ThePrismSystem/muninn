package io.github.theprismsystem.muninn.attestation

import android.security.keystore.KeyProperties
import org.junit.Test
import java.security.ProviderException
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AttestationProbeTest {
    private class Call(
        val challenge: ByteArray?,
        val includeDeviceProperties: Boolean,
        val strongBox: Boolean,
    )

    private class FakeKeyAttester(
        results: List<AttestationResult>,
    ) : KeyAttester {
        private val queue = ArrayDeque(results)
        val calls = mutableListOf<Call>()

        override fun attest(
            challenge: ByteArray?,
            includeDeviceProperties: Boolean,
            strongBox: Boolean,
        ): AttestationResult {
            calls += Call(challenge, includeDeviceProperties, strongBox)
            return queue.removeFirst()
        }
    }

    private val challenge = ByteArray(32) { it.toByte() }
    private lateinit var fake: FakeKeyAttester

    private fun probe(vararg results: AttestationResult): AttestationProbe {
        fake = FakeKeyAttester(results.toList())
        return AttestationProbe(fake)
    }

    private fun chainOf(size: Int): List<ByteArray> = List(size) { index -> byteArrayOf(index.toByte(), 1, 2, 3) }

    private fun success(
        chain: List<ByteArray>,
        level: SecurityLevel,
    ) = AttestationResult.Success(chain, level)

    private fun failure(reason: String) = AttestationResult.Failure(reason)

    @Test
    fun includesDevicePropertiesWhenSupported() {
        val report = probe(success(chainOf(3), SecurityLevel.TRUSTED_ENVIRONMENT)).run(challenge)
        assertTrue(report.devicePropertiesIncluded)
        assertEquals(SecurityLevel.TRUSTED_ENVIRONMENT, report.securityLevel)
        assertEquals(3, report.chain.size)
        assertEquals(listOf(true), fake.calls.map { it.includeDeviceProperties })
    }

    @Test
    fun retriesWithoutDevicePropertiesWhenRefused() {
        val report =
            probe(
                failure("device ids not supported"),
                success(chainOf(3), SecurityLevel.TRUSTED_ENVIRONMENT),
            ).run(challenge)
        assertFalse(report.devicePropertiesIncluded)
        assertEquals(listOf("With device properties: device ids not supported"), report.failures)
        assertNull(report.keyWithoutAttestation)
        assertEquals(listOf(true, false), fake.calls.map { it.includeDeviceProperties })
    }

    @Test
    fun reportsEachAttemptWhenAttestationFailsBothWays() {
        val report =
            probe(
                failure("first"),
                failure("no attestation keys"),
                failure("no strongbox keys"),
                success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            ).run(challenge)
        assertEquals(
            listOf(
                "With device properties: first",
                "Without device properties: no attestation keys",
                "StrongBox: no strongbox keys",
            ),
            report.failures,
        )
        assertTrue(report.chain.isEmpty())
        assertNull(report.securityLevel)
    }

    @Test
    fun triesAKeyWithoutAttestationWhenAttestationFails() {
        val report =
            probe(
                failure("first"),
                failure("second"),
                failure("third"),
                success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            ).run(challenge)
        assertEquals(
            AttestationResult.Success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            report.keyWithoutAttestation,
        )
        assertNull(fake.calls.last().challenge)
        assertEquals(4, fake.calls.size)
        assertFalse(fake.calls.last().strongBox)
    }

    @Test
    fun triesStrongBoxWhenTheTrustedEnvironmentFails() {
        val report =
            probe(
                failure("first"),
                failure("second"),
                success(chainOf(3), SecurityLevel.STRONGBOX),
            ).run(challenge)
        assertEquals(SecurityLevel.STRONGBOX, report.securityLevel)
        assertEquals(3, report.chain.size)
        assertEquals(listOf(false, false, true), fake.calls.map { it.strongBox })
        assertFalse(fake.calls.last().includeDeviceProperties)
        assertNull(report.keyWithoutAttestation)
    }

    @Test
    fun passesTheChallengeThrough() {
        probe(success(chainOf(1), SecurityLevel.SOFTWARE)).run(challenge)
        assertContentEquals(challenge, fake.calls.single().challenge)
    }

    @Test
    fun textReportListsTheFindingsAndEachCertificate() {
        val text = ProbeReport(SecurityLevel.STRONGBOX, false, chainOf(2), emptyList(), null).toText()
        assertContains(text, "Security level: STRONGBOX")
        assertContains(text, "Device properties: not included")
        assertEquals(2, Regex("-----BEGIN CERTIFICATE-----").findAll(text).count())
    }

    @Test
    fun textReportStatesEachFailureAndTheKeyWithoutAttestation() {
        val report =
            ProbeReport(
                null,
                false,
                emptyList(),
                listOf("With device properties: a", "Without device properties: b"),
                AttestationResult.Success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            )
        val text = report.toText()
        assertContains(text, "Failed: With device properties: a")
        assertContains(text, "Failed: Without device properties: b")
        assertContains(text, "Key without attestation: TRUSTED_ENVIRONMENT")
    }

    @Test
    fun textReportStatesWhenEvenAPlainKeyFails() {
        val text = ProbeReport(null, false, emptyList(), emptyList(), AttestationResult.Failure("no keystore")).toText()
        assertContains(text, "Key without attestation failed: no keystore")
    }

    @Test
    fun describesTheWholeCauseChain() {
        val error =
            ProviderException(
                "Failed to generate key pair.",
                IllegalStateException("internal Keystore code: -66", RuntimeException("deeper")),
            )
        assertEquals(
            "ProviderException: Failed to generate key pair. <- " +
                "IllegalStateException: internal Keystore code: -66 <- RuntimeException: deeper",
            describeFailure(error),
        )
    }

    @Test
    fun describesAFailureWithoutAMessage() {
        assertEquals("IllegalStateException", describeFailure(IllegalStateException()))
    }

    @Test
    fun mapsKeyStoreSecurityLevels() {
        assertEquals(SecurityLevel.SOFTWARE, securityLevelOf(KeyProperties.SECURITY_LEVEL_SOFTWARE))
        assertEquals(
            SecurityLevel.TRUSTED_ENVIRONMENT,
            securityLevelOf(KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT),
        )
        assertEquals(SecurityLevel.STRONGBOX, securityLevelOf(KeyProperties.SECURITY_LEVEL_STRONGBOX))
        assertEquals(SecurityLevel.UNKNOWN, securityLevelOf(KeyProperties.SECURITY_LEVEL_UNKNOWN))
    }
}
