package io.github.theprismsystem.muninn.capture

private const val NS_PER_SECOND = 1_000_000_000.0
private const val HISTORY = 127
private const val PERIOD = "16666666"

/** A layer the fake SurfaceFlinger lists: drawing at [fps] from time 0 until [goneAfterNs]. */
internal data class FakeLayer(
    val name: String,
    val fps: Double = 0.0,
    val goneAfterNs: Long = Long.MAX_VALUE,
)

/**
 * A shell that answers the two SurfaceFlinger commands as a device would while games draw
 * their [layers] at a steady rate, on the clock [nowNs] reads. It throws [ShellUnavailable]
 * on call number [failOnCall], counting from 1.
 */
internal class FakeGame(
    private val nowNs: () -> Long,
    private val layers: List<FakeLayer>,
    private val failOnCall: Int? = null,
) : Shell {
    val calls = mutableListOf<List<String>>()

    override suspend fun run(args: List<String>): String {
        calls += args
        if (calls.size == failOnCall) throw ShellUnavailable()
        return when (args.drop(2).firstOrNull()) {
            "--list" -> layers.joinToString("") { "${it.name}\n" }
            "--latency" -> latency(layers.find { it.name == args.last() }, nowNs())
            else -> error("Not a SurfaceFlinger command: $args")
        }
    }

    private fun latency(
        layer: FakeLayer?,
        now: Long,
    ): String {
        if (layer == null || now >= layer.goneAfterNs) return "$PERIOD\n"
        val interval = if (layer.fps > 0) (NS_PER_SECOND / layer.fps).toLong() else 0L
        val drawn = if (interval > 0) now / interval else 0L
        val frames = ((drawn - HISTORY + 1).coerceAtLeast(1)..drawn).map { it * interval }
        val rows = List(HISTORY - frames.size) { "0\t0\t0" } + frames.map { "${it - 1}\t$it\t${it - 1}" }
        return "$PERIOD\n" + rows.joinToString("") { "$it\n" } + "\n"
    }
}
