package io.github.theprismsystem.muninn.bench.scene

import io.github.theprismsystem.muninn.bench.DownloadResult
import io.github.theprismsystem.muninn.bench.Route
import io.github.theprismsystem.muninn.bench.TestServer
import io.github.theprismsystem.muninn.bench.download
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SceneStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = TestServer()
    private val fetched = mutableListOf<String>()

    private val a = "made-up vertex bytes".toByteArray()
    private val b = """{"asset":{"version":"2.0"}}""".toByteArray()
    private val files =
        listOf(SceneFile("a.bin", a.size.toLong(), sha(a)), SceneFile("b.gltf", b.size.toLong(), sha(b)))

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun store(root: File = folder.root.resolve("scene")) =
        SceneStore(root, files, server.url("/sponza")) { url, into, max, sha256, progress ->
            fetched += url.substringAfterLast('/')
            download(url, into, max, sha256, progress)
        }

    private fun serve(
        name: String,
        bytes: ByteArray,
    ) {
        server.routes["/sponza/$name"] = Route.Bytes(bytes)
    }

    @After
    fun close() = server.close()

    @Test
    fun downloadsEveryFileOnce() {
        serve("a.bin", a)
        serve("b.gltf", b)
        val first = store().prepare { _, _ -> }
        val dir = (first as ScenePrepared.Ready).dir
        assertTrue(dir.resolve("a.bin").readBytes().contentEquals(a))
        assertTrue(dir.resolve("b.gltf").readBytes().contentEquals(b))
        fetched.clear()
        assertEquals(ScenePrepared.Ready(dir), store().prepare { _, _ -> })
        assertEquals(emptyList(), fetched)
    }

    @Test
    fun reportsProgressAcrossAllFiles() {
        serve("a.bin", a)
        serve("b.gltf", b)
        val calls = mutableListOf<Pair<Long, Long>>()
        store().prepare { bytes, total -> calls += bytes to total }
        val total = (a.size + b.size).toLong()
        assertEquals(total to total, calls.last())
        assertTrue(calls.all { it.second == total })
    }

    @Test
    fun replacesAFileWhoseHashIsWrong() {
        serve("a.bin", a)
        serve("b.gltf", b)
        val dir = (store().prepare { _, _ -> } as ScenePrepared.Ready).dir
        dir.resolve("a.bin").writeBytes(ByteArray(a.size) { 'x'.code.toByte() })
        fetched.clear()
        store().prepare { _, _ -> }
        assertEquals(listOf("a.bin"), fetched)
        assertTrue(dir.resolve("a.bin").readBytes().contentEquals(a))
    }

    @Test
    fun failsWhenAFileDoesntMatch() {
        serve("a.bin", a)
        serve("b.gltf", "something else".toByteArray())
        val prepared = store().prepare { _, _ -> }
        val reason = "b.gltf didn't download: the download didn't match GitHub's SHA-256"
        assertEquals(ScenePrepared.Failed(reason), prepared)
        assertFalse(folder.root.resolve("scene/b.gltf").exists())
        assertFalse(folder.root.resolve("scene/b.gltf.part").exists())
    }

    @Test
    fun failsOnAnHttpError() {
        serve("b.gltf", b)
        assertEquals(ScenePrepared.Failed("a.bin didn't download: HTTP 404"), store().prepare { _, _ -> })
    }

    @Test
    fun leavesOtherFilesAlone() {
        serve("a.bin", a)
        serve("b.gltf", b)
        val root = folder.root.resolve("scene").apply { mkdirs() }
        root.resolve("notes.txt").writeText("kept")
        store(root).prepare { _, _ -> }
        assertEquals("kept", root.resolve("notes.txt").readText())
    }

    @Test
    fun aFailedFetchNamesTheFile() {
        val failing =
            SceneStore(folder.root.resolve("scene"), files, server.url("/sponza")) { _, _, _, _, _ ->
                DownloadResult.Failed("timeout")
            }
        assertEquals(ScenePrepared.Failed("a.bin didn't download: timeout"), failing.prepare { _, _ -> })
    }

    @Test
    fun sponzaListsTwentySevenFiles() {
        assertEquals(27, SPONZA.size)
        assertEquals(21_799_822L, SPONZA.sumOf { it.sizeBytes })
        assertTrue(SPONZA.any { it.name == SCENE_GLTF })
    }

    @Test
    fun urlsPointAtThePinnedCommit() =
        assertEquals(
            "https://raw.githubusercontent.com/KhronosGroup/Vulkan-Samples-Assets/" +
                "e138cf0078bb7c66e35ffe8de7dbfccb41cd70dc/scenes/sponza/lion.ktx",
            sceneUrl(SCENE_BASE, "lion.ktx"),
        )
}
