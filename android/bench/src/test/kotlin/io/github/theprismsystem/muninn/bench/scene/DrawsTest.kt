package io.github.theprismsystem.muninn.bench.scene

import org.junit.Test
import kotlin.test.assertEquals

class DrawsTest {
    private val identity = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
    private val meshes =
        listOf(
            SceneMesh(firstIndex = 0, indexCount = 30, vertexOffset = 0, material = 0, transform = identity),
            SceneMesh(firstIndex = 30, indexCount = 6, vertexOffset = 40, material = 3, transform = identity),
        )

    @Test
    fun splitsAMeshIntoDrawsOfTheGivenSize() {
        val draws = splitDraws(meshes.take(1), trianglesPerDraw = 4)
        assertEquals(listOf(12, 12, 6), draws.map { it.indexCount })
        assertEquals(listOf(0, 12, 24), draws.map { it.firstIndex })
    }

    @Test
    fun keepsEveryIndex() = assertEquals(36, splitDraws(meshes, trianglesPerDraw = 3).sumOf { it.indexCount })

    @Test
    fun eachDrawKeepsItsMeshAndVertexOffset() {
        val draws = splitDraws(meshes, trianglesPerDraw = 4)
        assertEquals(Draw(firstIndex = 30, indexCount = 6, vertexOffset = 40, mesh = 1), draws.last())
        assertEquals(listOf(0, 0, 0, 1), draws.map { it.mesh })
    }

    @Test
    fun aLargeSizeKeepsWholeMeshes() = assertEquals(2, splitDraws(meshes, trianglesPerDraw = 65_536).size)
}
