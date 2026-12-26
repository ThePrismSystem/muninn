package io.github.theprismsystem.muninn.app

import androidx.lifecycle.SavedStateHandle
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.Failure
import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.data.ThorModel
import io.github.theprismsystem.muninn.device.GameLibrary
import io.github.theprismsystem.muninn.device.InstalledApps
import io.github.theprismsystem.muninn.device.Reading
import io.github.theprismsystem.muninn.device.SettingsReader
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.FlowAction
import io.github.theprismsystem.muninn.session.Glitches
import io.github.theprismsystem.muninn.session.NumbersIssue
import io.github.theprismsystem.muninn.session.RequestedApp
import io.github.theprismsystem.muninn.session.Session
import io.github.theprismsystem.muninn.session.SettingChange
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.SetupIssue
import io.github.theprismsystem.muninn.session.setupIssues
import io.github.theprismsystem.muninn.session.withApp
import io.github.theprismsystem.muninn.session.withRead
import io.github.theprismsystem.muninn.submit.Sent
import kotlinx.coroutines.CoroutineDispatcher
import java.time.Clock
import kotlin.random.Random

/** What a session needs that tests replace: the shuffle, new ids, the time and the IO thread. */
data class SessionEnv(
    val random: Random,
    val newId: () -> String,
    val clock: Clock,
    val io: CoroutineDispatcher,
    /** Where requests to the API run, apart from the disk work on [io]. */
    val net: CoroutineDispatcher = io,
    /** Reads the Thor's performance mode, fan and clock caps. */
    val settings: SettingsReader,
    /** Reads the games the owner has run in a player, for the game picker. */
    val library: GameLibrary,
    /** Lists the installed apps, for one the catalog lacks. */
    val installed: InstalledApps,
    /** What Record keeps if Android ends the process. */
    val saved: SavedStateHandle,
)

/** The Record screens' state: the live catalog, the Thor, the setup, the session and the outbox. */
data class SessionState(
    val data: ResultsData? = null,
    val loading: Boolean = false,
    val catalogFailure: Failure? = null,
    val model: ThorModel? = null,
    val setup: Setup = Setup(),
    val installedVersion: String? = null,
    val issues: List<SetupIssue> = emptyList(),
    val setupOpen: Boolean = false,
    val session: Session? = null,
    val numbersIssues: List<NumbersIssue> = emptyList(),
    val tempC: Double? = null,
    val batteryPercent: Int? = null,
    val sent: List<Sent> = emptyList(),
    /** The ids of outbox files this version can't read. */
    val unreadable: List<String> = emptyList(),
    /** The phone's storage refused the last save, so the session lives only in memory for now. */
    val notSaved: Boolean = false,
    /** Muninn couldn't read the session in progress at launch and moved it aside. */
    val sessionSetAside: Boolean = false,
    /** The owner chose to run with settings Muninn can't read now; it lasts until this run is saved. */
    val unreadAllowed: Boolean = false,
    val sending: Boolean = false,
    /** Discard was pressed once on a session; the next press throws it away. */
    val confirmingDiscard: Boolean = false,
    /** What Record still needs before it can capture; null until it has been read. */
    val readiness: RecordReadiness? = null,
    /** The kind of session the open setup starts. */
    val setupEntry: Entry = Entry.TYPED,
    /** The recorded run, as the recorder has it. */
    val run: RunPhase = RunPhase.Idle,
    /** The Thor's settings as last read; null until read once. */
    val thor: Reading? = null,
    /** What has moved since the session's Start; a run won't start until this is empty. */
    val changes: List<SettingChange> = emptyList(),
    /** The games the setup's player lists as run; null until read. */
    val played: PlayedGames? = null,
    /** The installed apps that can load a custom driver; null until looked for. */
    val apps: List<RequestedApp>? = null,
) {
    /** The live catalog, with the app being recorded or set up as a player when it lacks it. */
    val catalog: Catalog? get() = data?.catalog?.withApp(if (session == null) setup.app else session.info.app)
}

sealed interface SessionAction {
    /** A change to the setup, applied to the setup as it stands when the change runs. */
    class Edit(
        val change: (Setup) -> Setup,
    ) : SessionAction

    data class OpenSetup(
        val entry: Entry,
    ) : SessionAction

    data object CloseSetup : SessionAction

    data object Start : SessionAction

    data object Ready : SessionAction

    data object SkipWait : SessionAction

    data class Save(
        val average: String,
        val low: String,
        val glitches: Glitches?,
    ) : SessionAction

    data object EndEarly : SessionAction

    data class ChangeAnswer(
        val index: Int,
    ) : SessionAction

    data object Back : SessionAction

    data object Submit : SessionAction

    /** The first press of Discard during a session, which asks for a second. */
    data object AskDiscard : SessionAction

    data object Discard : SessionAction

    data object SendNow : SessionAction

    data object RetryCatalog : SessionAction

    /** Reads something from the Thor and leaves the session alone. */
    sealed interface Read : SessionAction

    /** Reads the temperature, battery, installed player and the Thor's settings again. */
    data object ReadDevice : Read

    /** Reads again, calling ClusterTune even before it has let Muninn in, which opens its prompt. */
    data object AskClusterTune : Read

    /** Looks through the installed apps for ones that can load a custom driver. */
    data object FindApps : Read

    data class DiscardSent(
        val id: String,
    ) : SessionAction

    /** Sends a lost session again, under a new id. */
    data class ResendSent(
        val id: String,
    ) : SessionAction

    /** Lets the run under way start though a setting read at Start can't be read now. */
    data object RunAnyway : SessionAction

    /** Opens the player again for the recorded run under way, arming it if it isn't. */
    data object OpenPlayer : SessionAction

    data class Answer(
        val glitches: Glitches,
    ) : SessionAction

    data object Crashed : SessionAction

    data object Again : SessionAction

    /** Back on a screen that needs an answer: it stays. */
    data object Stay : SessionAction
}

internal fun SessionState.checked(): SessionState {
    val capture =
        SetupIssue.CaptureNotReady.takeIf {
            setupEntry == Entry.RECORDED && readiness != RecordReadiness.READY
        }
    val chosen = setup.withRead(thor?.settings)
    return copy(issues = setupIssues(chosen, catalog, model, installedVersion) + listOfNotNull(capture))
}

/** The flow's own action for one of the owner's, with the temperature read now. */
internal fun SessionAction.toFlow(tempC: Double): FlowAction? =
    when (this) {
        SessionAction.Ready -> FlowAction.Ready(tempC)
        SessionAction.SkipWait -> FlowAction.SkipWait(tempC)
        is SessionAction.Save -> FlowAction.Save(average, low, glitches, tempC)
        SessionAction.EndEarly -> FlowAction.EndEarly
        is SessionAction.ChangeAnswer -> FlowAction.ChangeAnswer(index)
        SessionAction.Back -> FlowAction.Back
        is SessionAction.Answer -> FlowAction.Answer(glitches)
        SessionAction.Crashed -> FlowAction.Crashed
        SessionAction.Again -> FlowAction.Again
        else -> null
    }
