package io.github.theprismsystem.muninn.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How long the first fetch waits for a second refresh to show up beside it. */
private const val OVERLAP_WINDOW_MS = 300L

class LiveSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = TestServer().serveSample()
    private val first = Instant.parse("2026-12-11T09:00:00Z")
    private val later = Instant.parse("2026-12-11T10:30:00Z")

    @After
    fun stop() = server.close()

    private fun TestScope.source(
        dir: File = folder.root,
        at: Instant = first,
    ) = LiveSource(
        fetcher = UrlConnectionFetcher(),
        cacheDir = dir,
        baseUrl = server.baseUrl,
        clock = Clock.fixed(at, ZoneOffset.UTC),
        io = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun cachesBothFilesWhenBothParse() =
        runTest {
            val updated = assertIs<RefreshResult.Updated>(source().refresh())
            assertEquals(9, updated.data.dataset.results.size)
            val reread = source().cached()
            assertEquals(updated.data, reread)
            assertEquals(first, source().lastChecked())
        }

    @Test
    fun sharesWhatARefreshFetchedAndWhatTheCacheHeld() =
        runTest {
            val shared = source()
            assertNull(shared.current())
            val updated = assertIs<RefreshResult.Updated>(shared.refresh())
            assertEquals(updated.data, shared.data.value)
            val reopened = source(at = later)
            assertEquals(updated.data, reopened.current())
            assertEquals(updated.data, assertIs<RefreshResult.Unchanged>(reopened.refresh()).data)
        }

    @Test
    fun showsNewResultsWhenTheCacheCantBeWritten() =
        runTest {
            val locked = folder.newFolder("locked").apply { setWritable(false) }
            val updated = assertIs<RefreshResult.Updated>(source(locked).refresh())
            assertEquals(9, updated.data.dataset.results.size)
            assertNull(source(locked).cached())
            assertEquals(emptyList(), locked.list()?.toList())
        }

    @Test
    fun keepsTheCacheWhenTheCheckCantBeRecorded() =
        runTest {
            source().refresh()
            folder.root.setWritable(false)
            try {
                assertIs<RefreshResult.Unchanged>(source(at = later).refresh())
                assertEquals(first, source().lastChecked())
                assertEquals(
                    9,
                    source()
                        .cached()
                        ?.dataset
                        ?.results
                        ?.size,
                )
            } finally {
                folder.root.setWritable(true)
            }
        }

    @Test
    fun runsOneRefreshAtATime() =
        runBlocking {
            val inside = AtomicInteger()
            val overlapped = AtomicBoolean(false)
            val firstIn = CountDownLatch(1)
            val another = CountDownLatch(1)
            val firstCall = AtomicBoolean(true)
            val real = UrlConnectionFetcher()
            val fetcher =
                Fetcher { url, etag ->
                    if (inside.incrementAndGet() > 1) {
                        overlapped.set(true)
                        another.countDown()
                    }
                    try {
                        // The first fetch holds on long enough for a second refresh to reach its own.
                        if (firstCall.getAndSet(false)) {
                            firstIn.countDown()
                            another.await(OVERLAP_WINDOW_MS, TimeUnit.MILLISECONDS)
                        }
                        real.get(url, etag)
                    } finally {
                        inside.decrementAndGet()
                    }
                }
            val source =
                LiveSource(fetcher, folder.root, server.baseUrl, Clock.fixed(first, ZoneOffset.UTC), Dispatchers.IO)
            val one = async(Dispatchers.Default) { source.refresh() }
            firstIn.await()
            val two = async(Dispatchers.Default) { source.refresh() }
            awaitAll(one, two)
            assertEquals(false, overlapped.get())
        }

    @Test
    fun readsTheCacheOnceForEveryCaller() =
        runTest {
            source().refresh()
            val reopened = source(at = later)
            val (read, waited) = listOf(async { reopened.current() }, async { reopened.current() }).awaitAll()
            assertNotNull(read)
            assertEquals(read, waited)
            folder.root.listFiles()?.forEach { it.delete() }
            assertEquals(read, reopened.current())
        }

    @Test
    fun hasNoCacheBeforeTheFirstRefresh() =
        runTest {
            assertNull(source().cached())
            assertNull(source().lastChecked())
        }

    @Test
    fun reportsUnchangedOnNotModified() =
        runTest {
            source().refresh()
            assertIs<RefreshResult.Unchanged>(source(at = later).refresh())
            assertEquals(later, source().lastChecked())
        }

    @Test
    fun readsTheCachedCopyOfAFileThatDidntChange() =
        runTest {
            source().refresh()
            val dataset =
                fixture(
                    "sample/dataset.json",
                ).replace("\"2026-12-11T03:00:00.000Z\"", "\"2026-12-12T03:00:00.000Z\"")
            server.routes["/data/dataset.json"] = Served(TestServer.OK, dataset, "\"dataset-v2\"")
            val updated = assertIs<RefreshResult.Updated>(source(at = later).refresh())
            assertEquals("2026-12-12T03:00:00.000Z", updated.data.dataset.generatedAt)
            assertEquals(4, updated.data.catalog.consoles.size)
        }

    @Test
    fun forgetsAnEtagTheServerStopsSending() =
        runTest {
            source().refresh()
            server.routes["/data/catalog.json"] = Served(TestServer.OK, fixture("sample/catalog.json"), null)
            assertIs<RefreshResult.Updated>(source(at = later).refresh())
            assertFalse(File(folder.root, "catalog.json.etag").exists())
            assertTrue(File(folder.root, "dataset.json.etag").exists())
        }

    @Test
    fun keepsTheCachedPairWhenOnlyOneFileCanBeWritten() =
        runTest {
            val cached = assertIs<RefreshResult.Updated>(source().refresh()).data
            val dataset = fixture("sample/dataset.json").replace("2026-12-11T03:00:00.000Z", "2026-12-12T03:00:00.000Z")
            server.routes["/data/dataset.json"] = Served(TestServer.OK, dataset, "\"dataset-v2\"")
            server.routes["/data/catalog.json"] =
                Served(TestServer.OK, fixture("sample/catalog.json"), "\"catalog-v2\"")
            File(folder.root, "catalog.json.tmp").mkdir()
            assertIs<RefreshResult.Updated>(source(at = later).refresh())
            assertEquals(cached, source().cached())
        }

    @Test
    fun keepsTheCacheWhenTheCatalogFails() =
        runTest {
            val cached = assertIs<RefreshResult.Updated>(source().refresh()).data
            server.serveSample(tag = "v2")
            server.routes["/data/catalog.json"] = Served(TestServer.NOT_FOUND, "missing")
            assertEquals(RefreshResult.Failed(Failure.UNREACHABLE), source(at = later).refresh())
            assertEquals(cached, source().cached())
            assertEquals(first, source().lastChecked())
        }

    @Test
    fun keepsTheCacheForANewerFormat() =
        runTest {
            val cached = assertIs<RefreshResult.Updated>(source().refresh()).data
            server.routes["/data/dataset.json"] = Served(TestServer.OK, """{"formatVersion": 2}""", "\"dataset-v2\"")
            assertEquals(RefreshResult.Failed(Failure.NEWER_FORMAT), source(at = later).refresh())
            assertEquals(cached, source().cached())
        }

    @Test
    fun keepsTheCacheForBrokenJson() =
        runTest {
            val cached = assertIs<RefreshResult.Updated>(source().refresh()).data
            server.routes["/data/catalog.json"] = Served(TestServer.OK, "{\"consoles\": [", "\"catalog-v2\"")
            assertEquals(RefreshResult.Failed(Failure.BAD_DATA), source(at = later).refresh())
            assertEquals(cached, source().cached())
        }

    @Test
    fun failsWhenTheServerCantBeReachedWithNoCache() =
        runTest {
            server.close()
            assertEquals(RefreshResult.Failed(Failure.UNREACHABLE), source().refresh())
            assertNull(source().cached())
        }

    @Test
    fun readsNoCacheFromAHalfWrittenFile() =
        runTest {
            File(folder.root, "dataset.json.tmp").writeText(fixture("sample/dataset.json").take(100))
            assertNull(source().cached())
            val cached = assertIs<RefreshResult.Updated>(source().refresh()).data
            File(folder.root, "catalog.json.tmp").writeText("{")
            assertEquals(cached, source().cached())
        }

    @Test
    fun downloadsAgainWhenTheCacheNoLongerParses() =
        runTest {
            source().refresh()
            File(folder.root, "dataset.json").writeText("{")
            val updated = assertIs<RefreshResult.Updated>(source(at = later).refresh())
            assertEquals(updated.data, source().cached())
        }

    @Test
    fun readsNoCacheFromAFileThatNoLongerParses() =
        runTest {
            source().refresh()
            File(folder.root, "dataset.json").writeText("{")
            assertNull(source().cached())
        }
}
