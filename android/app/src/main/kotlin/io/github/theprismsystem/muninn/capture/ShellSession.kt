package io.github.theprismsystem.muninn.capture

/** One read's use of the shell: once Shizuku is out of reach or refuses, it isn't asked again. */
internal class ShellSession(
    private val shell: Shell,
) {
    private var down = false

    suspend fun run(args: List<String>): String? {
        if (down) return null
        return try {
            shell.run(args)
        } catch (_: ShellUnavailable) {
            down = true
            null
        } catch (_: SecurityException) {
            down = true
            null
        }
    }
}
