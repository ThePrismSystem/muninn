package io.github.theprismsystem.muninn.bench

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class UnpackTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun unpacked(
        zip: ByteArray,
        maxBytes: Long = 1L shl 30,
    ): Pair<UnpackResult, java.io.File> {
        val file = folder.newFile("p.zip").apply { writeBytes(zip) }
        val into = folder.root.resolve("out")
        return unpack(file, into, maxBytes) to into
    }

    @Test
    fun unpacksAZipWithMetaAtItsRoot() {
        val (result, into) = unpacked(packageZip())
        assertEquals("vulkan.fake.so", assertIs<UnpackResult.Unpacked>(result).meta.libraryName)
        assertEquals(fakeLibrary.toList(), into.resolve("vulkan.fake.so").readBytes().toList())
        assertTrue(into.resolve("meta.json").isFile)
    }

    @Test
    fun unpacksAZipWhoseFilesSitInOneFolder() {
        val (result, into) =
            unpacked(
                zipOf(
                    "turnip/meta.json" to meta("vulkan.fake.so"),
                    "turnip/vulkan.fake.so" to fakeLibrary,
                ),
            )
        assertIs<UnpackResult.Unpacked>(result)
        assertTrue(into.resolve("vulkan.fake.so").isFile)
    }

    @Test
    fun refusesAnEntryThatEscapes() {
        val (result, _) = unpacked(zipOf("meta.json" to meta("vulkan.fake.so"), "../x.so" to fakeLibrary))
        assertEquals(UnpackResult.Failed("a file in the zip points outside its folder"), result)
    }

    @Test
    fun refusesAZipWithoutMetaJson() {
        val (result, _) = unpacked(zipOf("vulkan.fake.so" to fakeLibrary))
        assertEquals(UnpackResult.Failed("the zip has no meta.json"), result)
    }

    @Test
    fun refusesMetaWithoutALibrary() {
        val (result, _) = unpacked(zipOf("meta.json" to meta(null), "vulkan.fake.so" to fakeLibrary))
        assertEquals(UnpackResult.Failed("meta.json names no library"), result)
    }

    @Test
    fun refusesAMissingLibrary() {
        val (result, _) = unpacked(zipOf("meta.json" to meta("vulkan.x.so")))
        assertEquals(UnpackResult.Failed("meta.json names vulkan.x.so, which the zip doesn't have"), result)
    }

    @Test
    fun stopsAZipThatUnpacksTooLarge() {
        val (result, _) =
            unpacked(
                zipOf("meta.json" to meta("vulkan.fake.so"), "vulkan.fake.so" to ByteArray(3 shl 20)),
                maxBytes =
                    2L shl 20,
            )
        assertEquals(UnpackResult.Failed("the zip unpacks to more than 2 MB"), result)
    }

    @Test
    fun readsMetaFieldsItDoesntKnow() {
        val (result, _) = unpacked(packageZip())
        val meta = assertIs<UnpackResult.Unpacked>(result).meta
        assertEquals(35, meta.minApi)
        assertEquals("Mesa", meta.vendor)
    }
}
