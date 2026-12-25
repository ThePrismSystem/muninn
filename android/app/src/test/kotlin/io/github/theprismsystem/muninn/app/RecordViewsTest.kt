package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.session.CustomDriver
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.OTHER_PLAYER
import io.github.theprismsystem.muninn.session.RecordedRun
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SessionInfo
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.StockDriver
import io.github.theprismsystem.muninn.session.TypedRun
import io.github.theprismsystem.muninn.session.TypedSubmission
import io.github.theprismsystem.muninn.session.VITA_NEXT
import io.github.theprismsystem.muninn.session.player
import io.github.theprismsystem.muninn.session.sampleCatalog
import io.github.theprismsystem.muninn.session.withApp
import io.github.theprismsystem.muninn.submit.Sent
import io.github.theprismsystem.muninn.submit.SentState
import io.github.theprismsystem.muninn.submit.WaitReason
import io.github.theprismsystem.muninn.submit.statusText
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecordViewsTest {
    private val catalog = sampleCatalog()
    private val purple = CustomDriver("purple-turnip", "T22")
    private val stock = StockDriver("V@0762.10")
    private val k11 = CustomDriver("k11mch1", "v26.1.0")
    private val info =
        SessionInfo(
            "switch",
            "eden-duo",
            "tears-of-the-kingdom",
            30.0,
            "Standard",
            "Smart",
            "thor-pro",
            "Adreno 740",
            "b",
            "1",
        )

    private fun run(
        driver: io.github.theprismsystem.muninn.session.DriverRef,
        order: Int,
        average: Double,
        low: Double?,
        glitches: Glitches = Glitches.NONE,
    ) = TypedRun(driver, order, 33.8, 35.1, glitches, average, low)

    private fun session(
        step: Step,
        runs: List<TypedRun> = listOf(run(purple, 0, 26.7, 18.8)),
    ) = Session("id", info, listOf(purple, stock, k11), 33.8, runs, step)

    @Test
    fun listsTheRunsWithTheOneComingUpMarked() {
        assertEquals(
            listOf(
                RunLine("Mr. Purple Turnip T22", "26.7 fps · low 18.8", RunState.DONE),
                RunLine("Stock", "next", RunState.NOW),
                RunLine("K11MCH1 AdrenoTools drivers v26.1.0", "after that", RunState.LATER),
            ),
            runLines(session(Step.Switch(1)), catalog),
        )
        assertEquals(RunLine("Stock", "now", RunState.NOW), runLines(session(Step.Playing(1, 34.0)), catalog)[1])
    }

    @Test
    fun saysWhatEachFinishedRunMeasured() {
        val runs =
            listOf(run(purple, 0, 26.7, null), run(stock, 1, 0.0, null, Glitches.CRASHED), run(k11, 2, 27.8, 20.1))
        val lines = runLines(session(Step.Done, runs), catalog)
        assertEquals(listOf("26.7 fps", "Crashed", "27.8 fps · low 20.1"), lines.map { it.detail })
        assertEquals(listOf(RunState.DONE, RunState.CRASHED, RunState.DONE), lines.map { it.state })
    }

    @Test
    fun measuresARecordedRunFromItsFrames() {
        val frames = (0L..1_800L).map { it * 33_333_333L }
        val runs =
            listOf(
                RecordedRun(purple, 0, 33.8, 35.1, Glitches.NONE, frames),
                RecordedRun(stock, 1, 33.8, 35.1, Glitches.CRASHED, frames.take(40)),
            )
        val session = Session("id", info, listOf(purple, stock, k11), 33.8, runs, Step.Switch(2), Entry.RECORDED)
        assertEquals(listOf("30.0 fps · low 30.0", "Crashed"), runLines(session, catalog).take(2).map { it.detail })
    }

    @Test
    fun givesThePlayersStepsAndANoteForStock() {
        val steps = listOf("Open the GPU driver settings and pick the driver.")
        assertEquals(steps, switchSteps(session(Step.Switch(0)), catalog))
        assertEquals(steps, switchSteps(session(Step.Switch(1)), catalog))
        assertEquals(null, stockNote(session(Step.Switch(0))))
        assertEquals(
            "For stock, choose the system driver where the steps pick one.",
            stockNote(session(Step.Switch(1))),
        )
        assertEquals("Steps for Eden Duo 1.0.", stepsNote(session(Step.Switch(1)), catalog))
    }

    @Test
    fun givesGeneralStepsForAnAppTheCatalogLacks() {
        val base = session(Step.Switch(0))
        val request = base.copy(info = base.info.copy(player = OTHER_PLAYER, app = VITA_NEXT))
        val withApp = catalog.withApp(VITA_NEXT)
        assertEquals(
            listOf(
                "Open the app's settings and find its GPU driver setting.",
                "Pick the driver there. Add its zip first if it isn't listed.",
                "Relaunch the game.",
            ),
            switchSteps(request, withApp),
        )
        assertEquals(
            "Muninn doesn't know this app's menus, so these steps are general.",
            stepsNote(request, withApp),
        )
        assertEquals("org.example.vita.next", runView(request, withApp).playerId)
    }

    @Test
    fun saysWhatAHeldAppSessionWaitsFor() {
        val request = submission("tears-of-the-kingdom").copy(player = OTHER_PLAYER, app = VITA_NEXT)
        val row = { sent: TypedSubmission, status: String ->
            sentRows(listOf(Sent(sent, SentState.Received(status), 0, 0)), catalog, ZoneOffset.UTC).single()
        }
        val held = row(request, "held")
        assertEquals("Held until Vita Next is in the catalog.", held.status)
        assertEquals("Vita Next · 1 Jan 1970, 00:00", held.detail)
        assertEquals("Sent. Checked within the hour.", row(request, "pending").status)
        val listed = VITA_NEXT.copy(packageName = catalog.player("eden-duo").packages.first())
        assertEquals("Held for the maintainer to check.", row(request.copy(app = listed), "held").status)
        assertEquals(
            "Held for review, because it's far from other owners' results.",
            row(submission("tears-of-the-kingdom"), "held").status,
        )
    }

    @Test
    fun writesNumbersWithoutTrailingZeros() {
        assertEquals("27.8", plainNumber(27.8))
        assertEquals("30", plainNumber(30.0))
        assertEquals("29.97", plainNumber(29.97))
    }

    @Test
    fun namesTheGamePlayerAndTargetWhenDone() {
        assertEquals("Tears of the Kingdom · Eden Duo · target 30 fps", doneContext(session(Step.Done), catalog))
        assertEquals(
            "Tears of the Kingdom · Eden Duo · target 29.97 fps",
            doneContext(session(Step.Done).copy(info = info.copy(targetFps = 29.97)), catalog),
        )
    }

    @Test
    fun groupsTheCustomDriversBySourceForTheGpu() {
        val groups = driverGroups(catalog, GpuGroup.ADRENO_740)
        assertEquals(listOf("K11MCH1 AdrenoTools drivers", "Mr. Purple Turnip"), groups.map { it.name })
        assertEquals(listOf("Mr. Purple Turnip T22", "Mr. Purple Turnip T21"), groups[1].choices.map { it.label })
    }

    private fun submission(game: String) =
        TypedSubmission(
            "s1",
            "d".repeat(64),
            "2026-12-11T20:15:30Z",
            "thor-pro",
            "Adreno 740",
            "b",
            "switch",
            "eden-duo",
            "1",
            game,
            30.0,
            "Standard",
            "Smart",
            emptyList(),
        )

    @Test
    fun listsSentSessionsWithTheirStatus() {
        val added = Instant.parse("2026-12-11T20:15:00Z").toEpochMilli()
        val failed = SentState.Failed("invalid_session")
        val waiting = SentState.Waiting(WaitReason.OFFLINE)
        val sent =
            listOf(
                Sent(submission("tears-of-the-kingdom"), failed, added, added),
                Sent(submission("gone-from-catalog").copy(id = "s2"), waiting, added, added),
            )
        assertEquals(
            listOf(
                SentRow(
                    "s1",
                    "Tears of the Kingdom",
                    "Eden Duo · 11 Dec 2026, 20:15",
                    statusText(failed),
                    canDiscard = true,
                ),
                SentRow(
                    "s2",
                    "gone-from-catalog",
                    "Eden Duo · 11 Dec 2026, 20:15",
                    statusText(waiting),
                    canDiscard = false,
                ),
            ),
            sentRows(sent, catalog, ZoneOffset.UTC),
        )
        assertTrue(canSendNow(SessionState(sent = sent)))
        assertFalse(canSendNow(SessionState(sent = sent, sending = true)))
        assertFalse(canSendNow(SessionState(sent = sent.take(1))))
    }

    @Test
    fun offersToSendALostSessionAgain() {
        val sent = submission("tears-of-the-kingdom")
        val row = sentRows(listOf(Sent(sent, SentState.Lost, 0, 0)), catalog, ZoneOffset.UTC).single()
        assertTrue(row.canResend)
        assertTrue(row.canDiscard)
        val pending = sentRows(listOf(Sent(sent, SentState.Received("pending"), 0, 0)), catalog, ZoneOffset.UTC)
        assertFalse(pending.single().canResend)
    }

    @Test
    fun offersToDiscardAnOutboxFileMuninnCantRead() {
        val row = unreadableRows(listOf("s9")).single()
        assertEquals("s9", row.id)
        assertTrue(row.canDiscard)
    }

    @Test
    fun saysWhenTheCatalogIsLoadingOrFailed() {
        assertEquals(null, catalogStatus(SessionState(data = io.github.theprismsystem.muninn.results.sample)))
        assertEquals(
            StatusMessage("Loading the driver catalog", "The first time takes a few seconds.", null),
            catalogStatus(SessionState(loading = true)),
        )
        assertEquals(catalogStatus(SessionState(loading = true)), catalogStatus(SessionState()))
        assertEquals(
            StatusMessage(
                "Couldn't load the driver catalog",
                "Muninn needs it to set up a session. Check the connection, then try again.",
                StatusAction.RETRY,
            ),
            catalogStatus(SessionState(catalogFailure = io.github.theprismsystem.muninn.data.Failure.UNREACHABLE)),
        )
        assertEquals(
            StatusMessage(
                "The driver catalog didn't finish downloading",
                "It came through damaged or cut off. Trying again usually fixes it.",
                StatusAction.RETRY,
            ),
            catalogStatus(SessionState(catalogFailure = io.github.theprismsystem.muninn.data.Failure.BAD_DATA)),
        )
        assertEquals(
            StatusMessage(
                "The driver catalog needs a newer version of Muninn",
                "Update the app to set up a session.",
                StatusAction.UPDATE,
            ),
            catalogStatus(SessionState(catalogFailure = io.github.theprismsystem.muninn.data.Failure.NEWER_FORMAT)),
        )
    }
}
