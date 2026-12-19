package io.github.theprismsystem.muninn.bench.scene

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val FLOAT = 5126
private const val UNSIGNED_BYTE = 5121
private const val UNSIGNED_SHORT = 5123
private const val UNSIGNED_INT = 5125
private const val TRIANGLES = 4
private const val BYTE_MASK = 0xFF
private const val SHORT_MASK = 0xFFFF
private const val VERTEX_FLOATS = 8
private const val VERTEX_BYTES = VERTEX_FLOATS * Float.SIZE_BYTES
private const val UV_AT = 6
private const val AXES = 3
private const val MATRIX_SIZE = 16
private const val Y_AXIS_AT = 4
private const val Z_AXIS_AT = 8
private const val TRANSLATION_AT = 12
private const val W_AT = 3

private val COMPONENTS = mapOf("SCALAR" to 1, "VEC2" to 2, "VEC3" to 3, "VEC4" to 4)
private val INDEX_BYTES = mapOf(UNSIGNED_BYTE to 1, UNSIGNED_SHORT to 2, UNSIGNED_INT to 4)

private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

private fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.map { it.jsonObject } ?: emptyList()

private fun JsonObject.floats(key: String): FloatArray? =
    (this[key] as? JsonArray)?.map { it.jsonPrimitive.float }?.toFloatArray()

private fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject

/** One accessor's bytes in the buffer: where element i starts, and what it holds. */
private class Accessor(
    val start: Int,
    val stride: Int,
    val count: Int,
    val componentType: Int,
) {
    fun float(
        bin: ByteBuffer,
        index: Int,
        component: Int,
    ): Float = bin.getFloat(start + index * stride + component * Float.SIZE_BYTES)
}

/** One axis of a vertex's position in world space. */
private fun worldAxis(
    transform: FloatArray,
    vertex: FloatArray,
    axis: Int,
): Float =
    transform[axis] * vertex[0] + transform[Y_AXIS_AT + axis] * vertex[1] + transform[Z_AXIS_AT + axis] * vertex[2] +
        transform[TRANSLATION_AT + axis]

private fun fail(message: String): Nothing = throw SceneError(message)

private fun uri(
    json: JsonObject,
    gltf: File,
): String = json["uri"]?.jsonPrimitive?.contentOrNull ?: fail("${gltf.name} names a file it doesn't have")

/** One primitive to read, with its node's transform. */
private class Primitive(
    val mesh: Int,
    val json: JsonObject,
    val transform: FloatArray,
)

/**
 * Reads the glTF scene at [gltf]: one buffer, top-level nodes with meshes of indexed triangles
 * (POSITION, NORMAL and TEXCOORD_0 as floats) and KTX base colour textures, and a
 * KHR_lights_punctual directional light.
 */
fun readScene(gltf: File): SceneData = GltfReader(gltf).read()

