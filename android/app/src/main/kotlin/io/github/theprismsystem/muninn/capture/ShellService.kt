package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.DeviceOnly
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** At most this much output goes back over binder; a `--latency` dump is a few KiB. */
private const val MAX_OUTPUT_BYTES = 256 * 1024
private const val TIMEOUT_SECONDS = 5L
private const val REFUSED =
    "Muninn's shell service only runs SurfaceFlinger's --list and --latency " +
        "and reads the Thor's settings, its clock caps and players' game lists"

/** The Shizuku user service: runs an allowed command as the shell user and returns its output. */
@DeviceOnly
class ShellService : IShellService.Stub() {
    override fun run(args: Array<String>): String {
        val command = args.toList()
        if (!allowedCommand(command)) throw SecurityException(REFUSED)
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        try {
            val output = process.inputStream.use { it.readNBytes(MAX_OUTPUT_BYTES) }
            process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            return output.decodeToString()
        } finally {
            process.destroy()
        }
    }

    override fun destroy() {
        exitProcess(0)
    }
}
