package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.Phase
import io.github.theprismsystem.muninn.bench.contract.STOCK_ID
import java.io.File

/** Loads one driver in a fresh process: null dir and library for the phone's own driver. */
typealias Visit = suspend (dir: File?, libraryName: String?) -> CheckOutcome

private const val PROGRESS_STEP = 1L shl 20

/**
 * Load-checks the phone's own driver, then each package: downloads and unpacks it unless the
 * same zip is kept, and loads it unless that zip was checked before. Reports every driver's
 * state after each change, stock first.
 */
class CheckQueue(
    private val store: Packages,
    private val canLoadCustom: Boolean,
    private val visit: Visit,
    private val report: (List<PackageState>) -> Unit,
) {
    private val states = LinkedHashMap<String, PackageState>()

    suspend fun run(packages: List<PackageRef>) {
        states.clear()
        states[STOCK_ID] = PackageState(STOCK_ID, null, Phase.WAITING)
        packages.forEach { states[it.id] = PackageState(it.id, it, Phase.WAITING) }
        report(states.values.toList())

        publish(states.getValue(STOCK_ID).copy(phase = Phase.CHECKING))
        publish(states.getValue(STOCK_ID).copy(phase = Phase.DONE, outcome = visit(null, null)))
        packages.forEach { check(it) }
    }

    private suspend fun check(ref: PackageRef) {
        val waiting = states.getValue(ref.id)
        val kept = store.outcome(ref)
        val outcome =
            when {
                !canLoadCustom -> CheckOutcome.Fails("custom drivers load only on an arm64 Adreno phone")
                kept != null -> kept
                else -> prepareAndLoad(ref, waiting)
            }
        publish(waiting.copy(phase = Phase.DONE, outcome = outcome))
    }

    private suspend fun prepareAndLoad(
        ref: PackageRef,
        waiting: PackageState,
    ): CheckOutcome {
        publish(waiting.copy(phase = Phase.DOWNLOADING))
        var reported = 0L
        val prepared =
            store.prepare(ref) { bytes ->
                // One report a megabyte is plenty for a progress line.
                if (bytes - reported >= PROGRESS_STEP) {
                    reported = bytes
                    publish(waiting.copy(phase = Phase.DOWNLOADING, downloadedBytes = bytes))
                }
            }
        return when (prepared) {
            is Prepared.Failed -> CheckOutcome.Fails(prepared.reason)
            is Prepared.Ready -> {
                publish(waiting.copy(phase = Phase.CHECKING, downloadedBytes = reported))
                visit(prepared.dir, prepared.libraryName).also { store.record(ref, it) }
            }
        }
    }

    private fun publish(state: PackageState) {
        states[state.id] = state
        report(states.values.toList())
    }
}
