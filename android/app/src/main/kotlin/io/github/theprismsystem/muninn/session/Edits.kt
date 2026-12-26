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
fun Setup.toggle(ref: PickedDriver): Setup =
    if (drivers.any { pickId(it) == pickId(ref) }) {
        copy(drivers = drivers.filterNot { pickId(it) == pickId(ref) })
    } else {
        copy(drivers = drivers + ref)
    }

/** The setup with what Muninn read from the Thor in place of the owner's picks; unread settings keep them. */
fun Setup.withRead(read: DeviceSettings?): Setup =
    copy(
        performanceMode = read?.performanceMode ?: performanceMode,
        fanSetting = read?.fanSetting ?: fanSetting,
    )

/** A setup with every choice Start needs made. */
data class ReadySetup(
    val console: String,
    val player: String,
    val app: RequestedApp?,
    val game: String,
    val targetFps: Double,
    val performanceMode: String,
    val fanSetting: String,
)

/** The setup once every choice Start needs is made, or null while one is missing. */
fun Setup.ready(): ReadySetup? {
    val picked = console != null && player != null && game != null
    val set = targetFps != null && performanceMode != null && fanSetting != null
    return if (picked && set) ReadySetup(console, player, app, game, targetFps, performanceMode, fanSetting) else null
}

/** What Start freezes into the session: the [ready] setup, with [read] as the Thor's settings at Start. */
fun sessionInfo(
    ready: ReadySetup,
    read: DeviceSettings,
    model: ThorModel,
    androidBuild: String,
    playerVersion: String,
): SessionInfo =
    SessionInfo(
        console = ready.console,
        player = ready.player,
        game = ready.game,
        targetFps = ready.targetFps,
        performanceMode = ready.performanceMode,
        fanSetting = ready.fanSetting,
        thorModel = model.id,
        gpu = publishable(model.gpu),
        androidBuild = publishable(androidBuild),
        playerVersion = publishable(playerVersion),
        read = read,
        app = ready.app,
    )
