package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.STOCK_ID
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.data.Catalog
import io.github.theprismsystem.muninn.profile.Profile
import io.github.theprismsystem.muninn.profile.ProfileWork
import io.github.theprismsystem.muninn.profile.Profiles
import io.github.theprismsystem.muninn.session.Setup
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt

private const val DEFAULT_FPS = 60
private const val NO_CHECK = "Check drivers first, so Muninn knows what each driver offers"

/** What a benchmark draws: the profile of the player picked in Record, for its game and target. */
data class BenchmarkPlan(
    val profile: Profile? = null,
    val playerName: String? = null,
    val game: String? = null,
    val gameTitle: String? = null,
    val targetFps: Int = DEFAULT_FPS,
)

fun benchmarkPlan(
    setup: Setup,
    catalog: Catalog?,
): BenchmarkPlan =
    BenchmarkPlan(
        profile = Profiles.forPlayer(setup.player),
        playerName = setup.player?.let { id -> catalog?.players?.find { it.id == id }?.name ?: id },
        game = setup.game,
        gameTitle = setup.game?.let { id -> catalog?.games?.find { it.id == id }?.title ?: id },
        targetFps = setup.targetFps?.roundToInt() ?: DEFAULT_FPS,
    )

/** One visit of a benchmark, or why it can't be made, with the profile's notes for its driver. */
@Serializable
data class PlannedVisit(
    val label: String,
    val visit: SceneVisit?,
    val refusal: String?,
    val notes: List<String> = emptyList(),
)

/**
 * The visits a benchmark makes: the phone's own driver, each package Muninn Bench found loads,
 * in its report's order, then the phone's own driver again. The two stock visits should match,
 * which shows the driver caches were emptied between visits. With a profile, each driver gets the
 * frame the player would draw on it, from the properties its load check reported. [override] is
 * the text of the debug builds' override file, whose fields replace each work's.
 */
fun benchmarkVisits(
    report: BenchReport?,
    plan: BenchmarkPlan = BenchmarkPlan(),
    override: String? = null,
): List<PlannedVisit> {
    val states = report?.packages.orEmpty()
    val stock = (states.find { it.id == STOCK_ID }?.outcome as? CheckOutcome.Loads)?.properties
    val loading =
        states.mapNotNull { state ->
            val loads = state.outcome as? CheckOutcome.Loads
            state.ref?.let { ref -> loads?.let { ref to it.properties } }
        }
    val drivers = listOf<Pair<PackageRef?, DriverProperties?>>(null to stock) + loading + (null to stock)
    val changes =
        try {
            Result.success(readWorkOverride(override))
        } catch (e: WorkOverrideError) {
            Result.failure(e)
        }
    return drivers.map { (ref, properties) ->
        val label = ref?.name ?: "stock"
        val profile = plan.profile
        val planned =
            when {
                profile == null -> ProfileWork.Runs(WorkDescription(targetFps = plan.targetFps))
                stock == null || properties == null -> ProfileWork.Refused(NO_CHECK)
                else -> profile.work(properties, stock, plan.game, plan.targetFps)
            }
        val notes = if (profile != null && properties != null) profile.notes(plan.game, properties) else emptyList()
        when (planned) {
            is ProfileWork.Refused -> PlannedVisit(label, null, planned.reason, notes)
            is ProfileWork.Runs -> withOverride(label, ref, planned.work, changes, notes)
        }
    }
}

private fun withOverride(
    label: String,
    ref: PackageRef?,
    work: WorkDescription,
    changes: Result<JsonObject?>,
    notes: List<String>,
): PlannedVisit {
    val changed =
        try {
            changes.getOrThrow()?.let { overridden(work, it) } ?: work
        } catch (e: WorkOverrideError) {
            return PlannedVisit(label, null, "$WORK_OVERRIDE_FILE: ${e.message}", notes)
        }
    val problem = changed.problem()
    return if (problem == null) {
        PlannedVisit(label, SceneVisit(CONTRACT_VERSION, ref, changed), null, notes)
    } else {
        PlannedVisit(label, null, "$WORK_OVERRIDE_FILE: $problem", notes)
    }
}

/** One visit in a benchmark: waiting with neither, then its stage, then its outcome. */
data class VisitLine(
    val label: String,
    val stage: VisitStage?,
    val outcome: VisitOutcome?,
    val notes: List<String> = emptyList(),
)

data class BenchmarkState(
    val running: Boolean,
    val lines: List<VisitLine>,
    /** Whether the visits' work came from the debug builds' override file. */
    val workOverride: Boolean = false,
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
    suspend fun run(
        visits: List<PlannedVisit>,
        workOverride: Boolean = false,
    ) {
        var lines = visits.map { VisitLine(it.label, null, null, it.notes) }

        fun update(
            index: Int,
            change: (VisitLine) -> VisitLine,
        ) {
            lines = lines.mapIndexed { i, line -> if (i == index) change(line) else line }
            publish(BenchmarkState(true, lines, workOverride))
        }
        publish(BenchmarkState(true, lines, workOverride))
        try {
            for ((index, planned) in visits.withIndex()) {
                val visit = planned.visit
                val outcome =
                    if (visit == null) {
                        VisitOutcome.Failed(planned.refusal ?: "not planned")
                    } else {
                        visit(visit) { stage -> update(index) { it.copy(stage = stage) } }
                    }
                update(index) { it.copy(stage = null, outcome = outcome) }
                if (outcome == VisitOutcome.Interrupted) break
            }
        } finally {
            publish(BenchmarkState(false, lines, workOverride))
        }
    }
}
