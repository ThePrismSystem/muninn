package io.github.theprismsystem.muninn.bench.scene

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** GL_COMPRESSED_SRGB8_ALPHA8_ASTC_8x8_KHR, the format of every Sponza texture. */
const val ASTC_8X8_SRGB = 0x93D7

private const val HEADER_BYTES = 64
private const val ID_BYTES = 12
private const val ENDIANNESS = 0x04030201
private const val INTERNAL_FORMAT_AT = 28
private const val WIDTH_AT = 36
private const val HEIGHT_AT = 40
private const val DEPTH_AT = 44
private const val ARRAYS_AT = 48
private const val FACES_AT = 52
private const val LEVELS_AT = 56
private const val KEY_VALUE_AT = 60
private const val ALIGN = 4

private val KTX_ID =
    intArrayOf(0xAB, 0x4B, 0x54, 0x58, 0x20, 0x31, 0x31, 0xBB, 0x0D, 0x0A, 0x1A, 0x0A)
        .map { it.toByte() }
        .toByteArray()

/** One mip level: its size in texels, and where its bytes sit in [KtxTexture.data]. */
data class KtxLevel(
    val width: Int,
    val height: Int,
    val offset: Int,
    val size: Int,
)

/** A 2D ASTC 8x8 sRGB texture with its levels back to back in a direct buffer. */
class KtxTexture(
    val width: Int,
    val height: Int,
    val levels: List<KtxLevel>,
    val data: ByteBuffer,
)

private fun fail(message: String): Nothing = throw SceneError(message)

/** Reads a KTX 1 file holding one 2D ASTC 8x8 sRGB texture and its mip levels. */
fun readKtx(file: File): KtxTexture {
    val bytes = file.readBytes()
    val name = file.name
    if (bytes.size < HEADER_BYTES || !bytes.copyOf(ID_BYTES).contentEquals(KTX_ID)) {
        fail("$name isn't a KTX file")
    }
    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    if (buffer.getInt(ID_BYTES) != ENDIANNESS) fail("$name isn't a KTX file")
    if (buffer.getInt(INTERNAL_FORMAT_AT) != ASTC_8X8_SRGB) fail("$name isn't ASTC 8x8 sRGB")
    if (buffer.getInt(DEPTH_AT) > 0 || buffer.getInt(ARRAYS_AT) > 0 || buffer.getInt(FACES_AT) != 1) {
        fail("$name isn't a single 2D texture")
    }
    val width = buffer.getInt(WIDTH_AT)
    val height = buffer.getInt(HEIGHT_AT)
    val levelCount = maxOf(buffer.getInt(LEVELS_AT), 1)
    val sources = mutableListOf<Pair<Int, Int>>()
    var at = HEADER_BYTES + buffer.getInt(KEY_VALUE_AT)
    repeat(levelCount) {
        if (at + Int.SIZE_BYTES > bytes.size) fail("$name ends before its last level")
        val size = buffer.getInt(at)
        at += Int.SIZE_BYTES
        if (size < 0 || at + size > bytes.size) fail("$name ends before its last level")
        sources += at to size
        at += (size + ALIGN - 1) / ALIGN * ALIGN
    }
    val data = ByteBuffer.allocateDirect(sources.sumOf { it.second }).order(ByteOrder.LITTLE_ENDIAN)
    val levels =
        sources.mapIndexed { level, (start, size) ->
            val offset = data.position()
            data.put(bytes, start, size)
            KtxLevel(maxOf(width shr level, 1), maxOf(height shr level, 1), offset, size)
        }
    data.rewind()
    return KtxTexture(width, height, levels, data)
}
