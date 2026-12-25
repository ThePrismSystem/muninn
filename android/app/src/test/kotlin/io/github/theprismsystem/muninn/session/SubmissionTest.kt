package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.fixture
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The device key and signing time the shared fixtures are stamped with. */
internal const val FIXTURE_KEY = "dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd"
internal const val FIXTURE_SIGNED_AT = "2026-12-11T20:15:30Z"

/** [draft] stamped as the shared fixtures are. */
internal fun stampedLikeTheFixtures(draft: Submission): JsonElement =
    Json.parseToJsonElement(encodeSubmission(draft, FIXTURE_KEY, FIXTURE_SIGNED_AT))

/** The fixture's session, built the way the app builds one. */
internal fun fixtureSubmission(): TypedSubmission =
    TypedSubmission(
        id = "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10",
        thorModel = "thor-pro",
        gpu = "Adreno 740",
        androidBuild = "AYN-Thor-13-20240101",
        console = "switch",
        player = "eden-duo",
        playerVersion = "1.4.1",
        game = "alpha-quest",
        targetFps = 30.0,
        performanceMode = "High performance",
        fanSetting = "Smart",
        runs = fixtureRuns(),
    )

internal fun fixtureRuns(): List<TypedRun> =
    listOf(
        TypedRun(
            driver = CustomDriver("k11mch1", "v26.1.0"),
            order = 0,
            startTempC = 33.8,
            endTempC = 36.2,
            glitches = Glitches.NONE,
            averageFps = 27.8,
            onePercentLowFps = 20.1,
        ),
        TypedRun(
            driver = StockDriver("V@0762.10"),
            order = 1,
            startTempC = 34.6,
            endTempC = 36.9,
            glitches = Glitches.MINOR,
            averageFps = 24.3,
            onePercentLowFps = null,
        ),
    )

/** The recorded fixture's session: the typed fixture's, with two runs captured at 2 FPS. */
internal fun recordedFixtureSubmission(): RecordedSubmission {
    val typed = fixtureSubmission()
    val frames = (0L..120L).map { it * 500_000_000L }
    return RecordedSubmission(
        id = "7b2e4d10-5c3a-4f8e-9a61-2d0c8b7e5f43",
        thorModel = typed.thorModel,
        gpu = typed.gpu,
        androidBuild = typed.androidBuild,
        console = typed.console,
        player = typed.player,
        playerVersion = typed.playerVersion,
        game = typed.game,
        targetFps = typed.targetFps,
        performanceMode = typed.performanceMode,
        fanSetting = typed.fanSetting,
        runs =
            typed.runs.map {
                RecordedRun(it.driver, it.order, it.startTempC, it.endTempC, it.glitches, frameTimesNs = frames)
            },
    )
}

/** A finished session holding [submission]'s runs, as the app keeps one before sending it. */
private fun sessionOf(
    submission: Submission,
    runs: List<Run>,
    entry: Entry,
): Session {
    val fields = stampedLikeTheFixtures(submission).jsonObject

    fun text(name: String) = fields.getValue(name).jsonPrimitive.content
    val info =
        SessionInfo(
            console = text("console"),
            player = text("player"),
            game = text("game"),
            targetFps = text("targetFps").toDouble(),
            performanceMode = text("performanceMode"),
            fanSetting = text("fanSetting"),
            thorModel = text("thorModel"),
            gpu = text("gpu"),
            androidBuild = text("androidBuild"),
            playerVersion = text("playerVersion"),
        )
    return Session(submission.id, info, runs.map { it.driver }, 33.8, runs, Step.Done, entry)
}

/** Numbers compared by value, so 30 and 30.0 match as they do in JavaScript. */
private fun normalized(element: JsonElement): JsonElement =
    when (element) {
        is JsonObject -> JsonObject(element.mapValues { (_, value) -> normalized(value) })
        is JsonArray -> JsonArray(element.map(::normalized))
        JsonNull -> JsonNull
        is JsonPrimitive -> if (element.isString) element else JsonPrimitive(element.double)
    }

class SubmissionTest {
    @Test
    fun encodesTheSharedFixture() {
        val expected = Json.parseToJsonElement(fixture("submission-typed.json"))
        val encoded = stampedLikeTheFixtures(fixtureSubmission())
        assertEquals(normalized(expected), normalized(encoded))
    }

