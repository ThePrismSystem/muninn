package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.Phase
import io.github.theprismsystem.muninn.bench.contract.RenderApi
import io.github.theprismsystem.muninn.bench.contract.STOCK_ID
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.profile.PeanutsProfile
import io.github.theprismsystem.muninn.profile.ProfileWork
import io.github.theprismsystem.muninn.profile.thorStock
import io.github.theprismsystem.muninn.profile.thorTurnip
import io.github.theprismsystem.muninn.session.Setup
import io.github.theprismsystem.muninn.session.sampleCatalog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val PROPERTIES =
    DriverProperties(8, 1, "Qualcomm", "", 1, 1, 1, "Adreno (TM) 740", emptyList(), emptyMap(), emptyMap())

private fun ref(name: String) = PackageRef("k11mch1", "v26", name, "https://example/$name", 1_024, null)

private fun loads(ref: PackageRef) = PackageState(ref.id, ref, Phase.DONE, outcome = CheckOutcome.Loads(PROPERTIES))

private fun loads(
    ref: PackageRef,
    properties: DriverProperties,
) = PackageState(ref.id, ref, Phase.DONE, outcome = CheckOutcome.Loads(properties))

private fun stock(properties: DriverProperties) =
    PackageState(STOCK_ID, null, Phase.DONE, outcome = CheckOutcome.Loads(properties))

private val peanuts = BenchmarkPlan(PeanutsProfile, "Peanuts Native", "sonic-x-shadow-generations", null, 60)

private fun report(vararg states: PackageState) = BenchReport(CONTRACT_VERSION, "0.0.0", busy = false, states.toList())

@OptIn(ExperimentalCoroutinesApi::class)
class BenchmarkRunTest {
    private val a = ref("a.zip")
    private val b = ref("b.zip")

    @Test
    fun stockComesFirstAndLast() {
        val visits = benchmarkVisits(report(loads(a), loads(b))).map { it.visit!! }
        assertEquals(listOf(null, a, b, null), visits.map { it.driver })
        assertEquals(List(4) { CONTRACT_VERSION }, visits.map { it.contractVersion })
        assertEquals(List(4) { WorkDescription() }, visits.map { it.work })
    }

    @Test
    fun onlyPackagesThatLoadAreBenchmarked() {
        val fails = PackageState(b.id, b, Phase.DONE, outcome = CheckOutcome.Fails("no meta.json"))
        val checking = PackageState(ref("c.zip").id, ref("c.zip"), Phase.CHECKING)
        val stock = PackageState(STOCK_ID, null, Phase.DONE, outcome = CheckOutcome.Loads(PROPERTIES))
        assertEquals(
            listOf(null, a, null),
            benchmarkVisits(report(stock, loads(a), fails, checking)).map { it.visit?.driver },
        )
    }

    @Test
    fun noReportBenchmarksStockTwice() {
        assertEquals(listOf(null, null), benchmarkVisits(null).map { it.visit?.driver })
    }

    @Test
    fun linesFollowEachVisit() =
        runTest {
            val states = mutableListOf<BenchmarkState>()
            val failed = VisitOutcome.Failed("device lost")
            val run =
                BenchmarkRun({ visit, stage ->
                    stage(VisitStage.Loading)
                    stage(VisitStage.Measuring(PassKind.FIRST))
                    if (visit.driver == null) VisitOutcome.Failed("stock") else failed
                }) { states += it }
            run.run(benchmarkVisits(report(loads(a))))
            val waiting = VisitLine("stock", null, null)
            assertEquals(BenchmarkState(true, listOf(waiting, VisitLine("a.zip", null, null), waiting)), states.first())
            assertEquals(
                VisitLine("stock", VisitStage.Loading, null),
                states[1].lines[0],
            )
            assertEquals(VisitLine("a.zip", null, failed), states.last().lines[1])
            assertEquals(false, states.last().running)
            assertEquals(listOf(true), states.dropLast(1).map { it.running }.distinct())
            assertEquals(1 + 3 * 3 + 1, states.size)
        }

