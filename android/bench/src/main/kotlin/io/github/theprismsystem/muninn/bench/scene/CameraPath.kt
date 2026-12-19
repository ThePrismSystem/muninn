package io.github.theprismsystem.muninn.bench.scene

private const val POSE_FLOATS = 6
private const val HALF = 0.5

/**
 * The camera's keyframes through Sponza's court, eye then target, Y up, in the scene's world
 * units. The loop starts at the west end and comes back to it.
 */
private val SPONZA_PATH =
    listOf(
        floatArrayOf(-1250f, 170f, -150f, 0f, 250f, -100f),
        floatArrayOf(-500f, 190f, -200f, 500f, 300f, 0f),
        floatArrayOf(300f, 210f, -200f, 1200f, 300f, 100f),
        floatArrayOf(1100f, 230f, -50f, 0f, 350f, 300f),
        floatArrayOf(900f, 450f, 200f, -500f, 300f, 0f),
        floatArrayOf(0f, 520f, 220f, -1200f, 250f, 0f),
        floatArrayOf(-900f, 300f, 150f, -500f, 200f, -300f),
    )

/**
 * The camera at [seconds] into a lap of [lapSeconds]: eye xyz then target xyz, on a closed
 * Catmull-Rom loop through the keyframes.
 */
fun cameraAt(
    seconds: Double,
    lapSeconds: Double,
): FloatArray {
    val count = SPONZA_PATH.size
    val along = (seconds / lapSeconds).mod(1.0) * count
    val segment = along.toInt().coerceIn(0, count - 1)
    val t = along - segment
    val points = (-1..2).map { SPONZA_PATH[(segment + it).mod(count)] }
    return FloatArray(POSE_FLOATS) { i -> catmullRom(points.map { it[i].toDouble() }, t).toFloat() }
}

/** Uniform Catmull-Rom between p[1] and p[2], in Barry and Goldman's form of nested lerps. */
private fun catmullRom(
    p: List<Double>,
    t: Double,
): Double {
    val a1 = lerp(p[0], p[1], t + 1)
    val a2 = lerp(p[1], p[2], t)
    val a3 = lerp(p[2], p[p.size - 1], t - 1)
    val b1 = lerp(a1, a2, (t + 1) * HALF)
    val b2 = lerp(a2, a3, t * HALF)
    return lerp(b1, b2, t)
}

private fun lerp(
    a: Double,
    b: Double,
    w: Double,
): Double = a + (b - a) * w
