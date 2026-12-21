package io.github.theprismsystem.muninn.bench.scene

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

private val KTX_ID =
    intArrayOf(0xAB, 0x4B, 0x54, 0x58, 0x20, 0x31, 0x31, 0xBB, 0x0D, 0x0A, 0x1A, 0x0A)
        .map { it.toByte() }
        .toByteArray()

private const val ENDIANNESS = 0x04030201

/** What a hand-built KTX header says. */
class KtxHeader(
    val internalFormat: Int = ASTC_8X8_SRGB,
    val faces: Int = 1,
    val identifier: ByteArray = KTX_ID,
)

/** KTX 1 bytes of a 16x16 texture, built by hand: a header, no key-value data, then each level's size and bytes. */
fun ktxBytes(
    levels: List<ByteArray>,
    header: KtxHeader = KtxHeader(),
): ByteArray {
    val bytes = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put(header.identifier)
    listOf(ENDIANNESS, 0, 1, 0, header.internalFormat, 0x1908, 16, 16, 0, 0, header.faces, levels.size, 0)
        .forEach { bytes.putInt(it) }
    val out = ByteArrayOutputStream()
    out.write(bytes.array())
    for (level in levels) {
        out.write(
            ByteBuffer
                .allocate(4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(level.size)
                .array(),
        )
        out.write(level)
        repeat((4 - level.size % 4) % 4) { out.write(0) }
    }
    return out.toByteArray()
}

/** A 16x16 ASTC 8x8 texture's two levels: four blocks, then one. */
fun twoLevels(): List<ByteArray> = listOf(ByteArray(64) { 1 }, ByteArray(16) { 2 })

/** Little-endian bytes of a glTF buffer, each part aligned to four bytes. */
class BinBuilder {
    private val out = ByteArrayOutputStream()

    /** Appends the values and returns their byte offset. */
    fun floats(vararg values: Float): Int =
        append(little(values.size * 4) { buffer -> values.forEach { buffer.putFloat(it) } })

    fun shorts(vararg values: Int): Int =
        append(
            little(values.size * 2) { buffer ->
                values.forEach {
                    buffer.putShort(it.toShort())
                }
            },
        )

    fun bytes(vararg values: Int): Int = append(ByteArray(values.size) { values[it].toByte() })

    private fun little(
        size: Int,
        fill: (ByteBuffer) -> Unit,
    ): ByteArray =
        ByteBuffer
            .allocate(size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .also(fill)
            .array()

    private fun append(bytes: ByteArray): Int {
        while (out.size() % 4 != 0) out.write(0)
        val offset = out.size()
        out.write(bytes)
        return offset
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

/**
 * A two-mesh scene: a quad (UNSIGNED_SHORT indices, material 0) on a node turned 90 degrees
 * about X, a triangle at z 5 (UNSIGNED_BYTE indices, material 1) on a node moved 10 along X,
 * and a directional light with no rotation. [edit] changes the glTF JSON before it's written.
 */
fun writeTwoMeshScene(
    dir: File,
    edit: (String) -> String = { it },
): File {
    val bin = BinBuilder()
    val quadPositions = bin.floats(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f)
    val quadNormals = bin.floats(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
    val quadUvs = bin.floats(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
    val quadIndices = bin.shorts(0, 1, 2, 0, 2, 3)
    val triPositions = bin.floats(0f, 0f, 5f, 1f, 0f, 5f, 0f, 1f, 5f)
    val triNormals = bin.floats(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
    val triUvs = bin.floats(0f, 0f, 1f, 0f, 0f, 1f)
    val triIndices = bin.bytes(0, 1, 2)
    val bytes = bin.toByteArray()
    dir.resolve("scene.bin").writeBytes(bytes)
    dir.resolve("a.ktx").writeBytes(ktxBytes(twoLevels()))
    dir.resolve("b.ktx").writeBytes(ktxBytes(twoLevels()))

    fun view(
        offset: Int,
        length: Int,
    ) = """{"buffer":0,"byteOffset":$offset,"byteLength":$length}"""
    val views =
        listOf(
            view(quadPositions, 48),
            view(quadNormals, 48),
            view(quadUvs, 32),
            view(quadIndices, 12),
            view(triPositions, 36),
            view(triNormals, 36),
            view(triUvs, 24),
            view(triIndices, 3),
        )
    val json = twoMeshJson(views, bytes.size)
    return dir.resolve("scene.gltf").apply { writeText(edit(json)) }
}

private fun twoMeshJson(
    views: List<String>,
    binBytes: Int,
): String =
    """
    {
      "asset": {"version": "2.0"},
      "scene": 0,
      "scenes": [{"nodes": [0, 1, 2]}],
      "nodes": [
        {"mesh": 0, "rotation": [0.7071068, 0, 0, 0.7071068]},
        {"mesh": 1, "translation": [10, 0, 0]},
        {"extensions": {"KHR_lights_punctual": {"light": 0}}}
      ],
      "extensions": {"KHR_lights_punctual": {"lights": [{"type": "directional"}]}},
      "meshes": [
        {"primitives": [{"attributes": {"POSITION": 0, "NORMAL": 1, "TEXCOORD_0": 2}, "indices": 3, "material": 0}]},
        {"primitives": [{"attributes": {"POSITION": 4, "NORMAL": 5, "TEXCOORD_0": 6}, "indices": 7, "material": 1}]}
      ],
      "materials": [
        {"pbrMetallicRoughness": {"baseColorTexture": {"index": 0}}},
        {"pbrMetallicRoughness": {"baseColorTexture": {"index": 1}}}
      ],
      "textures": [{"source": 0}, {"source": 1}],
      "images": [{"uri": "a.ktx"}, {"uri": "b.ktx"}],
      "accessors": [
        {"bufferView": 0, "componentType": 5126, "count": 4, "type": "VEC3"},
        {"bufferView": 1, "componentType": 5126, "count": 4, "type": "VEC3"},
        {"bufferView": 2, "componentType": 5126, "count": 4, "type": "VEC2"},
        {"bufferView": 3, "componentType": 5123, "count": 6, "type": "SCALAR"},
        {"bufferView": 4, "componentType": 5126, "count": 3, "type": "VEC3"},
        {"bufferView": 5, "componentType": 5126, "count": 3, "type": "VEC3"},
        {"bufferView": 6, "componentType": 5126, "count": 3, "type": "VEC2"},
        {"bufferView": 7, "componentType": 5121, "count": 3, "type": "SCALAR"}
      ],
      "bufferViews": [${views.joinToString(",")}],
      "buffers": [{"uri": "scene.bin", "byteLength": $binBytes}]
    }
    """.trimIndent()
