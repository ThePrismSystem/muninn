package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.session.fixtureSubmission
import org.junit.After
import org.junit.Test
import java.net.ServerSocket
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApiClientTest {
    private val server = ApiServer()
    private val client = ApiClient(server.baseUrl)
    private val signer = SoftwareSigner()
    private val now = Instant.parse("2026-12-11T20:15:30Z")
    private val key = "d".repeat(64)
    private val id = "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10"

    @After
    fun close() = server.close()

    private fun upload() = client.upload(id, key, signedUpload(fixtureSubmission(), key, signer, now))

    @Test
    fun learnsHowFarTheServersClockIsFromThePhones() {
        val behind = ApiClient(server.baseUrl, Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-30)))
        assertNull(behind.clockOffset())
        server.answer(Answer(404, """{"error":"not_found","message":"There's no session with that id."}"""))
        behind.status(id)
        // The server's Date header has whole seconds.
        val offset = assertNotNull(behind.clockOffset())
        assertTrue(offset > Duration.ofMinutes(30).minusSeconds(2) && offset < Duration.ofMinutes(30).plusSeconds(2))
    }

    @Test
    fun registersAndReadsTheDeviceKey() {
        server.answer(Answer(201, """{"deviceKey":"$key"}"""), Answer(200, """{"deviceKey":"$key"}"""))
        val body = signedRegistration("3a5f00c2b1e4d697", signer, now)
        assertEquals(ApiResult.Ok(key), client.register(body))
        assertEquals(ApiResult.Ok(key), client.register(body))
        val request = server.seen.first()
        assertEquals("POST", request.method)
        assertEquals("/v1/devices", request.path)
        assertEquals(body.signature, request.headers["Muninn-Signature"])
        assertContentEquals(body.bytes, request.body)
    }

    @Test
    fun passesOnARegistrationTheApiRefusedOrNeverAnswered() {
        server.answer(Answer(429, """{"error":"registration_limit","message":"Too many new devices."}"""))
        val body = signedRegistration("3a5f00c2b1e4d697", signer, now)
        assertEquals(ApiResult.Refused(429, "registration_limit", "Too many new devices."), client.register(body))
        val port = ServerSocket(0).use { it.localPort }
        assertIs<ApiResult.Unreachable>(ApiClient("http://127.0.0.1:$port").register(body))
    }

    @Test
    fun uploadsTheGzipBytesWithTheDeviceAndSignature() {
        server.answer(Answer(202, """{"id":"$id","status":"pending"}"""))
        val body = signedUpload(fixtureSubmission(), key, signer, now)
        assertEquals(ApiResult.Ok(Received("pending", emptyList())), client.upload(id, key, body))
        val request = server.seen.single()
        assertEquals("PUT", request.method)
        assertEquals("/v1/sessions/$id", request.path)
        assertEquals(key, request.headers["Muninn-Device"])
        assertEquals(body.signature, request.headers["Muninn-Signature"])
        assertNull(request.headers["Content-Encoding"])
        assertContentEquals(body.bytes, request.body)
    }

    @Test
    fun readsTheStatusOfASessionSentBefore() {
        server.answer(Answer(200, """{"id":"$id","status":"accepted"}"""))
        assertEquals(ApiResult.Ok(Received("accepted", emptyList())), upload())
    }

    @Test
    fun readsTheIssuesOfARefusedSession() {
        val issue = """{"path":"game","message":"isn't one of this console's games"}"""
        server.answer(Answer(200, """{"id":"$id","status":"refused","issues":[$issue]}"""))
        val expected = Received("refused", listOf(Issue("game", "isn't one of this console's games")))
        assertEquals(ApiResult.Ok(expected), client.status(id))
        assertEquals("GET", server.seen.single().method)
        assertEquals("/v1/sessions/$id", server.seen.single().path)
    }

    @Test
    fun readsTheApisOwnErrors() {
        server.answer(
            Answer(429, """{"error":"daily_limit","message":"This device has sent 20 sessions today."}"""),
            Answer(401, """{"error":"unknown_device","message":"No device is registered."}"""),
        )
        assertEquals(ApiResult.Refused(429, "daily_limit", "This device has sent 20 sessions today."), upload())
        assertEquals(ApiResult.Refused(401, "unknown_device", "No device is registered."), upload())
    }

    @Test
    fun treatsAnAnswerThatIsntTheApisAsUnreachable() {
        server.answer(
            Answer(503, "<html>Cloudflare</html>"),
            Answer(200, "<html>Sign in to the wifi</html>"),
            Answer(429, "Too many requests"),
        )
        assertIs<ApiResult.Unreachable>(upload())
        assertIs<ApiResult.Unreachable>(upload())
        assertIs<ApiResult.Unreachable>(client.status(id))
    }

    @Test
    fun treatsAClosedPortAsUnreachable() {
        val port = ServerSocket(0).use { it.localPort }
        assertIs<ApiResult.Unreachable>(ApiClient("http://127.0.0.1:$port").status(id))
    }
}
