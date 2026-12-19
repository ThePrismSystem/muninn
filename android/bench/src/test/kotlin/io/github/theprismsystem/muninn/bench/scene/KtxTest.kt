package io.github.theprismsystem.muninn.bench.scene

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class KtxTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun write(bytes: ByteArray) = folder.root.resolve("x.ktx").apply { writeBytes(bytes) }

    private fun errorOf(bytes: ByteArray) = assertFailsWith<SceneError> { readKtx(write(bytes)) }.message

    @Test
    fun readsLevelsBackToBack() {
        val texture = readKtx(write(ktxBytes(twoLevels())))
        assertEquals(listOf(KtxLevel(16, 16, 0, 64), KtxLevel(8, 8, 64, 16)), texture.levels)
        assertEquals(16 to 16, texture.width to texture.height)
        assertEquals(80, texture.data.capacity())
        assertTrue(texture.data.isDirect)
        assertEquals(2.toByte(), texture.data.get(64))
    }

    @Test
    fun aFileThatIsntKtxIsAnError() =
        assertEquals("x.ktx isn't a KTX file", errorOf(ktxBytes(twoLevels(), KtxHeader(identifier = ByteArray(12)))))

    @Test
    fun aTinyFileIsntKtx() = assertEquals("x.ktx isn't a KTX file", errorOf(ByteArray(10)))

    @Test
    fun anotherFormatIsAnError() =
        assertEquals("x.ktx isn't ASTC 8x8 sRGB", errorOf(ktxBytes(twoLevels(), KtxHeader(internalFormat = 0x93B0))))

    @Test
    fun aCubeIsAnError() =
        assertEquals("x.ktx isn't a single 2D texture", errorOf(ktxBytes(twoLevels(), KtxHeader(faces = 6))))

    @Test
    fun aShortFileIsAnError() {
        val bytes = ktxBytes(twoLevels())
        assertEquals("x.ktx ends before its last level", errorOf(bytes.copyOf(bytes.size - 8)))
    }
}
