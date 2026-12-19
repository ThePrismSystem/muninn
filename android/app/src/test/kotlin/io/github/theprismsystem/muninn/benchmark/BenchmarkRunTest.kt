package io.github.theprismsystem.muninn.benchmark

import io.github.theprismsystem.muninn.bench.contract.BenchReport
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.PassKind
import io.github.theprismsystem.muninn.bench.contract.Phase
import io.github.theprismsystem.muninn.bench.contract.STOCK_ID
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private val PROPERTIES =
    DriverProperties(8, 1, "Qualcomm", "", 1, 1, 1, "Adreno (TM) 740", emptyList(), emptyMap(), emptyMap())

private fun ref(name: String) = PackageRef("k11mch1", "v26", name, "https://example/$name", 1_024, null)

private fun loads(ref: PackageRef) = PackageState(ref.id, ref, Phase.DONE, outcome = CheckOutcome.Loads(PROPERTIES))

private fun report(vararg states: PackageState) = BenchReport(CONTRACT_VERSION, "0.0.0", busy = false, states.toList())

@OptIn(ExperimentalCoroutinesApi::class)
class BenchmarkRunTest {
    private val a = ref("a.zip")
    private val b = ref("b.zip")

    @Test
    fun stockComesFirstAndLast() {
        val visits = benchmarkVisits(report(loads(a), loads(b)))
        assertEquals(listOf(null, a, b, null), visits.map { it.driver })
        assertEquals(List(4) { CONTRACT_VERSION }, visits.map { it.contractVersion })
        assertEquals(List(4) { WorkDescription() }, visits.map { it.work })
    }

    @Test
    fun onlyPackagesThatLoadAreBenchmarked() {
        val fails = PackageState(b.id, b, Phase.DONE, outcome = CheckOutcome.Fails("no meta.json"))
        val checking = PackageState(ref("c.zip").id, ref("c.zip"), Phase.CHECKING)
        val stock = PackageState(STOCK_ID, null, Phase.DONE, outcome = CheckOutcome.Loads(PROPERTIES))
        assertEquals(listOf(null, a, null), benchmarkVisits(report(stock, loads(a), fails, checking)).map { it.driver })
    }

    @Test
    fun noReportBenchmarksStockTwice() {
        assertEquals(listOf(null, null), benchmarkVisits(null).map { it.driver })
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
            BenchmarkRun({ v, _ -> VisitOutcome.Failed("x").also { ran += v } }) {}.run(listOf(visit))
            assertEquals(listOf(visit), ran)
        }
}
