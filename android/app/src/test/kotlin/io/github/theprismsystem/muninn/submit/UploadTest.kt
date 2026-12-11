package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.fixtureSubmission
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.security.Signature
import java.time.Instant
import java.util.Base64
import java.util.zip.GZIPInputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class UploadTest {
    private val signer = SoftwareSigner()
    private val now = Instant.parse("2026-12-11T20:15:30.123456Z")
    private val draft = fixtureSubmission().copy(deviceKey = "", signedAt = "")

    private fun verifies(body: SignedBody): Boolean =
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(signer.keyPair.public)
            update(body.bytes)
            verify(Base64.getDecoder().decode(body.signature))
        }

    private fun unzipped(body: SignedBody) = GZIPInputStream(body.bytes.inputStream()).readBytes().decodeToString()

    @Test
    fun gzipsTheSessionStampedWithTheKeyAndTime() {
        val body = signedUpload(draft, "d".repeat(64), signer, now)
        val json = Json.parseToJsonElement(unzipped(body)).jsonObject
        assertEquals("d".repeat(64), json["deviceKey"]?.jsonPrimitive?.content)
        assertEquals("2026-12-11T20:15:30Z", json["signedAt"]?.jsonPrimitive?.content)
        assertEquals("alpha-quest", json["game"]?.jsonPrimitive?.content)
    }

    @Test
    fun signsTheGzipBytes() {
        assertTrue(verifies(signedUpload(draft, "d".repeat(64), signer, now)))
        assertTrue(verifies(signedRegistration("3a5f00c2b1e4d697", signer, now)))
    }

    @Test
    fun signsEachAttemptAtItsOwnTime() {
        val first = signedUpload(draft, "d".repeat(64), signer, now)
        val second = signedUpload(draft, "d".repeat(64), signer, now.plusSeconds(1))
        assertNotEquals(unzipped(first), unzipped(second))
    }

    @Test
    fun registersWithExactlyTheIdTheKeyAndTheTime() {
        val body = signedRegistration("3a5f00c2b1e4d697", signer, now)
        val json = Json.parseToJsonElement(body.bytes.decodeToString()).jsonObject
        assertEquals(setOf("androidId", "publicKey", "signedAt"), json.keys)
        assertEquals("3a5f00c2b1e4d697", json["androidId"]?.jsonPrimitive?.content)
        assertEquals(Base64.getEncoder().encodeToString(signer.publicKey()), json["publicKey"]?.jsonPrimitive?.content)
        assertEquals("2026-12-11T20:15:30Z", json["signedAt"]?.jsonPrimitive?.content)
    }
}