private class GltfReader(
    private val gltf: File,
) {
    private val root = Json.parseToJsonElement(gltf.readText()).jsonObject
    private val bin: ByteBuffer =
        ByteBuffer
            .wrap(gltf.resolveSibling(uri(root.objects("buffers").first(), gltf)).readBytes())
            .order(ByteOrder.LITTLE_ENDIAN)
    private val accessors = root.objects("accessors")
    private val views = root.objects("bufferViews")
    private val min = FloatArray(AXES) { Float.MAX_VALUE }
    private val max = FloatArray(AXES) { -Float.MAX_VALUE }

    fun read(): SceneData {
        val nodes = root.objects("nodes")
        val sceneNodes =
            root.objects("scenes").getOrNull(root.int("scene") ?: 0)?.let { scene ->
                (scene["nodes"] as? JsonArray)?.map { nodes[it.jsonPrimitive.float.toInt()] }
            } ?: nodes
        if (sceneNodes.any { (it["children"] as? JsonArray)?.isNotEmpty() == true }) {
            fail("nested nodes aren't supported")
        }
        val primitives =
            sceneNodes.flatMap { node ->
                val mesh = node.int("mesh") ?: return@flatMap emptyList()
                root.objects("meshes")[mesh].objects("primitives").map { Primitive(mesh, it, nodeMatrix(node)) }
            }
        val light = sceneNodes.firstOrNull { it.child("extensions")?.child("KHR_lights_punctual") != null }
        val images = root.objects("images").map { readKtx(gltf.resolveSibling(uri(it, gltf))) }
        val textures = root.objects("textures")
        val materialTextures =
            root.objects("materials").map { material ->
                val texture = material.child("pbrMetallicRoughness")?.child("baseColorTexture")?.int("index") ?: 0
                textures.getOrNull(texture)?.int("source") ?: 0
            }
        val direction = light?.let { nodeMatrix(it) }?.let { m -> FloatArray(AXES) { -m[Z_AXIS_AT + it] } }
        return SceneData(
            geometry = geometry(primitives),
            meshes = meshes(primitives),
            materialTextures = materialTextures,
            textures = images,
            lightDirection = direction ?: floatArrayOf(0f, -1f, 0f),
            bounds = Bounds(min, max),
        )
    }

    private fun meshes(primitives: List<Primitive>): List<SceneMesh> {
        var firstIndex = 0
        var vertexOffset = 0
        return primitives.map { primitive ->
            val indexCount = indexAccessor(primitive).count
            val mesh =
                SceneMesh(
                    firstIndex,
                    indexCount,
                    vertexOffset,
                    primitive.json.int("material") ?: 0,
                    primitive.transform,
                )
            firstIndex += indexCount
            vertexOffset += attribute(primitive, "POSITION").count
            mesh
        }
    }

    private fun geometry(primitives: List<Primitive>): SceneGeometry {
        val vertexCount = primitives.sumOf { attribute(it, "POSITION").count }
        val indexCount = primitives.sumOf { indexAccessor(it).count }
        val vertices = ByteBuffer.allocateDirect(vertexCount * VERTEX_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        val indices = ByteBuffer.allocateDirect(indexCount * Int.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        for (primitive in primitives) {
            writeVertices(primitive, vertices)
            writeIndices(primitive, indices)
        }
        vertices.rewind()
        indices.rewind()
        return SceneGeometry(vertices, vertexCount, indices, indexCount)
    }

    private fun writeVertices(
        primitive: Primitive,
        out: ByteBuffer,
    ) {
        val position = attribute(primitive, "POSITION")
        val normal = attribute(primitive, "NORMAL")
        val uv = attribute(primitive, "TEXCOORD_0")
        val vertex = FloatArray(VERTEX_FLOATS)
        for (i in 0 until position.count) {
            for (axis in 0 until AXES) {
                vertex[axis] = position.float(bin, i, axis)
                vertex[AXES + axis] = normal.float(bin, i, axis)
            }
            vertex[UV_AT] = uv.float(bin, i, 0)
            vertex[UV_AT + 1] = uv.float(bin, i, 1)
            vertex.forEach(out::putFloat)
            widenBounds(primitive.transform, vertex)
        }
    }

    private fun writeIndices(
        primitive: Primitive,
        out: ByteBuffer,
    ) {
        val accessor = indexAccessor(primitive)
        for (i in 0 until accessor.count) {
            val at = accessor.start + i * accessor.stride
            out.putInt(
                when (accessor.componentType) {
                    UNSIGNED_BYTE -> bin.get(at).toInt() and BYTE_MASK
                    UNSIGNED_SHORT -> bin.getShort(at).toInt() and SHORT_MASK
                    else -> bin.getInt(at)
                },
            )
        }
    }

    private fun widenBounds(
        transform: FloatArray,
        vertex: FloatArray,
    ) {
        for (axis in 0 until AXES) {
            val world = worldAxis(transform, vertex, axis)
            min[axis] = minOf(min[axis], world)
            max[axis] = maxOf(max[axis], world)
        }
    }

    private fun attribute(
        primitive: Primitive,
        name: String,
    ): Accessor {
        val index =
            primitive.json.child("attributes")?.int(name) ?: fail("mesh ${primitive.mesh} has no $name")
        return accessor(index)
    }

    private fun indexAccessor(primitive: Primitive): Accessor {
        val mode = primitive.json.int("mode") ?: TRIANGLES
        if (mode != TRIANGLES) fail("mesh ${primitive.mesh} isn't triangles")
        val accessor =
            accessor(
                primitive.json.int("indices") ?: fail("mesh ${primitive.mesh} has no indices"),
            )
        if (accessor.componentType !in INDEX_BYTES) {
            fail("mesh ${primitive.mesh} has indices of type ${accessor.componentType}")
        }
        return accessor
    }

    private fun accessor(index: Int): Accessor {
        val json = accessors[index]
        val view = views[json.int("bufferView") ?: 0]
        val componentType = json.int("componentType") ?: FLOAT
        val elementBytes =
            if (componentType == FLOAT) {
                COMPONENTS.getValue(json["type"]?.jsonPrimitive?.contentOrNull ?: "SCALAR") * Float.SIZE_BYTES
            } else {
                INDEX_BYTES[componentType] ?: 0
            }
        return Accessor(
            start = (view.int("byteOffset") ?: 0) + (json.int("byteOffset") ?: 0),
            stride = view.int("byteStride") ?: elementBytes,
            count = json.int("count") ?: 0,
            componentType = componentType,
        )
    }
}

/** A node's transform, column-major: its matrix, or translation times rotation times scale. */
private fun nodeMatrix(node: JsonObject): FloatArray {
    node.floats("matrix")?.takeIf { it.size == MATRIX_SIZE }?.let { return it }
    val q = node.floats("rotation") ?: floatArrayOf(0f, 0f, 0f, 1f)
    val x = q[0]
    val y = q[1]
    val z = q[2]
    val w = q[W_AT]
    val t = node.floats("translation") ?: FloatArray(AXES)
    val s = node.floats("scale") ?: floatArrayOf(1f, 1f, 1f)
    return floatArrayOf(
        (1 - 2 * (y * y + z * z)) * s[0],
        2 * (x * y + w * z) * s[0],
        2 * (x * z - w * y) * s[0],
        0f,
        2 * (x * y - w * z) * s[1],
        (1 - 2 * (x * x + z * z)) * s[1],
        2 * (y * z + w * x) * s[1],
        0f,
        2 * (x * z + w * y) * s[2],
        2 * (y * z - w * x) * s[2],
        (1 - 2 * (x * x + y * y)) * s[2],
        0f,
        t[0],
        t[1],
        t[2],
        1f,
    )
}
