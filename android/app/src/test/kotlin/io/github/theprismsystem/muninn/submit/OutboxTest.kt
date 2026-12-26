package io.github.theprismsystem.muninn.submit

import io.github.theprismsystem.muninn.data.FillableFiles
import io.github.theprismsystem.muninn.session.Submission
import io.github.theprismsystem.muninn.session.fixtureSubmission
import io.github.theprismsystem.muninn.session.recordedFixtureSubmission
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Duration
import java.util.zip.GZIPInputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutboxTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val api = FakeApi()
    private val signer = SoftwareSigner()
    private val clock = MovableClock()
    private val androidId = "3a5f00c2b1e4d697"
    private val key = "d".repeat(64)
    private val draft = fixtureSubmission()

    private fun outbox() = Outbox(folder.root, api, signer, Identity(folder.root), { androidId }, clock)

    private fun SignedBody.json() =
        Json.parseToJsonElement(GZIPInputStream(bytes.inputStream()).readBytes().decodeToString()).jsonObject

    private fun pending() = ApiResult.Ok(Received("pending"))

    private fun sentState(outbox: Outbox) = outbox.all().single().state

    @Test
    fun keepsASessionWaitingWhenTheKeystoreFails() {
        val outbox = Outbox(folder.root, api, FailingSigner(), Identity(folder.root), { androidId }, clock)
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(SentState.Waiting(WaitReason.SIGNING), sentState(outbox))
    }

    @Test
    fun readsADraftAnEarlierVersionStampedEmpty() {
        val outbox = outbox()
        outbox.add(draft)
        val file = File(folder.root, "outbox/${draft.id}.json")
        val saved = Json.parseToJsonElement(file.readText()).jsonObject
        val old =
            saved.getValue("submission").jsonObject +
                mapOf("deviceKey" to JsonPrimitive(""), "signedAt" to JsonPrimitive(""))
        file.writeText(JsonObject(saved + ("submission" to JsonObject(old))).toString())
        assertEquals(draft, outbox.all().single().submission)
    }

    @Test
    fun readsAFieldItDoesntKnowAndListsAFileItCantRead() {
        val outbox = outbox()
        val other = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"
        outbox.add(draft)
        outbox.add(draft.copy(id = other))
        // Another version of Muninn wrote a field this one lacks, and a file was cut short.
        val file = File(folder.root, "outbox/${draft.id}.json")
        val saved = Json.parseToJsonElement(file.readText()).jsonObject
        file.writeText(JsonObject(saved + ("note" to JsonPrimitive("from a later version"))).toString())
        File(folder.root, "outbox/$other.json").writeText("""{"submission":""")
        assertEquals(listOf(draft.id), outbox.all().map { it.submission.id })
        assertEquals(listOf(other), outbox.unreadable())
        outbox.discard(other)
        assertEquals(emptyList(), outbox.unreadable())
    }

    @Test
    fun leavesASessionAsItWasWhenTheDiskRefusesTheWrite() {
        api.registrations += ApiResult.Ok(key)
        api.uploads += pending()
        val disk = FillableFiles(File(folder.root, "outbox"))
        val outbox = Outbox(disk, api, signer, Identity(folder.root), { androidId }, clock)
        outbox.add(draft)
        disk.full = true
        outbox.sendWaiting()
        assertEquals(SentState.Waiting(), sentState(outbox))
    }

    @Test
    fun registersOnceThenUploadsWithTheDeviceKeyStamped() {
        api.registrations += ApiResult.Ok(key)
        api.uploads += pending()
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        val registration =
            Json
                .parseToJsonElement(
                    api.registered
                        .single()
                        .bytes
                        .decodeToString(),
                ).jsonObject
        assertEquals(androidId, registration["androidId"]?.jsonPrimitive?.content)
        val (id, deviceKey, body) = api.uploaded.single()
        assertEquals(draft.id, id)
        assertEquals(key, deviceKey)
        assertEquals(key, body.json()["deviceKey"]?.jsonPrimitive?.content)
        assertEquals(SentState.Received("pending"), sentState(outbox))

        api.uploads += pending()
        outbox.add(draft.copy(id = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"))
        outbox.sendWaiting()
        assertEquals(1, api.registered.size)
        assertEquals(2, api.uploaded.size)
    }

    @Test
    fun registersAgainOnceWhenTheApiNoLongerKnowsTheKey() {
        Identity(folder.root).save(key)
        api.uploads += ApiResult.Refused(401, "unknown_device", "No device.")
        api.registrations += ApiResult.Ok(key)
        api.uploads += pending()
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(1, signer.resets)
        assertEquals(1, api.registered.size)
        assertEquals(SentState.Received("pending"), sentState(outbox))
    }

    @Test
    fun givesUpAfterOneRetry() {
        Identity(folder.root).save(key)
        api.uploads += ApiResult.Refused(401, "bad_signature", "No.")
        api.registrations += ApiResult.Ok(key)
        api.uploads += ApiResult.Refused(401, "bad_signature", "No.")
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(2, api.uploaded.size)
        assertEquals(SentState.Failed("bad_signature"), sentState(outbox))
    }

    @Test
    fun waitsForEachPassingReason() {
        val cases =
            listOf(
                ApiResult.Refused(429, "daily_limit", "") to WaitReason.DAILY_LIMIT,
                ApiResult.Refused(429, "rate_limited", "") to WaitReason.BUSY,
                ApiResult.Refused(503, "over_budget", "") to WaitReason.BUSY,
                ApiResult.Unreachable("offline") to WaitReason.OFFLINE,
            )
        cases.forEach { (answer, reason) ->
            folder.root
                .listFiles()
                .orEmpty()
                .forEach { it.deleteRecursively() }
            Identity(folder.root).save(key)
            api.uploads += answer
            val outbox = outbox()
            outbox.add(draft)
            outbox.sendWaiting()
            assertEquals(SentState.Waiting(reason), sentState(outbox), answer.toString())
        }
    }

    @Test
    fun waitsWhenRegisteringCantFinish() {
        api.registrations += ApiResult.Refused(429, "registration_limit", "")
        api.registrations += ApiResult.Refused(401, "stale_signature", "")
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(SentState.Waiting(WaitReason.NEW_DEVICES), sentState(outbox))
        outbox.sendWaiting()
        assertEquals(SentState.Waiting(WaitReason.CLOCK), sentState(outbox))
        assertTrue(api.uploaded.isEmpty())
    }

    @Test
    fun failsOnAnAnswerItCantRecoverFrom() {
        Identity(folder.root).save(key)
        api.uploads += ApiResult.Refused(400, "invalid_body", "")
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(SentState.Failed("invalid_body"), sentState(outbox))
    }

    @Test
    fun sendsLaterWhatCouldntGoNowSignedAtTheNewTime() {
        Identity(folder.root).save(key)
        api.uploads += ApiResult.Unreachable("offline")
        api.uploads += pending()
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        clock.now = clock.now.plusSeconds(3600)
        Outbox(folder.root, api, signer, Identity(folder.root), { androidId }, clock).sendWaiting()
        val times =
            api.uploaded.map {
                it.third
                    .json()["signedAt"]
                    ?.jsonPrimitive
                    ?.content
            }
        assertEquals(listOf("2026-12-11T20:15:30Z", "2026-12-11T21:15:30Z"), times)
        assertEquals(SentState.Received("pending"), sentState(outbox()))
    }

    @Test
    fun refreshesOnlySessionsStillBeingChecked() {
        Identity(folder.root).save(key)
        val outbox = outbox()
        val ids = listOf("a", "b", "c").map { "${it.repeat(8)}-0000-4000-8000-000000000000" }
        ids.forEach { outbox.add(draft.copy(id = it)) }
        api.uploads += ApiResult.Ok(Received("pending"))
        api.uploads += ApiResult.Ok(Received("accepted"))
        api.uploads += ApiResult.Ok(Received("held"))
        outbox.sendWaiting()
        val issue = Issue("game", "isn't one of this console's games")
        api.statuses += ApiResult.Ok(Received("refused", listOf(issue)))
        api.statuses += ApiResult.Ok(Received("accepted"))
        outbox.refreshStatuses()
        assertEquals(2, api.asked.size)
        assertFalse(ids[1] in api.asked)
        val states = outbox.all().associate { it.submission.id to it.state }
        assertEquals(SentState.Received("refused", listOf(issue)), states[ids[0]])
        assertEquals(SentState.Received("accepted"), states[ids[2]])
    }

    @Test
    fun waitsWithoutSigningWhenThePhonesClockIsFarFromTheServers() {
        api.serverOffset = Duration.ofMinutes(20)
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(SentState.Waiting(WaitReason.CLOCK), sentState(outbox))
        assertTrue(api.registered.isEmpty() && api.uploaded.isEmpty())
    }

    @Test
    fun asksTheServersTimeBeforeItsFirstSend() {
        Identity(folder.root).save(key)
        api.serverOffset = null
        api.offsetOnStatus = Duration.ofMinutes(-15)
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        assertEquals(SentState.Waiting(WaitReason.CLOCK), sentState(outbox))
        assertEquals(listOf(draft.id), api.asked)
        // Within the window, it sends; offline, the upload says so.
        api.serverOffset = null
        api.offsetOnStatus = Duration.ofMinutes(8)
        api.uploads += pending()
        outbox.sendWaiting()
        assertEquals(SentState.Received("pending"), sentState(outbox))
        val offline = Outbox(File(folder.root, "other"), api, signer, Identity(folder.root), { androidId }, clock)
        api.serverOffset = null
        api.offsetOnStatus = null
        offline.add(draft)
        offline.sendWaiting()
        assertEquals(SentState.Waiting(WaitReason.OFFLINE), sentState(offline))
    }

    @Test
    fun keepsTheStatusWhenItCantBeChecked() {
        Identity(folder.root).save(key)
        val outbox = outbox()
        outbox.add(draft)
        api.uploads += pending()
        outbox.sendWaiting()
        api.statuses += ApiResult.Unreachable("offline")
        api.statuses += ApiResult.Refused(500, "internal", "Something went wrong.")
        repeat(2) { outbox.refreshStatuses() }
        assertEquals(SentState.Received("pending"), sentState(outbox))
        assertEquals(2, api.asked.size)
    }

    @Test
    fun marksASessionLostWhenTheServerHasNoneOrLostItsFile() {
        Identity(folder.root).save(key)
        val outbox = outbox()
        val lostFile = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"
        outbox.add(draft)
        outbox.add(draft.copy(id = lostFile))
        repeat(2) { api.uploads += pending() }
        outbox.sendWaiting()
        api.statuses += ApiResult.Refused(404, "not_found", "There's no session with that id.")
        api.statuses += ApiResult.Ok(Received("refused", listOf(Issue(LOST_FILE_ISSUE_PATH, "was lost"))))
        outbox.refreshStatuses()
        assertEquals(listOf(SentState.Lost, SentState.Lost), outbox.all().map { it.state })
        outbox.refreshStatuses()
        assertEquals(2, api.asked.size)
    }

    @Test
    fun sendsALostSessionAgainUnderANewId() {
        Identity(folder.root).save(key)
        val outbox = outbox()
        val again = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"
        outbox.add(draft)
        api.uploads += pending()
        outbox.sendWaiting()
        outbox.resend(draft.id, again)
        assertEquals(SentState.Received("pending"), sentState(outbox))
        api.statuses += ApiResult.Refused(404, "not_found", "There's no session with that id.")
        outbox.refreshStatuses()
        clock.now = clock.now.plusSeconds(60)
        outbox.resend(draft.id, again)
        val sent = outbox.all().single()
        assertEquals(again, sent.submission.id)
        assertEquals(SentState.Waiting(), sent.state)
        assertEquals(clock.millis(), sent.updatedAt)
        // A new id that happens to match the old keeps the session.
        api.uploads += pending()
        outbox.sendWaiting()
        api.statuses += ApiResult.Refused(404, "not_found", "There's no session with that id.")
        outbox.refreshStatuses()
        outbox.resend(again, again)
        assertEquals(SentState.Waiting(), sentState(outbox))
    }

    @Test
    fun listsNewestFirstAndDiscards() {
        val outbox = outbox()
        outbox.add(draft)
        clock.now = clock.now.plusSeconds(60)
        outbox.add(draft.copy(id = "6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d"))
        assertEquals(listOf("6a1d2c3b-4e5f-4a7b-8c9d-0e1f2a3b4c5d", draft.id), outbox.all().map { it.submission.id })
        outbox.discard(draft.id)
        assertEquals(1, outbox().all().size)
    }

    @Test
    fun neverStoresTheAndroidId() {
        api.registrations += ApiResult.Ok(key)
        api.uploads += pending()
        val outbox = outbox()
        outbox.add(draft)
        outbox.sendWaiting()
        val stored =
            folder.root
                .walk()
                .filter { it.isFile }
                .map { it.readText() }
                .toList()
        assertTrue(stored.isNotEmpty())
        assertTrue(stored.none { androidId in it })
    }

    @Test
    fun readsAnOutboxEntryFromBeforeRecordedSessions() {
        val dir = File(folder.root, "outbox").apply { mkdirs() }
        File(dir, "${draft.id}.json").writeText(
            """
            {"submission":{"id":"${draft.id}","deviceKey":"","signedAt":"","thorModel":"thor-pro",
            "gpu":"Adreno 740","androidBuild":"AYN-Thor-13-20240101","console":"switch","player":"eden-duo",
            "playerVersion":"1.4.1","game":"alpha-quest","targetFps":30.0,"performanceMode":"High performance",
            "fanSetting":"Smart","runs":[{"driver":{"kind":"custom","source":"k11mch1","release":"v26.1.0"},
            "order":0,"startTempC":33.8,"endTempC":36.2,"glitches":"none","averageFps":27.8,"onePercentLowFps":20.1},
            {"driver":{"kind":"stock","version":"V@0762.10"},"order":1,"startTempC":34.6,"endTempC":36.9,
            "glitches":"minor","averageFps":24.3,"onePercentLowFps":null}],"renderer":"vulkan","entry":"typed"},
            "state":{"type":"waiting"},"addedAt":1,"updatedAt":1}
            """.trimIndent(),
        )
        assertEquals(listOf<Submission>(draft), outbox().all().map { it.submission })
    }

    @Test
    fun sendsARecordedSession() {
        api.registrations += ApiResult.Ok(key)
        api.uploads += pending()
        val outbox = outbox()
        val recorded = recordedFixtureSubmission()
        outbox.add(recorded)
        outbox.sendWaiting()
        val body =
            api.uploaded
                .single()
                .third
                .json()
        assertEquals("recorded", body["entry"]?.jsonPrimitive?.content)
        assertEquals(
            121,
            body["runs"]
                ?.jsonArray
                ?.first()
                ?.jsonObject
                ?.get("frameTimesNs")
                ?.jsonArray
                ?.size,
        )
        assertEquals(recorded, outbox.all().single().submission)
    }
}