    @Test
    fun stoppingEndsTheRun() =
        runTest {
            val states = mutableListOf<BenchmarkState>()
            val run =
                BenchmarkRun({ _, stage ->
                    stage(VisitStage.Loading)
                    delay(60_000)
                    VisitOutcome.Failed("x")
                }) { states += it }
            val job = launch { run.run(benchmarkVisits(report(loads(a), loads(b)))) }
            advanceTimeBy(90_000)
            job.cancel()
            job.join()
            val last = states.last()
            assertEquals(false, last.running)
            assertEquals(VisitOutcome.Failed("x"), last.lines[0].outcome)
            assertEquals(VisitLine("a.zip", VisitStage.Loading, null), last.lines[1])
            assertEquals(listOf(VisitLine("b.zip", null, null), VisitLine("stock", null, null)), last.lines.drop(2))
        }

    @Test
    fun aVisitThatLostTheScreenStopsTheRun() =
        runTest {
            val ran = mutableListOf<String>()
            val states = mutableListOf<BenchmarkState>()
            BenchmarkRun({ visit, _ ->
                val name = visit.driver?.name ?: "stock"
                ran += name
                if (name == "a.zip") VisitOutcome.Interrupted else VisitOutcome.Failed("x")
            }) { states += it }.run(benchmarkVisits(report(loads(a), loads(b))))
            assertEquals(listOf("stock", "a.zip"), ran)
            val last = states.last()
            assertEquals(false, last.running)
            assertEquals(VisitOutcome.Interrupted, last.lines[1].outcome)
            assertEquals(listOf(VisitLine("b.zip", null, null), VisitLine("stock", null, null)), last.lines.drop(2))
        }

    @Test
    fun aVisitListOfOneRunsIt() =
        runTest {
            val ran = mutableListOf<SceneVisit>()
            val visit = SceneVisit(CONTRACT_VERSION, null, WorkDescription())
            BenchmarkRun(
                { v, _ -> VisitOutcome.Failed("x").also { ran += v } },
            ) {}.run(listOf(PlannedVisit("stock", visit, null)))
            assertEquals(listOf(visit), ran)
        }

    @Test
    fun eachDriverGetsItsOwnWork() {
        val turnip = ref("turnip.zip")
        val visits = benchmarkVisits(report(stock(thorStock), loads(turnip, thorTurnip)), peanuts)
        assertEquals(listOf("stock", "turnip.zip", "stock"), visits.map { it.label })

        fun expected(driver: DriverProperties) =
            (PeanutsProfile.work(driver, thorStock, "sonic-x-shadow-generations", 60) as ProfileWork.Runs).work
        assertEquals(
            listOf(expected(thorStock), expected(thorTurnip), expected(thorStock)),
            visits.map { it.visit!!.work },
        )
        assertEquals(listOf(null, turnip, null), visits.map { it.visit!!.driver })
    }

    @Test
    fun aDriverTheProfileRefusesIsRefused() {
        val old = ref("old.zip")
        val visits = benchmarkVisits(report(stock(thorStock), loads(old, PROPERTIES)), peanuts)
        assertEquals(PlannedVisit("old.zip", null, "Peanuts Native needs Vulkan 1.3"), visits[1])
    }

    @Test
    fun withoutACheckEveryVisitIsRefused() {
        val refusal = "Check drivers first, so Muninn knows what each driver offers"
        assertEquals(List(2) { PlannedVisit("stock", null, refusal) }, benchmarkVisits(null, peanuts))
        val noStock = benchmarkVisits(report(loads(a, thorTurnip)), peanuts)
        assertEquals(List(3) { refusal }, noStock.map { it.refusal })
    }

    @Test
    fun aPlayerWithoutAProfileRunsThePlainFrame() {
        val plan =
            benchmarkPlan(
                Setup(player = "eden-duo", game = "metroid-prime-remastered", targetFps = 30.0),
                sampleCatalog(),
            )
        assertNull(plan.profile)
        assertEquals("Eden Duo", plan.playerName)
        assertEquals("Metroid Prime Remastered", plan.gameTitle)
        val visits = benchmarkVisits(report(stock(thorStock)), plan)
        assertEquals(List(2) { WorkDescription(targetFps = 30) }, visits.map { it.visit!!.work })
    }

