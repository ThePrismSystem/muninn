package io.github.theprismsystem.muninn.device

import io.github.theprismsystem.muninn.DeviceOnly

/** Reads the system properties a maintainer sets with `adb shell setprop` to steer a debug build. */
@DeviceOnly
object DebugProperty {
    /** The property's value, or null when it isn't set or can't be read. */
    fun read(name: String): String? =
        runCatching {
            ProcessBuilder("/system/bin/getprop", name)
                .start()
                .inputStream
                .bufferedReader()
                .use { it.readText().trim() }
        }.getOrNull()?.ifEmpty { null }
}
