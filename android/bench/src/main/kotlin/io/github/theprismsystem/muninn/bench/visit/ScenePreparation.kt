package io.github.theprismsystem.muninn.bench.visit

import io.github.theprismsystem.muninn.bench.Packages
import io.github.theprismsystem.muninn.bench.Prepared
import io.github.theprismsystem.muninn.bench.contract.PrepareState
import io.github.theprismsystem.muninn.bench.contract.SceneVisit
import io.github.theprismsystem.muninn.bench.scene.ScenePrepared

/**
 * Gets a visit ready: ends any visit process still running, so the visit gets a fresh one,
 * then downloads what's missing of the scene and of the visit's driver package.
 */
class ScenePreparation(
    private val scene: (progress: (bytes: Long, totalBytes: Long) -> Unit) -> ScenePrepared,
    private val packages: Packages,
    private val clearLeftovers: suspend () -> Unit,
) {
    suspend fun prepare(
        visit: SceneVisit,
        progress: (PrepareState) -> Unit,
    ): PrepareState {
        clearLeftovers()
        val prepared = scene { bytes, total -> progress(PrepareState.Downloading("the scene", bytes, total)) }
        val driver = visit.driver
        return when {
            prepared is ScenePrepared.Failed -> PrepareState.Failed(prepared.reason)
            driver == null -> PrepareState.Ready
            else ->
                when (
                    val result =
                        packages.prepare(driver) { bytes ->
                            progress(PrepareState.Downloading(driver.name, bytes, driver.sizeBytes))
                        }
                ) {
                    is Prepared.Failed -> PrepareState.Failed(result.reason)
                    is Prepared.Ready -> PrepareState.Ready
                }
        }
    }
}
