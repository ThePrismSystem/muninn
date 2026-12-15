package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.capture.RunPhase
import io.github.theprismsystem.muninn.capture.RunRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Records what the session asks of its runs; tests move [phases] themselves. */
internal class FakeRunControl : RunControl {
    val phases = MutableStateFlow<RunPhase>(RunPhase.Idle)
    override val phase: StateFlow<RunPhase> = phases
    var ready = RecordReadiness.READY
    val armed = mutableListOf<Pair<RunRequest, RunView>>()
    var disarms = 0

    override fun readiness() = ready

    override fun arm(
        request: RunRequest,
        view: RunView,
    ) {
        armed += request to view
        phases.value = RunPhase.Armed
    }

    override fun disarm() {
        disarms += 1
        phases.value = RunPhase.Idle
    }
}
