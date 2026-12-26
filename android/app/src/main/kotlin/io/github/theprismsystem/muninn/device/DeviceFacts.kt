package io.github.theprismsystem.muninn.device

/** What a session reads from the Thor. Each call may block, so callers run them off the main thread. */
interface DeviceFacts {
    /** Sent once, to register; the server keeps only a keyed hash of it. */
    fun androidId(): String

    fun socModel(): String

    fun totalMemBytes(): Long

    fun androidBuild(): String

    fun batteryTempC(): Double

    fun batteryPercent(): Int

    /** The version of the first of [packages] that is installed, or null when none is. */
    fun installedVersion(packages: List<String>): String?

    /** When [packageName] was first installed, in epoch milliseconds; null when it isn't. */
    fun firstInstallTime(packageName: String): Long?

    /** GL_VERSION, which names the stock driver's build. */
    fun glVersion(): String
}

/** Android's system settings, as Muninn's own process may read them. */
fun interface SystemSettings {
    /** The setting's value, or null when it's missing or Android won't let Muninn read it. */
    fun get(name: String): String?
}
