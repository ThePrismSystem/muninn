package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.RunCapture
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.capture.RunRequest
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.results.gameTitle
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.FlowAction
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.after
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** The recorder behind a recorded session, and what Record needs before it can use it. */
interface RunControl {
    val phase: StateFlow<RunPhase>

    /** Blocks while Shizuku answers, up to a second. */
    fun readiness(): RecordReadiness

    /** Arms a run of [request] and opens the player on the top screen; [view] is what the bar and panel show. */
    fun arm(
        request: RunRequest,
        view: RunView,
    )

    fun disarm()
}

/** What the bar over the game and the live panel on the bottom screen show for a run. */
data class RunView(
    val player: String,
    /** The player's catalog id, or its package when the catalog lacks it. The run bar's place is kept under it. */
    val playerId: String,
    val driver: String,
    val game: String,
    val targetFps: Double,
    val lines: List<RunLine>,
    val count: String,
    val sessionStartTempC: Double,
)

/** The run for the driver [session] is at; null when its player has left the catalog. */
fun runRequest(
    session: Session,
    catalog: Catalog,
): RunRequest? =
    catalog.players
        .find { it.id == session.info.player }
        ?.let { RunRequest(it.packages, session.info.targetFps, session.info.read) }

/** A recorded session that still has to open its player, when that player has left the catalog. */
fun Session.playerGone(catalog: Catalog): Boolean =
    entry == Entry.RECORDED &&
        (step is Step.Switch || step is Step.Playing) &&
        catalog.players.none { it.id == info.player }

fun runView(
    session: Session,
    catalog: Catalog,
): RunView =
    RunView(
        player = catalog.players.find { it.id == session.info.player }?.name ?: session.info.player,
        playerId = session.info.app?.packageName ?: session.info.player,
        driver = session.driverLabel(session.currentIndex(), catalog),
        game = catalog.gameTitle(session.info.console, session.info.game),
        targetFps = session.info.targetFps,
        lines = runLines(session, catalog),
        count = driverCount(session),
        sessionStartTempC = session.startTempC,
    )

/**
 * Keeps a recorded session's run in step with it: armed when the session starts playing a
 * driver or the owner opens the player again, disarmed when it stops playing or ends. Typed
 * sessions never touch it.
 */
internal class RecordedRuns(
    private val control: RunControl,
    private val io: CoroutineDispatcher,
) {
    val phase: StateFlow<RunPhase> get() = control.phase

    suspend fun readiness(): RecordReadiness = withContext(io) { control.readiness() }

    fun synced(
        before: Session,
        after: Session,
        action: SessionAction,
        catalog: Catalog?,
    ) {
        if (after.entry != Entry.RECORDED) return
        val playing = after.step is Step.Playing
        val request = catalog?.let { runRequest(after, it) }
        when {
            playing && (before.step !is Step.Playing || action == SessionAction.OpenPlayer) ->
                request?.let { control.arm(it, runView(after, catalog)) }
            before.step is Step.Playing && !playing -> control.disarm()
            else -> Unit
        }
    }

    /** [session] with [capture], when it was playing a recorded run; the run is disarmed either way. */
    fun captured(
        session: Session?,
        capture: RunCapture,
    ): Session? {
        control.disarm()
        val waiting = session?.takeIf { it.entry == Entry.RECORDED && it.step is Step.Playing }
        return waiting?.after(FlowAction.Captured(capture))
    }

    fun ended(session: Session) {
        if (session.entry == Entry.RECORDED) control.disarm()
    }
}