    @Test
    fun encodesTheRecordedFixture() {
        val expected = Json.parseToJsonElement(fixture("submission-recorded.json"))
        val encoded = stampedLikeTheFixtures(recordedFixtureSubmission())
        assertEquals(normalized(expected), normalized(encoded))
    }

    @Test
    fun sendsFanSpeedAndClocks() {
        val sent = recordedFixtureSubmission()
        val caps =
            ClockCaps(
                tuner = null,
                cpu =
                    listOf(
                        CpuCap(0, null, 2_016_000),
                        CpuCap(3, 2_803_200, 2_803_200),
                        CpuCap(7, 3_187_200, 3_187_200),
                    ),
                gpu = null,
            )
        val base = sessionOf(sent, sent.runs, Entry.RECORDED)
        val read = DeviceSettings("High performance", "Custom", 55, caps)
        val session = base.copy(info = base.info.copy(fanSetting = "Custom", read = read))
        val expected = Json.parseToJsonElement(fixture("submission-read-settings.json"))
        val encoded =
            stampedLikeTheFixtures(session.toSubmission())
        assertEquals(normalized(expected), normalized(encoded))
    }

    @Test
    fun keepsEveryFieldOfATypedSessionInARecordedOne() {
        val base = sessionOf(fixtureSubmission(), emptyList(), Entry.TYPED)
        val caps = ClockCaps(tuner = null, cpu = listOf(CpuCap(0, null, 2_016_000)), gpu = null)
        val read = DeviceSettings("High performance", "Custom", 55, caps)
        val info = base.info.copy(player = OTHER_PLAYER, app = VITA_NEXT, fanSetting = "Custom", read = read)
        val typed = stampedLikeTheFixtures(base.copy(info = info).toSubmission()).jsonObject
        val recorded = stampedLikeTheFixtures(base.copy(info = info, entry = Entry.RECORDED).toSubmission()).jsonObject
        assertTrue(listOf("fanSpeedPercent", "clocks", "app").all { it in recorded })
        assertEquals(typed - "entry", recorded - "entry")
    }

    @Test
    fun leavesThemOutWhenUnread() {
        val sent = fixtureSubmission()
        val encoded = stampedLikeTheFixtures(sessionOf(sent, sent.runs, Entry.TYPED).toSubmission())
        assertFalse("fanSpeedPercent" in encoded.jsonObject)
        assertFalse("clocks" in encoded.jsonObject)
    }

    @Test
    fun encodesARecordedSessionLikeTheFixture() {
        val sent = recordedFixtureSubmission()
        val session = sessionOf(sent, sent.runs, Entry.RECORDED)
        val expected = Json.parseToJsonElement(fixture("submission-recorded.json"))
        val encoded =
            stampedLikeTheFixtures(session.toSubmission())
        assertEquals(normalized(expected), normalized(encoded))
    }

    @Test
    fun encodesATypedSessionAsBefore() {
        val sent = fixtureSubmission()
        val session = sessionOf(sent, sent.runs, Entry.TYPED)
        val expected = Json.parseToJsonElement(fixture("submission-typed.json"))
        val encoded =
            stampedLikeTheFixtures(session.toSubmission())
        assertEquals(normalized(expected), normalized(encoded))
    }

    @Test
    fun sendsTheAppOfASessionOutsideTheCatalog() {
        val expected = Json.parseToJsonElement(fixture("submission-other-app.json"))
        val sent = fixtureSubmission()
        val base = sessionOf(sent, sent.runs, Entry.TYPED).copy(id = "5b8d2c14-7a3e-4f60-8b19-2c4d6e8f0a12")
        val info = base.info.copy(player = OTHER_PLAYER, app = VITA_NEXT, playerVersion = "0.9.2")
        val submission = base.copy(info = info).toSubmission()
        val encoded = stampedLikeTheFixtures(submission)
        assertEquals(normalized(expected), normalized(encoded))
        val recorded = recordedFixtureSubmission()
        val session = sessionOf(recorded, recorded.runs, Entry.RECORDED)
        val request = session.copy(info = session.info.copy(player = OTHER_PLAYER, app = VITA_NEXT))
        assertEquals(VITA_NEXT, request.toSubmission().app)
    }

    @Test
    fun namesDriversLikeTheSchema() {
        assertEquals("stock", driverId(StockDriver("V@0762.10")))
        assertEquals("k11mch1@v26.1.0", driverId(CustomDriver("k11mch1", "v26.1.0")))
    }
}
