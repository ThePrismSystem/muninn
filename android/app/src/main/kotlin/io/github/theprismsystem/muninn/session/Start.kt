package io.github.theprismsystem.muninn.session

import kotlin.random.Random

private fun Session.typed(): TypedSubmission =
    TypedSubmission(
        id = id,
        thorModel = info.thorModel,
        gpu = info.gpu,
        androidBuild = info.androidBuild,
        console = info.console,
        player = info.player,
        playerVersion = info.playerVersion,
        game = info.game,
        targetFps = info.targetFps,
        performanceMode = info.performanceMode,
        fanSetting = info.fanSetting,
        runs = runs.filterIsInstance<TypedRun>(),
        fanSpeedPercent = info.read.fanSpeedPercent,
        clocks = info.read.clocks,
        app = info.app,
    )

/** The session as the outbox stores it: a draft, which [encodeSubmission] stamps when it's sent. */
fun Session.toSubmission(): Submission =
    when (entry) {
        Entry.TYPED -> typed()
        Entry.RECORDED ->
            typed().let {
                RecordedSubmission(
                    id = it.id,
                    thorModel = it.thorModel,
                    gpu = it.gpu,
                    androidBuild = it.androidBuild,
                    console = it.console,
                    player = it.player,
                    playerVersion = it.playerVersion,
                    game = it.game,
                    targetFps = it.targetFps,
                    performanceMode = it.performanceMode,
                    fanSetting = it.fanSetting,
                    runs = runs.filterIsInstance<RecordedRun>(),
                    fanSpeedPercent = it.fanSpeedPercent,
                    clocks = it.clocks,
                    app = it.app,
                )
            }
    }

/** The chosen drivers with stock named by the version read at Start; [stockVersion] runs only when stock is picked. */
fun withStockVersion(
    drivers: List<PickedDriver>,
    stockVersion: () -> String,
): List<DriverRef> =
    drivers.map {
        when (it) {
            StockPick -> StockDriver(stockVersion())
            is CustomDriver -> it
        }
    }

/** A new session: the drivers in a shuffled order, the first one up. */
fun startSession(
    id: String,
    info: SessionInfo,
    drivers: List<DriverRef>,
    random: Random,
    tempC: Double,
): Session = Session(id, info, runOrder(drivers, random), tempC, emptyList(), Step.Switch(0))
