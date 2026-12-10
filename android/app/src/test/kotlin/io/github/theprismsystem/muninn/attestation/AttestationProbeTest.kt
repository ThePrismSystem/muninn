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
    private class FakeKeyAttester(
        results: List<AttestationResult>,
    ) : KeyAttester {
        private val queue = ArrayDeque(results)
        val calls = mutableListOf<Pair<ByteArray?, Boolean>>()

        override fun attest(
            challenge: ByteArray?,
            includeDeviceProperties: Boolean,
        ): AttestationResult {
            calls += challenge to includeDeviceProperties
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
        assertEquals(listOf(true), fake.calls.map { it.second })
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
        assertEquals(listOf(true, false), fake.calls.map { it.second })
    }

    @Test
    fun reportsEachAttemptWhenAttestationFailsBothWays() {
        val report =
            probe(
                failure("first"),
                failure("no attestation keys"),
                success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            ).run(challenge)
        assertEquals(
            listOf("With device properties: first", "Without device properties: no attestation keys"),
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
                success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            ).run(challenge)
        assertEquals(
            AttestationResult.Success(emptyList(), SecurityLevel.TRUSTED_ENVIRONMENT),
            report.keyWithoutAttestation,
        )
        assertNull(fake.calls.last().first)
        assertEquals(3, fake.calls.size)
    }

    @Test
    fun passesTheChallengeThrough() {
        probe(success(chainOf(1), SecurityLevel.SOFTWARE)).run(challenge)
        assertContentEquals(challenge, fake.calls.single().first)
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
