package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.data.GpuGroup
import io.github.theprismsystem.muninn.device.ClusterTuneGrant

/** What the app remembers between launches. */
interface Settings : ClusterTuneGrant {
    /** The group chosen on the device screen; null until someone chooses. */
    var group: GpuGroup?

    /** The console and player last opened. */
    var lastViewed: Pair<String, String>?

    /** Whether a debug build shows the sample; null until someone switches. */
    var useSample: Boolean?
}
