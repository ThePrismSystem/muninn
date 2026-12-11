package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.PlayerKind
import io.github.theprismsystem.muninn.data.ThorModel

/** The player under one of its consoles. A native port is its own game; an emulator keeps the
 *  game picked so far only on the same console. */
fun Setup.withPlayer(choice: PlayerChoice): Setup {
    val sameConsole = console == choice.console.id
    val kept = game.takeIf { sameConsole && it != player }
    return copy(
        console = choice.console.id,
        player = choice.player.id,
        game = if (choice.player.kind == PlayerKind.NATIVE_PORT) choice.player.id else kept,
    )
}

/** Adds the driver, or takes it out when it's already in. */
fun Setup.toggle(ref: DriverRef): Setup =
    if (drivers.any { driverId(it) == driverId(ref) }) {
        copy(drivers = drivers.filterNot { driverId(it) == driverId(ref) })
    } else {
        copy(drivers = drivers + ref)
    }

/** What Start freezes into the session. Setup has no issues by then, so every choice is made. */
fun sessionInfo(
    setup: Setup,
    model: ThorModel,
    androidBuild: String,
    playerVersion: String,
): SessionInfo =
    SessionInfo(
        console = checkNotNull(setup.console),
        player = checkNotNull(setup.player),
        game = checkNotNull(setup.game),
        targetFps = checkNotNull(setup.targetFps),
        performanceMode = checkNotNull(setup.performanceMode),
        fanSetting = checkNotNull(setup.fanSetting),
        thorModel = model.id,
        gpu = publishable(model.gpu),
        androidBuild = publishable(androidBuild),
        playerVersion = publishable(playerVersion),
    )
