package io.github.theprismsystem.muninn.bench.scene

private const val INDICES_PER_TRIANGLE = 3

/** One draw call: a run of a mesh's indices. */
data class Draw(
    val firstIndex: Int,
    val indexCount: Int,
    val vertexOffset: Int,
    val mesh: Int,
)

/** Splits each mesh, in order, into draws of at most [trianglesPerDraw] triangles. */
fun splitDraws(
    meshes: List<SceneMesh>,
    trianglesPerDraw: Int,
): List<Draw> {
    val size = trianglesPerDraw * INDICES_PER_TRIANGLE
    return meshes.flatMapIndexed { index, mesh ->
        (0 until mesh.indexCount step size).map { start ->
            Draw(mesh.firstIndex + start, minOf(size, mesh.indexCount - start), mesh.vertexOffset, index)
        }
    }
}
