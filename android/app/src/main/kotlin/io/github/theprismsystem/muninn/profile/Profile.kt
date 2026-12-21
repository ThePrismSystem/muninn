package io.github.theprismsystem.muninn.profile

import io.github.theprismsystem.muninn.bench.contract.DriverProperties
import io.github.theprismsystem.muninn.bench.contract.WorkDescription

/** What a profile asks of one driver: a frame to draw, or why the player can't run on it. */
sealed interface ProfileWork {
    data class Runs(
        val work: WorkDescription,
    ) : ProfileWork

    data class Refused(
        val reason: String,
    ) : ProfileWork
}

/**
 * How one player draws, told as work descriptions. A profile reads the player's source at one
 * commit and describes what it does in Muninn's own words; it never carries the player's code.
 */
interface Profile {
    /** The catalog's id for the player. */
    val player: String
    val name: String

    /** The player's release the profile was written for. */
    val playerVersion: String

    /** The player's commit the profile was written from. */
    val writtenFor: String

    /** Whether the maintainer has checked the profile's results against recorded sessions. */
    val checked: Boolean

    /** The frame the player would draw on [driver] for [game], with [stock] the phone's own driver. */
    fun work(
        driver: DriverProperties,
        stock: DriverProperties,
        game: String?,
        targetFps: Int,
    ): ProfileWork

    /** What the player says about [game] on [driver] that changes no work, each once. */
    fun notes(
        game: String?,
        driver: DriverProperties,
    ): List<String>
}

object Profiles {
    fun forPlayer(player: String?): Profile? = PeanutsProfile.takeIf { player == it.player }
}