    @Test
    fun noPlayerRunsThePlainFrame() {
        val plan = benchmarkPlan(Setup(), null)
        assertEquals(BenchmarkPlan(null, null, null, null, 60), plan)
        assertEquals(List(2) { WorkDescription() }, benchmarkVisits(null, plan).map { it.visit!!.work })
    }

    @Test
    fun peanutsIsPlannedFromRecordsSetup() {
        val plan = benchmarkPlan(Setup(player = "peanuts-native", game = "metroid-prime-remastered"), sampleCatalog())
        assertEquals(
            BenchmarkPlan(PeanutsProfile, "Peanuts Native", "metroid-prime-remastered", "Metroid Prime Remastered", 60),
            plan,
        )
        val unknown = benchmarkPlan(Setup(player = "peanuts-native", game = "not-in-the-catalog"), null)
        assertEquals("peanuts-native" to "not-in-the-catalog", unknown.playerName to unknown.gameTitle)
    }

    @Test
    fun aRefusedVisitFailsAndTheRunGoesOn() =
        runTest {
            val ran = mutableListOf<SceneVisit>()
            val states = mutableListOf<BenchmarkState>()
            val visit = SceneVisit(CONTRACT_VERSION, a, WorkDescription())
            BenchmarkRun({ v, _ -> VisitOutcome.Failed("x").also { ran += v } }) { states += it }
                .run(
                    listOf(
                        PlannedVisit("stock", null, "no reason", listOf("a note")),
                        PlannedVisit("a.zip", visit, null),
                    ),
                )
            assertEquals(listOf(visit), ran)
            assertEquals(
                listOf(
                    VisitLine("stock", null, VisitOutcome.Failed("no reason"), listOf("a note")),
                    VisitLine("a.zip", null, VisitOutcome.Failed("x")),
                ),
                states.last().lines,
            )
            assertEquals(false, states.last().workOverride)
        }

    @Test
    fun theRunSaysWhenItsWorkWasOverridden() =
        runTest {
            val states = mutableListOf<BenchmarkState>()
            BenchmarkRun(
                { _, _ -> VisitOutcome.Failed("x") },
            ) { states += it }.run(benchmarkVisits(null), workOverride = true)
            assertEquals(listOf(true), states.map { it.workOverride }.distinct())
        }

    @Test
    fun eachVisitCarriesItsDriversNotes() {
        val turnip = ref("turnip.zip")
        val visits =
            benchmarkVisits(
                report(stock(thorStock), loads(turnip, thorTurnip)),
                peanuts.copy(game = "metroid-prime-remastered"),
            )
        val note = PeanutsProfile.notes("metroid-prime-remastered", thorStock)
        assertEquals(1, note.size)
        assertEquals(listOf(note, emptyList(), note), visits.map { it.notes })
    }

    @Test
    fun theOverrideReplacesOnlyItsKeys() {
        val visits =
            benchmarkVisits(
                null,
                override = """{"renderApi":"DYNAMIC_RENDERING","generalLayouts":true,"postPasses":5}""",
            )
        assertEquals(
            List(2) { WorkDescription(renderApi = RenderApi.DYNAMIC_RENDERING, generalLayouts = true, postPasses = 5) },
            visits.map { it.visit!!.work },
        )
        assertEquals(benchmarkVisits(null), benchmarkVisits(null, override = "  "))
    }

    @Test
    fun anOverrideWithAProblemRefusesTheVisit() {
        assertEquals(
            List(2) { "bench-work.json: postPasses must be from 0 to 128" },
            benchmarkVisits(null, override = """{"postPasses":500}""").map { it.refusal },
        )
        val unknown = benchmarkVisits(null, override = """{"postPass":5}""")
        assertTrue(unknown.all { it.visit == null && it.refusal!!.startsWith("bench-work.json: ") })
        val notAnObject = benchmarkVisits(null, override = "[1]")
        assertEquals(List(2) { "bench-work.json: isn't a JSON object" }, notAnObject.map { it.refusal })
    }

    @Test
    fun anOverrideDoesntUndoARefusal() =
        assertEquals(
            "Check drivers first, so Muninn knows what each driver offers",
            benchmarkVisits(null, peanuts, """{"postPasses":5}""").first().refusal,
        )
}
