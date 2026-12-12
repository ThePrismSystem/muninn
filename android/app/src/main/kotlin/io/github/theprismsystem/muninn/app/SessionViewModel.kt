package io.github.theprismsystem.muninn.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.RefreshResult
import io.github.theprismsystem.muninn.device.DeviceFacts
import io.github.theprismsystem.muninn.session.SessionStore
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.Step
import io.github.theprismsystem.muninn.session.UNREAD_STOCK
import io.github.theprismsystem.muninn.session.after
import io.github.theprismsystem.muninn.session.detectModel
import io.github.theprismsystem.muninn.session.numbersIssues
import io.github.theprismsystem.muninn.session.sessionInfo
import io.github.theprismsystem.muninn.session.startSession
import io.github.theprismsystem.muninn.session.stockDriverVersion
import io.github.theprismsystem.muninn.session.toSubmission
import io.github.theprismsystem.muninn.session.withStockVersion
import io.github.theprismsystem.muninn.submit.Outbox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Runs typed sessions and the outbox. It builds against the live catalog, never the sample,
 * since the API checks every id against the published one. Session actions run one at a time;
 * sending runs on its own, so a slow network never holds them up.
 */
class SessionViewModel(
    private val live: LiveSource,
    private val facts: DeviceFacts,
    private val store: SessionStore,
    private val outbox: Outbox,
    private val env: SessionEnv,
) : ViewModel() {
    private val mutable = MutableStateFlow(SessionState(loading = true))
    val state: StateFlow<SessionState> = mutable.asStateFlow()
    private val lock = Mutex()
    private val sendLock = Mutex()

    init {
        launch {
            val session = withContext(env.io) { store.load() }
            mutable.update { it.copy(session = session) }
            loadCatalog()
            readDevice()
        }
        launch(sendLock) { sync() }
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
            SessionAction.OpenSetup -> mutable.update { it.copy(setupOpen = true) }
            SessionAction.CloseSetup -> mutable.update { it.copy(setupOpen = false) }
            SessionAction.Start -> launch { start() }
            SessionAction.Submit -> launch { finish(submit = true) }
            SessionAction.AskDiscard -> mutable.update { it.copy(confirmingDiscard = it.session != null) }
            SessionAction.Discard -> launch { finish(submit = false) }
            SessionAction.SendNow -> launch(sendLock) { sync() }
            SessionAction.RetryCatalog -> launch { loadCatalog() }
            SessionAction.ReadDevice -> launch { readDevice() }
            is SessionAction.DiscardSent ->
                launch(sendLock) {
                    val sent = withContext(env.io) { outbox.discard(action.id).let { outbox.all() } }
                    mutable.update { it.copy(sent = sent) }
                }
            else -> launch { flow(action) }
        }
    }

    private suspend fun loadCatalog() {
        mutable.update { it.copy(loading = true, catalogFailure = null) }
        val cached = withContext(env.io) { live.cached() }
        val result = if (cached != null) RefreshResult.Updated(cached) else live.refresh()
        val data =
            when (result) {
                is RefreshResult.Updated -> result.data
                RefreshResult.Unchanged -> withContext(env.io) { live.cached() }
                is RefreshResult.Failed -> null
            }
        val model =
            data?.let {
                withContext(env.io) { detectModel(facts.socModel(), facts.totalMemBytes(), it.catalog.thorModels) }
            }
        mutable.update {
            it
                .copy(
                    data = data ?: it.data,
                    model = model ?: it.model,
                    loading = false,
                    catalogFailure = (result as? RefreshResult.Failed)?.failure,
                ).checked()
        }
    }

    private suspend fun installedFor(setup: Setup): String? {
        val player =
            state.value.data
                ?.catalog
                ?.players
                ?.find { it.id == setup.player }
        return player?.let { withContext(env.io) { facts.installedVersion(it.packages) } }
    }

    private suspend fun edit(change: (Setup) -> Setup) {
        val setup = change(state.value.setup)
        val installed = installedFor(setup)
        mutable.update { it.copy(setup = setup, installedVersion = installed).checked() }
    }

    private suspend fun readDevice() {
        val installed = installedFor(state.value.setup)
        val (temp, battery) = withContext(env.io) { facts.batteryTempC() to facts.batteryPercent() }
        mutable.update { it.copy(tempC = temp, batteryPercent = battery, installedVersion = installed).checked() }
    }

    private suspend fun start() {
        val now = state.value
        val model = now.model
        if (now.session != null || now.issues.isNotEmpty() || model == null) return
        val session =
            withContext(env.io) {
                val stock = if (UNREAD_STOCK in now.setup.drivers) stockDriverVersion(facts.glVersion()) else ""
                val info = sessionInfo(now.setup, model, facts.androidBuild(), now.installedVersion.orEmpty())
                val drivers = withStockVersion(now.setup.drivers, stock)
                startSession(env.newId(), info, drivers, env.random, facts.batteryTempC()).also(store::save)
            }
        mutable.update { it.copy(session = session, setupOpen = false, numbersIssues = emptyList()) }
    }

    private suspend fun flow(action: SessionAction) {
        val session = state.value.session ?: return
        val temp = withContext(env.io) { facts.batteryTempC() }
        val next = action.toFlow(temp)?.let(session::after) ?: session
        val issues = (action as? SessionAction.Save)?.let { numbersIssues(it.average, it.low, it.glitches) }.orEmpty()
        if (next != session) withContext(env.io) { store.save(next) }
        mutable.update { it.copy(session = next, numbersIssues = issues, tempC = temp, confirmingDiscard = false) }
    }

    /** Ends the session: into the outbox and sent when [submit], else thrown away. */
    private suspend fun finish(submit: Boolean) {
        val session = state.value.session
        // A session that left Done (an answer being changed) isn't finished, so Submit keeps it.
        if (session == null || submit && session.step != Step.Done) return
        withContext(env.io) {
            if (submit) outbox.add(session.toSubmission())
            store.clear()
        }
        mutable.update { it.copy(session = null, numbersIssues = emptyList(), confirmingDiscard = false) }
        if (submit) launch(sendLock) { sync() }
    }

    /** Sends what waits and checks what was sent. The outbox keeps every failure to itself. */
    private suspend fun sync() {
        mutable.update { it.copy(sending = true) }
        val sent =
            withContext(env.net) {
                outbox.sendWaiting()
                outbox.refreshStatuses()
            }
        mutable.update { it.copy(sent = sent, sending = false) }
    }
}
