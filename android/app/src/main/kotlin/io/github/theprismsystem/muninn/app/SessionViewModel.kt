package io.github.theprismsystem.muninn.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.RefreshResult
import io.github.theprismsystem.muninn.device.DeviceFacts
import io.github.theprismsystem.muninn.device.driverApps
import io.github.theprismsystem.muninn.session.Entry
import io.github.theprismsystem.muninn.session.SessionStore
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.after
import io.github.theprismsystem.muninn.session.detectModel
import io.github.theprismsystem.muninn.session.numbersIssues
import io.github.theprismsystem.muninn.session.ready
import io.github.theprismsystem.muninn.session.sessionInfo
import io.github.theprismsystem.muninn.session.startSession
import io.github.theprismsystem.muninn.session.stockDriverVersion
import io.github.theprismsystem.muninn.session.toSubmission
import io.github.theprismsystem.muninn.session.withApp
import io.github.theprismsystem.muninn.session.withRead
import io.github.theprismsystem.muninn.session.withStockVersion
import io.github.theprismsystem.muninn.submit.Outbox
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException

/** The version of the setup's player on this Thor, or of its app when the catalog lacks it. */
private fun DeviceFacts.installedFor(
    setup: Setup,
    catalog: Catalog?,
): String? =
    catalog
        ?.withApp(setup.app)
        ?.players
        ?.find { it.id == setup.player }
        ?.let { installedVersion(it.packages) }

/**
 * Runs a write to the phone's storage. When the storage refuses it, as a full disk does, the
 * session goes on in memory and Record says it isn't saved, rather than Muninn closing.
 */
private suspend fun MutableStateFlow<SessionState>.written(
    io: CoroutineDispatcher,
    write: () -> Unit,
): Boolean {
    val ok =
        try {
            withContext(io) { write() }
            true
        } catch (_: IOException) {
            false
        }
    update { it.copy(notSaved = !ok) }
    return ok
}

private const val SETUP_KEY = "setup"

/** The part of Record's state that survives the process: the setup screen and what it holds. */
@Serializable
private data class SavedSetup(
    val setup: Setup,
    val open: Boolean,
    val entry: Entry,
)

private fun SessionState.restoredFrom(saved: SavedStateHandle): SessionState {
    val setup = saved.get<String>(SETUP_KEY)?.let(::savedSetup) ?: return this
    return copy(setup = setup.setup, setupOpen = setup.open, setupEntry = setup.entry)
}

private fun savedSetup(text: String): SavedSetup? =
    try {
        SAVED_JSON.decodeFromString(SavedSetup.serializer(), text)
    } catch (_: IllegalArgumentException) {
        null
    }

/**
 * Runs typed and recorded sessions and the outbox. It builds against the live catalog, never the sample,
 * since the API checks every id against the published one. Session actions run one at a time;
 * sending runs on its own, so a slow network never holds them up.
 */
