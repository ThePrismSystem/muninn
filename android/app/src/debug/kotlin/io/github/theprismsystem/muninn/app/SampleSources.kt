package io.github.theprismsystem.muninn.app

import android.content.Context
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.data.AssetSampleReader
import io.github.theprismsystem.muninn.data.SampleSource

/** Debug builds carry the site's sample as assets. Release builds carry none, so each build
 *  type has its own copy of this file. */
@DeviceOnly
object SampleSources {
    fun of(context: Context): SampleSource? = SampleSource(AssetSampleReader(context))
}
