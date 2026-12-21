package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.Packages
import io.github.theprismsystem.muninn.bench.Prepared
import io.github.theprismsystem.muninn.bench.contract.CONTRACT_VERSION
import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.contract.WorkDescription
import io.github.theprismsystem.muninn.bench.scene.ScenePrepared
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals

class ScenePreparationTest {
    private val steps = mutableListOf<String>()
    private val turnip = PackageRef("purple", "T31v2", "Turnip_T31v2.zip", "https://example/t.zip", 40, "ab".repeat(32))

    private inner class FakePackages(
        private val answer: Prepared = Prepared.Ready(File("/drivers/ab"), "vulkan.ad07XX.so", "ab"),
    ) : Packages {
        override fun prepare(
            ref: PackageRef,
            progress: (Long) -> Unit,
        ): Prepared {
            steps += "package"
            progress(20)
            progress(40)
            return answer
        }

        override fun outcome(ref: PackageRef): CheckOutcome? = null

        override fun record(
            ref: PackageRef,
            outcome: CheckOutcome,
        ) = Unit
    }

    private fun preparation(
        scene: ScenePrepared = ScenePrepared.Ready(File("/scene")),
        packages: Packages = FakePackages(),
    ) = ScenePreparation(
        scene = { progress ->
            steps += "scene"
            progress(5, 10)
            scene
        },
        packages = packages,
        clearLeftovers = { steps += "clear" },
    )

    private fun visit(driver: PackageRef?) = SceneVisit(CONTRACT_VERSION, driver, WorkDescription())

    @Test
    fun preparingClearsLeftovers() =
        runTest {
            preparation().prepare(visit(null)) {}
            assertEquals("clear", steps.first())
        }

    @Test
    fun aStockVisitPreparesOnlyTheScene() =
        runTest {
            assertEquals(PrepareState.Ready, preparation().prepare(visit(null)) {})
            assertEquals(listOf("clear", "scene"), steps)
        }

    @Test
    fun aPackageVisitPreparesBoth() =
        runTest {
            val states = mutableListOf<PrepareState>()
            assertEquals(PrepareState.Ready, preparation().prepare(visit(turnip)) { states += it })
            assertEquals(
                listOf<PrepareState>(
                    PrepareState.Downloading("the scene", 5, 10),
                    PrepareState.Downloading("Turnip_T31v2.zip", 20, 40),
                    PrepareState.Downloading("Turnip_T31v2.zip", 40, 40),
                ),
                states,
            )
        }

    @Test
    fun aSceneFailureStopsThere() =
        runTest {
            val result =
                preparation(
                    scene = ScenePrepared.Failed("lion.ktx didn't download: HTTP 404"),
                ).prepare(visit(turnip)) {}
            assertEquals(PrepareState.Failed("lion.ktx didn't download: HTTP 404"), result)
            assertEquals(listOf("clear", "scene"), steps)
        }

    @Test
    fun aPackageFailurePassesItsReason() =
        runTest {
            val packages = FakePackages(Prepared.Failed("HTTP 404"))
            assertEquals(PrepareState.Failed("HTTP 404"), preparation(packages = packages).prepare(visit(turnip)) {})
        }
}
