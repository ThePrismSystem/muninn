package io.github.theprismsystem.muninn.bench

import io.github.theprismsystem.muninn.bench.contract.CheckOutcome
import io.github.theprismsystem.muninn.bench.contract.PackageRef
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackageStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var served = packageZip()
    private var fetches = 0

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }

    private var refuse: String? = null

    private val fetch: (String, File, Long, String?, (Long) -> Unit) -> DownloadResult = fetch@{
        _,
        into,
        _,
        _,
        progress,
        ->
        fetches += 1
        refuse?.let { return@fetch DownloadResult.Failed(it) }
        into.parentFile.mkdirs()
        into.writeBytes(served)
        progress(served.size.toLong())
        DownloadResult.Downloaded(sha(served))
    }

    private fun store() = PackageStore(folder.root.resolve("drivers"), fetch)

    private fun ref(sha256: String? = sha(served)) =
        PackageRef("k11mch1", "v1", "turnip.zip", "https://example/turnip.zip", 100, sha256)

    @Test
    fun preparesAPackageIntoAFolderNamedByItsSha256() {
        val ready = assertIs<Prepared.Ready>(store().prepare(ref()) {})
        assertEquals(sha(served), ready.sha256)
        assertEquals(sha(served), ready.dir.name)
        assertEquals("vulkan.fake.so", ready.libraryName)
        assertTrue(ready.dir.resolve("vulkan.fake.so").isFile)
    }

    @Test
    fun reusesAPreparedPackageWithTheSameDigest() {
        store().prepare(ref()) {}
        val again = store().prepare(ref()) {}
        assertIs<Prepared.Ready>(again)
        assertEquals(1, fetches)
    }

    @Test
    fun downloadsAgainWhenTheDigestChanges() {
        store().prepare(ref()) {}
        served = packageZip("vulkan.other.so")
        val ready = assertIs<Prepared.Ready>(store().prepare(ref()) {})
        assertEquals(2, fetches)
        assertEquals("vulkan.other.so", ready.libraryName)
    }

    @Test
    fun keptFindsAnUnpackedPackage() {
        val ready = store().prepare(ref()) {}
        assertEquals<Prepared?>(ready, store().kept(ref()))
    }

    @Test
    fun keptIsNullForAnotherZip() {
        store().prepare(ref()) {}
        assertNull(store().kept(ref(sha256 = "ef".repeat(32))))
    }

    @Test
    fun keptIsNullBeforeADownload() = assertNull(store().kept(ref()))

    @Test
    fun keepsAnOutcomeForTheSameZip() {
        val store = store()
        store.prepare(ref()) {}
        store.record(ref(), CheckOutcome.Fails("x"))
        assertEquals(CheckOutcome.Fails("x"), store().outcome(ref()))
    }

    @Test
    fun forgetsTheOutcomeWhenTheZipChanges() {
        val store = store()
        store.prepare(ref()) {}
        store.record(ref(), CheckOutcome.Fails("x"))
        served = packageZip("vulkan.other.so")
        assertNull(store().outcome(ref()))
    }

    @Test
    fun aFailedUnpackFailsThePackage() {
        served = zipOf("vulkan.fake.so" to fakeLibrary)
        assertEquals(Prepared.Failed("the zip has no meta.json"), store().prepare(ref()) {})
    }

    @Test
    fun anIndexThatDoesntParseStartsEmpty() {
        folder.root.resolve("drivers").mkdirs()
        folder.root.resolve("drivers/index.json").writeText("{ not json")
        assertNull(store().outcome(ref()))
        assertIs<Prepared.Ready>(store().prepare(ref()) {})
    }

    @Test
    fun aFailedDownloadFailsThePackageAndKeepsNothing() {
        refuse = "HTTP 404"
        assertEquals(Prepared.Failed("HTTP 404"), store().prepare(ref()) {})
        assertNull(store().outcome(ref()))
    }
}
