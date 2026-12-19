package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.PackageState
import io.github.theprismsystem.muninn.bench.contract.Phase
import io.github.theprismsystem.muninn.bench.contract.STOCK_ID
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CheckQueueTest {
    private fun ref(name: String) = PackageRef("k11mch1", "v1", name, "https://example/$name", 3L shl 20, null)

    private fun loads(name: String) =
        CheckOutcome.Loads(
            DriverProperties(18, 0, name, "", 0, 0, 0, "Adreno (TM) 740", emptyList(), emptyMap(), emptyMap()),
        )

    /** Packages in memory: each prepares into a folder named after it, unless told to fail. */
    private class FakePackages(
        val failures: Map<String, String> = emptyMap(),
        val kept: MutableMap<String, CheckOutcome> = mutableMapOf(),
    ) : Packages {
        val prepared = mutableListOf<String>()

        override fun prepare(
            ref: PackageRef,
            progress: (Long) -> Unit,
        ): Prepared {
            prepared += ref.name
            progress(1L shl 20)
            progress(ref.sizeBytes)
            return failures[ref.name]?.let { Prepared.Failed(it) }
                ?: Prepared.Ready(File("/drivers/${ref.name}"), "vulkan.fake.so", "ab")
        }

        override fun outcome(ref: PackageRef): CheckOutcome? = kept[ref.id]

        override fun record(
            ref: PackageRef,
            outcome: CheckOutcome,
        ) {
            kept[ref.id] = outcome
        }
    }

    private class Run(
        val reports: List<List<PackageState>>,
        val visits: List<String?>,
    ) {
        val last get() = reports.last().associateBy { it.id }

        fun phases(id: String) =
            reports
                .mapNotNull { report ->
                    report.firstOrNull { it.id == id }?.phase
                }.fold(listOf<Phase>()) { seen, phase ->
                    if (seen.lastOrNull() == phase) seen else seen + phase
                }
    }

    private fun run(
        packages: Packages,
        refs: List<PackageRef>,
        canLoadCustom: Boolean = true,
        visit: (File?) -> CheckOutcome = { dir -> loads(dir?.name ?: "stock") },
    ): Run {
        val reports = mutableListOf<List<PackageState>>()
        val visits = mutableListOf<String?>()
        runTest {
            CheckQueue(packages, canLoadCustom, { dir, _ ->
                visits += dir?.name
                visit(dir)
            }) { reports += it }.run(refs)
        }
        return Run(reports, visits)
    }

    @Test
    fun checksStockFirst() {
        val run = run(FakePackages(), listOf(ref("a.zip"), ref("b.zip")))
        assertEquals(listOf(null, "a.zip", "b.zip"), run.visits)
        assertEquals(listOf(STOCK_ID, ref("a.zip").id, ref("b.zip").id), run.reports.first().map { it.id })
        assertEquals(loads("stock"), run.last.getValue(STOCK_ID).outcome)
    }

    @Test
    fun reportsEachPhaseInOrder() {
        val run = run(FakePackages(), listOf(ref("a.zip")))
        assertEquals(listOf(Phase.WAITING, Phase.DOWNLOADING, Phase.CHECKING, Phase.DONE), run.phases(ref("a.zip").id))
        assertTrue(
            run.reports.any { report ->
                report.any {
                    it.phase == Phase.DOWNLOADING &&
                        it.downloadedBytes == 1L shl 20
                }
            },
        )
        assertEquals(loads("a.zip"), run.last.getValue(ref("a.zip").id).outcome)
    }

    @Test
    fun reusesAnOutcomeForTheSameZip() {
        val packages = FakePackages(kept = mutableMapOf(ref("a.zip").id to CheckOutcome.Fails("kept")))
        val run = run(packages, listOf(ref("a.zip")))
        assertEquals(listOf<String?>(null), run.visits)
        assertEquals(emptyList(), packages.prepared)
        assertEquals(CheckOutcome.Fails("kept"), run.last.getValue(ref("a.zip").id).outcome)
    }

    @Test
    fun aFailedDownloadFailsThePackage() {
        val run = run(FakePackages(failures = mapOf("a.zip" to "HTTP 404")), listOf(ref("a.zip")))
        assertEquals(CheckOutcome.Fails("HTTP 404"), run.last.getValue(ref("a.zip").id).outcome)
        assertEquals(listOf<String?>(null), run.visits)
    }

    @Test
    fun aCrashedVisitFailsAndTheQueueGoesOn() {
        val crashed = CheckOutcome.Fails("the driver crashed while loading")
        val packages = FakePackages()
        val run =
            run(packages, listOf(ref("a.zip"), ref("b.zip"))) { dir ->
                if (dir?.name == "a.zip") crashed else loads(dir?.name ?: "stock")
            }
        assertEquals(crashed, run.last.getValue(ref("a.zip").id).outcome)
        assertEquals(loads("b.zip"), run.last.getValue(ref("b.zip").id).outcome)
        assertEquals(crashed, packages.kept[ref("a.zip").id])
    }

    @Test
    fun customDriversNeedAnArm64Phone() {
        val packages = FakePackages()
        val run = run(packages, listOf(ref("a.zip")), canLoadCustom = false)
        assertEquals(
            CheckOutcome.Fails("custom drivers load only on an arm64 Adreno phone"),
            run.last.getValue(ref("a.zip").id).outcome,
        )
        assertEquals(emptyList(), packages.prepared)
    }
}
