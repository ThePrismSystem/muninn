package io.github.theprismsystem.muninn.session

import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FlowTest {
    private val k11 = CustomDriver("k11mch1", "v26.1.0")
    private val purple = CustomDriver("purple-turnip", "T22")
    private val info =
        SessionInfo(
            console = "switch",
            player = "eden-duo",
            game = "alpha-quest",
            targetFps = 30.0,
            performanceMode = "High performance",
            fanSetting = "Smart",
            thorModel = "thor-pro",
            gpu = "Adreno 740",
            androidBuild = "AYN-Thor-13-20240101",
            playerVersion = "1.4.1",
        )

    private fun session(vararg drivers: DriverRef) =
        Session(
            id = "3f0c9a52-8d1e-4b7a-9c2f-6e5d4b3a2f10",
            info = info,
            order = drivers.toList(),
            startTempC = 33.8,
            runs = emptyList(),
            step = Step.Switch(0),
        )

    private fun Session.play(
        average: String,
        low: String = "",
        glitches: Glitches = Glitches.NONE,
        start: Double = 33.8,
        end: Double = 36.0,
    ) = after(FlowAction.SkipWait(start)).after(FlowAction.Save(average, low, glitches, end))

    @Test
    fun walksEachDriverFromSwitchToPlayingToTheNext() {
        val three = session(k11, purple, StockDriver("V@0762.10"))
        val playing = three.after(FlowAction.Ready(33.8))
        assertEquals(Step.Playing(0, 33.8), playing.step)
        val saved = playing.after(FlowAction.Save("27.8", "20.1", Glitches.NONE, 36.2))
        assertEquals(Step.Switch(1), saved.step)
        assertEquals(TypedRun(k11, 0, 33.8, 36.2, Glitches.NONE, 27.8, 20.1), saved.runs.single())
        val done = saved.play("26.7", glitches = Glitches.MINOR).play("24.3")
        assertEquals(Step.Done, done.step)
        assertEquals(listOf(0, 1, 2), done.runs.map { it.order })
        assertEquals(listOf(k11, purple, StockDriver("V@0762.10")), done.runs.map { it.driver })
    }

    @Test
    fun keepsTheStepWhenTheNumbersHaveIssues() {
        val playing = session(k11, purple).after(FlowAction.Ready(33.8))
        assertEquals(playing, playing.after(FlowAction.Save("121", "", Glitches.NONE, 36.0)))
    }

    @Test
    fun waitsForTheDeviceToCoolBeforeTheNextDriver() {
        val second = session(k11, purple).play("27.8")
        assertTrue(second.isCool(34.8))
        assertFalse(second.isCool(34.9))
        assertEquals(34.8, second.coolTarget(), 1e-9)
        assertEquals(second, second.after(FlowAction.Ready(34.9)))
        assertEquals(Step.Playing(1, 34.8), second.after(FlowAction.Ready(34.8)).step)
        assertEquals(Step.Playing(1, 36.0), second.after(FlowAction.SkipWait(36.0)).step)
    }

    @Test
    fun letsTheFirstDriverStartWarm() {
        assertEquals(Step.Playing(0, 40.0), session(k11, purple).after(FlowAction.Ready(40.0)).step)
    }

    @Test
    fun endsEarlyOnlyWithTwoDifferentDrivers() {
        val one = session(k11, purple, StockDriver("V@0762.10")).play("27.8")
        assertFalse(one.canEnd())
        assertEquals(one, one.after(FlowAction.EndEarly))
        val two = one.play("26.7")
        assertTrue(two.canEnd())
        val ended = two.after(FlowAction.EndEarly)
        assertEquals(Step.Done, ended.step)
        assertEquals(2, ended.runs.size)
    }

    @Test
    fun changesAnAnswerAndKeepsItsTemperatures() {
        val done = session(k11, purple).play("27.8", start = 33.8, end = 36.2).play("26.7")
        val edited =
            done
                .after(FlowAction.ChangeAnswer(0))
                .also { assertEquals(Step.Edit(0), it.step) }
                .after(FlowAction.Save("28.0", "21.0", Glitches.MAJOR, 30.0))
        assertEquals(Step.Done, edited.step)
        assertEquals(TypedRun(k11, 0, 33.8, 36.2, Glitches.MAJOR, 28.0, 21.0), edited.runs[0])
        assertEquals(done, done.after(FlowAction.ChangeAnswer(5)))
    }

    @Test
    fun changesNothingWhenAnActionDoesntApply() {
        val switching = session(k11, purple)
        val playing = switching.after(FlowAction.Ready(33.8))
        val done = switching.play("27.8").play("26.7")
        assertEquals(playing, playing.after(FlowAction.Ready(33.8)))
        assertEquals(switching, switching.after(FlowAction.Save("27.8", "", Glitches.NONE, 36.0)))
        assertEquals(playing, playing.after(FlowAction.Save("27.8", "", null, 36.0)))
        assertEquals(playing, playing.after(FlowAction.Save("fast", "", Glitches.NONE, 36.0)))
        assertEquals(switching, switching.after(FlowAction.Back))
        assertEquals(done, done.after(FlowAction.EndEarly))
        assertEquals(playing, playing.after(FlowAction.ChangeAnswer(0)))
    }

    @Test
    fun goesBackOneStep() {
        val playing = session(k11, purple).after(FlowAction.Ready(33.8))
        assertEquals(Step.Switch(0), playing.after(FlowAction.Back).step)
        val done = session(k11, purple).play("27.8").play("26.7")
        assertEquals(Step.Done, done.after(FlowAction.ChangeAnswer(1)).after(FlowAction.Back).step)
    }

    @Test
    fun makesADraftOfTheSharedFixture() {
        val done =
            session(k11, StockDriver("V@0762.10"))
                .play("27.8", "20.1", Glitches.NONE, 33.8, 36.2)
                .play("24.3", "", Glitches.MINOR, 34.6, 36.9)
        val draft = done.toSubmission()
        assertEquals(fixtureRuns(), assertIs<TypedSubmission>(draft).runs)
        assertEquals(fixtureSubmission().copy(deviceKey = "", signedAt = ""), draft)
    }

    @Test
    fun startsWithTheStockVersionReadAtStart() {
        val drivers = withStockVersion(listOf(UNREAD_STOCK, k11), "V@0762.10")
        assertEquals(listOf(StockDriver("V@0762.10"), k11), drivers)
        val started = startSession("id", info, drivers, Random(1), 33.8)
        assertEquals(setOf(StockDriver("V@0762.10"), k11), started.order.toSet())
        assertEquals(Step.Switch(0), started.step)
        assertEquals(33.8, started.startTempC)
    }

    @Test
    fun readsASwitchStepSavedBeforeRecordedSessions() {
        assertEquals(Step.Switch(1), Json.decodeFromString(Step.serializer(), """{"type":"switch","index":1}"""))
    }
}
