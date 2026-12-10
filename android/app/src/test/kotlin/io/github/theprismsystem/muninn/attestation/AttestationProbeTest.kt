package io.github.theprismsystem.muninn.attestation

import android.security.keystore.KeyProperties
import org.junit.Test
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
        val calls = mutableListOf<Pair<ByteArray, Boolean>>()

        override fun attest(
            challenge: ByteArray,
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
        assertNull(report.failure)
        assertEquals(listOf(true, false), fake.calls.map { it.second })
    }

    @Test
    fun reportsTheReasonWhenAttestationFailsBothWays() {
        val report = probe(failure("first"), failure("no hardware keystore")).run(challenge)
        assertEquals("no hardware keystore", report.failure)
        assertTrue(report.chain.isEmpty())
    }

    @Test
    fun passesTheChallengeThrough() {
        probe(success(chainOf(1), SecurityLevel.SOFTWARE)).run(challenge)
        assertContentEquals(challenge, fake.calls.single().first)
    }

    @Test
    fun textReportListsTheFindingsAndEachCertificate() {
        val text = ProbeReport(SecurityLevel.STRONGBOX, false, chainOf(2), null).toText()
        assertContains(text, "Security level: STRONGBOX")
        assertContains(text, "Device properties: not included")
        assertEquals(2, Regex("-----BEGIN CERTIFICATE-----").findAll(text).count())
    }

    @Test
    fun textReportStatesAFailure() {
        val text = ProbeReport(null, false, emptyList(), "no hardware keystore").toText()
        assertContains(text, "Failed: no hardware keystore")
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
