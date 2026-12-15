package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.capture.RunCapture
import org.junit.Test
import kotlin.test.assertEquals

private const val FRAME_NS = 16_666_667L

class RecordedFlowTest {
    private val k11 = CustomDriver("k11mch1", "v26.1.0")
    private val purple = CustomDriver("purple-turnip", "T22")
    private val stock = StockDriver("V@0762.10")
    private val info =
        SessionInfo("switch", "eden-duo", "alpha-quest", 30.0, "Standard", "Smart", "thor-pro", "Adreno 740", "b", "1")
    private val minute = (1L..3_600L).map { it * FRAME_NS }
    private val complete = RunCapture(34.0, 36.5, minute, gaps = 0)
    private val short = complete.copy(frameTimesNs = minute.take(1_000))
    private val gapped = complete.copy(gaps = 2)
    private val lost = RunCapture(34.0, 36.5, emptyList(), gaps = 0, shizukuLost = true)

    private val session =
        Session("id", info, listOf(k11, purple, stock), 33.8, emptyList(), Step.Switch(0), Entry.RECORDED)

    private fun Session.captured(capture: RunCapture = complete) =
        after(FlowAction.SkipWait(34.0)).after(FlowAction.Captured(capture))

    private fun Session.recorded(glitches: Glitches = Glitches.NONE) = captured().after(FlowAction.Answer(glitches))

    @Test
    fun capturedMovesPlayingToCaptured() {
        val playing = session.after(FlowAction.Ready(33.8))
        assertEquals(Step.Playing(0, 33.8), playing.step)
        assertEquals(Step.Captured(0, complete), playing.after(FlowAction.Captured(complete)).step)
    }

    @Test
    fun answeringACompleteCaptureAddsTheRunAndMovesOn() {
        val next = session.captured().after(FlowAction.Answer(Glitches.MINOR))
        assertEquals(listOf<Run>(RecordedRun(k11, 0, 34.0, 36.5, Glitches.MINOR, minute)), next.runs)
        assertEquals(Step.Switch(1), next.step)
    }

    @Test
    fun answerOnAnIncompleteCaptureChangesNothing() {
        listOf(short, gapped, lost).forEach { capture ->
            val captured = session.captured(capture)
            assertEquals(captured, captured.after(FlowAction.Answer(Glitches.NONE)))
        }
    }

    @Test
    fun crashedAddsTheRunWithWhateverItCaptured() {
        val next = session.captured(short).after(FlowAction.Crashed)
        assertEquals(listOf<Run>(RecordedRun(k11, 0, 34.0, 36.5, Glitches.CRASHED, short.frameTimesNs)), next.runs)
        assertEquals(Step.Switch(1), next.step)
    }

    @Test
    fun againWaitsForTheCooldownBeforeTheSameDriver() {
        val again = session.captured(short).after(FlowAction.Again)
        assertEquals(Step.Switch(0, again = true), again.step)
        assertEquals(again, again.after(FlowAction.Ready(35.8)))
        assertEquals(Step.Playing(0, 34.8, again = true), again.after(FlowAction.Ready(34.8)).step)
    }

    @Test
    fun backFromARunRecordedAgainStillWaitsForTheCooldown() {
        val again = session.captured(short).after(FlowAction.Again)
        val back = again.after(FlowAction.Ready(34.8)).after(FlowAction.Back)
        assertEquals(Step.Switch(0, again = true), back.step)
        assertEquals(back, back.after(FlowAction.Ready(35.8)))
    }

    @Test
    fun answersWithNoCaptureWaitingChangeNothing() {
        val playing = session.after(FlowAction.Ready(33.8))
        val done = session.recorded().recorded().recorded()
        listOf(session, playing, done).forEach { at ->
            listOf(FlowAction.Answer(Glitches.NONE), FlowAction.Crashed, FlowAction.Again).forEach { action ->
                assertEquals(at, at.after(action))
            }
        }
    }

    @Test
    fun theLastAnswerEndsTheSession() {
        val done = session.recorded().recorded().recorded()
        assertEquals(Step.Done, done.step)
        assertEquals(listOf(0, 1, 2), done.runs.map { it.order })
    }

    @Test
    fun changingARecordedAnswerKeepsItsFrames() {
        val done = session.recorded().recorded().recorded(Glitches.MINOR)
        val editing = done.after(FlowAction.ChangeAnswer(2))
        assertEquals(Step.Edit(2), editing.step)
        val changed = editing.after(FlowAction.Answer(Glitches.MAJOR))
        assertEquals(Step.Done, changed.step)
        assertEquals(RecordedRun(stock, 2, 34.0, 36.5, Glitches.MAJOR, minute), changed.runs[2])
    }

    @Test
    fun aCrashedRecordedRunCantBeChanged() {
        // A gapped capture covers the minute too, so the frames alone can't tell it from a whole one.
        listOf(short, gapped, lost).forEach { capture ->
            val done =
                session
                    .recorded()
                    .recorded()
                    .captured(capture)
                    .after(FlowAction.Crashed)
            assertEquals(Step.Done, done.step)
            assertEquals(done, done.after(FlowAction.ChangeAnswer(2)))
        }
    }

    @Test
    fun aCompleteCaptureSavedAsCrashedCanBeChanged() {
        val done = session.recorded().recorded().recorded(Glitches.CRASHED)
        assertEquals(Step.Done, done.step)
        val changed = done.after(FlowAction.ChangeAnswer(2)).after(FlowAction.Answer(Glitches.NONE))
        assertEquals(Glitches.NONE, changed.runs[2].glitches)
        assertEquals(Step.Done, changed.step)
    }

    @Test
    fun endingEarlyDropsTheCapturedAttempt() {
        val captured = session.recorded().recorded(Glitches.MINOR).captured(short)
        val ended = captured.after(FlowAction.EndEarly)
        assertEquals(Step.Done, ended.step)
        assertEquals(2, ended.runs.size)
    }

    @Test
    fun capturedOutsidePlayingChangesNothing() {
        assertEquals(session, session.after(FlowAction.Captured(complete)))
        val captured = session.captured()
        assertEquals(captured, captured.after(FlowAction.Captured(complete)))
    }

    @Test
    fun typedAndRecordedActionsStayInTheirOwnSessions() {
        val playing = session.after(FlowAction.SkipWait(34.0))
        assertEquals(playing, playing.after(FlowAction.Save("30", "", Glitches.NONE, 36.0)))
        val typed = session.copy(entry = Entry.TYPED).after(FlowAction.SkipWait(34.0))
        assertEquals(typed, typed.after(FlowAction.Captured(complete)))
        assertEquals(typed, typed.after(FlowAction.Answer(Glitches.NONE)))
        assertEquals(typed, typed.after(FlowAction.Crashed))
        assertEquals(typed, typed.after(FlowAction.Again))
    }
}
