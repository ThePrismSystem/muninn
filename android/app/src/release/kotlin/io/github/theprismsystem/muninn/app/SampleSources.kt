package io.github.theprismsystem.muninn.app

import android.content.Context
import io.github.theprismsystem.muninn.DeviceOnly
import io.github.theprismsystem.muninn.data.SampleSource

/** Release builds carry no sample data. */
@DeviceOnly
object SampleSources {
    @Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant")
    fun of(context: Context): SampleSource? = null
}
