package io.github.theprismsystem.muninn.session

import io.github.theprismsystem.muninn.data.ThorModel

/** The player under one of its consoles, keeping the game picked so far only on the same console. */
fun Setup.withPlayer(choice: PlayerChoice): Setup =
    copy(
        console = choice.console.id,
        player = choice.player.id,
        app = null,
        game = game.takeIf { console == choice.console.id },
    )

/** Adds the driver, or takes it out when it's already in. */
fun Setup.toggle(ref: DriverRef): Setup =
    if (drivers.any { driverId(it) == driverId(ref) }) {
        copy(drivers = drivers.filterNot { driverId(it) == driverId(ref) })
    } else {
        copy(drivers = drivers + ref)
    }

/** The setup with what Muninn read from the Thor in place of the owner's picks; unread settings keep them. */
fun Setup.withRead(read: DeviceSettings?): Setup =
    copy(
        performanceMode = read?.performanceMode ?: performanceMode,
        fanSetting = read?.fanSetting ?: fanSetting,
    )

/**
 * What Start freezes into the session, from the setup with [read] in place. Setup has no issues
 * by then, so every choice is made.
 */
fun sessionInfo(
    setup: Setup,
    read: DeviceSettings,
    model: ThorModel,
    androidBuild: String,
    playerVersion: String,
): SessionInfo {
    val chosen = setup.withRead(read)
    return SessionInfo(
        console = checkNotNull(chosen.console),
        player = checkNotNull(chosen.player),
        game = checkNotNull(chosen.game),
        targetFps = checkNotNull(chosen.targetFps),
        performanceMode = checkNotNull(chosen.performanceMode),
        fanSetting = checkNotNull(chosen.fanSetting),
        thorModel = model.id,
        gpu = publishable(model.gpu),
        androidBuild = publishable(androidBuild),
        playerVersion = publishable(playerVersion),
        read = read,
        app = chosen.app,
    )
}
