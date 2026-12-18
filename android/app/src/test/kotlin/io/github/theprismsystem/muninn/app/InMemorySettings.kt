package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup

class InMemorySettings(
    override var group: GpuGroup? = null,
    override var lastViewed: Pair<String, String>? = null,
    override var useSample: Boolean? = null,
    override var clusterTuneAllowed: Boolean = false,
) : Settings {
    val barPlaces = mutableMapOf<String, BarPlace>()

    override fun barPlace(player: String): BarPlace? = barPlaces[player]

    override fun setBarPlace(
        player: String,
        place: BarPlace,
    ) {
        barPlaces[player] = place
    }
}
