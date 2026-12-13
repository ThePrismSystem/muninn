package io.github.theprismsystem.muninn.app

import io.github.theprismsystem.muninn.device.DeviceFacts

/** A Thor Pro unless a test says otherwise. */
class FakeDeviceFacts(
    var soc: String = "SM8550",
    var memory: Long = 11_400_000_000,
    var temperature: Double = 33.8,
    var installed: Map<String, String> = mapOf("org.example.edenduo" to "1.4.1\n"),
    var gl: String = "OpenGL ES 3.2 V@0762.10 (GIT@abc)",
) : DeviceFacts {
    var glReads = 0
        private set

    override fun androidId(): String = "3a5f00c2b1e4d697"

    override fun socModel(): String = soc

    override fun totalMemBytes(): Long = memory

    override fun androidBuild(): String = " AYN-Thor-13-20240101 "

    override fun batteryTempC(): Double = temperature

    override fun batteryPercent(): Int = 82

    override fun installedVersion(packages: List<String>): String? = packages.firstNotNullOfOrNull { installed[it] }

    override fun glVersion(): String = gl.also { glReads += 1 }
}
