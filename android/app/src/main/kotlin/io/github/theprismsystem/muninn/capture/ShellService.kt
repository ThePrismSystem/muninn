package io.github.theprismsystem.muninn.capture

import io.github.theprismsystem.muninn.DeviceOnly
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** At most this much output goes back over binder; a `--latency` dump is a few KiB. */
private const val MAX_OUTPUT_BYTES = 256 * 1024
private const val TIMEOUT_MS = 5_000L
private const val REFUSED = "Muninn's shell service runs only the commands allowedCommand accepts"

/** The Shizuku user service: runs an allowed command as the shell user and returns its output. */
@DeviceOnly
class ShellService : IShellService.Stub() {
    override fun run(args: Array<String>): String {
        val command = args.toList()
        if (!allowedCommand(command)) throw SecurityException(REFUSED)
        return runBounded(command, TIMEOUT_MS, MAX_OUTPUT_BYTES)
    }

    override fun destroy() {
        exitProcess(0)
    }
}

private val watchdog =
    Executors.newSingleThreadScheduledExecutor { task -> Thread(task, "shell-watchdog").apply { isDaemon = true } }

/**
 * Runs [command] and returns the first [maxBytes] of its output. A command still running after
 * [timeoutMs] is killed, which ends a read that would otherwise wait on it for good, and then
 * this throws IllegalStateException, one of the exceptions binder carries back to the caller.
 */
internal fun runBounded(
    command: List<String>,
    timeoutMs: Long,
    maxBytes: Int,
): String {
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    val kill = watchdog.schedule({ process.destroyForcibly() }, timeoutMs, TimeUnit.MILLISECONDS)
    try {
        val output = process.inputStream.use { it.readNBytes(maxBytes) }
        check(kill.cancel(false)) { "${command.first()} ran past $timeoutMs ms" }
        return output.decodeToString()
    } finally {
        process.destroy()
    }
}
