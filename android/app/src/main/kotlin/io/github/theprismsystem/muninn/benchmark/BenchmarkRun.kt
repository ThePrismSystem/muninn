package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription

/**
 * The visits a benchmark makes: the phone's own driver, each package Muninn Bench found loads,
 * in its report's order, then the phone's own driver again. The two stock visits should match,
 * which shows the driver caches were emptied between visits.
 */
fun benchmarkVisits(
    report: BenchReport?,
    work: WorkDescription = WorkDescription(),
): List<SceneVisit> {
    val loading =
        report
            ?.packages
            .orEmpty()
            .filter { it.outcome is CheckOutcome.Loads }
            .mapNotNull { it.ref }
    val drivers = listOf<PackageRef?>(null) + loading + null
    return drivers.map { SceneVisit(CONTRACT_VERSION, it, work) }
}

/** One visit in a benchmark: waiting with neither, then its stage, then its outcome. */
data class VisitLine(
    val label: String,
    val stage: VisitStage?,
    val outcome: VisitOutcome?,
)

data class BenchmarkState(
    val running: Boolean,
    val lines: List<VisitLine>,
)

/**
 * Runs a benchmark's visits one after another, publishing each change to its lines. A visit that
 * loses the screen stops the run, since the owner has taken the screen back.
 */
class BenchmarkRun(
    private val visit: suspend (SceneVisit, (VisitStage) -> Unit) -> VisitOutcome,
    private val publish: (BenchmarkState) -> Unit,
) {
    /** Cancelling stops the run once the visit in progress is cleared. */
    suspend fun run(visits: List<SceneVisit>) {
        var lines = visits.map { VisitLine(it.driver?.name ?: "stock", null, null) }

        fun update(
            index: Int,
            change: (VisitLine) -> VisitLine,
        ) {
            lines = lines.mapIndexed { i, line -> if (i == index) change(line) else line }
            publish(BenchmarkState(true, lines))
        }
        publish(BenchmarkState(true, lines))
        try {
            for ((index, visit) in visits.withIndex()) {
                val outcome = visit(visit) { stage -> update(index) { it.copy(stage = stage) } }
                update(index) { it.copy(stage = null, outcome = outcome) }
                if (outcome == VisitOutcome.Interrupted) break
            }
        } finally {
            publish(BenchmarkState(false, lines))
        }
    }
}
