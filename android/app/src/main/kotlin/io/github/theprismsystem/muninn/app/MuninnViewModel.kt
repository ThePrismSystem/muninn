package io.github.theprismsystem.muninn.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.RefreshResult
import io.github.theprismsystem.muninn.data.ResultsData
import io.github.theprismsystem.muninn.data.SampleSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.ZoneId

private const val STACK_KEY = "stack"
private val STACK_SERIALIZER = ListSerializer(Screen.serializer())

/** How the view models keep their state in a SavedStateHandle; an app update may add fields. */
internal val SAVED_JSON = Json { ignoreUnknownKeys = true }

/** What the results view model runs on: the zone for its dates, its disk dispatcher, and what outlives the process. */
class ResultsEnv(
    val zone: ZoneId,
    val io: CoroutineDispatcher = Dispatchers.IO,
    val saved: SavedStateHandle,
)

private fun SavedStateHandle.savedStack(): List<Screen>? =
    get<String>(STACK_KEY)?.let {
        try {
            SAVED_JSON.decodeFromString(STACK_SERIALIZER, it).takeIf { stack -> stack.isNotEmpty() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

/**
 * The app's state: the data on screen, where it came from, and the back stack. It opens on
 * the cache or the sample, then checks for new results in the background.
 */
class MuninnViewModel(
    private val live: LiveSource,
    private val sample: SampleSource?,
    private val settings: Settings,
    detected: GpuGroup?,
    env: ResultsEnv,
) : ViewModel() {
    private val zone = env.zone
    private val io = env.io
    private val saved = env.saved
    private val mutableState =
        MutableStateFlow(
            initialState(settings, detected, sample != null).let { it.copy(stack = saved.savedStack() ?: it.stack) },
        )
    val state: StateFlow<AppState> = mutableState.asStateFlow()

    /** The load or refresh running now; one at a time. */
    private var job: Job? = null

    init {
        load()
        // Android can end the process while the owner plays; the screens come back as they were.
        viewModelScope.launch {
            state.map { it.stack }.distinctUntilChanged().collect {
                saved[STACK_KEY] = SAVED_JSON.encodeToString(STACK_SERIALIZER, it)
            }
        }
    }

    fun act(action: Action) {
        when (action) {
            Action.Refresh -> if (job?.isActive != true) job = viewModelScope.launch { retry() }
            is Action.UseSample -> useSample(action.on)
            is Action.ChooseGroup -> {
                settings.group = action.group
                navigate(action)
            }
            else -> navigate(action)
        }
    }

    private fun navigate(action: Action) {
        mutableState.update { it.after(action, zone) }
        rememberPlayer()
    }

    private fun show(ready: DataState.Ready) {
        mutableState.update { it.showing(ready, zone) }
        rememberPlayer()
    }

    private fun rememberPlayer() {
        val player = state.value.top as? Screen.Player ?: return
        val key = player.console to player.player
        if (settings.lastViewed != key) settings.lastViewed = key
    }

    private fun useSample(on: Boolean) {
        if (sample == null || state.value.useSample == on) return
        settings.useSample = on
        mutableState.update { it.copy(useSample = on, data = DataState.Loading) }
        load()
    }

    private fun load() {
        job?.cancel()
        job =
            viewModelScope.launch {
                val source = sample?.takeIf { state.value.useSample }
                if (source == null) {
                    showCache()
                    refresh()
                } else {
                    show(
                        DataState.Ready(
                            withContext(io) { source.load() },
                            sample = true,
                            lastChecked = null,
                            failure = null,
                        ),
                    )
                }
            }
    }

    /** "Try again" and "Check now": a failure gives way to loading while the check runs. */
    private suspend fun retry() {
        mutableState.update { if (it.data is DataState.Failed) it.copy(data = DataState.Loading) else it }
        refresh()
    }

    private suspend fun showCache() {
        live.current()?.let { showLive(it) }
    }

    private suspend fun showLive(data: ResultsData) {
        val checked = withContext(io) { live.lastChecked() }
        show(DataState.Ready(data, sample = false, lastChecked = checked, failure = null))
    }

    private suspend fun refresh() {
        if (state.value.useSample) return
        when (val result = live.refresh()) {
            is RefreshResult.Updated -> showLive(result.data)
            is RefreshResult.Unchanged -> showLive(result.data)
            is RefreshResult.Failed ->
                mutableState.update {
                    it.copy(
                        data =
                            (it.data as? DataState.Ready)?.copy(failure = result.failure)
                                ?: DataState.Failed(result.failure),
                    )
                }
        }
    }
}
