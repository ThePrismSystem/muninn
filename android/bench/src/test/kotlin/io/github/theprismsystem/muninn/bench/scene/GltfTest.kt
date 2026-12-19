package io.github.theprismsystem.muninn.bench.scene

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteOrder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GltfTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun scene() = readScene(writeTwoMeshScene(folder.root))

    private fun errorOf(edit: (String) -> String) =
        assertFailsWith<SceneError> { readScene(writeTwoMeshScene(folder.root, edit)) }.message

    /** [matrix] (column-major) times (x, y, z, w). */
    private fun transform(
        matrix: FloatArray,
        vararg v: Float,
    ) = FloatArray(3) { row -> (0..3).sumOf { col -> (matrix[col * 4 + row] * v[col]).toDouble() }.toFloat() }

    private fun assertNear(
        expected: List<Float>,
        actual: FloatArray,
    ) = expected.zip(actual.toList()).forEach { (e, a) -> assertEquals(e, a, 1e-5f) }

    @Test
    fun interleavesPositionNormalAndUv() {
        val geometry = scene().geometry
        assertEquals(7, geometry.vertexCount)
        assertEquals(7 * 32, geometry.vertices.capacity())
        assertTrue(geometry.vertices.isDirect && geometry.indices.isDirect)
        val vertices = geometry.vertices.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(listOf(0f, 0f, 5f, 0f, 0f, 1f, 0f, 0f), (0 until 8).map { vertices.getFloat(4 * 32 + it * 4) })
        assertEquals(listOf(1f, 1f), (6 until 8).map { vertices.getFloat(2 * 32 + it * 4) })
    }

    @Test
    fun keepsIndicesLocalToTheirMesh() {
        val scene = scene()
        val triangle = scene.meshes[1]
        assertEquals(listOf(6, 3, 4), listOf(triangle.firstIndex, triangle.indexCount, triangle.vertexOffset))
        assertEquals(9, scene.geometry.indexCount)
        val indices =
            scene.geometry.indices
                .duplicate()
                .order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(listOf(0, 1, 2, 0, 2, 3, 0, 1, 2), (0 until 9).map { indices.getInt(it * 4) })
    }

    @Test
    fun appliesTheNodeRotation() =
        assertNear(listOf(0f, 0f, 1f), transform(scene().meshes[0].transform, 0f, 1f, 0f, 0f))

    @Test
    fun appliesTheNodeTranslation() =
        assertNear(listOf(10f, 0f, 5f), transform(scene().meshes[1].transform, 0f, 0f, 5f, 1f))

    @Test
    fun theLightShinesDownItsNodesMinusZ() = assertNear(listOf(0f, 0f, -1f), scene().lightDirection)

    @Test
    fun boundsAreInWorldSpace() {
        val bounds = scene().bounds
        assertNear(listOf(0f, -0f, 0f), bounds.min)
        assertNear(listOf(11f, 1f, 5f), bounds.max)
    }

    @Test
    fun eachMaterialNamesItsTexture() {
        val scene = scene()
        assertEquals(listOf(0, 1), scene.materialTextures)
        assertEquals(2, scene.textures.size)
        assertEquals(listOf(0, 1), scene.meshes.map { it.material })
    }

    @Test
    fun aPrimitiveThatIsntTrianglesIsAnError() =
        assertEquals(
            "mesh 0 isn't triangles",
            errorOf { it.replace("\"indices\": 3,", "\"indices\": 3, \"mode\": 1,") },
        )

    @Test
    fun anUnsupportedIndexTypeIsAnError() =
        assertEquals(
            "mesh 0 has indices of type 5126",
            errorOf { it.replace("\"componentType\": 5123", "\"componentType\": 5126") },
        )

    @Test
    fun aMissingNormalIsAnError() = assertEquals("mesh 1 has no NORMAL", errorOf { it.replace("\"NORMAL\": 5, ", "") })

    @Test
    fun withoutAScenesListEveryNodeIsDrawn() {
        val listed = scene()
        val unlisted =
            readScene(
                writeTwoMeshScene(folder.root) {
                    it.replace("\"scene\": 0,\n", "").replace("\"scenes\": [{\"nodes\": [0, 1, 2]}],\n", "")
                },
            )
        assertEquals(listed.meshes.size, unlisted.meshes.size)
        assertNear(listed.bounds.max.toList(), unlisted.bounds.max)
    }

    @Test
    fun aNodeMatrixPlacesItsMesh() {
        val moved = scene()
        val matrix =
            readScene(
                writeTwoMeshScene(folder.root) {
                    it.replace(
                        "\"translation\": [10, 0, 0]",
                        "\"matrix\": [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 10, 0, 0, 1]",
                    )
                },
            )
        assertNear(moved.bounds.max.toList(), matrix.bounds.max)
        assertNear(moved.bounds.min.toList(), matrix.bounds.min)
    }

    @Test
    fun anImageWithoutAFileIsAnError() =
        assertEquals("scene.gltf names a file it doesn't have", errorOf { it.replace("{\"uri\": \"a.ktx\"}", "{}") })

    @Test
    fun aMeshWithoutIndicesIsAnError() =
        assertEquals("mesh 0 has no indices", errorOf { it.replace("\"indices\": 3, ", "") })

    @Test
    fun aNestedNodeIsAnError() =
        assertEquals(
            "nested nodes aren't supported",
            errorOf {
                it.replace("{\"mesh\": 1,", "{\"children\": [2], \"mesh\": 1,")
            },
        )
}
