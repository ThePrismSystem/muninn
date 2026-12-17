package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup

class InMemorySettings(
    override var group: GpuGroup? = null,
    override var lastViewed: Pair<String, String>? = null,
    override var useSample: Boolean? = null,
    override var clusterTuneAllowed: Boolean = false,
) : Settings
