package io.github.theprismsystem.muninn.data

import android.content.Context
import io.github.theprismsystem.muninn.DeviceOnly

/** Opens the sample files bundled into debug builds' assets. */
@DeviceOnly
class AssetSampleReader(
    private val context: Context,
) : SampleReader {
    override fun read(name: String): String =
        context.assets
            .open(name)
            .bufferedReader()
            .use { it.readText() }
}