class SessionViewModel(
    private val live: LiveSource,
    private val facts: DeviceFacts,
    private val store: SessionStore,
    private val outbox: Outbox,
    private val env: SessionEnv,
    runs: RunControl,
) : ViewModel() {
    private val mutable = MutableStateFlow(SessionState(loading = true).restoredFrom(env.saved))
    val state: StateFlow<SessionState> = mutable.asStateFlow()
    private val lock = Mutex()
    private val sendLock = Mutex()
    private val recorded = RecordedRuns(runs, env.io)
    private val thor = ThorWatch(env.settings)
    private val shelf = GameShelf(env.library, env.io, viewModelScope, mutable)

    init {
        // Record takes whatever catalog the shared source holds, whichever screen fetched it.
        viewModelScope.launch {
            live.data.filterNotNull().collect { data ->
                val model =
                    withContext(env.io) {
                        detectModel(facts.socModel(), facts.totalMemBytes(), data.catalog.thorModels)
                    }
                mutable.update {
                    it.copy(data = data, model = model ?: it.model, loading = false, catalogFailure = null).checked()
                }
            }
        }
        // The setup in progress outlives the process, which Android may end while the owner checks the player.
        viewModelScope.launch {
            state.map { SavedSetup(it.setup, it.setupOpen, it.setupEntry) }.distinctUntilChanged().collect {
                env.saved[SETUP_KEY] = SAVED_JSON.encodeToString(SavedSetup.serializer(), it)
            }
        }
        launch {
            val saved = withContext(env.io) { store.read() }
            mutable.update { it.copy(session = saved.session, sessionSetAside = saved.setAside) }
            loadCatalog()
        }
        act(SessionAction.ReadDevice)
        launch(sendLock) { sync() }
        // A capture can end while Muninn is away; it's taken once the session has loaded.
        viewModelScope.launch {
            recorded.phase.collect { phase ->
                mutable.update { it.copy(run = phase) }
                if (phase is RunPhase.Finished) {
                    lock.withLock {
                        recorded.captured(state.value.session, phase.capture)?.let { next ->
                            mutable.written(env.io) { store.save(next) }
                            mutable.update { it.copy(session = next) }
                        }
                    }
                }
            }
        }
    }

    /** Runs [block] after the work already queued on [on]: session actions, or the outbox's on its own lock. */
    private fun launch(
        on: Mutex = lock,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch { on.withLock { block() } }
    }

    fun act(action: SessionAction) {
        when (action) {
            is SessionAction.Edit -> launch { edit(action.change) }
            is SessionAction.OpenSetup ->
                mutable.update { it.copy(setupOpen = true, setupEntry = action.entry).checked() }
            SessionAction.CloseSetup -> mutable.update { it.copy(setupOpen = false) }
            SessionAction.Start -> launch { start() }
            SessionAction.Submit -> launch { finish(submit = true) }
            SessionAction.AskDiscard -> mutable.update { it.copy(confirmingDiscard = it.session != null) }
            SessionAction.Discard -> launch { finish(submit = false) }
            SessionAction.SendNow, is SessionAction.ResendSent ->
                launch(sendLock) { sync(resend = (action as? SessionAction.ResendSent)?.id) }
            SessionAction.RetryCatalog -> launch { loadCatalog() }
            is SessionAction.Read -> read(action)
            is SessionAction.DiscardSent ->
                launch(sendLock) {
                    val (sent, unreadable) =
                        withContext(env.io) { outbox.discard(action.id).let { outbox.all() to outbox.unreadable() } }
                    mutable.update { it.copy(sent = sent, unreadable = unreadable) }
                }
            else -> launch { flow(action) }
        }
    }

    private fun read(action: SessionAction.Read) {
        if (action == SessionAction.FindApps) {
            viewModelScope.launch {
                val apps = withContext(env.io) { driverApps(env.installed.launchable()) }
                mutable.update { it.copy(apps = apps) }
            }
            return
        }
        launch { readDevice(ask = action == SessionAction.AskClusterTune) }
        // Record asks on every return, and the owner may have played a new game meanwhile.
        shelf.refresh(again = true)
        // Outside the session lock: Shizuku can take a second to answer.
        viewModelScope.launch {
            val readiness = recorded.readiness()
            mutable.update { it.copy(readiness = readiness).checked() }
        }
    }

    /**
     * Reads the cached catalog, then always checks for a newer one: the results screens skip
     * that check while they show the sample, and Record must not fall behind the published
     * catalog. What either brings arrives through [LiveSource.data]. A failed check matters only
     * when there is no catalog at all.
     */
    private suspend fun loadCatalog() {
        mutable.update { it.copy(loading = true, catalogFailure = null) }
        live.current()
        val failure = (live.refresh() as? RefreshResult.Failed)?.failure
        mutable.update {
            it.copy(loading = false, catalogFailure = failure.takeIf { live.data.value == null }).checked()
        }
    }

    private suspend fun edit(change: (Setup) -> Setup) {
        val setup = change(state.value.setup)
        val installed = withContext(env.io) { facts.installedFor(setup, state.value.data?.catalog) }
        mutable.update { it.copy(setup = setup, installedVersion = installed).checked() }
        shelf.refresh()
    }

    private suspend fun readDevice(ask: Boolean) {
        val now = state.value
        val installed = withContext(env.io) { facts.installedFor(now.setup, now.data?.catalog) }
        val (temp, battery) = withContext(env.io) { facts.batteryTempC() to facts.batteryPercent() }
        val reading = thor.read(ask)
        mutable.update {
            it
                .copy(
                    tempC = temp,
                    batteryPercent = battery,
                    installedVersion = installed,
                    thor = reading,
                    changes = thor.changes(it.session, reading, it.unreadAllowed),
                ).checked()
        }
    }

    /** Reads the Thor once more, so the session keeps the settings as they are at Start. */
    private suspend fun start() {
        val reading = thor.read()
        mutable.update { it.copy(thor = reading).checked() }
        val now = state.value
        val model = now.model
        val ready =
            now.setup
                .withRead(reading.settings)
                .ready()
                ?.takeIf { now.issues.isEmpty() }
        if (now.session != null || model == null || ready == null) return
        val session =
            withContext(env.io) {
                val build = facts.androidBuild()
                val info = sessionInfo(ready, reading.settings, model, build, now.installedVersion.orEmpty())
                val drivers = withStockVersion(now.setup.drivers) { stockDriverVersion(facts.glVersion()) }
                startSession(env.newId(), info, drivers, env.random, facts.batteryTempC())
                    .copy(entry = now.setupEntry)
            }
        mutable.written(env.io) { store.save(session) }
        mutable.update {
            it.copy(session = session, setupOpen = false, numbersIssues = emptyList(), sessionSetAside = false)
        }
    }

    private suspend fun flow(action: SessionAction) {
        val session = state.value.session ?: return
        // Each run starts only with the Thor set as it was at Start. Run anyway reads it again,
        // letting settings Muninn can't read now pass until this run is saved.
        val runAnyway = action == SessionAction.RunAnyway
        if (action in RUN_STARTS || runAnyway) {
            val allowUnread = state.value.unreadAllowed || runAnyway
            val reading = thor.read()
            val changes = thor.changes(session, reading, allowUnread)
            mutable.update { it.copy(thor = reading, changes = changes, unreadAllowed = allowUnread) }
            if (changes.isNotEmpty() || runAnyway) return
        }
        val temp = withContext(env.io) { facts.batteryTempC() }
        val next = action.toFlow(temp)?.let(session::after) ?: session
        val issues = (action as? SessionAction.Save)?.let { numbersIssues(it.average, it.low, it.glitches) }.orEmpty()
        if (next != session) mutable.written(env.io) { store.save(next) }
        // Run anyway lasts until the run under way is saved; the next run checks again.
        val saved = next.runs.size != session.runs.size
        mutable.update {
            it.copy(
                session = next,
                numbersIssues = issues,
                tempC = temp,
                confirmingDiscard = false,
                unreadAllowed = it.unreadAllowed && !saved,
            )
        }
        recorded.synced(session, next, action, state.value.catalog)
    }

    /** Ends the session: into the outbox and sent when [submit], else thrown away. */
    private suspend fun finish(submit: Boolean) {
        val session = state.value.session
        // A session that left Done (an answer being changed) isn't finished, so Submit keeps it.
        if (session == null || submit && session.step != Step.Done) return
        if (submit && !mutable.written(env.io) { outbox.add(session.toSubmission()) }) return
        withContext(env.io) { store.clear() }
        recorded.ended(session)
        mutable.update {
            it.copy(session = null, numbersIssues = emptyList(), confirmingDiscard = false, changes = emptyList())
        }
        if (submit) launch(sendLock) { sync() }
    }

    /**
     * Sends what waits and checks what was sent, after putting the lost session [resend] back to
     * wait under a new id. The outbox keeps every failure to itself.
     */
    private suspend fun sync(resend: String? = null) {
        mutable.update { it.copy(sending = true) }
        val (sent, unreadable) =
            withContext(env.net) {
                resend?.let { outbox.resend(it, env.newId()) }
                outbox.sendWaiting()
                outbox.refreshStatuses() to outbox.unreadable()
            }
        mutable.update { it.copy(sent = sent, unreadable = unreadable, sending = false) }
    }
}
