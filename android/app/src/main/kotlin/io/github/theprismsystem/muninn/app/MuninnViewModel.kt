package io.github.theprismsystem.muninn.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.data.LiveSource
import io.github.theprismsystem.muninn.data.RefreshResult
import io.github.theprismsystem.muninn.data.SampleSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * The app's state: the data on screen, where it came from, and the back stack. It opens on
 * the cache or the sample, then checks for new results in the background.
 */
class MuninnViewModel(
    private val live: LiveSource,
    private val sample: SampleSource?,
    private val settings: Settings,
    detected: GpuGroup?,
    private val zone: ZoneId,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutableState = MutableStateFlow(initialState(settings, detected, sample != null))
    val state: StateFlow<AppState> = mutableState.asStateFlow()

    /** The load or refresh running now; one at a time. */
    private var job: Job? = null

    init {
        load()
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
        val (cached, checked) = withContext(io) { live.cached() to live.lastChecked() }
        cached?.let { show(DataState.Ready(it, sample = false, lastChecked = checked, failure = null)) }
    }

    private suspend fun refresh() {
        if (state.value.useSample) return
        when (val result = live.refresh()) {
            is RefreshResult.Updated ->
                show(
                    DataState.Ready(
                        result.data,
                        sample = false,
                        lastChecked = withContext(io) { live.lastChecked() },
                        failure = null,
                    ),
                )
            RefreshResult.Unchanged -> showCache()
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
