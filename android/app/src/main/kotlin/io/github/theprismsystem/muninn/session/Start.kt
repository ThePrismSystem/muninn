package io.github.theprismsystem.muninn.session

import kotlin.random.Random

/** The session as the outbox stores it: a draft, stamped with the device key and time when sent. */
fun Session.toSubmission(): TypedSubmission =
    TypedSubmission(
        id = id,
        deviceKey = "",
        signedAt = "",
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
        runs = runs,
    )

/** The chosen drivers with stock named by the version read at Start. */
fun withStockVersion(
    drivers: List<DriverRef>,
    stockVersion: String,
): List<DriverRef> = drivers.map { if (it == UNREAD_STOCK) StockDriver(stockVersion) else it }

/** A new session: the drivers in a shuffled order, the first one up. */
fun startSession(
    id: String,
    info: SessionInfo,
    drivers: List<DriverRef>,
    random: Random,
    tempC: Double,
): Session = Session(id, info, runOrder(drivers, random), tempC, emptyList(), Step.Switch(0))
